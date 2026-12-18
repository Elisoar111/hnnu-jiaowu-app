package com.hnnujw.course.review.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hnnujw.course.review.ALL_CHAPTERS_LABEL
import com.hnnujw.course.review.PracticeLaunch
import com.hnnujw.course.review.ReviewDatabase
import com.hnnujw.course.review.WrongSort
import com.hnnujw.course.review.WrongStatus
import com.hnnujw.course.review.WrongStatusFilter
import com.hnnujw.course.review.dueLabel
import com.hnnujw.course.review.filterWrongByChapter
import com.hnnujw.course.review.filterWrongEntries
import com.hnnujw.course.review.sortWrongEntries
import com.hnnujw.course.review.toggleChapterSelection
import com.hnnujw.course.review.typeLabel
import com.hnnujw.course.review.wrongChapterCounts
import com.hnnujw.course.review.summarizeWrongBook
import com.hnnujw.course.ui.screen.GlassFilterChip
import com.hnnujw.course.ui.system.GlassLoadingState
import com.hnnujw.course.ui.system.GlassPageScaffold
import com.hnnujw.course.ui.system.GlassSubpage
import com.hnnujw.course.ui.system.GlassToaster
import com.hnnujw.course.review.wrongFilterCounts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 题库错题本页。
 *
 * 2026-10 用户要求把错题本做成**独立入口 + 独立页面**（而不是"点一下就开始刷错题"）：
 * 用户需要先看清"我到底错了哪些、哪些还没掌握、哪些今天该复习"，再决定练哪一批。
 * 直接开练会把这份信息完全藏起来。
 *
 * 数据一次性全取（含已掌握），筛选与排序全走 [filterWrongEntries] / [sortWrongEntries]
 * 两个纯函数 —— 界面不自己判掌握状态，判据只有一处。
 *
 * 🔴 根布局用 [LazyColumn] 而不是 `Column(verticalScroll)`：后者装不下几百条错题，
 * 且一旦有人在 item 里再放一个滚动容器就会踩"无限高约束"那个崩（见 QuestionCard 的注释）。
 */
