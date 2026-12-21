package com.hnnujw.course.review

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * DeepSeek 官方 API 的 Chat 客户端（OpenAI 兼容协议）。
 *
 * 本文件只负责**传输层**：HTTP 调用、流式读取、重试与取消。协议体的构造/解析在
 * [AiChatProtocol]，提示词在 [AiPrompts] —— 三者拆开后可以各自单测，也避免一个
 * 近千行的 object 既改文案又改 SSE 解析。
 *
 * 协议口径（2026-12 按官方文档核对）：
 *  - base_url 固定 `https://api.deepseek.com`，路径 `/chat/completions`；
 *  - 思考模式**默认开启**：想要快速回答必须在请求体显式传
 *    `thinking: {"type": "disabled"}`（见 [AiConfig.thinking]）；
 *  - 流式响应为 SSE，`stream_options.include_usage` 可带用量；即使服务端不认该
 *    参数（400 且报文点名），去掉重发一次即可继续（官方文档还说明最终 chunk 本身
 *    就会携带 usage，因此我们的解析不再依赖“单独 usage 尾包”）；
 *  - 不带 tools 的正常多轮问答不需要回传 `reasoning_content`。
 *
 * 隐私红线：
 *  - API Key **只出现在 Authorization 头**，绝不进日志（异常只记类名，不打印全文）；
 *  - 只有用户主动点「问 AI」才会把题目发出去。
 */
object AiChatClient {
    private const val TAG = "AiChatClient"

    /** 快速模式（关闭思考）的回复 token 上限：300 字以内的讲解绰绰有余。 */
    private const val MAX_TOKENS_FAST = 1200

    /**
     * 深度思考模式的 `max_tokens`。
     *
     * 官方文档：`max_tokens` 限制的是 completion 总 token，思考模式下 reasoning
     * 也计入其中；不设时思考模式默认 64K。单题答疑用不到 64K，但 1200 很容易被
     * 思考过程吃光导致最终正文为空——8192 既给思考留足空间，又避免异常长输出。
     */
    private const val MAX_TOKENS_THINKING = 8192

    /** 测试连接请求的 token 上限。开启思考时会吃掉额度，因此探测请求固定关闭思考。 */
    private const val PROBE_MAX_TOKENS = 32

    /** 流式增量的合并窗口（毫秒）。 */
    private const val STREAM_FLUSH_MS = 60L

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    /** 按超时值缓存 OkHttpClient（连接池/线程池复用）；超时范围 10–600 秒，条目有上界。 */
    private val clients = ConcurrentHashMap<Long, OkHttpClient>()

    private fun clientFor(timeoutSeconds: Int): OkHttpClient {
        val seconds = AiConfigRules.clampTimeoutSeconds(timeoutSeconds).toLong()
        return clients.computeIfAbsent(seconds) { s ->
            OkHttpClient.Builder()
                .connectTimeout(minOf(20L, s), TimeUnit.SECONDS)
                .writeTimeout(minOf(20L, s), TimeUnit.SECONDS)
                // 读超时按“两次读之间”计算：流式响应下即“多久没吐字算卡死”。
                .readTimeout(s, TimeUnit.SECONDS)
                .build()
        }
    }

    // ── 结果类型 ─────────────────────────────────────────────────────────

    /** 一轮问答的结果。[Failure] 里带可以直接展示给用户的中文原因。 */
    sealed class Result {
        /**
         * @param reasoning 思考过程（`reasoning_content`）；快速模式为空。
         * @param finishReason 官方 `finish_reason`，如 `stop` / `length` / `content_filter`；
         *   界面据此提示“回答可能不完整”。
         */
        data class Success(
            val text: String,
            val usage: AiUsage? = null,
            val reasoning: String = "",
            val finishReason: String = ""
        ) : Result()

        data class Failure(val message: String) : Result()
    }

    /** 「测试连接」的结果。比 [Result] 多带延迟与回复原文，供设置页展示。 */
    data class TestResult(
        val ok: Boolean,
        val latencyMs: Long,
        val reply: String,
        val error: String
    )

    /**
     * 一轮对话。role 只用 "user" / "assistant"，与 OpenAI 兼容协议一致。
     * 无 tools 时不回传 reasoning_content（官方文档明确会被忽略）。
     */
    data class Turn(val role: String, val content: String) {
        companion object {
            fun user(content: String) = Turn("user", content)
            fun assistant(content: String) = Turn("assistant", content)
        }
    }

    // ── 对外入口 ─────────────────────────────────────────────────────────

