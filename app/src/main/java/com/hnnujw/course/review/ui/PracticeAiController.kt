package com.hnnujw.course.review.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.hnnujw.course.review.AiChatClient
import com.hnnujw.course.review.AiConfig
import com.hnnujw.course.review.AiConfigStore
import com.hnnujw.course.review.AiJudgeParser
import com.hnnujw.course.review.AiPrompts
import com.hnnujw.course.review.AiUsage
import com.hnnujw.course.review.AiVerdict
import com.hnnujw.course.review.ReviewQuestion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 练习页「问 AI」的状态持有者：配置加载、对话历史、用量累计、流式请求状态机与取消。
 *
 * 本轮重构重点：
 *  - **可取消**：用 [requestJob] 持有协程；停止生成、切题、离开页面都会取消网络请求，
 *    不再出现“已经翻到下一题，后台还在给上一题吐字/写历史”；
 *  - **保留半截答案**：流到一半失败或用户主动停止时，已收到的正文保留下来并给出提示，
 *    不把用户已经看到的内容整段清空；
 *  - **完成原因透出**：把 DeepSeek 的 `finish_reason`（如 `length`）转成提示，回答被
 *    长度截断时明确告知，而不是假装回答完整；
 *  - **重试上次提问**：[retry] 复用最近一次问题/作答/追问，失败后不必重新输入。
 *
 * ⚠️ 不持有 PracticeSession：练习页重组间 session 引用可能被外层换掉，控制器拿着
 * 过期引用会把答案写串。作答文本由调用方在 [ask] 时显式传入。
 */