@Composable
fun BankWrongBookScreen(
    context: Context,
    /** null = 跨题库的总错题本。 */
    bankId: String?,
    onBack: () -> Unit,
    onStartPractice: (PracticeLaunch) -> Unit
) {
    val db = remember { ReviewDatabase.get(context) }
    var bankName by remember { mutableStateOf("") }
    var entries by remember { mutableStateOf<List<ReviewDatabase.WrongBookEntry>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf(WrongStatusFilter.Active) }
    var sort by remember { mutableStateOf(WrongSort.LastWrong) }
    var filtersExpanded by remember { mutableStateOf(false) }
    // 章节筛选：空集 = 全部章节（与题库详情页的章节多选同一套语义）。
    var chapterFilter by remember { mutableStateOf<Set<String>>(emptySet()) }
    // 点开的错题（null = 没打开）。看原题要能看到选项与解析，只列"正确答案"是不够的。
    var viewing by remember { mutableStateOf<ReviewDatabase.WrongBookEntry?>(null) }
    // 只在载入时取一次的"现在"。放 state 而不是每次重组现取：否则同一次渲染里不同
    // item 的 dueLabel 可能跨过一秒边界，同一屏出现"3 天后"和"2 天后"两种说法。
    // 🔴 必须是 Long —— 墙钟毫秒远超 Int 范围，用 Int 会溢出成负数。
    var now by remember { mutableStateOf(0L) }

    LaunchedEffect(bankId) {
        val result = withContext(Dispatchers.IO) {
            Triple(
                db.listWrongBook(bankId),
                if (bankId == null) "" else db.listBanks().firstOrNull { it.id == bankId }?.name.orEmpty(),
                System.currentTimeMillis()
            )
        }
        entries = result.first
        bankName = result.second
        now = result.third
        loaded = true
    }

    val summary = remember(entries, now) { summarizeWrongBook(entries, now) }
    // 章节列表来自**错题本身**，不是题库全章：没有错题的章节摆在这里只是噪声。
    val chapters = remember(entries) { wrongChapterCounts(entries) }
    // 章节可能因重新判分而消失，把选择里已经不存在的剔掉 —— 否则会显示"已选 2 章"
    // 但只剩 1 章有题。
    val validChapters = remember(chapters, chapterFilter) {
        chapterFilter.intersect(chapters.map { it.first }.toSet())
    }
    // 章节筛选后的**全部**错题（不受状态芯片影响）—— 开练按钮的计数要用它。
    val inScope = remember(entries, validChapters) { filterWrongByChapter(entries, validChapters) }
    val visible = remember(inScope, filter, sort) {
        sortWrongEntries(filterWrongEntries(inScope, filter), sort)
    }
    val scopeSummary = remember(inScope, now) { summarizeWrongBook(inScope, now) }
    val heroSummary = if (validChapters.isEmpty()) summary else scopeSummary
    val filterCounts = remember(inScope) { wrongFilterCounts(inScope) }
    val activeInScope = scopeSummary.active

    GlassPageScaffold(
        title = "错题本",
        subtitle = bankName.ifBlank { if (bankId == null) "全部题库" else "" }.ifBlank { null },
        onBack = onBack
    ) { padding ->
        if (!loaded) {
            GlassLoadingState(text = "正在读取错题…")
            return@GlassPageScaffold
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
                start = 16.dp,
                end = 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // —— ① 汇总与主操作
            item {
                Card {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (validChapters.isEmpty()) "待复习" else "已选 ${validChapters.size} 章 · 待复习",
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(
                                    text = "${heroSummary.active}",
                                    fontSize = 34.sp,
                                    lineHeight = 38.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "题",
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(bottom = 5.dp)
                                )
                            }
                            Text(
                                text = "今日到期 ${heroSummary.due} · 已掌握 ${heroSummary.mastered} · 共 ${heroSummary.total} 题",
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        // 导出不是高频主操作，收成右上角的小按钮，把首屏留给复习。
                        SecondaryAction(
                            text = "导出 ${visible.size}",
                            enabled = visible.isNotEmpty(),
                            onClick = {
                                exportWrongBook(
                                    context,
                                    bankName.ifBlank { if (bankId == null) "全部题库" else "本题库" },
                                    visible,
                                    now
                                )
                            },
                            height = 38.dp
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ConfirmButton(
                            text = "开始复习",
                            enabled = activeInScope > 0,
                            onClick = {
                                onStartPractice(
                                    PracticeLaunch(
                                        bankId = bankId,
                                        chapters = validChapters.toList(),
                                        onlyWrong = true
                                    )
                                )
                            },
                            modifier = Modifier.weight(1f)
                        )
                        SecondaryAction(
                            text = "今日到期 ${heroSummary.due}",
                            enabled = heroSummary.due > 0,
                            onClick = {
                                onStartPractice(
                                    PracticeLaunch(
                                        bankId = bankId,
                                        chapters = validChapters.toList(),
                                        dueOnly = true
                                    )
                                )
                            },
                            height = ConfirmButtonHeight,
                            modifier = Modifier.weight(0.58f)
                        )
                    }
                }
            }

            if (entries.isEmpty()) {
                item {
                    Card {
                        Text(
                            text = "还没有错题",
                            fontSize = 15.sp,
                            lineHeight = 21.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "答错的题会自动收录在这里。",
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                return@LazyColumn
            }

            // —— ② 筛选与排序：状态常驻一行，章节和排序按需展开
            item {
                Card {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        WrongStatusFilter.entries.forEach { option ->
                            GlassFilterChip(
                                label = "${option.label} ${filterCounts[option] ?: 0}",
                                selected = option == filter,
                                compact = true,
                                onClick = { filter = option }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "显示 ${visible.size} 题",
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        GlassFilterChip(
                            label = buildString {
                                append("排序 · ${sort.label}")
                                if (validChapters.isNotEmpty()) append(" · ${validChapters.size} 章")
                            },
                            selected = filtersExpanded,
                            compact = true,
                            onClick = { filtersExpanded = !filtersExpanded }
                        )
                    }

                    if (filtersExpanded) {
                        Spacer(Modifier.height(10.dp))
                        if (chapters.size > 1) {
                            SectionLabel("章节")
                            Spacer(Modifier.height(6.dp))
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                GlassFilterChip(
                                    label = "${ALL_CHAPTERS_LABEL}（${entries.size}）",
                                    selected = validChapters.isEmpty(),
                                    onClick = { chapterFilter = emptySet() }
                                )
                                chapters.forEach { (name, count) ->
                                    GlassFilterChip(
                                        label = "$name（$count）",
                                        selected = name in validChapters,
                                        onClick = { chapterFilter = toggleChapterSelection(validChapters, name) }
                                    )
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                        }
                        SectionLabel("排序")
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            WrongSort.entries.forEach { option ->
                                GlassFilterChip(
                                    label = option.label,
                                    selected = option == sort,
                                    onClick = { sort = option }
                                )
                            }
                        }
                    }
                }
            }

            if (visible.isEmpty()) {
                item {
                    Card {
                        Text(
                            text = "当前条件下没有错题",
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "可以换一个状态或章节继续查看。",
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        SecondaryAction(
                            text = "恢复待复习",
                            onClick = {
                                filter = WrongStatusFilter.Active
                                chapterFilter = emptySet()
                                sort = WrongSort.LastWrong
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                return@LazyColumn
            }

            items(visible, key = { "${it.question.bankId}::${it.question.id}" }) { entry ->
                WrongEntryRow(entry = entry, now = now, onClick = { viewing = entry })
            }
        }

        // 点开一条错题 = 看原题。
        //
        // ⚠️ 必须放在 LazyColumn **之外**：GlassSubpage 是整页弹层（@Composable），
        // 而 LazyColumn 的 content 是 LazyListScope —— 那是普通 lambda，
        // 在里面调用 Composable 会直接编译失败（"@Composable invocations can only
        // happen from the context of a @Composable function"）。
        val open = viewing
        if (open != null) {
            GlassSubpage(onDismiss = { viewing = null }) { close ->
                WrongQuestionViewer(
                    entry = open,
                    now = now,
                    onClose = close,
                    onPracticeThis = {
                        close()
                        viewing = null
                        onStartPractice(
                            PracticeLaunch(
                                bankId = open.question.bankId,
                                questionIds = listOf(open.question.id),
                                // 已掌握的题不在 onlyWrong 集合里，但这里仍允许重练它。
                                onlyWrong = open.status != WrongStatus.Mastered
                            )
                        )
                    }
                )
            }
        }
    }
}

/**
 * 一条错题。点一下看原题 —— 列表里只有题干和"正确答案 A"，选项内容与解析看不到，
 * 而用户点进错题本最常见的诉求就是"这题我到底错在哪"。
 * （编辑仍在题库管理页，这里只读。）
 */
@Composable
private fun WrongEntryRow(entry: ReviewDatabase.WrongBookEntry, now: Long, onClick: () -> Unit) {
    val question = entry.question
    Card(onClick = onClick) {
        Text(
            text = question.stem,
            fontSize = 15.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(9.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusTag(entry.status)
            Text(
                text = "错 ${entry.wrongCount} 次 · ${dueLabel(entry.dueAt, now)}",
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(9.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = question.chapter.ifBlank { question.typeLabel() },
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "答案 ${question.answer}",
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

/**
 * 单道错题的只读详情：题干、全部选项（标出正确答案）、解析、错题元信息。
 *
 * 不复用练习页的 [QuestionCard] —— 那个组件要 [PracticeSession] 才能判分，
 * 而这里没有任何作答状态：它展示的是"题库里的这道题"，不是"你正在做的一道题"。
 * 硬套会为了一个只读视图造一个假会话，反而更容易出错。
 */
@Composable
private fun WrongQuestionViewer(
    entry: ReviewDatabase.WrongBookEntry,
    now: Long,
    onClose: () -> Unit,
    onPracticeThis: () -> Unit
) {
    val question = entry.question
    val scheme = MaterialTheme.colorScheme
    GlassPageScaffold(title = "错题详情", subtitle = question.chapter.ifBlank { null }, onBack = onClose) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
                start = 16.dp,
                end = 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Card {
                    Text(
                        text = question.stem,
                        fontSize = 16.sp,
                        lineHeight = 24.sp,
                        fontWeight = FontWeight.Medium,
                        color = scheme.onSurface
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        StatusTag(entry.status)
                        Text(
                            text = "错 ${entry.wrongCount} 次 · ${dueLabel(entry.dueAt, now)}",
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 选项：正确答案用主色实心，其余保持常规。字母按题库原始顺序给出（这里没有乱序）。
            if (question.options.isNotEmpty()) {
                item {
                    Card {
                        SectionLabel("选项")
                        Spacer(Modifier.height(8.dp))
                        question.options.forEachIndexed { index, option ->
                            val letter = ('A' + index).toString()
                            val isAnswer = question.answer.contains(letter)
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Text(
                                    text = letter,
                                    fontSize = 14.sp,
                                    lineHeight = 21.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isAnswer) scheme.primary else scheme.onSurfaceVariant,
                                    modifier = Modifier.padding(end = 10.dp)
                                )
                                Text(
                                    text = option,
                                    fontSize = 14.sp,
                                    lineHeight = 21.sp,
                                    color = if (isAnswer) scheme.onSurface else scheme.onSurfaceVariant,
                                    fontWeight = if (isAnswer) FontWeight.Medium else FontWeight.Normal,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "正确答案 ${question.answer}",
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.primary
                        )
                    }
                }
            }

            if (question.explanation.isNotBlank()) {
                item {
                    Card {
                        SectionLabel("解析")
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = question.explanation,
                            fontSize = 14.sp,
                            lineHeight = 22.sp,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                ConfirmButton(
                    text = "重练这道题",
                    enabled = true,
                    onClick = onPracticeThis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/** 掌握状态的胶囊标签。已掌握用主色、未掌握用错误色、复习中用弱化色。 */
@Composable
private fun StatusTag(status: WrongStatus) {
    val scheme = MaterialTheme.colorScheme
    val color = when (status) {
        WrongStatus.Mastered -> scheme.primary
        WrongStatus.NotMastered -> scheme.error
        WrongStatus.Reviewing -> scheme.onSurfaceVariant
    }
    Text(
        text = status.label,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.SemiBold,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(color.copy(alpha = 0.12f))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp)
    )
}


/**
 * 把一批错题导出成纯文本并走系统分享。
 *
 * 导出的是**用户当前看到的那一批**（已按筛选与排序处理），而不是整个错题本 ——
 * 「筛到未掌握再导出」才是最自然的用法。
 *
 * 用 `ACTION_SEND` + `createChooser` 而不是自己写文件：错题本导出的典型去向是
 * 微信 / QQ / 备忘录 / 打印服务，系统分享面板已经覆盖了全部这些，而落一个文件
 * 还得处理存储权限与"导完在哪"的问题。
 */
private fun exportWrongBook(
    context: Context,
    title: String,
    entries: List<ReviewDatabase.WrongBookEntry>,
    now: Long
) {
    if (entries.isEmpty()) {
        GlassToaster.show("当前列表没有可导出的错题")
        return
    }
    val text = buildString {
        appendLine("错题本 · $title")
        appendLine("共 ${entries.size} 题（导出时间 ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.CHINA).format(java.util.Date(now))}）")
        appendLine()
        entries.forEachIndexed { index, entry ->
            val q = entry.question
            appendLine("${index + 1}. [${q.chapter}] ${q.stem}")
            q.options.forEachIndexed { i, option ->
                appendLine("    ${('A' + i)}. $option")
            }
            appendLine("    正确答案：${q.answer}")
            if (q.explanation.isNotBlank()) appendLine("    解析：${q.explanation}")
            appendLine(
                "    错误 ${entry.wrongCount} 次 · ${entry.status.label} · " +
                    dueLabel(entry.dueAt, now)
            )
            appendLine()
        }
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "错题本 · $title")
        putExtra(Intent.EXTRA_TEXT, text)
    }
    val ok = runCatching {
        context.startActivity(Intent.createChooser(send, "导出错题本"))
    }.isSuccess
    if (!ok) GlassToaster.show("没有可以接收文本的应用")
}