    /**
     * 问一道题。
     *
     * @param history 本题此前的对话（最多 [HISTORY_LIMIT] 条消息）。
     * @param onDelta 流式正文增量（已切回主线程，可直接写 Compose 状态）。
     * @param onReasoning 流式思考增量（深度思考模式下才有内容）。
     */
    suspend fun askAboutQuestion(
        config: AiConfig,
        question: ReviewQuestion,
        userAnswer: String = "",
        extraPrompt: String = "",
        history: List<Turn> = emptyList(),
        timeoutSeconds: Int = AiConfigRules.DEFAULT_TIMEOUT_SECONDS,
        retries: Int = AiConfigRules.DEFAULT_RETRIES,
        onDelta: (suspend (String) -> Unit)? = null,
        onReasoning: (suspend (String) -> Unit)? = null
    ): Result = ask(
        config = config,
        systemPrompt = AiPrompts.SYSTEM_PROMPT,
        userPrompt = AiPrompts.buildQuestionPrompt(question, userAnswer, extraPrompt),
        history = history,
        timeoutSeconds = timeoutSeconds,
        retries = retries,
        onDelta = onDelta,
        onReasoning = onReasoning
    )

    /** 自由提问（问知识点、问为什么错等）。 */
    suspend fun askFreeform(
        config: AiConfig,
        prompt: String,
        timeoutSeconds: Int = AiConfigRules.DEFAULT_TIMEOUT_SECONDS,
        retries: Int = AiConfigRules.DEFAULT_RETRIES,
        onDelta: (suspend (String) -> Unit)? = null,
        onReasoning: (suspend (String) -> Unit)? = null
    ): Result = ask(
        config = config,
        systemPrompt = AiPrompts.SYSTEM_PROMPT,
        userPrompt = prompt,
        history = emptyList(),
        timeoutSeconds = timeoutSeconds,
        retries = retries,
        onDelta = onDelta,
        onReasoning = onReasoning
    )

    /**
     * 填空题 AI 判题（非流式）。
     *
     * 与答疑共用同一份配置与重试策略，但使用独立的阅卷系统提示词，要求模型
     * 只输出 JSON（解析见 [AiJudgeParser]）。调用方只在精确比对判错时触发，
     * 答对不消耗 token。
     */
    suspend fun judgeFillBlank(
        config: AiConfig,
        question: ReviewQuestion,
        userAnswer: String,
        timeoutSeconds: Int = AiConfigRules.DEFAULT_TIMEOUT_SECONDS,
        retries: Int = AiConfigRules.DEFAULT_RETRIES
    ): Result = ask(
        config = config,
        systemPrompt = AiPrompts.JUDGE_SYSTEM_PROMPT,
        userPrompt = AiPrompts.buildJudgePrompt(question, userAnswer),
        history = emptyList(),
        timeoutSeconds = timeoutSeconds,
        retries = retries,
        onDelta = null,
        onReasoning = null
    )

    private suspend fun ask(
        config: AiConfig,
        systemPrompt: String,
        userPrompt: String,
        history: List<Turn>,
        timeoutSeconds: Int,
        retries: Int,
        onDelta: (suspend (String) -> Unit)?,
        onReasoning: (suspend (String) -> Unit)?
    ): Result = withContext(Dispatchers.IO) {
        if (config.apiKey.isBlank()) {
            return@withContext Result.Failure("还没有配置 API Key")
        }
        val thinking = config.thinking
        runWithRetry(
            url = AiEndpoint.chatUrl(config.baseUrl),
            client = clientFor(timeoutSeconds),
            apiKey = config.apiKey,
            systemPrompt = systemPrompt,
            userPrompt = userPrompt,
            history = history,
            thinking = thinking,
            maxTokens = if (thinking) MAX_TOKENS_THINKING else MAX_TOKENS_FAST,
            maxRetries = AiConfigRules.clampRetries(retries),
            onDelta = onDelta,
            onReasoning = onReasoning
        )
    }

