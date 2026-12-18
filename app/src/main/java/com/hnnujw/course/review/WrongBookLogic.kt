package com.hnnujw.course.review

/**
 * 错题本列表的筛选 / 排序 / 汇总。**纯函数，不碰 Android 与 Compose**，可直接单测。
 *
 * 为什么抽出来：这三个动作的判据一旦写进 Composable，就只能靠上真机一个个点着看
 * （"筛到「未掌握」时到底该不该包含已掌握的题""到期数算不算已掌握的题"）。
 * 抽出来之后，边界由 `WrongBookLogicTest` 逐条钉死。
 *
 * 三条口径（刻意写死，别在界面里另立一套）：
 *  1. 筛选**只认 [WrongStatusFilter.accepts]**，界面不自己判 `mastered`；
 *  2. 排序**不依赖枚举声明顺序** —— 「按掌握状态」用 [wrongStatusOrder] 显式排序键；
 *  3. 「到期」判据复用 [isDue]（`dueAt <= 0` 恒为到期），与「今日待复习」入口同一套。
 */

/**
 * 错题本里出现过错题的章节及其题数，按章节自然序排列（复用 [sortChaptersWithCount]）。
 *
 * 空章节名的题归到「未分章」一组传给界面，避免出现一个点不动的空芯片。
 */
fun wrongChapterCounts(
    entries: List<ReviewDatabase.WrongBookEntry>
): List<Pair<String, Int>> {
    val counts = LinkedHashMap<String, Int>()
    for (entry in entries) {
        val name = entry.question.chapter.ifBlank { UNCHAPTERED_LABEL }
        counts[name] = (counts[name] ?: 0) + 1
    }
    return sortChaptersWithCount(counts.map { it.key to it.value })
}

/** 空章节名的错题在筛选里显示成这一档（它不是真的「未分章」章节，只是缺字段）。 */
const val UNCHAPTERED_LABEL = "未分章"

/**
 * 按章节筛选错题。
 *
 * [chapters] 为空 = 全部章节（与 [PracticeLaunch.chapters] 的空集语义一致，
 * 也和题库详情页的章节多选同一套口径）—— 用户在错题本里不勾章节时就该看到全部，
 * 而不是看到空列表。
 */
fun filterWrongByChapter(
    entries: List<ReviewDatabase.WrongBookEntry>,
    chapters: Set<String>
): List<ReviewDatabase.WrongBookEntry> {
    if (chapters.isEmpty()) return entries
    return entries.filter {
        val name = it.question.chapter.ifBlank { UNCHAPTERED_LABEL }
        name in chapters
    }
}

/**
 * 按关键词搜索错题：匹配题干、章节、选项与答案，忽略大小写与首尾空白。
 *
 * 与「题库管理」页的搜索口径保持一致（那边搜题干 / 章节 / 答案）；错题本里
 * 选项内容也直接展示在详情里，一并纳入可以减少"我记得选项里有这个词"却搜不到的情况。
 */
fun filterWrongByQuery(
    entries: List<ReviewDatabase.WrongBookEntry>,
    query: String
): List<ReviewDatabase.WrongBookEntry> {
    val needle = query.trim()
    if (needle.isEmpty()) return entries
    return entries.filter { entry ->
        val q = entry.question
        q.stem.contains(needle, ignoreCase = true) ||
            q.chapter.contains(needle, ignoreCase = true) ||
            q.answer.contains(needle, ignoreCase = true) ||
            q.options.any { it.contains(needle, ignoreCase = true) }
    }
}

/**
 * 收藏题里出现过的章节及其题数，按章节自然序排列。
 *
 * 与 [wrongChapterCounts] 同一套口径（空章节归入 [UNCHAPTERED_LABEL]），
 * 只是输入是收藏题本身 —— 收藏没有掌握度，所以这里不需要 WrongBookEntry。
 */
fun favoriteChapterCounts(questions: List<ReviewQuestion>): List<Pair<String, Int>> {
    val counts = LinkedHashMap<String, Int>()
    for (q in questions) {
        val name = q.chapter.ifBlank { UNCHAPTERED_LABEL }
        counts[name] = (counts[name] ?: 0) + 1
    }
    return sortChaptersWithCount(counts.map { it.key to it.value })
}

