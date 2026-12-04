package com.hnnujw.course.review.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hnnujw.course.review.ALL_CHAPTERS_LABEL
import com.hnnujw.course.review.PracticeLaunch
import com.hnnujw.course.review.ReviewDatabase
import com.hnnujw.course.review.WrongSort
import com.hnnujw.course.review.WrongStatus
import com.hnnujw.course.review.WrongStatusFilter
import com.hnnujw.course.review.dueLabel
import com.hnnujw.course.review.ReviewQuestion
import com.hnnujw.course.review.filterWrongByChapter
import com.hnnujw.course.review.filterWrongEntries
import com.hnnujw.course.review.sortWrongEntries
import com.hnnujw.course.review.toggleChapterSelection
import com.hnnujw.course.review.wrongChapterCounts
import com.hnnujw.course.review.summarizeWrongBook
import com.hnnujw.course.ui.screen.GlassFilterChip
import com.hnnujw.course.ui.system.GlassLoadingState
import com.hnnujw.course.ui.system.GlassPageScaffold
import com.hnnujw.course.ui.system.GlassSubpage
import com.hnnujw.course.ui.system.GlassStatChip
import com.hnnujw.course.ui.system.GlassToaster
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
    // 🔴 开练数量按**章节范围**算，不跟状态芯片走：用户把筛选切到「已掌握」只是为了
    // 看看有哪些题掌握了，这时开练按钮不该跟着变成 0 —— 他要练的是这个范围里
    // 还没掌握的那些题。
    val activeInScope = remember(inScope) { inScope.count { it.status != WrongStatus.Mastered } }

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
            // —— ① 汇总
            item {
                Card {
                    Text(
                        text = bankName.ifBlank { if (bankId == null) "全部题库" else "本题库" },
                        fontSize = 15.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassStatChip(
                            value = "${summary.total}",
                            label = "在册错题",
                            modifier = Modifier.weight(1f)
                        )
                        GlassStatChip(
                            value = "${summary.active}",
                            label = "待复习",
                            valueColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassStatChip(
                            value = "${summary.due}",
                            label = "今日到期",
                            modifier = Modifier.weight(1f)
                        )
                        GlassStatChip(
                            value = "${summary.mastered}",
                            label = "已掌握",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    // 导出：把当前筛选/排序后的这一份写成纯文本，走系统分享。
                    // 导出的是**用户看得见的那一批**（`visible`），不是整个错题本 ——
                    // "筛到未掌握再点导出"是最自然的用法。
                    SecondaryAction(
                        text = "导出当前列表（${visible.size} 题）",
                        enabled = visible.isNotEmpty(),
                        onClick = { exportWrongBook(context, bankName.ifBlank { if (bankId == null) "全部题库" else "本题库" }, visible, now) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // —— ② 开练（只针对未掌握的错题；按当前章节筛选缩小范围）
            item {
                ConfirmButton(
                    text = if (validChapters.isEmpty()) "练习待复习错题（$activeInScope）"
                    else "练习这部分待复习错题（$activeInScope）",
                    enabled = activeInScope > 0,
                    onClick = {
                        onStartPractice(
                            PracticeLaunch(
                                bankId = bankId,
                                // 空集 = 不按章节过滤；非空时只练这几章。
                                chapters = validChapters.toList(),
                                onlyWrong = true
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                if (activeInScope == 0) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (entries.isEmpty()) "还没有错题。" else "当前范围内没有待复习的错题，换个章节或筛选看看。",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (entries.isEmpty()) {
                item {
                    Card {
                        Text(
                            text = (if (bankId == null) "还没有任何错题。答错一道题后它会自动进入这里，" else "这个题库还没有错题。答错一道题后它会自动进入这里，") +
                                "按「复习中 → 未掌握 → 已掌握」三态推进。",
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                return@LazyColumn
            }

            // —— ③ 章节（只在真的跨多个章节时才出现：单章题库摆一排芯片是噪声）
            if (chapters.size > 1) {
                item {
                    SectionLabel("章节")
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // 「全部章节」是一个"清空选择"的快捷项，不是普通章节。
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
                }
            }

            // —— ④ 筛选
            item {
                SectionLabel("筛选")
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WrongStatusFilter.entries.forEach { option ->
                        GlassFilterChip(
                            label = option.label,
                            selected = option == filter,
                            onClick = { filter = option }
                        )
                    }
                }
            }

            // —— ④ 排序
            item {
                SectionLabel("排序")
                Spacer(Modifier.height(8.dp))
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

            item {
                SectionLabel("共 ${visible.size} 题")
            }

            if (visible.isEmpty()) {
                item {
                    Card {
                        Text(
                            text = "当前筛选下没有题目。换个筛选条件看看。",
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
                                // 只练这道题所在的章节；章节为空时不加过滤。
                                chapters = listOfNotNull(open.question.chapter.takeIf { it.isNotBlank() }),
                                onlyWrong = true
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
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(8.dp))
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
        if (question.chapter.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = question.chapter,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "正确答案 ${question.answer}",
            fontSize = 13.sp,
            lineHeight = 18.sp,
            color = MaterialTheme.colorScheme.primary
        )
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
                    text = "练习这一章错题",
                    enabled = true,
                    onClick = onPracticeThis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/** 掌握状态的小标签。已掌握用主色、未掌握用错误色、复习中用弱化色。 */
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
        color = color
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