    /**
     * 带重试的请求循环。
     *
     * 已经吐出过内容（正文或思考）就不再重试：流式下重试会让用户看到两段半截回答
     * 拼在一起，比直接报错更糟。重试只发生在“一个字都还没出来”的时候。
     */
    private suspend fun runWithRetry(
        url: String,
        client: OkHttpClient,
        apiKey: String,
        systemPrompt: String,
        userPrompt: String,
        history: List<Turn>,
        thinking: Boolean,
        maxTokens: Int,
        maxRetries: Int,
        onDelta: (suspend (String) -> Unit)?,
        onReasoning: (suspend (String) -> Unit)?
    ): Result {
        var attempt = 0
        var emitted = false
        while (true) {
            val outcome = attemptChat(
                url, client, apiKey, systemPrompt, userPrompt, history,
                thinking = thinking,
                maxTokens = maxTokens,
                onDelta = onDelta,
                onReasoning = onReasoning,
                markEmitted = { emitted = true }
            )
            when (outcome) {
                is Attempt.Ok -> return Result.Success(
                    text = outcome.text,
                    usage = outcome.usage,
                    reasoning = outcome.reasoning,
                    finishReason = outcome.finishReason
                )
                is Attempt.Err -> {
                    val canRetry = !emitted && attempt < maxRetries &&
                        RetryPolicy.shouldRetry(outcome.status, outcome.ioError)
                    if (!canRetry) {
                        return Result.Failure(outcome.message)
                    }
                    attempt++
                    delay(RetryPolicy.retryDelayMs(attempt))
                }
            }
        }
    }

    /** 单次请求的结局。 */
    private sealed interface Attempt {
        data class Ok(
            val text: String,
            val reasoning: String,
            val usage: AiUsage?,
            val finishReason: String
        ) : Attempt

        data class Err(
            val message: String,
            val status: Int?,
            val ioError: Boolean
        ) : Attempt
    }