internal class PracticeAiController(
    private val context: Context,
    private val scope: kotlinx.coroutines.CoroutineScope
) {
    /** 最近一次提问，供失败重试。 */
    private data class AskRequest(
        val question: ReviewQuestion,
        val userAnswer: String,
        val extra: String
    ) {
        /** 写入对话历史的用户侧文本：不需要把整道题重复记一遍。 */
        val historyText: String get() = extra.ifBlank { "请帮我讲解这道题。" }
    }

    /** DeepSeek 单份配置。初始为空（未配置），等 ON_RESUME 从存储里读。 */
    var config by mutableStateOf(AiConfig())
        private set

    /** 面板状态机：Idle → Loading → Streaming → Done / Failed。 */
    var state by mutableStateOf<AiUiState>(AiUiState.Idle)
        private set

    /** 本题的对话历史（换题是否清空由「追问上下文」偏好决定）。 */
    var history by mutableStateOf<List<AiTurn>>(emptyList())
        private set

    /** 本题累计用量（跨追问累加，换题清零）。null = 服务端一次都没返回过用量。 */
    var usageTotal by mutableStateOf<AiUsage?>(null)
        private set

    /**
     * 填空题 AI 判题状态，按题目复合键保存：换题再翻回来还能看到上次的判题结果。
     * 只保存「AI 复核过」的题；精确比对直接判对/判错且未触发 AI 的题不会进来。
     */
    var judgeStates by mutableStateOf<Map<String, AiJudgeUiState>>(emptyMap())
        private set

    private var requestJob: Job? = null
    private var judgeJob: Job? = null
    private var judgeKey: String? = null
    private var judgeSeq = 0L

    /**
     * 请求代号。每次发起/取消自增，旧请求的流式回调即使晚到也会被丢弃，
     * 避免取消后仍往新状态里写上一题的增量。
     */
    private var requestSeq = 0L
    private var lastAsk: AskRequest? = null
    private var liveAnswer = StringBuilder()
    private var liveReasoning = StringBuilder()

    val configured: Boolean get() = config.isConfigured

    /** 外层拿它画悬浮球进度环（面板收起后用户唯一能看到的生成信号）。 */
    val busy: Boolean get() = state is AiUiState.Loading || state is AiUiState.Streaming

    /** 是否具备重试条件。失败时展示「重试」。 */
    val canRetry: Boolean get() = lastAsk != null

    /**
     * 从存储重读 AI 配置。
     *
     * 读它要碰 AndroidKeyStore 解密，走 IO；runCatching 防止密钥库损坏时崩进程。
     */
    fun refreshConfig() {
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching { AiConfigStore.load(context) }.getOrNull()
            }
            config = loaded ?: AiConfig()
        }
    }

    /**
     * 换题时重置：取消正在进行的请求、清空面板状态/本题累计用量。
     *
     * @param keepHistory 保留上一题的问答历史（用户可在 AI 设置里开）。
     */
    fun resetForNewQuestion(keepHistory: Boolean = false) {
        cancelActive()
        state = AiUiState.Idle
        if (!keepHistory) history = emptyList()
        usageTotal = null
        lastAsk = null
        liveAnswer = StringBuilder()
        liveReasoning = StringBuilder()
    }

    fun judgeStateOf(question: ReviewQuestion): AiJudgeUiState? = judgeStates[question.compositeKey]

    /**
     * 对一道填空题发起 AI 判题。
     *
     * 成功解析出结论后通过 [onVerdict] 回调（主线程）；调用方据此决定是否把
     * 这道题判对/判错并落库。失败时状态停在 [AiJudgeUiState.Failed]，由界面
     * 提供重试或按标准答案判分的出口。
     */
    fun judgeFill(
        question: ReviewQuestion,
        userAnswer: String,
        onVerdict: (AiVerdict) -> Unit
    ) {
        val currentConfig = config
        val key = question.compositeKey
        if (!currentConfig.isConfigured) {
            judgeStates = judgeStates + (key to AiJudgeUiState.Failed("还没有配置 AI，请先到「AI 答疑设置」填写 DeepSeek 的 API Key"))
            return
        }
        cancelJudge()
        val seq = judgeSeq
        judgeKey = key
        judgeStates = judgeStates + (key to AiJudgeUiState.Pending)
        judgeJob = scope.launch {
            val result = AiChatClient.judgeFillBlank(
                config = currentConfig,
                question = question,
                userAnswer = userAnswer,
                timeoutSeconds = currentConfig.timeoutSeconds,
                retries = currentConfig.retries
            )
            if (seq != judgeSeq) return@launch
            judgeKey = null
            when (result) {
                is AiChatClient.Result.Success -> {
                    val verdict = AiJudgeParser.parse(result.text)
                    if (verdict == null) {
                        judgeStates = judgeStates + (key to AiJudgeUiState.Failed("AI 判题结果无法解析，请重试"))
                    } else {
                        judgeStates = judgeStates + (key to AiJudgeUiState.Done(verdict))
                        onVerdict(verdict)
                    }
                }
                is AiChatClient.Result.Failure -> {
                    judgeStates = judgeStates + (key to AiJudgeUiState.Failed(result.message))
                }
            }
        }
    }

    /** 清掉某道题的 AI 判题状态（「再想一下」重新作答时调用）。 */
    fun clearJudgeState(question: ReviewQuestion) {
        val key = question.compositeKey
        if (judgeKey == key) cancelJudge()
        judgeStates = judgeStates - key
    }

    private fun cancelJudge() {
        judgeSeq++
        judgeJob?.cancel()
        judgeJob = null
        judgeKey = null
        if (judgeStates.values.any { it is AiJudgeUiState.Pending }) {
            judgeStates = judgeStates.filterValues { it !is AiJudgeUiState.Pending }
        }
    }

    /** 发起一次讲解请求（含追问）。 */
    fun ask(question: ReviewQuestion, userAnswer: String, extra: String) {
        val request = AskRequest(question, userAnswer, extra)
        lastAsk = request
        start(request)
    }

    /** 重试最近一次提问（失败后使用）。 */
    fun retry() {
        lastAsk?.let { start(it) }
    }

    /**
     * 停止生成。已收到的正文保留为当前回答，并不再加入历史（避免半截内容被
     * 当成完整上下文）；用户可继续追问或重试。
     */
    fun stop() {
        cancelJudge()
        if (!busy) return
        val text = liveAnswer.toString()
        val reasoning = liveReasoning.toString()
        cancelActive()
        state = if (text.isNotBlank()) {
            AiUiState.Done(
                text = text,
                reasoning = reasoning,
                usage = null,
                notice = "已停止生成",
                recordedInHistory = false
            )
        } else {
            AiUiState.Done(
                text = "",
                reasoning = reasoning,
                usage = null,
                notice = "已停止生成",
                recordedInHistory = false
            )
        }
    }

    private fun cancelActive() {
        requestSeq++
        requestJob?.cancel()
        requestJob = null
    }

    private fun start(request: AskRequest) {
        val currentConfig = config
        if (!currentConfig.isConfigured) {
            state = AiUiState.Failed("还没有配置好 AI，请先到「AI 答疑设置」填写 DeepSeek 的 API Key")
            return
        }
        cancelActive()
        val seq = requestSeq
        liveAnswer = StringBuilder()
        liveReasoning = StringBuilder()
        state = AiUiState.Loading

        val asked = request.historyText
        val job = scope.launch {
            val answer = liveAnswer
            val reasoning = liveReasoning
            suspend fun runOnce(): AiChatClient.Result =
                AiChatClient.askAboutQuestion(
                    config = currentConfig,
                    question = request.question,
                    userAnswer = request.userAnswer,
                    extraPrompt = request.extra,
                    history = history.map { AiChatClient.Turn(it.role, it.text) },
                    timeoutSeconds = currentConfig.timeoutSeconds,
                    retries = currentConfig.retries,
                    onDelta = { delta ->
                        if (seq == requestSeq) {
                            answer.append(delta)
                            state = AiUiState.Streaming(answer.toString(), reasoning.toString())
                        }
                    },
                    onReasoning = { delta ->
                        if (seq == requestSeq) {
                            reasoning.append(delta)
                            state = AiUiState.Streaming(answer.toString(), reasoning.toString())
                        }
                    }
                )

            val result = runOnce()
            if (seq != requestSeq) return@launch
            when (result) {
                is AiChatClient.Result.Success -> {
                    history = (history + AiTurn(asked, true) + AiTurn(result.text, false))
                        .takeLast(AiPrompts.HISTORY_LIMIT)
                    result.usage?.let { turn ->
                        usageTotal = (usageTotal ?: AiUsage.Zero) + turn
                    }
                    state = AiUiState.Done(
                        text = result.text,
                        reasoning = result.reasoning,
                        usage = result.usage,
                        notice = noticeFor(result.finishReason),
                        recordedInHistory = true
                    )
                }
                is AiChatClient.Result.Failure -> {
                    val partial = answer.toString()
                    if (partial.isNotBlank()) {
                        // 保留已经生成的部分供用户查看；同时记入历史，后续追问有上下文。
                        history = (history + AiTurn(asked, true) + AiTurn(partial, false))
                            .takeLast(AiPrompts.HISTORY_LIMIT)
                        state = AiUiState.Done(
                            text = partial,
                            reasoning = reasoning.toString(),
                            usage = null,
                            notice = result.message,
                            recordedInHistory = true
                        )
                    } else {
                        state = AiUiState.Failed(result.message)
                    }
                }
            }
        }
        requestJob = job
    }

    /** 官方 `finish_reason` → 展示给用户的提示。`stop` 是正常结束，不提示。 */
    private fun noticeFor(finishReason: String): String? = when (finishReason) {
        "length" -> "回答达到长度上限，可能不完整"
        "content_filter" -> "回答被内容安全策略截断"
        "insufficient_system_resource" -> "服务端资源不足，回答被中断"
        "aborted" -> "回答被中断"
        else -> null
    }
}

/**
 * 创建并记住练习页的 [PracticeAiController]，并挂上「每次回到本页重读配置」的生命周期。
 */
@Composable
internal fun rememberPracticeAiController(context: Context): PracticeAiController {
    val scope = rememberCoroutineScope()
    val controller = remember { PracticeAiController(context, scope) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val owner = lifecycleOwner
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) controller.refreshConfig()
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            // 离开页面时取消在途请求，避免协程虽随 scope 取消、OkHttp 调用却还挂着。
            controller.stop()
        }
    }
    return controller
}
