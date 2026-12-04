package com.hnnujw.course.review.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hnnujw.course.review.ALL_CHAPTERS_LABEL
import com.hnnujw.course.review.CustomDurationMinutes
import com.hnnujw.course.review.ExamDurationPresetsMinutes
import com.hnnujw.course.review.PracticeLaunch
import com.hnnujw.course.review.PracticeModeOption
import com.hnnujw.course.review.PracticeResume
import com.hnnujw.course.review.ReviewDatabase
import com.hnnujw.course.review.ReviewMode
import com.hnnujw.course.review.ReviewPrefs
import com.hnnujw.course.review.accuracyPercent
import com.hnnujw.course.review.chapterSelectionLabel
import com.hnnujw.course.review.durationLabel
import com.hnnujw.course.review.resolvePracticeParams
import com.hnnujw.course.review.resolveSelectedChapters
import com.hnnujw.course.review.selectedChapterQuestionCount
import com.hnnujw.course.review.toggleChapterSelection
import com.hnnujw.course.ui.system.GlassLoadingState
import com.hnnujw.course.ui.system.GlassOptionWheelDialog
import com.hnnujw.course.ui.system.GlassPageScaffold
import com.hnnujw.course.ui.system.GlassStatChip
import com.hnnujw.course.ui.system.GlassTextField
import com.hnnujw.course.ui.system.LiquidSwitch
import com.hnnujw.course.ui.system.SystemDialog
import com.hnnujw.course.ui.system.SystemPrimaryButton
import com.hnnujw.course.ui.system.SystemSecondaryButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 题库详情页 —— 本题的**开练中枢**。
 *
 * 2026-10 按用户要求重排成一条单向的决策链，顺序**不可打乱**：
 *
 *   ① 概况（这个库有多大、练到什么程度）
 *   ② **章节练习** —— 先定"练哪一部分"（可折叠、可多选）
 *   ③ **练习模式** —— 再定"怎么练"（滚轮选：顺序练习 / 乱序练习 / 考试 / 背题模式）
 *   ④ 错题本 / 收藏 —— 独立胶囊按钮，**跳页查看**而不是直接开练
 *
 * 🔴 2026-10 用户要求「将查看的统计删除」：本页「查看」里的「统计（X%）」入口已删掉，
 * 统计页（`BankStatsScreen`）整页随之删除，只服务于它的 `dailyStats()` 与 `daily_stats`
 * 表写入也一并去掉。**本页顶部概况卡里的「已练正确率」不受影响**，正确率仍然看得到；
 * 一轮练习结束后的总结页也会给出本次正确率。
 *
 * 本轮（2026-10 第三批）的两处改动：
 *
 *  - **练习模式改成滚轮选择**。上一版是四个并排的格子、点一下就开练；现在是一行字段
 *    （`练习模式   顺序练习 ›`），点开一个玻璃滚轮弹窗 —— 与一卡通里选宿舍电费是
 *    同一种交互。四选一用滚轮比四个格子好在：格子必须一次全塞进一屏，模式名一长就换行；
 *    而滚轮天然是"多选一"，且以后加模式不用再动布局。
 *  - **「考试时长」只在选中「考试」时出现**，且档位改成预设 + **自定义分钟数**。
 *    上一版是常显的四个 chip，其中「不限时」还得把「考试模拟」禁用掉并解释原因 ——
 *    因为"不限时的考试"就是顺序练习。现在这一档直接不存在了。
 *
 * 🔴 项目红线写死在这里：**入口常显，不按状态条件隐藏**。题数为 0 / 没有错题 / 没有收藏时，
 * 对应入口仍然渲染出来、只是禁用并给出原因 —— 数量为 0 就整个入口消失的话，
 * 用户会以为功能根本不存在（真机报过「没有错题本」）。
 */