    private suspend fun attemptChat(
        url: String,
        client: OkHttpClient,
        apiKey: String,
        systemPrompt: String,
        userPrompt: String,
        history: List<Turn>,
        thinking: Boolean,
        maxTokens: Int,
        onDelta: (suspend (String) -> Unit)?,
        onReasoning: (suspend (String) -> Unit)?,
        markEmitted: () -> Unit
    ): Attempt {
        // `stream_options` 是可选参数，部分兼容网关不认（400）。不认就去掉重发一次。
        var includeUsage = true
        while (true) {
            val body = AiChatProtocol.buildChatBody(
                model = AiEndpoint.DEFAULT_MODEL,
                systemPrompt = systemPrompt,
                userPrompt = userPrompt,
                history = history,
                stream = true,
                includeUsage = includeUsage,
                thinking = thinking,
                maxTokens = maxTokens
            )
            val request = try {
                Request.Builder()
                    .url(url)
                    .addHeader("Authorization", "Bearer $apiKey")
                    .addHeader("Content-Type", "application/json")
                    // 流式请求明确接受 SSE；服务端按 stream=true 返回，这里与之匹配。
                    .addHeader("Accept", "text/event-stream")
                    .post(body.toString().toRequestBody(JSON_MEDIA))
                    .build()
            } catch (e: Exception) {
                return Attempt.Err("API 地址不合法", null, false)
            }

            var retryWithoutUsage = false
            var outcome: Attempt? = null
            val call = client.newCall(request)
            val coroutineContext = currentCoroutineContext()
            // 协程取消时（用户点“停止生成”/切题/退出页面）要主动取消 HTTP 调用，
            // 否则阻塞式 execute() 会一直占着 IO 线程读到服务端结束。
            // 用子协程 awaitCancellation 监听取消：它在父协程进入 cancelling 时立刻
            // 被取消并执行 finally，比 invokeOnCompletion（要等协程体结束）更及时。
            val cancellationWatcher = CoroutineScope(coroutineContext).launch(
                start = CoroutineStart.UNDISPATCHED
            ) {
                try {
                    awaitCancellation()
                } finally {
                    call.cancel()
                }
            }
            try {
                coroutineContext.ensureActive()
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        val raw = response.body?.string().orEmpty()
                        if (includeUsage && RetryPolicy.shouldRetryWithoutStreamOptions(response.code, raw)) {
                            retryWithoutUsage = true
                        } else {
                            Log.w(TAG, "chat failed http=${response.code} len=${raw.length}")
                            outcome = Attempt.Err(
                                AiChatProtocol.httpMessage(response.code, raw),
                                response.code,
                                false
                            )
                        }
                    } else {
                        val contentType = response.header("Content-Type").orEmpty()
                        val responseBody = response.body
                        outcome = when {
                            responseBody == null ->
                                Attempt.Err("AI 返回内容为空", null, false)
                            contentType.contains("text/event-stream", ignoreCase = true) ->
                                readStream(responseBody, onDelta, onReasoning, markEmitted)
                            else ->
                                readWholeBody(responseBody.string(), onDelta, onReasoning)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                coroutineContext.ensureActive()
                Log.w(TAG, "chat io error: ${e.javaClass.simpleName}")
                outcome = Attempt.Err(
                    "网络请求失败：${e.message ?: "请检查网络后重试"}", null, true
                )
            } catch (e: Exception) {
                coroutineContext.ensureActive()
                Log.w(TAG, "chat error: ${e.javaClass.simpleName}")
                outcome = Attempt.Err(
                    "调用 AI 失败：${e.message ?: e.javaClass.simpleName}", null, false
                )
            } finally {
                // 请求已结束（成功/失败/取消）：结束监听协程。
                // 正常结束时顺便 cancel 一个已完成的 Call 无副作用。
                cancellationWatcher.cancel()
            }

            if (retryWithoutUsage) {
                includeUsage = false
                continue
            }
            return outcome ?: Attempt.Err("调用 AI 失败", null, false)
        }
    }

    /** 读 SSE 流：逐行喂解析器，按 [STREAM_FLUSH_MS] 合并增量后推给界面。 */
    private suspend fun readStream(
        body: ResponseBody,
        onDelta: (suspend (String) -> Unit)?,
        onReasoning: (suspend (String) -> Unit)?,
        markEmitted: () -> Unit
    ): Attempt {
        val collected = StringBuilder()
        val collectedReasoning = StringBuilder()
        var pending = StringBuilder()
        var pendingReasoning = StringBuilder()
        var usage: AiUsage? = null
        var finishReason = ""
        var lastFlush = 0L

        suspend fun flush(force: Boolean) {
            if (pending.isEmpty() && pendingReasoning.isEmpty()) return
            val now = System.currentTimeMillis()
            if (!force && now - lastFlush < STREAM_FLUSH_MS) return
            lastFlush = now
            if (pendingReasoning.isNotEmpty()) {
                val chunk = pendingReasoning.toString()
                pendingReasoning = StringBuilder()
                withContext(Dispatchers.Main.immediate) { onReasoning?.invoke(chunk) }
            }
            if (pending.isNotEmpty()) {
                val chunk = pending.toString()
                pending = StringBuilder()
                withContext(Dispatchers.Main.immediate) { onDelta?.invoke(chunk) }
            }
        }

        val parser = SseParser(
            onContent = { delta ->
                collected.append(delta)
                pending.append(delta)
                markEmitted()
            },
            onReasoning = { delta ->
                collectedReasoning.append(delta)
                pendingReasoning.append(delta)
                // 思考内容也是用户可见输出：已经吐过就不再重试，避免思考过程重复。
                markEmitted()
            },
            onUsage = { usage = it },
            onFinish = { finishReason = it }
        )
        val source = body.source()
        while (true) {
            currentCoroutineContext().ensureActive()
            val line = source.readUtf8Line() ?: break
            parser.feed(line)
            flush(force = false)
        }
        parser.close()
        flush(force = true)

        val text = collected.toString()
        val reasoning = collectedReasoning.toString()
        return when {
            text.isNotBlank() -> Attempt.Ok(text, reasoning, usage, finishReason)
            reasoning.isNotBlank() && finishReason == "length" -> Attempt.Err(
                "模型思考用完了本次长度额度，没有生成正式回答，可关闭深度思考后重试",
                null,
                false
            )
            reasoning.isNotBlank() -> Attempt.Err(
                "AI 只返回了思考过程，没有生成正式回答",
                null,
                false
            )
            else -> Attempt.Err("AI 返回内容为空", null, false)
        }
    }

    /** 读整包 JSON（兼容忽略 stream 参数的服务端）。整段文本一次推给界面。 */
    private suspend fun readWholeBody(
        raw: String,
        onDelta: (suspend (String) -> Unit)?,
        onReasoning: (suspend (String) -> Unit)?
    ): Attempt {
        val reply = AiChatProtocol.parseChatResponse(raw)
            ?: return Attempt.Err("AI 返回内容为空", null, false)
        if (reply.text.isBlank()) {
            return if (reply.reasoning.isNotBlank() && reply.finishReason == "length") {
                Attempt.Err(
                    "模型思考用完了本次长度额度，没有生成正式回答，可关闭深度思考后重试",
                    null,
                    false
                )
            } else {
                Attempt.Err("AI 返回内容为空", null, false)
            }
        }
        if (reply.reasoning.isNotBlank()) {
            withContext(Dispatchers.Main.immediate) { onReasoning?.invoke(reply.reasoning) }
        }
        withContext(Dispatchers.Main.immediate) { onDelta?.invoke(reply.text) }
        return Attempt.Ok(reply.text, reply.reasoning, reply.usage, reply.finishReason)
    }

    /**
     * 测试连通性：发一条极短的 chat 请求，只关心鉴权、模型与端点是否可用。
     *
     * 探测请求固定关闭思考且给 32 tokens：如果沿用默认的思考模式，思考会先吃掉
     * 全部额度，最终回复为空，界面无法判断服务端是否真的回了内容。
     */
    suspend fun testConnection(
        config: AiConfig,
        timeoutSeconds: Int = AiConfigRules.DEFAULT_TIMEOUT_SECONDS
    ): TestResult = withContext(Dispatchers.IO) {
        if (config.apiKey.isBlank()) {
            return@withContext TestResult(false, 0, "", "还没有配置 API Key")
        }
        val started = System.nanoTime()
        fun elapsedMs() = (System.nanoTime() - started) / 1_000_000
        val body = AiChatProtocol.buildProbeBody(AiEndpoint.DEFAULT_MODEL, PROBE_MAX_TOKENS)
        val request = Request.Builder()
            .url(AiEndpoint.chatUrl(config.baseUrl))
            .addHeader("Authorization", "Bearer ${config.apiKey}")
            .addHeader("Content-Type", "application/json")
            .addHeader("Accept", "application/json")
            .post(body.toString().toRequestBody(JSON_MEDIA))
            .build()
        try {
            clientFor(timeoutSeconds).newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                val ms = elapsedMs()
                if (!response.isSuccessful) {
                    Log.w(TAG, "testConnection failed http=${response.code}")
                    TestResult(false, ms, "", AiChatProtocol.httpMessage(response.code, raw))
                } else {
                    val reply = AiChatProtocol.parseChatResponse(raw)
                    if (reply == null) {
                        TestResult(false, ms, "", "服务端返回了无法解析的响应")
                    } else {
                        TestResult(true, ms, AiChatProtocol.replySnippet(reply.text), "")
                    }
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "testConnection io error: ${e.javaClass.simpleName}")
            TestResult(false, elapsedMs(), "", "网络请求失败：${e.message ?: "请检查网络后重试"}")
        } catch (e: Exception) {
            Log.w(TAG, "testConnection error: ${e.javaClass.simpleName}")
            TestResult(false, elapsedMs(), "", "测试连接失败：${e.message ?: e.javaClass.simpleName}")
        }
    }

    /**
     * 重试策略（纯函数，可单测）。
     *
     * 只重试可能自愈的失败：IO 异常、408（请求超时）、429（限流）、5xx（服务端/网关
     * 故障）。401/402/403/404/422 等确定性错误不重试，直接让用户去改 Key、充值或
     * 检查参数。
     */
    object RetryPolicy {
        fun shouldRetry(status: Int?, ioError: Boolean): Boolean {
            if (ioError) return true
            val code = status ?: return false
            return code == 408 || code == 429 || code in 500..599
        }

        /**
         * 退避延迟。线性而非指数：单题答疑是交互式的，等 2s/4s/8s 用户早就退出了；
         * 600ms 起步足够躲开瞬时抖动，重试上限也小（见 [AiConfigRules.RETRIES_MAX]）。
         */
        fun retryDelayMs(attempt: Int): Long = (600L * attempt).coerceIn(0L, 3_000L)

        /** 兼容旧网关：400 且报文明确点名 `stream_options` 时去掉该参数重发。 */
        fun shouldRetryWithoutStreamOptions(status: Int, body: String): Boolean =
            status == 400 && body.contains("stream_options", ignoreCase = true)
    }
}

/** 一次请求的 token 用量。服务端不返回时为 null（不是 0）。 */
data class AiUsage(
    val promptTokens: Int,
    val completionTokens: Int,
    val totalTokens: Int
) {
    operator fun plus(other: AiUsage): AiUsage = AiUsage(
        promptTokens = promptTokens + other.promptTokens,
        completionTokens = completionTokens + other.completionTokens,
        totalTokens = totalTokens + other.totalTokens
    )

    /** 界面上的一行摘要：本轮用量。 */
    fun summary(): String = "本次 $totalTokens tokens（输入 $promptTokens / 输出 $completionTokens）"

    /** 界面上的一行摘要：本题累计用量。 */
    fun cumulative(): String = "本题累计 $totalTokens tokens"

    companion object {
        /** 累加起点。只用于 [plus] 初值 —— “服务端没返回用量”仍由可空类型表达。 */
        val Zero = AiUsage(0, 0, 0)
    }
}
