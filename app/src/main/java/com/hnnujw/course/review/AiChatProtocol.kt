package com.hnnujw.course.review

import org.json.JSONArray
import org.json.JSONObject

/**
 * DeepSeek Chat Completions 协议的纯逻辑层。
 *
 * 这里不碰网络、不碰 Android 状态，只负责 Request JSON 的构造与响应/SSE 的解析，
 * 因此可以直接在 JVM 单测里覆盖。协议口径以官方文档为准（2026-12 核对）：
 *  - `POST /chat/completions`，OpenAI 兼容 messages；
 *  - 思考模式默认开启，客户端若要保持“快速回答”必须显式传
 *    `thinking: {"type": "disabled"}`；开启时可用 `reasoning_effort` 控制强度；
 *  - 思考模式下 `temperature` 不生效，因此这里只在非思考模式发送；
 *  - `max_tokens` 同时计入 reasoning 与最终回答的 token 数；
 *  - 流式响应是 SSE，`data: [DONE]` 结束；`usage` 位于末尾 chunk 顶层，
 *    `finish_reason` 位于 `choices[0]`；未带 tools 时历史里的 `reasoning_content`
 *    无需回传。
 *
 * 参考：<https://api-docs.deepseek.com/zh-cn/api/create-chat-completion>、
 * <https://api-docs.deepseek.com/zh-cn/guides/thinking_mode>。
 */
internal object AiChatProtocol {

    private const val TAG = "AiChatProtocol"

    /** 解析出的整包回复。 */
    internal data class ChatReply(
        val text: String,
        val reasoning: String,
        val usage: AiUsage?,
        val finishReason: String = ""
    )

    /** 单个 SSE 载荷里的增量（仅正文或思考内容）。 */
    internal data class SseDelta(val reasoning: String, val content: String)

    /** 单个 SSE 载荷的完整信息；content/reasoning/finishReason/usage 可以同时出现。 */
    internal data class SseChunk(
        val reasoning: String = "",
        val content: String = "",
        val finishReason: String = "",
        val usage: AiUsage? = null
    )

    /**
     * 构造 chat/completions 请求体。
     *
     * @param thinking 是否开启深度思考。false 时显式发送 `thinking.type=disabled`，
     *   不能省略——官方文档说明省略时默认开启思考模式。
     */
    fun buildChatBody(
        model: String,
        systemPrompt: String,
        userPrompt: String,
        history: List<AiChatClient.Turn>,
        stream: Boolean,
        includeUsage: Boolean,
        thinking: Boolean,
        maxTokens: Int
    ): JSONObject = JSONObject().apply {
        put("model", model)
        put("stream", stream)
        put("max_tokens", maxTokens)
        put("thinking", JSONObject().apply {
            put("type", if (thinking) "enabled" else "disabled")
        })
        if (thinking) {
            // 官方文档：思考模式默认 effort 为 high；显式写明避免默认值变化。
            put("reasoning_effort", "high")
        } else {
            // 思考模式下 temperature 不生效，只在快速模式发送。
            put("temperature", 0.3)
        }
        if (includeUsage) {
            put("stream_options", JSONObject().apply { put("include_usage", true) })
        }
        put("messages", JSONArray().apply {
            put(JSONObject().apply {
                put("role", "system")
                put("content", systemPrompt)
            })
            // 历史在前、当前提问在后——顺序反了模型会把当前问题当成回顾。
            // 未携带 tools 时 reasoning_content 无需回传（官方文档：传了也会被忽略）。
            history.takeLast(AiPrompts.HISTORY_LIMIT).forEach { turn ->
                put(JSONObject().apply {
                    put("role", turn.role)
                    put("content", turn.content)
                })
            }
            put(JSONObject().apply {
                put("role", "user")
                put("content", userPrompt)
            })
        })
    }

    /**
     * 构造“测试连接”的极短请求。
     *
     * 固定关闭深度思考：探测只需要验证鉴权与端点，若默认开启思考，8/32 个 token
     * 可能全被 reasoning 消耗、最终 content 为空，界面就会显示“连接正常但没有回复”。
     */
    fun buildProbeBody(model: String, maxTokens: Int): JSONObject = JSONObject().apply {
        put("model", model)
        put("stream", false)
        put("max_tokens", maxTokens)
        put("thinking", JSONObject().apply { put("type", "disabled") })
        put("temperature", 0.3)
        put("messages", JSONArray().apply {
            put(JSONObject().apply {
                put("role", "user")
                put("content", "请只回复：连接正常")
            })
        })
    }

    /**
     * 解析非流式响应：取 `choices[0].message.content`，顺带 `reasoning_content`、
     * `finish_reason` 与 `usage`。结构不符返回 null，不抛异常。
     */
    fun parseChatResponse(raw: String): ChatReply? {
        if (raw.isBlank()) return null
        val root = try {
            JSONObject(raw)
        } catch (e: Exception) {
            return null
        }
        val choices = root.optJSONArray("choices") ?: return null
        val choice = choices.optJSONObject(0) ?: return null
        val message = choice.optJSONObject("message") ?: return null
        return ChatReply(
            text = message.stringOrEmpty("content"),
            reasoning = message.stringOrEmpty("reasoning_content"),
            usage = parseUsage(root.optJSONObject("usage")),
            finishReason = choice.stringOrEmpty("finish_reason")
        )
    }

