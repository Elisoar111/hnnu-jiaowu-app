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
        selected.addAll(stableShuffle(bucket, seed, quota.chapter).take(quota.count))
    }
    return selected
}

/**
 * 稳定洗牌：只依赖种子与题目标识，不依赖 HashSet 的遍历顺序或 JVM 的随机实现。
 * 用 FNV-1a 做 64 位散列，碰撞时再按 bankId/qid 兜底，避免同一套卷出现不稳定排序。
 */
private fun stableShuffle(
    questions: List<ReviewQuestion>,
    seed: Long,
    salt: String
): List<ReviewQuestion> = questions.sortedWith(
    compareBy<ReviewQuestion> {
        stableHash("$seed\u001F$salt\u001F${it.bankId}::${it.id}")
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
