package com.hnnujw.course.review.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hnnujw.course.review.ALL_CHAPTERS_LABEL
import com.hnnujw.course.review.PracticeLaunch
import com.hnnujw.course.review.ReviewDatabase
import com.hnnujw.course.review.ReviewQuestion
import com.hnnujw.course.review.favoriteChapterCounts
import com.hnnujw.course.review.filterFavoriteByChapter
import com.hnnujw.course.review.toggleChapterSelection
import com.hnnujw.course.review.typeShortLabel
import com.hnnujw.course.ui.screen.GlassFilterChip
import com.hnnujw.course.ui.system.GlassLoadingState
import com.hnnujw.course.ui.system.GlassPageScaffold
import com.hnnujw.course.ui.system.GlassStatChip
import com.hnnujw.course.ui.system.GlassSubpage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 题库收藏页。
 *
 * 2026-10 用户要求「收藏的题…可以练习」。抽题侧（[ReviewDatabase.pickQuestions] 的
 * `onlyFavorite`）本来就有，缺的是**入口**与"我到底收藏了哪些"的可见性 ——
 * 与错题本（[BankWrongBookScreen]）同一套理由：先看清，再决定练。
 *
 * 刻意与错题本保持对称：汇总 → 开练按钮 → 列表。差别只在数据源：
 * 收藏没有掌握度、没有错次、没有到期时间，所以这里没有筛选与排序控件 ——
 * 摆一排只会有一两种取值的芯片，等于给用户出选择题。
 *
 * 🔴 根布局用 [LazyColumn]（理由同错题本）：`Column(verticalScroll)` 装不下几百条，
 * 而且一旦有人在 item 里再放滚动容器就会踩"无限高约束"那个崩。
 *
 * 列表**只读**：不提供"取消收藏"按钮。收藏的增删留在答题页（星星）——
 * 在列表里取消收藏后条目会当场消失，用户想再收藏回来就得回去找那道题，
 * 比"先取消、发现自己点错了"更麻烦。
 */