    /**
     * 解析单个 SSE 载荷。与旧实现的关键区别：**content、reasoning、finish_reason、
     * usage 可以同时出现在同一个 chunk**，必须逐项解析，不能先碰到 delta 就直接返回。
     */
    fun parseSseChunk(payload: String): SseChunk? {
        if (payload.trim() == "[DONE]") return null
        val root = try {
            JSONObject(payload)
        } catch (e: Exception) {
            return null
        }
        val choices = root.optJSONArray("choices")
        val choice = if (choices != null && choices.length() > 0) choices.optJSONObject(0) else null
        val delta = choice?.optJSONObject("delta")
        val content = delta?.stringOrEmpty("content").orEmpty()
        val reasoning = delta?.stringOrEmpty("reasoning_content").orEmpty()
        val finishReason = choice?.stringOrEmpty("finish_reason").orEmpty()
        val usage = parseUsage(root.optJSONObject("usage"))
        if (content.isEmpty() && reasoning.isEmpty() && finishReason.isEmpty() && usage == null) {
            return null
        }
        return SseChunk(reasoning = reasoning, content = content, finishReason = finishReason, usage = usage)
    }

    /** 兼容旧调用：只取正文/思考增量。 */
    fun parseSseDelta(payload: String): SseDelta? {
        val chunk = parseSseChunk(payload) ?: return null
        if (chunk.content.isEmpty() && chunk.reasoning.isEmpty()) return null
        return SseDelta(reasoning = chunk.reasoning, content = chunk.content)
    }

    /** 兼容旧调用：只取用量。 */
    fun parseSseUsage(payload: String): AiUsage? = parseSseChunk(payload)?.usage

    private fun parseUsage(usage: JSONObject?): AiUsage? {
        if (usage == null) return null
        val prompt = usage.optInt("prompt_tokens", -1)
        val completion = usage.optInt("completion_tokens", -1)
        val total = usage.optInt("total_tokens", -1)
        if (prompt < 0 || completion < 0 || total < 0) return null
        return AiUsage(prompt, completion, total)
    }

    /** 把探测回复压成单行短文本。 */
    fun replySnippet(raw: String, limit: Int = 60): String {
        val oneLine = raw.replace(Regex("\\s+"), " ").trim()
        return if (oneLine.length > limit) oneLine.take(limit) + "…" else oneLine
    }

    /** `JSONObject.optString` 在值是 JSON `null` 时会返回字符串 "null"，必须挡掉。 */
    fun JSONObject.stringOrEmpty(key: String): String {
        val value = opt(key)
        return if (value is String) value else ""
    }

    /** 把 HTTP 错误翻成人话；优先透出服务端自己给的 `error.message`。 */
    fun httpMessage(code: Int, raw: String): String {
        val fromApi = try {
            JSONObject(raw).optJSONObject("error")?.stringOrEmpty("message").orEmpty()
        } catch (e: Exception) {
            ""
        }
        if (fromApi.isNotBlank()) return fromApi
        return when (code) {
            400 -> "请求格式错误（HTTP 400），请检查模型名与参数"
            401, 403 -> "API Key 无效或已失效，请检查后重试"
            402 -> "账户余额不足，请前往平台充值"
            404 -> "端点不存在（HTTP 404），请检查 API 地址是否写错"
            408 -> "请求超时（HTTP 408），请稍后重试"
            413 -> "请求体过大（HTTP 413）"
            422 -> "参数错误（HTTP 422），请检查模型名与请求参数"
            429 -> "请求过于频繁，请稍后再试"
            in 500..599 -> "AI 服务暂时不可用（$code），请稍后再试"
            else -> "请求失败（HTTP $code）"
        }
    }
}

/**
 * SSE 行流解析器：喂入原始响应行，产出 content / reasoning / usage / finish_reason。
 *
 * 空行 = 事件边界（多行 `data:` 拼接为一个载荷），[close] 冲刷流末未遇边界的尾包。
 * 其余 SSE 字段（`event:` / `id:` / 注释行）与 `[DONE]`、非 JSON 载荷一律忽略。
 * 注意：DeepSeek 的 usage 不是独立的纯 usage 尾包，而是附着在最后一个 chunk 上，
 * 因此本解析器每次都会同时检查 delta 与 usage，不会因为解析到 delta 就丢掉用量。
 */
internal class SseParser(
    private val onContent: ((String) -> Unit)? = null,
    private val onReasoning: ((String) -> Unit)? = null,
    private val onUsage: ((AiUsage) -> Unit)? = null,
    private val onFinish: ((String) -> Unit)? = null
) {
    private val buffer = ArrayList<String>()

    fun feed(line: String) {
        if (line.isEmpty()) {
            flush()
            return
        }
        if (line.startsWith("data:")) buffer.add(line.substring(5).trimStart())
    }

    fun close() = flush()

    private fun flush() {
        if (buffer.isEmpty()) return
        // 按 SSE 规范，多行 data 用换行拼接；DeepSeek 的 JSON 载荷不会含裸换行，
        // 这里直接拼接以兼容被代理拆行的情况（与旧行为保持一致）。
        val payload = buffer.joinToString("")
        buffer.clear()
        val chunk = AiChatProtocol.parseSseChunk(payload) ?: return
        if (chunk.reasoning.isNotEmpty()) onReasoning?.invoke(chunk.reasoning)
        if (chunk.content.isNotEmpty()) onContent?.invoke(chunk.content)
        if (chunk.finishReason.isNotEmpty()) onFinish?.invoke(chunk.finishReason)
        chunk.usage?.let { onUsage?.invoke(it) }
    }
}