/** 按章节筛选收藏题；[chapters] 为空 = 全部章节。 */
fun filterFavoriteByChapter(
    questions: List<ReviewQuestion>,
    chapters: Set<String>
): List<ReviewQuestion> {
    if (chapters.isEmpty()) return questions
    return questions.filter { it.chapter.ifBlank { UNCHAPTERED_LABEL } in chapters }
}

/** 按状态筛选。 */
fun filterWrongEntries(
    entries: List<ReviewDatabase.WrongBookEntry>,
    filter: WrongStatusFilter
): List<ReviewDatabase.WrongBookEntry> = entries.filter { filter.accepts(it.status) }

/**
 * 各筛选档在当前范围内的题数，供筛选芯片直接显示数量。
 *
 * 「待复习」与「全部」等档位的数字必须和 [filterWrongEntries] 的实际结果一致，
 * 所以这里复用同一套 [WrongStatusFilter.accepts] 判据，不在界面里另算。
 */
fun wrongFilterCounts(
    entries: List<ReviewDatabase.WrongBookEntry>
): Map<WrongStatusFilter, Int> =
    WrongStatusFilter.entries.associateWith { filter ->
        entries.count { filter.accepts(it.status) }
    }

/**
 * 按口径排序。同键时用「错误更多 → 最近答错」兜底，保证顺序稳定 ——
 * 否则同一批数据每次进页面顺序都可能变，用户会以为列表在乱跳。
 */
fun sortWrongEntries(
    entries: List<ReviewDatabase.WrongBookEntry>,
    sort: WrongSort
): List<ReviewDatabase.WrongBookEntry> = when (sort) {
    WrongSort.LastWrong -> entries.sortedWith(
        compareByDescending<ReviewDatabase.WrongBookEntry> { it.lastWrongAt }
            .thenByDescending { it.wrongCount }
    )
    WrongSort.WrongCount -> entries.sortedWith(
        compareByDescending<ReviewDatabase.WrongBookEntry> { it.wrongCount }
            .thenByDescending { it.lastWrongAt }
    )
    WrongSort.Status -> entries.sortedWith(
        compareBy<ReviewDatabase.WrongBookEntry> { wrongStatusOrder(it.status) }
            .thenByDescending { it.wrongCount }
            .thenByDescending { it.lastWrongAt }
    )
    WrongSort.Chapter -> entries.sortedWith(
        // 空章节排在最后；同章节内按错误次数与最近答错兜底，顺序稳定。
        compareBy<ReviewDatabase.WrongBookEntry> { it.question.chapter.isBlank() }
            .thenBy { chapterSortKey(it.question.chapter.ifBlank { UNCHAPTERED_LABEL }) }
            .thenByDescending { it.wrongCount }
            .thenByDescending { it.lastWrongAt }
    )
}

/** 错题本的汇总口径（给页头一行字用）。 */
data class WrongBookSummary(
    /** 全部在册错题数（含已掌握）。 */
    val total: Int,
    /** 还没掌握的题数（= 从前的「待复习」口径）。 */
    val active: Int,
    /** 未掌握**且**已到期的题数（= 「今日待复习」）。 */
    val due: Int,
    /** 已掌握的题数。 */
    val mastered: Int
)

/**
 * 汇总。已掌握的题**不计入** [WrongBookSummary.due] —— 到期队列只服务未掌握的题，
 * 与 [ReviewDatabase.dueWrongQuestions] 的 SQL 条件保持一致（那里也带 `mastered = 0`）。
 */
fun summarizeWrongBook(
    entries: List<ReviewDatabase.WrongBookEntry>,
    now: Long = System.currentTimeMillis()
): WrongBookSummary {
    var active = 0
    var due = 0
    var mastered = 0
    for (e in entries) {
        if (e.status == WrongStatus.Mastered) {
            mastered++
        } else {
            active++
            if (isDue(e.dueAt, now)) due++
        }
    }
    return WrongBookSummary(total = entries.size, active = active, due = due, mastered = mastered)
}

/**
 * 到期状态的展示文案。
 *
 * 刻意把「从未排期」和「已到期」说成同一件事（都是"现在就能复习"）—— 老数据
 * `due_at = 0` 在判据上就等价于立即到期，文案上分成两句只会让人以为有区别。
 */
fun dueLabel(dueAtMillis: Long, now: Long = System.currentTimeMillis()): String {
    if (isDue(dueAtMillis, now)) return "现在可复习"
    val days = ((dueAtMillis - now) / (24L * 60L * 60L * 1000L)).coerceAtLeast(1L)
    return "${days} 天后复习"
}
