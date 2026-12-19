package com.hnnujw.course.review

import kotlin.math.floor
import kotlin.math.min

/**
 * 模拟考试中某个题型（题库数据里落在 chapter 字段）的抽题数量。
 *
 * 0 表示本次考试不抽这个题型；负数按 0 处理。
 */
data class ExamQuota(
    val chapter: String,
    val count: Int
)

/** 一套按题型配置好的模拟卷一共抽多少题。 */
fun examQuotaTotal(quotas: List<ExamQuota>): Int =
    quotas.sumOf { it.count.coerceAtLeast(0) }

/**
 * 给"尚未手动配置"的考试生成一份均衡的推荐卷。
 *
 * 默认目标 20 题，按各题型的题池大小比例分配，既保证小卷不会把某个大章节刷完，
 * 也不会在题型较多时让总题数突然膨胀。总题池不足 20 题时全部纳入。
 * 返回值保持传入题型的顺序，并过滤 0 题的空题型。
 */
fun defaultExamQuotas(
    available: List<Pair<String, Int>>,
    targetTotal: Int = 20
): List<ExamQuota> {
    val pools = available
        .map { (chapter, count) -> chapter to count.coerceAtLeast(0) }
        .filter { (chapter, count) -> chapter.isNotBlank() && count > 0 }
    val totalAvailable = pools.sumOf { it.second }
    if (pools.isEmpty() || totalAvailable <= 0 || targetTotal <= 0) return emptyList()

    val target = min(totalAvailable, targetTotal)
    val counts = IntArray(pools.size)
    val remainders = arrayOfNulls<Double>(pools.size)
    var allocated = 0
    pools.forEachIndexed { index, (_, pool) ->
        val exact = target.toDouble() * pool / totalAvailable
        val base = floor(exact).toInt().coerceAtMost(pool)
        counts[index] = base
        remainders[index] = exact - base
        allocated += base
    }
    // 最大余数法分配剩余名额；余数相同按题型出现顺序，结果稳定可测。
    val indices = pools.indices.sortedWith(
        compareByDescending<Int> { remainders[it] ?: 0.0 }.thenBy { it }
    )
    var cursor = 0
    while (allocated < target) {
        val index = indices[cursor % indices.size]
        if (counts[index] < pools[index].second) {
            counts[index]++
            allocated++
        }
        cursor++
        if (cursor > pools.size * (target + 1)) break
    }
    return pools.indices
        .filter { counts[it] > 0 }
        .map { ExamQuota(pools[it].first, counts[it]) }
}

/**
 * 从当前范围内的题池里按题型配额随机组卷。
 *
 * 同一种子在同一题池上得到同一套题，所以退出练习后的"继续上次练习"和进程被杀后的
 * 会话重建都能恢复原卷；换一个种子（每次新开考都换）就得到另一套试卷。
 *
 * 未配置任何题型配额时退回旧版"整卷随机抽 [fallbackLimit] 题"，`fallbackLimit <= 0`
 * 表示全量随机排序，保证直接构造的旧会话仍然可用。
 */
fun buildExamPaper(
    pool: List<ReviewQuestion>,
    quotas: List<ExamQuota>,
    seed: Long,
    fallbackLimit: Int = 0
): List<ReviewQuestion> {
    if (pool.isEmpty()) return emptyList()
    val cleanQuotas = quotas
        .filter { it.chapter.isNotBlank() && it.count > 0 }
        .distinctBy { it.chapter }
    if (cleanQuotas.isEmpty()) {
        val ordered = stableShuffle(pool, seed, "全部题型")
        return if (fallbackLimit > 0) ordered.take(fallbackLimit) else ordered
    }

    val byChapter = pool.groupBy { it.chapter }
    val selected = ArrayList<ReviewQuestion>()
    for (quota in cleanQuotas) {
        val bucket = byChapter[quota.chapter].orEmpty()
        selected.addAll(
            takeRandomQuestions(
                questions = bucket,
                count = quota.count,
                seed = seed,
                salt = quota.chapter
            )
        )
    }
    return stableShuffle(selected, seed, "整卷")
}

/**
 * 随机抽题并尽量避开相邻题号。题量不足时仍按随机顺序补齐，保证用户设置的配额有效。
 */
private fun takeRandomQuestions(
    questions: List<ReviewQuestion>,
    count: Int,
    seed: Long,
    salt: String
): List<ReviewQuestion> {
    val shuffled = stableShuffle(questions, seed, salt)
    if (count >= shuffled.size) return shuffled

    val chosen = ArrayList<ReviewQuestion>(count)
    val chosenNumbers = HashMap<String, MutableSet<Long>>()
    val skipped = ArrayList<ReviewQuestion>()
    for (question in shuffled) {
        if (chosen.size >= count) break
        val position = questionPosition(question.id)
        if (position == null) {
            chosen.add(question)
            continue
        }
        val numbers = chosenNumbers.getOrPut(position.prefix) { mutableSetOf() }
        val hasAdjacent = (position.number != 0L && position.number - 1 in numbers) ||
            (position.number != Long.MAX_VALUE && position.number + 1 in numbers)
        if (hasAdjacent) {
            skipped.add(question)
        } else {
            chosen.add(question)
            numbers.add(position.number)
        }
    }
    if (chosen.size < count) {
        chosen.addAll(skipped.take(count - chosen.size))
    }
    return chosen
}

private data class QuestionPosition(
    val prefix: String,
    val number: Long
)

private fun questionPosition(id: String): QuestionPosition? {
    var digitStart = id.length
    while (digitStart > 0 && id[digitStart - 1].isDigit()) {
        digitStart--
    }
    if (digitStart == id.length) return null
    val number = id.substring(digitStart).toLongOrNull() ?: return null
    return QuestionPosition(prefix = id.substring(0, digitStart), number = number)
}

/**
 * 稳定洗牌：只依赖种子与题目标识，不依赖 HashSet 的遍历顺序或 JVM 的随机实现。
 * 先对题目标识做 FNV-1a，再与种子混合并做 SplitMix64 终混合。旧版直接使用 FNV-1a
 * 结果排序，相邻题号的散列值不够分散，实际会出现连续题号成块被抽中的情况。
 * 碰撞时再按 bankId/qid 兜底，避免同一套卷出现不稳定排序。
 */
private fun stableShuffle(
    questions: List<ReviewQuestion>,
    seed: Long,
    salt: String
): List<ReviewQuestion> = questions.sortedWith(
    compareBy<ReviewQuestion> {
        mix64(stableHash("$salt\u001F${it.bankId}\u001F${it.id}") xor seed)
    }.thenBy { it.bankId }.thenBy { it.id }
)

private fun stableHash(text: String): Long {
    var hash = -3750763034362895579L
    for (char in text) {
        hash = hash xor char.code.toLong()
        hash *= 1099511628211L
    }
    return hash
}

private fun mix64(value: Long): Long {
    var mixed = value + -7046029254386353131L
    mixed = (mixed xor (mixed ushr 30)) * -4658895280553007687L
    mixed = (mixed xor (mixed ushr 27)) * -7723592293110705685L
    return mixed xor (mixed ushr 31)
}
