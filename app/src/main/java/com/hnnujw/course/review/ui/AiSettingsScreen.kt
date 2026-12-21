package com.hnnujw.course.review.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hnnujw.course.review.AiChatClient
import com.hnnujw.course.review.AiConfig
import com.hnnujw.course.review.AiConfigRules
import com.hnnujw.course.review.AiConfigStore
import com.hnnujw.course.review.AiEndpoint
import com.hnnujw.course.review.ReviewPrefs
import com.hnnujw.course.ui.screen.GlassFilterChip
import com.hnnujw.course.ui.system.GlassLoadingIndicator
import com.hnnujw.course.ui.system.GlassPageScaffold
import com.hnnujw.course.ui.system.GlassTextField
import com.hnnujw.course.ui.system.GlassToaster
import com.hnnujw.course.ui.system.LiquidSwitch
import com.hnnujw.course.ui.system.MarkdownText
import com.hnnujw.course.ui.system.SystemDialog
import com.hnnujw.course.ui.system.SystemPrimaryButton
import com.hnnujw.course.ui.system.SystemSecondaryButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 超时档位（秒）。要落在 [AiConfigRules.TIMEOUT_MIN]..[AiConfigRules.TIMEOUT_MAX] 内。 */
private val TIMEOUT_CHOICES = listOf(30, 60, 120, 300, 600)

/** 额外重试次数档位。 */
private val RETRY_CHOICES = listOf(0, 1, 2, 3, 5)

/**
 * AI 答疑设置页：DeepSeek 官方 API 的 Key / 回答方式 / 网络参数。
 *
 * 2026-10 用户要求「只支持 DeepSeek，档案删除」，因此相比上一版：
 *  - **服务商选择、API 地址输入、档案名、档案切换、删除档案、主备降级全部删除** ——
 *    端点恒为 [AiEndpoint.BASE_URL]，没有第二个可选项，那些控件点了也没有第二种结果；
 *  - 模型固定为 [AiEndpoint.DEFAULT_MODEL]，不提供模型清单或手填入口；
 *  - 保留回答方式、超时、重试与连接测试，足够排查 Key 与网络问题；
 *  - 保留「测试连接」与延迟/回复回报，保留「清除配置」。
 *
 * 隐私红线（一条不放松）：
 *  - Key 走 [AiConfigStore] 加密落盘（AndroidKeyStore + AES/GCM）；
 *  - 界面只显示"是否已保存"，**绝不回显明文**；
 *  - 已保存的 Key 不会被读出来填进输入框（输入框里只有本次新输入的内容）。
 */