@Composable
fun BankDetailScreen(
    context: Context,
    bankId: String,
    onBack: () -> Unit,
    onStartPractice: (PracticeLaunch) -> Unit,
    /** 打开错题本页面（查看该库的错题，而不是直接开练）。 */
    onOpenWrongBook: () -> Unit,
    /** 打开收藏页（查看该库收藏的题，并从这里开练）。 */
    onOpenFavorites: () -> Unit,
    /**
     * 「继续上次练习」的存档 —— 宿主只在它**属于本题库**时传进来。
     *
     * 首页早就有这张卡，但从首页点进某个题库之后就看不到了：用户刚在题库详情页
     * 停下、想接着上次那轮刷，还得先退回首页。入口应该出现在他正在找的地方。
     */
    resume: PracticeResume.Snapshot? = null,
    onResumePractice: () -> Unit = {}
) {
    val db = remember { ReviewDatabase.get(context) }
    var bankName by remember { mutableStateOf("") }
    var overview by remember { mutableStateOf<ReviewDatabase.Overview?>(null) }
    var chapters by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }

    // 章节多选（空集 = 全部章节）与折叠状态都是界面状态。
    var selectedChapters by remember { mutableStateOf<Set<String>>(emptySet()) }
    // 默认**折叠**：绝大多数人直接练全部章节，展开的章节列表只是把开练往下推。
    // 折叠头上已经写明"全部章节 · N 题"，要看章节点一下即可。
    var chaptersExpanded by remember { mutableStateOf(false) }
    // 练习模式（滚轮下标，对应 PracticeModeOption.entries）与考试时长（分钟）。
    var modeIndex by remember { mutableIntStateOf(0) }
    var durationMinutes by remember { mutableIntStateOf(DefaultExamMinutes) }
    var showModePicker by remember { mutableStateOf(false) }
    var showDurationPicker by remember { mutableStateOf(false) }
    var showCustomDurationPicker by remember { mutableStateOf(false) }
    // 考试从题库里抽多少题（0 = 全部）。只对「考试」有意义，其余模式不看它。
    var questionLimit by remember { mutableIntStateOf(0) }
    // 抽题数量由用户直接填数字，不再走预设滚轮；limitInput 是输入框原文（空串 = 全部）。
    var showLimitInput by remember { mutableStateOf(false) }
    var limitInput by remember { mutableStateOf("") }
    // 「选项乱序」是**偏好级**开关（存 ReviewPrefs），不是本轮参数 ——
    // 用户调一次就该一直生效，不该每轮重选。所以这里读一次、改动即落盘。
    var shuffleOptions by remember { mutableStateOf(ReviewPrefs.isShuffleOptions(context)) }

    LaunchedEffect(bankId) {
        val result = withContext(Dispatchers.IO) {
            Triple(
                db.overview(bankId),
                db.chaptersWithCount(bankId),
                // 只要一个名字：bankName 单行查询，别为标题跑 listBanks 全表。
                db.bankName(bankId)
            )
        }
        overview = result.first
        chapters = result.second
        bankName = result.third
        loaded = true
    }

    // —— 派生状态提前算：底部固定操作栏要用到它们（模式、范围、题数），
    // 不能再像上一版那样等进了 content lambda 才定义。
    val ov = overview
    // 章节列表可能被重算，把选择里已经不存在的章节剔掉 —— 否则会显示"已选 2 章"
    // 但实际只抽到 1 章的题。
    val validChapters = remember(chapters, selectedChapters) {
        selectedChapters.intersect(chapters.map { it.first }.toSet())
    }
    val selectedCount = selectedChapterQuestionCount(chapters, validChapters)
    val mode = PracticeModeOption.entries[modeIndex.coerceIn(0, PracticeModeOption.entries.lastIndex)]
    val params = resolvePracticeParams(mode, durationMinutes, questionLimit)
    // 题数不可能超过当前章节选择里的题数：选了 5 题的章节却要抽 20 题时，
    // 按钮上必须显示真实的 5，否则"开始练习（20 题）"点进去只有 5 题。
    // 归一成 0 也算语义正确："要的比有的多"就是"全考"。
    val effectiveLimit = if (questionLimit in 1 until selectedCount) questionLimit else 0
    val effectiveCount = if (effectiveLimit > 0) effectiveLimit else selectedCount

    // 所有开练入口共用的一组参数：当前章节选择 + 当前模式。
    fun launch(
        mode: ReviewMode = ReviewMode.SEQUENTIAL,
        memorize: Boolean = false,
        onlyWrong: Boolean = false,
        dueOnly: Boolean = false,
        onlyFavorite: Boolean = false,
        timedSeconds: Int = 0,
        limit: Int = 0
    ) = onStartPractice(
        PracticeLaunch(
            bankId = bankId,
            chapters = resolveSelectedChapters(validChapters),
            mode = mode,
            onlyWrong = onlyWrong,
            dueOnly = dueOnly,
            onlyFavorite = onlyFavorite,
            memorize = memorize,
            durationSeconds = timedSeconds,
            questionLimit = limit
        )
    )

    GlassPageScaffold(
        title = bankName.ifBlank { "题库" },
        subtitle = overview?.let { "${it.total} 题" },
        onBack = onBack,
        // 🔴 开练按钮改成固定在底部：上一版它夹在"练习模式"卡片末尾，章节一多、
        // 或者把章节列表展开之后，就得往下滚才点得到 —— 而这是本页唯一的主动作。
        // 底栏同时承担"我现在选了什么"的摘要，滚到哪儿都不会丢。
        bottomBar = {
            if (loaded && ov != null) {
                BankDetailBottomBar(
                    summary = "${mode.label} · ${chapterSelectionLabel(validChapters)}",
                    startText = if (selectedCount > 0) "开始练习（$effectiveCount 题）" else "开始练习",
                    canStart = selectedCount > 0,
                    emptyHint = if (selectedCount > 0) null
                    else "这个题库里没有可练的题 —— 先到「题库仓库 → 题库管理」里导入或添加题目。",
                    resumeText = resume?.let { "继续第 ${it.index + 1} 题" },
                    onResume = onResumePractice,
                    onStart = {
                        launch(
                            mode = params.mode,
                            memorize = params.memorize,
                            timedSeconds = params.durationSeconds,
                            limit = effectiveLimit
                        )
                    }
                )
            }
        }
    ) { padding ->
        if (!loaded) {
            GlassLoadingState(text = "正在读取题库…")
            return@GlassPageScaffold
        }
        if (ov == null) return@GlassPageScaffold

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = padding.calculateTopPadding() + 8.dp,
                    // 底部只留一点呼吸位：系统导航条与底栏之间的安全距离由脚手架 +
                    // 底栏自己的 navigationBarsPadding 吃掉，这里再加 24.dp 只是留白。
                    bottom = padding.calculateBottomPadding() + 24.dp,
                    start = 16.dp,
                    end = 16.dp
                )
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // —— ① 概况
            Card(entranceGroup = 0) {
                // 题库名**不再写在卡里**：顶栏大标题已经写着同一个名字，
                // 同一屏重复两遍只是把第一张卡撑高一行。概况卡只留三个数。
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassStatChip(
                        value = "${ov.total}",
                        label = "总题数",
                        modifier = Modifier.weight(1f)
                    )
                    GlassStatChip(
                        value = "${chapters.size}",
                        label = "章节数",
                        modifier = Modifier.weight(1f)
                    )
                    GlassStatChip(
                        value = "${accuracyPercent(ov.correct, ov.answered)}%",
                        label = "已练正确率",
                        valueColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // —— ② 章节练习（垂直列表 + 折叠 + 多选）
            Card(entranceGroup = 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { chaptersExpanded = !chaptersExpanded },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionHeader("章节练习")
                    Spacer(Modifier.width(10.dp))
                    // 折叠状态下这里就是唯一的范围提示 —— 必须能一眼看出"要练哪一部分"。
                    Text(
                        text = "${chapterSelectionLabel(validChapters)} · $selectedCount 题",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = if (chaptersExpanded) "收起" else "展开",
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (!chaptersExpanded) return@Card

                Spacer(Modifier.height(4.dp))
                Text(
                    text = "可多选；一个都不勾等于「全部章节」。",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                // 「全部章节」是一个"清空选择"的快捷项，不是普通章节，所以单独放第一行。
                ChapterRow(
                    label = ALL_CHAPTERS_LABEL,
                    count = ov.total,
                    checked = validChapters.isEmpty(),
                    onClick = { selectedChapters = emptySet() }
                )
                chapters.forEach { (name, count) ->
                    ChapterRow(
                        label = name,
                        count = count,
                        checked = name in validChapters,
                        onClick = { selectedChapters = toggleChapterSelection(validChapters, name) }
                    )
                }
            }

            // —— ③ 练习模式（滚轮选择 + 考试时长 + 开始练习）
            Card(entranceGroup = 2) {
                SectionHeader("练习模式")
                Spacer(Modifier.height(10.dp))

                // 模式本身：一行字段，点开滚轮弹窗。
                PickerField(
                    label = "模式",
                    value = mode.label,
                    enabled = true,
                    onClick = { showModePicker = true }
                )

                // 时长只在「考试」下出现 —— 其余三个模式不限时，显示了反而让人以为要设时间。
                if (mode.needsDuration) {
                    Spacer(Modifier.height(8.dp))
                    PickerField(
                        label = "考试时长",
                        value = durationLabel(durationMinutes),
                        enabled = true,
                        onClick = { showDurationPicker = true }
                    )
                    Spacer(Modifier.height(8.dp))
                    // 抽题数量：模拟卷不必把整本刷完，题数由用户自己填（不设预设档）。
                    PickerField(
                        label = "抽题数量",
                        value = questionLimitLabel(questionLimit, selectedCount),
                        enabled = selectedCount > 0,
                        onClick = {
                            limitInput = if (questionLimit in 1 until selectedCount) questionLimit.toString() else ""
                            showLimitInput = true
                        }
                    )
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    text = mode.hint(durationMinutes, effectiveLimit),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )


                Spacer(Modifier.height(14.dp))
                // 选项乱序：偏好级开关，改一次一直生效。
                // 提示里**如实写出已知限制**（解析正文里的字母引用不会跟着重排），
                // 而不是含糊说一句"仅影响显示"。
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "选项乱序",
                            fontSize = 14.sp,
                            lineHeight = 19.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "打乱同一道题里 A/B/C/D 的排列；解析里写死「A 项」的地方可能对不上。",
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    LiquidSwitch(
                        checked = shuffleOptions,
                        onCheckedChange = {
                            shuffleOptions = it
                            ReviewPrefs.setShuffleOptions(context, it)
                        }
                    )
                }
            }

            // —— ④ 查看：错题本 / 收藏
            //
            // 上一版是两颗等分胶囊 + 一段说明，占了近半屏却只放了两个跳转。改成设置页
            // 式的两行列表：左标题、右计数 + 箭头。同样两个入口，高度少一半，读起来也
            // 更像"能进去的页面"，而不是"两个按钮"。
            Card(entranceGroup = 3) {
                SectionHeader("查看")
                Spacer(Modifier.height(4.dp))
                EntryRow(
                    label = "错题本",
                    countLabel = "${ov.wrongPending} 题待复习",
                    onClick = onOpenWrongBook
                )
                EntryRow(
                    label = "收藏",
                    countLabel = "${ov.favorites} 题",
                    onClick = onOpenFavorites
                )
            }
        }

        // —— 滚轮弹窗（与一卡通选宿舍电费同一形态：GlassOptionWheelDialog）
        if (showModePicker) {
            GlassOptionWheelDialog(
                options = PracticeModeOption.entries.map { it.label },
                selectedIndex = modeIndex,
                title = "选择练习模式",
                onConfirm = {
                    modeIndex = it
                    showModePicker = false
                },
                onDismiss = { showModePicker = false }
            )
        }

        if (showLimitInput) {
            // 直接填数字：想抽几题就填几题，留空（或 0）表示全部。
            val typed = limitInput.toIntOrNull()
            val limitError = when {
                limitInput.isBlank() -> null
                typed == null -> "只能填数字"
                typed <= 0 -> "至少抽 1 题；留空表示全部"
                typed > selectedCount -> "本题库只有 $selectedCount 题"
                else -> null
            }
            SystemDialog(
                onDismissRequest = { showLimitInput = false },
                title = {
                    Text(
                        text = "抽题数量",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                },
                confirmButton = {
                    SystemPrimaryButton(
                        text = "确定",
                        onClick = {
                            val n = limitInput.toIntOrNull() ?: 0
                            // 与 resolvePracticeParams 的语义一致：0 或 ≥ 题数都按「全部」处理。
                            questionLimit = if (n in 1 until selectedCount) n else 0
                            showLimitInput = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = limitError == null
                    )
                },
                dismissButton = {
                    SystemSecondaryButton(text = "取消", onClick = { showLimitInput = false })
                }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassTextField(
                        value = limitInput,
                        onValueChange = { raw -> limitInput = raw.filter { it.isDigit() }.take(4) },
                        placeholder = "留空表示全部（$selectedCount 题）",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        isError = limitError != null
                    )
                    Text(
                        text = limitError ?: "本题库可选 1 ~ $selectedCount 题，留空即全部。",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = if (limitError != null) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }

        if (showDurationPicker) {
            // 末档是「自定义…」，选中它再开一个滚轮选分钟数。
            val labels = remember { ExamDurationPresetsMinutes.map(::durationLabel) + CustomDurationEntry }
            GlassOptionWheelDialog(
                options = labels,
                // 当前是自定义值（如 35 分钟）时落在「自定义…」那一档上，而不是随便跳回某个预设 ——
                // 否则用户看到滚轮停在「30 分钟」，会以为自己设的 35 没生效。
                selectedIndex = ExamDurationPresetsMinutes.indexOf(durationMinutes)
                    .takeIf { it >= 0 }
                    ?: ExamDurationPresetsMinutes.size,
                title = "考试时长",
                onConfirm = { index ->
                    showDurationPicker = false
                    val preset = ExamDurationPresetsMinutes.getOrNull(index)
                    if (preset != null) {
                        durationMinutes = preset
                    } else {
                        showCustomDurationPicker = true
                    }
                },
                onDismiss = { showDurationPicker = false }
            )
        }

        if (showCustomDurationPicker) {
            val labels = remember { CustomDurationMinutes.map(::durationLabel) }
            GlassOptionWheelDialog(
                options = labels,
                selectedIndex = nearestCustomDurationIndex(durationMinutes),
                title = "自定义时长",
                onConfirm = { index ->
                    durationMinutes = CustomDurationMinutes[index.coerceIn(0, CustomDurationMinutes.lastIndex)]
                    showCustomDurationPicker = false
                },
                onDismiss = { showCustomDurationPicker = false }
            )
        }
    }
}

/** 默认考试时长（分钟）。30 分钟是校内小测最常见的长度。 */
private const val DefaultExamMinutes = 30

/** 时长滚轮里代表"我要自己填"的那一行。 */
private const val CustomDurationEntry = "自定义…"

/** 抽题数量在表单行里的说法：「全部（N 题）」或「N 题」。 */
private fun questionLimitLabel(limit: Int, total: Int): String =
    if (limit <= 0 || limit >= total) "全部（$total 题）" else "$limit 题"

/**
 * 把已有分钟数映射到 [CustomDurationMinutes] 里最近的一格。
 *
 * 不直接 `indexOf`：用户可能先选了预设 45，再进来改自定义 —— 45 在列表里（步进 5），
 * 但万一以后步进变了、或档位加了非 5 倍数的值，`indexOf` 返回 -1 会让滚轮跳回 5 分钟。
 */
private fun nearestCustomDurationIndex(minutes: Int): Int {
    var best = 0
    CustomDurationMinutes.forEachIndexed { index, value ->
        if (kotlin.math.abs(value - minutes) < kotlin.math.abs(CustomDurationMinutes[best] - minutes)) {
            best = index
        }
    }
    return best
}

/**
 * 表单式的一行选择字段：左边标签、右边当前值 + 右箭头，整行可点。
 *
 * 不用 Material 的 `DropdownMenu` / `ExposedDropdownMenuBox`：那两个是实心深色面板，
 * 在一屏液态玻璃里非常跳；点开后的选择器统一走 [GlassOptionWheelDialog]。
 */
@Composable
private fun PickerField(
    label: String,
    value: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            lineHeight = 19.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            fontSize = 14.sp,
            lineHeight = 19.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.width(2.dp))
        Icon(
            imageVector = Icons.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

/**
 * 章节行：垂直列表里的一行，**多选**（勾选框而不是单选圆点）。
 *
 * 勾选框是自绘的（`Box` + 圆角 + 描边）而不是用 `Checkbox` 或 `☑` 字符：
 *  - Material 的 `Checkbox` 是实心深色控件，在一屏玻璃里很跳；
 *  - `☑` / `✓` 这类字符依赖字体覆盖，缺字时会在真机上显示成方框。
 */
@Composable
private fun ChapterRow(
    label: String,
    count: Int,
    checked: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // 选中行垫一层淡主色底：多选列表里"哪些勾上了"必须能一眼扫出来，
            // 只靠右端那个 18dp 的小方块，快速滑动时几乎看不见。
            .clip(shape)
            .background(
                if (checked) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                else Color.Transparent
            )
            .clickable(onClick = onClick)
            // 行高比上一版紧 2dp：章节多的题库里，这 2dp 乘三十行就是一屏。
            .padding(horizontal = 8.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CheckMark(checked = checked)
        Text(
            text = label,
            fontSize = 14.sp,
            lineHeight = 19.sp,
            fontWeight = if (checked) FontWeight.Medium else FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .weight(1f)
                .padding(start = 10.dp)
        )
        Text(
            text = "$count 题",
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** 自绘勾选框：选中 = 主色实心 + 白色内块；未选 = 描边空框。 */
@Composable
private fun CheckMark(checked: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(5.dp)
    Box(
        modifier = Modifier
            .size(18.dp)
            .clip(shape)
            .background(if (checked) scheme.primary else scheme.surface.copy(alpha = 0.5f))
            .border(1.dp, if (checked) scheme.primary else scheme.outlineVariant, shape),
        contentAlignment = Alignment.Center
    ) {
        if (checked) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(scheme.onPrimary)
            )
        }
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurface
    )
}
/** 设置页式的入口行：左标题、右计数 + 箭头。 */
@Composable
private fun EntryRow(
    label: String,
    countLabel: String,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            lineHeight = 19.sp,
            fontWeight = FontWeight.Medium,
            color = scheme.onSurface
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = countLabel,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = scheme.onSurfaceVariant
        )
        Spacer(Modifier.width(2.dp))
        Icon(
            imageVector = Icons.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = scheme.onSurfaceVariant.copy(alpha = 0.8f),
            modifier = Modifier.size(18.dp)
        )
    }
}

/**
 * 底部固定操作栏：一行"我选了什么"的摘要 + 一颗全宽主按钮。
 *
 * 摘要里**不重复题数** —— 题数只出现在按钮上，同一个数字写两遍是这个模块反复
 * 出现过的毛病。有未完成存档时，右侧补一个「继续第 N 题」的轻量入口，替代上一版
 * 那一整张"继续上次练习"卡片：它本质上是同一个动作的另一个起点，不该占一张卡。
 */
@Composable
private fun BankDetailBottomBar(
    summary: String,
    startText: String,
    canStart: Boolean,
    emptyHint: String?,
    resumeText: String?,
    onResume: () -> Unit,
    onStart: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(scheme.surface.copy(alpha = 0.62f), RoundedCornerShape(24.dp))
                .border(1.dp, scheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = summary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (resumeText != null) {
                    Spacer(Modifier.width(8.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onResume)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = resumeText,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.primary
                        )
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            ConfirmButton(
                text = startText,
                enabled = canStart,
                onClick = onStart,
                modifier = Modifier.fillMaxWidth()
            )
            if (emptyHint != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = emptyHint,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = scheme.error
                )
            }
        }
    }
}
