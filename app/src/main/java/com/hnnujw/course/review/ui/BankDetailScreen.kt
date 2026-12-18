package com.hnnujw.course.review.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import com.hnnujw.course.review.CustomDurationMinutes
import com.hnnujw.course.review.ExamQuota
import com.hnnujw.course.review.ExamDurationPresetsMinutes
import com.hnnujw.course.review.PracticeLaunch
import com.hnnujw.course.review.PracticeModeOption
import com.hnnujw.course.review.PracticeResume
import com.hnnujw.course.review.ReviewDatabase
import com.hnnujw.course.review.ReviewMode
import com.hnnujw.course.review.ReviewPrefs
import com.hnnujw.course.review.accuracyPercent
import com.hnnujw.course.review.buildQuestionGroups
import com.hnnujw.course.review.defaultExamQuotas
import com.hnnujw.course.review.examQuotaTotal
import com.hnnujw.course.review.groupSelectionLabel
import com.hnnujw.course.review.selectedGroupQuestionCount
import com.hnnujw.course.review.selectedGroupQuestionIds
import com.hnnujw.course.review.durationLabel
import com.hnnujw.course.review.resolvePracticeParams
import com.hnnujw.course.ui.screen.GlassFilterChip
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
    var chapterQuestionIds by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }

    // 「题型 → 分组」两级选择：activeChapter 是左侧正在看的题型；selectedGroupKeys 是已选分组。
    // 空集 = 全部章节（不按分组过滤）。
    var activeChapter by remember { mutableStateOf<String?>(null) }
    var selectedGroupKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    // 在「全部章节」右侧的合并题型里选中的题型（只选题型，不跳转到分组）。
    var selectedType by remember { mutableStateOf<String?>(null) }
    // 默认**折叠**：绝大多数人直接练全部章节，展开的章节列表只是把开练往下推。
    // 折叠头上已经写明"全部章节 · N 题"，要看章节点一下即可。
    var chaptersExpanded by remember { mutableStateOf(false) }
    // 练习模式（滚轮下标，对应 PracticeModeOption.entries）与考试时长（分钟）。
    var modeIndex by remember { mutableIntStateOf(0) }
    var durationMinutes by remember { mutableIntStateOf(DefaultExamMinutes) }
    var showModePicker by remember { mutableStateOf(false) }
    var showDurationPicker by remember { mutableStateOf(false) }
    var showCustomDurationPicker by remember { mutableStateOf(false) }
    // 考试按题型组卷：显式配置为空时采用按题池均衡分配的推荐卷；
    // 用户一旦在组卷弹窗里点确定，就保存一份完整的「题型 → 题数」。
    var examCounts by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var showExamBuilder by remember { mutableStateOf(false) }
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
        chapterQuestionIds = withContext(Dispatchers.IO) { db.questionIdsInOrder(bankId) }
        loaded = true
    }

    // —— 派生状态提前算：底部固定操作栏要用到它们（模式、范围、题数），
    // 不能再像上一版那样等进了 content lambda 才定义。
    val ov = overview
    // 「题型 → 每 50 题一组」：由 DB 原始顺序的 chapter→qid 列表切出来。
    val questionGroups = remember(chapterQuestionIds) { buildQuestionGroups(chapterQuestionIds) }
    // 章节列表可能被重算：把已经不存在的分组 key 剔掉。
    val validGroupKeys = remember(questionGroups, selectedGroupKeys) {
        val all = questionGroups.values.flatten().map { it.key }.toSet()
        selectedGroupKeys.intersect(all)
    }
    val selectionLabel = when {
        validGroupKeys.isNotEmpty() -> groupSelectionLabel(questionGroups, validGroupKeys)
        activeChapter != null -> activeChapter!!
        selectedType != null -> selectedType!!
        else -> "全部章节"
    }
    val selectedGroupChapters = remember(validGroupKeys, questionGroups) {
        questionGroups.values.flatten().filter { it.key in validGroupKeys }.map { it.chapter }.distinct()
    }
    val scopeChapters = when {
        validGroupKeys.isNotEmpty() -> selectedGroupChapters
        activeChapter != null -> listOf(activeChapter!!)
        selectedType != null -> listOf(selectedType!!)
        else -> emptyList()
    }
    val selectedCount = when {
        validGroupKeys.isNotEmpty() -> selectedGroupQuestionCount(questionGroups, validGroupKeys)
        activeChapter != null -> chapters.firstOrNull { it.first == activeChapter }?.second ?: 0
        selectedType != null -> chapters.firstOrNull { it.first == selectedType }?.second ?: 0
        else -> ov?.total ?: chapters.sumOf { it.second }
    }
    val scopeTypes: List<Pair<String, Int>> = remember(
        validGroupKeys,
        activeChapter,
        selectedType,
        chapters,
        questionGroups
    ) {
        when {
            validGroupKeys.isNotEmpty() -> {
                val counts = LinkedHashMap<String, Int>()
                questionGroups.values.flatten()
                    .filter { it.key in validGroupKeys }
                    .forEach { group ->
                        counts[group.chapter] = (counts[group.chapter] ?: 0) + group.count
                    }
                counts.toList()
            }
            activeChapter != null -> listOfNotNull(
                chapters.firstOrNull { it.first == activeChapter }?.let { it.first to it.second }
            )
            selectedType != null -> listOfNotNull(
                chapters.firstOrNull { it.first == selectedType }?.let { it.first to it.second }
            )
            else -> chapters
        }
    }
    // 换了考试范围后，旧的题型配额不能悄悄沿用；回到新范围的推荐卷。
    LaunchedEffect(scopeTypes) {
        examCounts = emptyMap()
    }
    val recommendedExamCounts = remember(scopeTypes) {
        defaultExamQuotas(scopeTypes).associate { it.chapter to it.count }
    }
    val effectiveExamCounts = scopeTypes.associate { (chapter, available) ->
        chapter to (examCounts[chapter] ?: recommendedExamCounts[chapter] ?: 0)
            .coerceIn(0, available)
    }
    val examQuotas = scopeTypes.mapNotNull { (chapter, _) ->
        val count = effectiveExamCounts[chapter] ?: 0
        if (count > 0) ExamQuota(chapter, count) else null
    }
    val effectiveExamCount = examQuotaTotal(examQuotas)
    val mode = PracticeModeOption.entries[modeIndex.coerceIn(0, PracticeModeOption.entries.lastIndex)]
    val params = resolvePracticeParams(mode, durationMinutes, 0)
    val isExam = mode.needsDuration
    val examTypeCount = examQuotas.size
    val canStart = selectedCount > 0 && (!isExam || effectiveExamCount > 0)
    val selectedQids = selectedGroupQuestionIds(questionGroups, validGroupKeys)
    val currentResume = resume?.takeIf { snapshot ->
        val saved = snapshot.launch
        val sameRange = saved.chapters.toSet() == scopeChapters.toSet() &&
            saved.questionIds.toSet() == selectedQids.toSet()
        val sameMode = if (isExam) {
            saved.isTimedExam &&
                saved.durationSeconds == params.durationSeconds &&
                saved.examQuotas == examQuotas
        } else {
            !saved.isTimedExam && saved.mode == params.mode
        }
        sameRange && sameMode
    }
    val emptyHint = when {
                selectedCount <= 0 -> "题库里没有可练的题。"
        isExam && effectiveExamCount <= 0 -> "至少为一个题型设置抽题数量。"
        else -> null
    }

    // 所有开练入口共用的一组参数：当前章节选择 + 当前模式。
    fun launch(
        mode: ReviewMode = ReviewMode.SEQUENTIAL,
        memorize: Boolean = false,
        onlyWrong: Boolean = false,
        dueOnly: Boolean = false,
        onlyFavorite: Boolean = false,
        timedSeconds: Int = 0,
        limit: Int = 0,
        quotas: List<ExamQuota> = emptyList(),
        seed: Long = 0L
    ) = onStartPractice(
        PracticeLaunch(
            bankId = bankId,
            chapters = scopeChapters,
            questionIds = selectedGroupQuestionIds(questionGroups, validGroupKeys),
            mode = mode,
            onlyWrong = onlyWrong,
            dueOnly = dueOnly,
            onlyFavorite = onlyFavorite,
            memorize = memorize,
            durationSeconds = timedSeconds,
            questionLimit = limit,
            examQuotas = quotas,
            examSeed = seed
        )
    )

    GlassPageScaffold(
        title = bankName.ifBlank { "题库" },
        onBack = onBack,
        // 🔴 开练按钮改成固定在底部：上一版它夹在"练习模式"卡片末尾，章节一多、
        // 或者把章节列表展开之后，就得往下滚才点得到 —— 而这是本页唯一的主动作。
        // 底栏同时承担"我现在选了什么"的摘要，滚到哪儿都不会丢。
        bottomBar = {
            if (loaded && ov != null) {
                BankDetailBottomBar(
                    summary = if (isExam) {
                        "考试 · ${durationLabel(durationMinutes)} · $examTypeCount 个题型"
                    } else {
                        "${mode.label} · $selectionLabel"
                    },
                    startText = when {
                        isExam && effectiveExamCount > 0 -> "开始模拟考试（$effectiveExamCount 题）"
                        isExam -> "开始模拟考试"
                        selectedCount > 0 -> "开始练习（$selectedCount 题）"
                        else -> "开始练习"
                    },
                    canStart = canStart,
                    emptyHint = emptyHint,
                    resumeText = currentResume?.let { "继续第 ${it.index + 1} 题" },
                    onResume = onResumePractice,
                    onStart = {
                        launch(
                            mode = params.mode,
                            memorize = params.memorize,
                            timedSeconds = params.durationSeconds,
                            quotas = if (isExam) examQuotas else emptyList(),
                            seed = if (isExam) System.nanoTime() else 0L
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
                    SectionHeader(if (isExam) "考试范围" else "章节练习")
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = if (chaptersExpanded) "收起" else "展开",
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (!chaptersExpanded) return@Card

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 左栏：题型。点一个题型 = 选中该题型的全部题（右侧可再按分组缩小）。
                    Column(
                        modifier = Modifier
                            .width(110.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.5f))
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                            .padding(4.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        ChapterTypeItem(
                            label = if (isExam) "全部题型" else "全部章节",
                            count = ov.total,
                            active = activeChapter == null && selectedType == null && validGroupKeys.isEmpty(),
                            onClick = { selectedGroupKeys = emptySet(); activeChapter = null; selectedType = null }
                        )
                        chapters.forEach { (name, count) ->
                            ChapterTypeItem(
                                label = name,
                                count = count,
                                active = name == activeChapter,
                                onClick = {
                                    activeChapter = name
                                    selectedGroupKeys = emptySet()
                                    selectedType = null
                                }
                            )
                        }
                    }

                    // 右栏：当前题型的每 50 题一组，一行一行往下排。选「全部章节」时右边留空。
                    val shownChapter = activeChapter
                    if (shownChapter != null) {
                        val shownGroups = questionGroups[shownChapter].orEmpty()
                        Column(modifier = Modifier.weight(1f)) {
                            if (shownGroups.size <= 1) {
                                val one = shownGroups.firstOrNull()
                                if (one != null) {
                                    ChapterTypeItem(
                                        label = "全部 ${one.count} 题",
                                        count = one.count,
                                        active = one.key in validGroupKeys,
                                        onClick = {
                                            selectedGroupKeys = if (one.key in validGroupKeys) validGroupKeys - one.key
                                            else validGroupKeys + one.key
                                        }
                                    )
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    shownGroups.forEach { group ->
                                        ChapterTypeItem(
                                            label = group.label,
                                            count = group.count,
                                            active = group.key in validGroupKeys,
                                            onClick = {
                                                selectedGroupKeys = if (group.key in validGroupKeys) validGroupKeys - group.key
                                                else validGroupKeys + group.key
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        // 全部章节：右侧按题型合并（单选、判断等），点一种就是选那一类题型。
                        Column(modifier = Modifier.weight(1f)) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                chapters.forEach { (name, count) ->
                                    ChapterTypeItem(
                                        label = name,
                                        count = count,
                                        active = name == selectedType,
                                        onClick = {
                                            selectedType = if (selectedType == name) null else name
                                            selectedGroupKeys = emptySet()
                                            activeChapter = null
                                        }
                                    )
                                }
                            }
                        }
                    }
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
                    PickerField(
                        label = "题型与题量",
                        value = examQuotaPickerLabel(examQuotas),
                        enabled = scopeTypes.isNotEmpty(),
                        onClick = { showExamBuilder = true }
                    )
                }

                Spacer(Modifier.height(14.dp))
                // 选项乱序：偏好级开关，改一次一直生效。
                // 提示里**如实写出已知限制**（解析正文里的字母引用不会跟着重排），
                // 而不是含糊说一句"仅影响显示"。
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "选项乱序",
                        fontSize = 14.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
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

        if (showExamBuilder) {
            ExamComposerDialog(
                available = scopeTypes,
                initialCounts = effectiveExamCounts,
                recommendedCounts = recommendedExamCounts,
                onDismiss = { showExamBuilder = false },
                onConfirm = { counts ->
                    examCounts = counts
                    showExamBuilder = false
                }
            )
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

/**
 * 按题型配置模拟卷。
 *
 * 题目按题库里的 chapter 分组（例如「单项选择题 / 判断题 / 填空题」）。输入框直接填数字，
 * 0 表示本次不出该题型；底部实时汇总总题数，非法值（超过题池）不允许确认。
 */
@Composable
private fun ExamComposerDialog(
    available: List<Pair<String, Int>>,
    initialCounts: Map<String, Int>,
    recommendedCounts: Map<String, Int>,
    onDismiss: () -> Unit,
    onConfirm: (Map<String, Int>) -> Unit
) {
    var inputs by remember(available) {
        mutableStateOf(
            available.associate { (chapter, _) ->
                chapter to (initialCounts[chapter] ?: 0).toString()
            }
        )
    }
    val total = available.sumOf { (chapter, _) -> inputs[chapter]?.toIntOrNull() ?: 0 }
    val invalidChapters = available.mapNotNull { (chapter, max) ->
        val raw = inputs[chapter].orEmpty()
        val parsed = raw.toIntOrNull()
        if (raw.isNotBlank() && (parsed == null || parsed > max)) chapter else null
    }.toSet()

    SystemDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "按题型组卷",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        confirmButton = {
            SystemPrimaryButton(
                text = if (total > 0) "确定（$total 题）" else "确定",
                onClick = {
                    onConfirm(
                        available.associate { (chapter, max) ->
                            chapter to (inputs[chapter]?.toIntOrNull() ?: 0).coerceIn(0, max)
                        }
                    )
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = total > 0 && invalidChapters.isEmpty()
            )
        },
        dismissButton = {
            SystemSecondaryButton(text = "取消", onClick = onDismiss)
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "合计 ${total} 题",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "恢复推荐",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            inputs = available.associate { (chapter, _) ->
                                chapter to (recommendedCounts[chapter] ?: 0).toString()
                            }
                        }
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                )
                Text(
                    text = "清空",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            inputs = available.associate { (chapter, _) -> chapter to "0" }
                        }
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 370.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                available.forEach { (chapter, max) ->
                    val isError = chapter in invalidChapters
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = chapter,
                                fontSize = 14.sp,
                                lineHeight = 19.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isError) "题池只有 $max 题" else "题池 $max 题",
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                color = if (isError) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        GlassTextField(
                            value = inputs[chapter].orEmpty(),
                            onValueChange = { raw ->
                                inputs = inputs + (chapter to raw.filter { it.isDigit() }.take(4))
                            },
                            modifier = Modifier.width(88.dp),
                            placeholder = "0",
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            minHeight = 44.dp,
                            isError = isError
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "题",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (invalidChapters.isNotEmpty() || total <= 0) {
                Text(
                    text = if (invalidChapters.isNotEmpty()) "题量不能超过题池数量" else "至少设置 1 题",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

/** 默认考试时长（分钟）。30 分钟是校内小测最常见的长度。 */
private const val DefaultExamMinutes = 30

/** 时长滚轮里代表"我要自己填"的那一行。 */
private const val CustomDurationEntry = "自定义…"

/** 考试组卷在表单行里的摘要。 */
private fun examQuotaPickerLabel(quotas: List<ExamQuota>): String {
    val total = examQuotaTotal(quotas)
    return if (total <= 0) "未配置" else "$total 题 · ${quotas.size} 个题型"
}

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



@Composable
private fun ChapterTypeItem(
    label: String,
    count: Int,
    active: Boolean,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(if (active) scheme.primary.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 选中的「不只是颜色」：左侧一条主色竖条。
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(16.dp)
                .clip(RoundedCornerShape(50))
                .background(if (active) scheme.primary else Color.Transparent)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = if (active) scheme.primary else scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = "$count",
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = scheme.onSurfaceVariant
        )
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