@Composable
fun AiSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var loaded by remember { mutableStateOf(false) }
    /** 已保存的 Key 明文（仅内存中，用于"留空则沿用"）。**绝不显示在界面上。** */
    var savedKey by remember { mutableStateOf("") }
    // 「追问上下文」偏好：换题是否保留 AI 问答历史。
    var keepAiHistory by remember { mutableStateOf(ReviewPrefs.isKeepAiHistory(context)) }
    // 「填空题 AI 判题」偏好：精确比对判错时是否让 AI 复核。
    var aiJudgeFill by remember { mutableStateOf(ReviewPrefs.isAiJudgeFill(context)) }
    /** 编辑器草稿里的新 Key；空 = 不改动已保存的那条。 */
    var draftKey by remember { mutableStateOf("") }
    var timeoutSeconds by remember { mutableStateOf(AiConfigRules.DEFAULT_TIMEOUT_SECONDS) }
    var retries by remember { mutableStateOf(AiConfigRules.DEFAULT_RETRIES) }
    var thinking by remember { mutableStateOf(false) }

    var testing by remember { mutableStateOf(false) }
    var testReport by remember { mutableStateOf<String?>(null) }
    var pendingClear by remember { mutableStateOf(false) }

    val existingHasKey = savedKey.isNotBlank()
    val keyOk = draftKey.isNotBlank() || existingHasKey

    LaunchedEffect(Unit) {
        // 🔴 runCatching 必须包：AndroidKeyStore 读取在真机上可能抛（密钥随卸载 /
        // 恢复备份失效等），这里又在协程里，裸抛就是崩进程。失败按"没有配置"处理。
        val config = withContext(Dispatchers.IO) {
            runCatching { AiConfigStore.load(context) }.getOrNull()
        }
        if (config != null) {
            savedKey = config.apiKey
            timeoutSeconds = config.timeoutSeconds
            retries = config.retries
            thinking = config.thinking
        }
        loaded = true
    }

    GlassPageScaffold(title = "AI 答疑设置", onBack = onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = padding.calculateTopPadding() + 8.dp,
                    // 🔴 底部必须吃满 scaffold 的 bottom inset：只 pad top 的话，
                    // 末位内容会被系统导航条压住，表现为"底部内容被截断"。
                    bottom = padding.calculateBottomPadding() + 24.dp,
                    start = 16.dp,
                    end = 16.dp
                )
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!loaded) {
                Card { GlassLoadingIndicator(size = 22.dp) }
                return@Column
            }

            // ── ① 服务与端点（不可改，故只作说明 + 快捷入口） ──────────────
            Card {
                Text(
                    text = "服务商：DeepSeek 官方 API",
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "请求地址：${AiEndpoint.chatUrl()}\n模型：${AiEndpoint.DEFAULT_MODEL}（固定）",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SecondaryAction(
                        text = "查看官方文档",
                        onClick = { openUrl(context, AiEndpoint.DOC_URL) },
                        modifier = Modifier.weight(1f)
                    )
                    SecondaryAction(
                        text = "申请 API Key",
                        onClick = { openUrl(context, AiEndpoint.KEY_URL) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // ── ①·补 追问上下文 ──────────────────────────────────────────
            // 默认关：换题即清空历史。打开后可以"就着刚才那段讲解继续问"，
            // 代价是每题都多带一段历史 token，且模型可能被上一题带偏。
            Card {
                Text(
                    text = "追问上下文",
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (keepAiHistory) {
                        "换题后保留本次问答历史。"
                    } else {
                        "换题后清空问答历史。"
                    },
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                SecondaryAction(
                    text = if (keepAiHistory) "已开启 · 点击关闭" else "已关闭 · 点击开启",
                    onClick = {
                        keepAiHistory = !keepAiHistory
                        ReviewPrefs.setKeepAiHistory(context, keepAiHistory)
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // ── ①·补 填空题 AI 判题 ──────────────────────────────────────
            // 默认关闭；开启后普通练习即时复核，考试交卷时统一复核。
            Card {
                Text(
                    text = "填空题 AI 判题",
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (aiJudgeFill) {
                        "填空题作答与标准答案不一致时，自动请 AI 复核语义是否等价；考试交卷时统一复核（答对不调用）。"
                    } else {
                        "已关闭：填空题仅按标准答案精确比对判分，不调用 AI。"
                    },
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (aiJudgeFill) "已开启" else "已关闭",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    LiquidSwitch(
                        checked = aiJudgeFill,
                        onCheckedChange = { checked ->
                            aiJudgeFill = checked
                            ReviewPrefs.setAiJudgeFill(context, checked)
                        }
                    )
                }
            }
            // ── ② API Key ────────────────────────────────────────────────
            Card {
                Text(
                    text = "API Key",
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(6.dp))
                GlassTextField(
                    value = draftKey,
                    onValueChange = {
                        draftKey = it
                        testReport = null
                    },
                    placeholder = if (existingHasKey) "已保存（留空则不改动）" else "sk-…",
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (existingHasKey) {
                        "已保存，留空则不修改。"
                    } else {
                        "Key 仅加密保存在本机。"
                    },
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // ── ②·补 回答方式 ───────────────────────────────────────────
            // DeepSeek 官方接口默认开启思考模式；不显式关闭就会每次都先思考，
            // 首字延迟与 token 消耗都明显更高。这里把选择权交给用户，默认快速。
            Card {
                Text(
                    text = "回答方式",
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GlassFilterChip(
                        label = "快速回答",
                        selected = !thinking,
                        onClick = { thinking = false }
                    )
                    GlassFilterChip(
                        label = "深度思考",
                        selected = thinking,
                        onClick = { thinking = true }
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (thinking) {
                        "先推理再作答，响应较慢。"
                    } else {
                        "直接作答，响应更快。"
                    },
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // ── ④ 网络参数 ───────────────────────────────────────────────
            Card {
                Text(
                    text = "超时（秒）",
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TIMEOUT_CHOICES.forEach { choice ->
                        GlassFilterChip(
                            label = "$choice",
                            selected = choice == timeoutSeconds,
                            onClick = { timeoutSeconds = choice }
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "失败重试次数",
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RETRY_CHOICES.forEach { choice ->
                        GlassFilterChip(
                            label = if (choice == 0) "不重试" else "$choice",
                            selected = choice == retries,
                            onClick = { retries = choice }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "超时按两次数据间隔计算；仅在尚未输出时重试。",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // ── ⑤ 保存 / 测试 / 清除 ─────────────────────────────────────
            Card {
                ConfirmButton(
                    text = "保存",
                    enabled = keyOk,
                    onClick = {
                        val config = draftConfig(
                            key = draftKey.ifBlank { savedKey },
                            timeoutSeconds = timeoutSeconds,
                            retries = retries,
                            thinking = thinking
                        )
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) { AiConfigStore.save(context, config) }
                            if (!ok) {
                                // 加密失败（keystore 不可用/损坏）：留在输入框里让用户重试，不崩。
                                GlassToaster.show("保存失败：本机加密服务不可用")
                                return@launch
                            }
                            // 保存后回读一次：让界面上的值就是"下次真正会用的值"
                            // （模型空白/超时越界都会被存储层归一化，不回读就会显示假值）。
                            val reloaded = withContext(Dispatchers.IO) {
                                runCatching { AiConfigStore.load(context) }.getOrNull()
                            }
                            if (reloaded != null) {
                                savedKey = reloaded.apiKey
                                timeoutSeconds = reloaded.timeoutSeconds
                                retries = reloaded.retries
                                thinking = reloaded.thinking
                            }
                            draftKey = ""
                            GlassToaster.show("已保存")
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))

                if (testing) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GlassLoadingIndicator(size = 20.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "正在测试连接…",
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    SecondaryAction(
                        text = "测试连接",
                        enabled = keyOk,
                        onClick = {
                            // 防重复点击：置位后按钮分支切到 loading，点不到第二次。
                            testing = true
                            testReport = null
                            scope.launch {
                                val probe = draftConfig(
                                    key = draftKey.ifBlank { savedKey },
                                    timeoutSeconds = timeoutSeconds,
                                    retries = retries,
                                    thinking = thinking
                                )
                                val result = AiChatClient.testConnection(probe, timeoutSeconds)
                                testing = false
                                testReport = if (result.ok) {
                                    buildString {
                                        append("连接正常 · ${result.latencyMs} ms")
                                        if (result.reply.isNotBlank()) append("\n模型回复：${result.reply}")
                                    }
                                } else {
                                    result.error
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                testReport?.let { report ->
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = report,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = if (report.startsWith("连接正常")) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        }
                    )
                }

                if (existingHasKey) {
                    Spacer(Modifier.height(10.dp))
                    SecondaryAction(
                        text = "清除配置",
                        enabled = true,
                        onClick = { pendingClear = true },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // ── ⑥ 关于隐私 ───────────────────────────────────────────────
            Card {
                Text(
                    text = "关于隐私",
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(6.dp))
                MarkdownText(
                    text = "- 题目**只在你点「问 AI」时**才会发送到 DeepSeek。\n" +
                        "- 你的 Key 只在本机加密保存，不经过本应用的服务器。\n" +
                        "- 本应用不收集、不上报任何使用数据。",
                    fontSize = 13.sp,
                    lineHeight = 21.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (pendingClear) {
            SystemDialog(
                onDismissRequest = { pendingClear = false },
                title = {
                    Text(
                        text = "清除 AI 配置",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                },
                confirmButton = {
                    SystemPrimaryButton(
                        text = "清除",
                        onClick = {
                            pendingClear = false
                            scope.launch {
                                withContext(Dispatchers.IO) { AiConfigStore.clear(context) }
                                savedKey = ""
                                draftKey = ""
                                timeoutSeconds = AiConfigRules.DEFAULT_TIMEOUT_SECONDS
                                retries = AiConfigRules.DEFAULT_RETRIES
                                thinking = false
                                testReport = null
                                GlassToaster.show("已清除 AI 配置")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                dismissButton = {
                    SystemSecondaryButton(
                        text = "取消",
                        onClick = { pendingClear = false },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            ) {
                Text(
                    text = "将删除本机保存的 API Key 与网络设置。此操作不可撤销。",
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * 用编辑器草稿拼一份 [AiConfig] 供「测试连接 / 保存」使用。
 *
 * [key] 由调用方算好（草稿里的新 Key 优先，留空则沿用已保存的那条）——
 * 与保存逻辑同一口径：界面不回显明文，所以"留空"的语义是"沿用已保存的"，
 * 而不是"没有 Key"。抽成一处是为了让这个回落口径只有一处。
 *
 * [AiConfig.baseUrl] 走默认值 [AiEndpoint.BASE_URL]：端点不可配。
 */
private fun draftConfig(
    key: String,
    timeoutSeconds: Int,
    retries: Int,
    thinking: Boolean
): AiConfig =
    AiConfig(
        apiKey = key,
        timeoutSeconds = timeoutSeconds,
        retries = retries,
        thinking = thinking
    )

/** 用系统浏览器打开链接。没有浏览器时给一句提示，不让 ActivityNotFoundException 崩掉。 */
private fun openUrl(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }.onFailure {
        GlassToaster.show("没有可用的浏览器，请手动访问：$url")
    }
}