@Composable
fun BankFavoriteScreen(
    context: Context,
    bankId: String,
    onBack: () -> Unit,
    onStartPractice: (PracticeLaunch) -> Unit
) {
    val db = remember { ReviewDatabase.get(context) }
    var bankName by remember { mutableStateOf("") }
    var questions by remember { mutableStateOf<List<ReviewQuestion>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(bankId) {
        val result = withContext(Dispatchers.IO) {
            db.listFavorites(bankId) to db.listBanks().firstOrNull { it.id == bankId }?.name.orEmpty()
        }
        questions = result.first
        bankName = result.second
        loaded = true
    }

    // 章节筛选：空集 = 全部章节（与错题本、题库详情页同一套语义）。
    var chapterFilter by remember { mutableStateOf<Set<String>>(emptySet()) }
    // 点开的收藏题复合键（null = 没打开）。存键而不是题目对象，详情才能始终从
    // 当前筛选后的列表里取位置，并顺手得到上一题、下一题。
    var viewingKey by remember { mutableStateOf<String?>(null) }

    // 章节列表来自**收藏题本身**：没有收藏的章节摆在这里只是噪声。
    val chapters = remember(questions) { favoriteChapterCounts(questions) }
    val validChapters = remember(chapters, chapterFilter) {
        chapterFilter.intersect(chapters.map { it.first }.toSet())
    }
    val visible = remember(questions, validChapters) {
        filterFavoriteByChapter(questions, validChapters)
    }
    // 章节数：让用户知道收藏是集中在某几章还是散在全库。
    val chapterCount = remember(questions) { questions.map { it.chapter }.toSet().size }

    GlassPageScaffold(
        title = "收藏",
        subtitle = if (bankName.isBlank()) null else bankName,
        onBack = onBack
    ) { padding ->
        if (!loaded) {
            GlassLoadingState(text = "正在读取收藏…")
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
            item {
                Card {
                    Text(
                        text = bankName.ifBlank { "本题库" },
                        fontSize = 15.sp,
                        lineHeight = 21.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassStatChip(
                            value = "${questions.size}",
                            label = "收藏题数",
                            valueColor = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        GlassStatChip(
                            value = "$chapterCount",
                            label = "涉及章节",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            item {
                ConfirmButton(
                    text = if (validChapters.isEmpty()) "练习收藏题（${visible.size}）"
                    else "练习这部分收藏题（${visible.size}）",
                    enabled = visible.isNotEmpty(),
                    onClick = {
                        onStartPractice(
                            PracticeLaunch(
                                bankId = bankId,
                                // 空集 = 不按章节过滤。
                                chapters = validChapters.toList(),
                                onlyFavorite = true
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (questions.isEmpty()) {
                item {
                    Card {
                        Text(
                            text = "还没有收藏题，在答题页点星标即可收藏。",
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                return@LazyColumn
            }

            // 章节筛选：只在真的跨多个章节时才出现（单章题库摆一排芯片是噪声）。
            if (chapters.size > 1) {
                item {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassFilterChip(
                            label = "${ALL_CHAPTERS_LABEL}（${questions.size}）",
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

            item {
                Text(
                    text = if (validChapters.isEmpty()) "共 ${visible.size} 题"
                    else "本章共 ${visible.size} 题",
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (visible.isEmpty()) {
                item {
                    Card {
                        Text(
                            text = "当前章节没有收藏题。",
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            items(visible, key = { "${it.bankId}::${it.id}" }) { question ->
                FavoriteRow(question, onClick = { viewingKey = question.compositeKey })
            }
        }

        // 点开一道收藏题 = 看原题。与错题本同一形态；必须在 LazyColumn 之外，
        // 因为 LazyListScope 的 lambda 不是 @Composable 上下文。
        val openIndex = visible.indexOfFirst { it.compositeKey == viewingKey }
        val open = visible.getOrNull(openIndex)
        if (viewingKey != null && open == null) {
            LaunchedEffect(viewingKey) { viewingKey = null }
        }
        if (open != null) {
            GlassSubpage(onDismiss = { viewingKey = null }) { close ->
                FavoriteQuestionViewer(
                    question = open,
                    position = openIndex + 1,
                    total = visible.size,
                    hasPrevious = openIndex > 0,
                    hasNext = openIndex < visible.lastIndex,
                    onPrevious = {
                        visible.getOrNull(openIndex - 1)?.let { viewingKey = it.compositeKey }
                    },
                    onNext = {
                        visible.getOrNull(openIndex + 1)?.let { viewingKey = it.compositeKey }
                    },
                    onClose = close,
                    onPracticeThis = {
                        close()
                        viewingKey = null
                        onStartPractice(
                            PracticeLaunch(
                                bankId = bankId,
                                chapters = listOfNotNull(open.chapter.takeIf { it.isNotBlank() }),
                                onlyFavorite = true
                            )
                        )
                    }
                )
            }
        }
    }
}

/**
 * 单道收藏题的只读详情：题干、全部选项（标出正确答案）、解析。
 *
 * 与错题本的详情同一形态；不套练习页的 QuestionCard —— 那个要 PracticeSession
 * 才能判分，而这里没有任何作答状态。
 */
@Composable
private fun FavoriteQuestionViewer(
    question: ReviewQuestion,
    position: Int,
    total: Int,
    hasPrevious: Boolean,
    hasNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    onPracticeThis: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val listState = rememberLazyListState()
    LaunchedEffect(question.compositeKey) {
        listState.scrollToItem(0)
    }
    GlassPageScaffold(
        title = "收藏详情",
        subtitle = question.chapter.ifBlank { null },
        onBack = onClose,
        bottomBar = {
            FavoriteNavigationBar(
                position = position,
                total = total,
                hasPrevious = hasPrevious,
                hasNext = hasNext,
                onPrevious = onPrevious,
                onNext = onNext
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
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
                    Text(
                        text = question.typeShortLabel() + " · 正确答案 ${question.answer}",
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = scheme.primary
                    )
                }
            }

            if (question.options.isNotEmpty()) {
                item {
                    Card {
                        Text(
                            text = "选项",
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onSurfaceVariant
                        )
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
                    }
                }
            }

            if (question.explanation.isNotBlank()) {
                item {
                    Card {
                        Text(
                            text = "解析",
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onSurfaceVariant
                        )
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
                    text = "练习这一章收藏题",
                    enabled = true,
                    onClick = onPracticeThis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/** 收藏详情固定的翻题栏；翻页范围与列表当前的章节筛选一致。 */
@Composable
private fun FavoriteNavigationBar(
    position: Int,
    total: Int,
    hasPrevious: Boolean,
    hasNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .background(scheme.surface.copy(alpha = 0.58f), RoundedCornerShape(24.dp))
            .border(1.dp, scheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SecondaryAction(
            text = "上一题",
            enabled = hasPrevious,
            onClick = onPrevious,
            height = ConfirmButtonHeight,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "$position / $total",
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(54.dp)
        )
        SecondaryAction(
            text = "下一题",
            enabled = hasNext,
            onClick = onNext,
            height = ConfirmButtonHeight,
            modifier = Modifier.weight(1f)
        )
    }
}

/**
 * 一条收藏题。点一下看原题 —— 列表只给题干和"正确答案 A"，选项内容与解析看不到。
 * （取消收藏仍留在答题页的星星上，理由见文件头注释。）
 */
@Composable
private fun FavoriteRow(question: ReviewQuestion, onClick: () -> Unit) {
    Card(onClick = onClick) {
        Text(
            text = question.stem,
            fontSize = 15.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "${question.typeShortLabel()} · 正确答案 ${question.answer}",
            fontSize = 13.sp,
            lineHeight = 18.sp,
            color = MaterialTheme.colorScheme.primary
        )
        if (question.chapter.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = question.chapter,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
