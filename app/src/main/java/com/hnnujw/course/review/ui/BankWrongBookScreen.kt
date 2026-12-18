package com.hnnujw.course.review.ui

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hnnujw.course.review.ALL_CHAPTERS_LABEL
import com.hnnujw.course.review.PracticeLaunch
import com.hnnujw.course.review.ReviewDatabase
import com.hnnujw.course.review.WrongBookSummary
import com.hnnujw.course.review.WrongSort
import com.hnnujw.course.review.WrongStatus
import com.hnnujw.course.review.WrongStatusFilter
import com.hnnujw.course.review.dueLabel
import com.hnnujw.course.review.filterWrongByChapter
import com.hnnujw.course.review.filterWrongByQuery
import com.hnnujw.course.review.filterWrongEntries
import com.hnnujw.course.review.sortWrongEntries
import com.hnnujw.course.review.summarizeWrongBook
import com.hnnujw.course.review.toggleChapterSelection
import com.hnnujw.course.review.typeLabel
import com.hnnujw.course.review.wrongChapterCounts
import com.hnnujw.course.review.wrongFilterCounts
import com.hnnujw.course.ui.screen.GlassFilterChip
import com.hnnujw.course.ui.system.GlassLoadingState
import com.hnnujw.course.ui.system.GlassPageScaffold
import com.hnnujw.course.ui.system.GlassSubpage
import com.hnnujw.course.ui.system.GlassTextField
import com.hnnujw.course.ui.system.GlassToaster
import com.hnnujw.course.ui.system.SystemDialog
import com.hnnujw.course.ui.system.SystemPrimaryButton
import com.hnnujw.course.ui.system.SystemSecondaryButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 题库错题本页（重构版）。
 *
 * 设计依据（错题管理 / 间隔重复的通行做法）：
 *  - **分类整理**：按章节筛选与按章节排序（题干 / 章节 / 选项 / 答案均可搜索）；
 *  - **间隔重复**：概览只突出「待复习 / 今日到期 / 已掌握」，到期题单独成入口；
 *  - **越刷越薄**：支持单题移出、管理模式下批量移出、一键移出已掌握，
 *    所有移出都有 6 秒撤销；移出只删错题本记录，不删题目、答题记录与收藏；
 *  - **减少文字噪音**：用数字与标签表达状态，不堆说明段落。
 *
 * 列表用 LazyColumn 懒加载；筛选 / 搜索 / 排序全部走 [com.hnnujw.course.review]
 * 里的纯函数（见 WrongBookLogic.kt），界面不自己判掌握状态。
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
    val scope = rememberCoroutineScope()
    var bankName by remember { mutableStateOf("") }
    var entries by remember { mutableStateOf<List<ReviewDatabase.WrongBookEntry>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf(WrongStatusFilter.Active) }
    var sort by remember { mutableStateOf(WrongSort.LastWrong) }
    var filtersExpanded by remember { mutableStateOf(false) }
    var chapterFilter by remember { mutableStateOf<Set<String>>(emptySet()) }
    var query by remember { mutableStateOf("") }
    var viewing by remember { mutableStateOf<ReviewDatabase.WrongBookEntry?>(null) }
    // 只在载入时取一次"现在"，避免同一次渲染里不同条目的 dueLabel 跨过秒边界。
    var now by remember { mutableStateOf(0L) }

    // —— 选择 / 移出 / 撤销状态
    var selectionMode by remember { mutableStateOf(false) }
    var selectedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    // 非空 = 等待确认的批量移出（清理已掌握或多选移出）；单题移出直接执行并给撤销。
    var pendingRemove by remember { mutableStateOf<List<ReviewDatabase.WrongBookEntry>?>(null) }
    var undoEntries by remember { mutableStateOf<List<ReviewDatabase.WrongBookEntry>?>(null) }
    // 等待系统文件选择器返回目标 Uri 后再写入的导出文本。
    var pendingExportText by remember { mutableStateOf<String?>(null) }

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

    // 撤销窗口：6 秒后自动收起。重复移出会重置计时。
    LaunchedEffect(undoEntries) {
        if (undoEntries != null) {
            delay(6000)
            undoEntries = null
        }
    }

    // —— 派生数据（全部复用纯函数，界面上不另算一套口径）
    val summary = remember(entries, now) { summarizeWrongBook(entries, now) }
    val chapters = remember(entries) { wrongChapterCounts(entries) }
    val validChapters = remember(chapters, chapterFilter) {
        chapterFilter.intersect(chapters.map { it.first }.toSet())
    }
    val inScope = remember(entries, validChapters) { filterWrongByChapter(entries, validChapters) }
    val queried = remember(inScope, query) { filterWrongByQuery(inScope, query) }
    val visible = remember(queried, filter, sort) {
        sortWrongEntries(filterWrongEntries(queried, filter), sort)
    }
    val filterCounts = remember(queried) { wrongFilterCounts(queried) }
    val scopeSummary = remember(inScope, now) { summarizeWrongBook(inScope, now) }
    val heroSummary = if (validChapters.isEmpty()) summary else scopeSummary
    val visibleKeys = remember(visible) { visible.map { it.question.compositeKey }.toSet() }
    val allVisibleSelected = visible.isNotEmpty() && visible.all { it.question.compositeKey in selectedKeys }
    val exportTitle = bankName.ifBlank { if (bankId == null) "全部题库" else "本题库" }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        val content = pendingExportText
        pendingExportText = null
        if (uri != null && content != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(content.toByteArray(Charsets.UTF_8))
                        } ?: error("无法打开导出文件")
                    }.isSuccess
                }
                GlassToaster.show(if (ok) "已导出为 txt 文件" else "导出失败，请重试")
            }
        }
    }

    // 筛选条件变化时清空已选项，避免"选中的题当前看不见"的歧义。
    LaunchedEffect(filter, validChapters, query) {
        if (selectionMode) selectedKeys = emptySet()
    }

    fun removeNow(targets: List<ReviewDatabase.WrongBookEntry>) {
        if (targets.isEmpty()) return
        val keys = targets.map { it.question.compositeKey }.toSet()
        pendingRemove = null
        viewing = null
        scope.launch {
            withContext(Dispatchers.IO) { db.removeWrongEntries(targets) }
            entries = entries.filterNot { it.question.compositeKey in keys }
            selectedKeys = emptySet()
            selectionMode = false
            undoEntries = targets
        }
    }

    fun undoRemoval() {
        val targets = undoEntries ?: return
        undoEntries = null
        scope.launch {
            val refreshed = withContext(Dispatchers.IO) {
                db.restoreWrongEntries(targets)
                db.listWrongBook(bankId)
            }
            entries = refreshed
            GlassToaster.show("已恢复 ${targets.size} 题")
        }
    }

    fun resetFilters() {
        filter = WrongStatusFilter.Active
        chapterFilter = emptySet()
        query = ""
        sort = WrongSort.LastWrong
    }

    GlassPageScaffold(
        title = "错题本",
        subtitle = bankName.ifBlank { if (bankId == null) "全部题库" else "" }.ifBlank { null },
        onBack = onBack
    ) { padding ->
        if (!loaded) {
            GlassLoadingState(text = "正在读取错题…")
            return@GlassPageScaffold
        }

        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    top = padding.calculateTopPadding() + 8.dp,
                    bottom = padding.calculateBottomPadding() + if (selectionMode) 96.dp else 24.dp,
                    start = 16.dp,
                    end = 16.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // —— ① 概览与主操作
                item {
                    WrongBookOverview(
                        summary = heroSummary,
                        activeInScope = scopeSummary.active,
                        onStartAll = {
                            onStartPractice(
                                PracticeLaunch(
                                    bankId = bankId,
                                    chapters = validChapters.toList(),
                                    onlyWrong = true
                                )
                            )
                        },
                        onStartDue = {
                            onStartPractice(
                                PracticeLaunch(
                                    bankId = bankId,
                                    chapters = validChapters.toList(),
                                    dueOnly = true
                                )
                            )
                        },
                        onSelectFilter = { filter = it },
                        onRemoveMastered = {
                            val targets = inScope.filter { it.status == WrongStatus.Mastered }
                            if (targets.isNotEmpty()) pendingRemove = targets
                        }
                    )
                }

                if (entries.isEmpty()) {
                    item { EmptyWrongBookCard() }
                    return@LazyColumn
                }

                // —— ② 搜索 + 筛选 + 排序 + 管理
                item {
                    Card {
                        GlassTextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = "搜索题干、章节或选项",
                            modifier = Modifier.fillMaxWidth(),
                            trailing = if (query.isNotEmpty()) {
                                {
                                    Text(
                                        text = "清除",
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .clickable { query = "" }
                                            .padding(horizontal = 6.dp, vertical = 4.dp)
                                    )
                                }
                            } else null
                        )
                        Spacer(Modifier.height(10.dp))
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
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                                    append("筛选")
                                    if (validChapters.isNotEmpty()) append(" · ${validChapters.size} 章")
                                    append(" · ${sort.label}")
                                },
                                selected = filtersExpanded,
                                compact = true,
                                onClick = { filtersExpanded = !filtersExpanded }
                            )
                            GlassFilterChip(
                                label = if (selectionMode) "完成" else "管理",
                                selected = selectionMode,
                                compact = true,
                                onClick = {
                                    selectionMode = !selectionMode
                                    selectedKeys = emptySet()
                                }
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
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SecondaryAction(
                                    text = "导出 ${visible.size}",
                                    enabled = visible.isNotEmpty(),
                                    onClick = {
                                        pendingExportText = buildWrongBookExportText(
                                            exportTitle,
                                            visible,
                                            now
                                        )
                                        exportLauncher.launch(wrongBookExportFileName(exportTitle, now))
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                if (visible.isEmpty()) {
                    item {
                        Card {
                            Text(
                                text = "没有符合条件的错题",
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.height(10.dp))
                            SecondaryAction(
                                text = "重置筛选",
                                onClick = { resetFilters() },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    return@LazyColumn
                }

                // —— ③ 错题列表
                items(visible, key = { it.question.compositeKey }) { entry ->
                    WrongEntryRow(
                        entry = entry,
                        now = now,
                        selectionMode = selectionMode,
                        selected = entry.question.compositeKey in selectedKeys,
                        onClick = {
                            if (selectionMode) {
                                selectedKeys = selectedKeys.toggle(entry.question.compositeKey)
                            } else {
                                viewing = entry
                            }
                        },
                        onRemove = { removeNow(listOf(entry)) }
                    )
                }
            }

            if (selectionMode) {
                SelectionBar(
                    selectedCount = selectedKeys.size,
                    allVisibleSelected = allVisibleSelected,
                    onToggleAll = {
                        selectedKeys = if (allVisibleSelected) {
                            selectedKeys - visibleKeys
                        } else {
                            selectedKeys + visibleKeys
                        }
                    },
                    onRemove = {
                        val targets = entries.filter { it.question.compositeKey in selectedKeys }
                        if (targets.isNotEmpty()) pendingRemove = targets
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                )
            } else if (undoEntries != null) {
                UndoBar(
                    count = undoEntries?.size ?: 0,
                    onUndo = { undoRemoval() },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }

        // 点开一条错题 = 看原题（必须放在 LazyColumn 之外，原因见 GlassSubpage 注释）。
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
                    },
                    onRemove = { removeNow(listOf(open)) }
                )
            }
        }

        // 批量移出前的确认（单题移出直接执行并给撤销，不打断操作）。
        val pending = pendingRemove
        if (pending != null) {
            RemoveConfirmDialog(
                count = pending.size,
                onConfirm = { removeNow(pending) },
                onDismiss = { pendingRemove = null }
            )
        }
    }
}

/**
 * 概览卡：三块数字 + 两个复习入口 + 已掌握清理入口。
 *
 * 数字本身可点：点「已掌握」直接切到已掌握筛选，省去再找芯片的一步。
 */
@Composable
private fun WrongBookOverview(
    summary: WrongBookSummary,
    activeInScope: Int,
    onStartAll: () -> Unit,
    onStartDue: () -> Unit,
    onSelectFilter: (WrongStatusFilter) -> Unit,
    onRemoveMastered: () -> Unit
) {
    Card {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StatTile(
                label = "待复习",
                value = summary.active,
                emphasized = true,
                onClick = { onSelectFilter(WrongStatusFilter.Active) },
                modifier = Modifier.weight(1f)
            )
            StatTile(
                label = "今日到期",
                value = summary.due,
                emphasized = false,
                onClick = { onSelectFilter(WrongStatusFilter.Active) },
                modifier = Modifier.weight(1f)
            )
            StatTile(
                label = "已掌握",
                value = summary.mastered,
                emphasized = false,
                onClick = { onSelectFilter(WrongStatusFilter.Mastered) },
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ConfirmButton(
                text = "开始复习 · $activeInScope",
                enabled = activeInScope > 0,
                onClick = onStartAll,
                modifier = Modifier.weight(1f)
            )
            SecondaryAction(
                text = "今日到期 · ${summary.due}",
                enabled = summary.due > 0,
                onClick = onStartDue,
                height = ConfirmButtonHeight,
                modifier = Modifier.weight(0.68f)
            )
        }
        if (summary.mastered > 0) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "已掌握共 ${summary.mastered} 题",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "移出已掌握",
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable(onClick = onRemoveMastered)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun StatTile(
    label: String,
    value: Int,
    emphasized: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp)
    ) {
        Text(
            text = value.toString(),
            fontSize = 26.sp,
            lineHeight = 30.sp,
            fontWeight = FontWeight.Bold,
            color = if (emphasized) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            }
        )
        Text(
            text = label,
            fontSize = 12.sp,
            lineHeight = 17.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun EmptyWrongBookCard() {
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

/**
 * 一条错题。普通模式点一下看详情；管理模式点一下勾选/取消。
 * 右上角的移出按钮只在普通模式出现，点击后立即移出并给出撤销。
 */
@Composable
private fun WrongEntryRow(
    entry: ReviewDatabase.WrongBookEntry,
    now: Long,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit
) {
    val question = entry.question
    Card(onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            if (selectionMode) {
                SelectionMark(selected = selected)
                Spacer(Modifier.width(10.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = question.stem,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusTag(entry.status)
                    Text(
                        text = "错 ${entry.wrongCount} 次 · ${dueLabel(entry.dueAt, now)}",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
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
            if (!selectionMode) {
                IconButton(
                    onClick = onRemove
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = "移出错题本",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

/** 管理模式的勾选标记；用纯图形避免引入额外图标依赖。 */
@Composable
private fun SelectionMark(selected: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) scheme.primary else Color.Transparent)
            .border(
                width = 1.5.dp,
                color = if (selected) scheme.primary else scheme.outline,
                shape = RoundedCornerShape(999.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = scheme.onPrimary,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

/** 底部批量操作栏：显示选中数量、全选当前与移出。 */
@Composable
private fun SelectionBar(
    selectedCount: Int,
    allVisibleSelected: Boolean,
    onToggleAll: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 8.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "已选 $selectedCount 题",
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            SecondaryAction(
                text = if (allVisibleSelected) "取消全选" else "全选",
                onClick = onToggleAll,
                modifier = Modifier.weight(0.75f)
            )
            SecondaryAction(
                text = "移出",
                enabled = selectedCount > 0,
                onClick = onRemove,
                modifier = Modifier.weight(0.55f)
            )
        }
    }
}

/** 移出后的撤销条，6 秒内有效。 */
@Composable
private fun UndoBar(
    count: Int,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "已移出 $count 题",
                fontSize = 13.sp,
                lineHeight = 18.sp,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "撤销",
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.inversePrimary,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(onClick = onUndo)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun RemoveConfirmDialog(
    count: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    SystemDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "移出错题本",
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        confirmButton = {
            SystemPrimaryButton(
                text = "移出 $count 题",
                onClick = onConfirm,
                modifier = Modifier.fillMaxWidth()
            )
        },
        dismissButton = {
            SystemSecondaryButton(
                text = "取消",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            )
        }
    ) {
        Text(
            text = "将从错题本移出 $count 道题。题目、答题记录和收藏不会被删除，以后再做错会重新收录。",
            fontSize = 13.sp,
            lineHeight = 19.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * 单道错题的只读详情：题干、全部选项（标出正确答案）、解析、错题元信息。
 */
@Composable
private fun WrongQuestionViewer(
    entry: ReviewDatabase.WrongBookEntry,
    now: Long,
    onClose: () -> Unit,
    onPracticeThis: () -> Unit,
    onRemove: () -> Unit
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SecondaryAction(
                        text = "移出",
                        onClick = onRemove,
                        height = ConfirmButtonHeight,
                        modifier = Modifier.weight(0.5f)
                    )
                    ConfirmButton(
                        text = "重练这道题",
                        enabled = true,
                        onClick = onPracticeThis,
                        modifier = Modifier.weight(1f)
                    )
                }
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

/** 集合里切换某个键。 */
private fun Set<String>.toggle(key: String): Set<String> =
    if (key in this) this - key else this + key

/**
 * 把一批错题整理成可读的纯文本内容（随后写入用户选择的 .txt 文件）。
 *
 * 导出的是**用户当前看到的那一批**（已按筛选、搜索与排序处理），而不是整个错题本。
 */
internal fun buildWrongBookExportText(
    title: String,
    entries: List<ReviewDatabase.WrongBookEntry>,
    now: Long
): String =
    buildString {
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

/**
 * 建议的导出文件名：`错题本-<题库名>-<yyyyMMdd-HHmm>.txt`。
 *
 * 题库名里可能含路径分隔符、空格等不适合出现在文件名里的字符，这里统一替换为下划线，
 * 并限制长度，避免用户自定义题库名过长导致系统文件选择器截断或报错。
 */
internal fun wrongBookExportFileName(title: String, now: Long): String {
    val safeTitle = title.trim()
        .ifBlank { "全部题库" }
        .replace(Regex("""[\\/:*?"<>|\s]+"""), "_")
        .trim('_')
        .take(24)
        .ifBlank { "全部题库" }
    val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.CHINA).format(java.util.Date(now))
    return "错题本-$safeTitle-$stamp.txt"
}
