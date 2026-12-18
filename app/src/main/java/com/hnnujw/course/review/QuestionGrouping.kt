package com.hnnujw.course.review

/** 「题型 → 每 50 题一组」的章节分组（纯逻辑，可单测）。 */
const val QUESTION_GROUP_SIZE = 50

/** 一个分组：某题型内按原始顺序的第 [start]..[end] 题（1-based，闭区间）。 */
data class QuestionGroup(
    val chapter: String,
    val index: Int,
    val start: Int,
    val end: Int,
    val qids: List<String>
) {
    val count: Int get() = qids.size
    val key: String get() = "$chapter|$index"
    val label: String get() = if (start == end) "第 $start 题" else "第 $start–$end 题"
}

/** 把「章节→qid（原顺序）」切成每 [perGroup] 题一组。 */
fun buildQuestionGroups(
    chapterQuestionIds: List<Pair<String, String>>,
    perGroup: Int = QUESTION_GROUP_SIZE
): Map<String, List<QuestionGroup>> {
    if (perGroup <= 0) return emptyMap()
    val byChapter = LinkedHashMap<String, MutableList<String>>()
    for ((chapter, qid) in chapterQuestionIds) {
        byChapter.getOrPut(chapter) { ArrayList() }.add(qid)
    }
    return byChapter.mapValues { (chapter, ids) ->
        ids.chunked(perGroup).mapIndexed { i, chunk ->
            QuestionGroup(chapter, i, i * perGroup + 1, i * perGroup + chunk.size, chunk)
        }
    }
}

/** 已选分组展开的 qid 列表（按组出现顺序、去重）。空 = 不按 qid 过滤。 */
fun selectedGroupQuestionIds(groups: Map<String, List<QuestionGroup>>, selectedKeys: Set<String>): List<String> {
    val out = LinkedHashSet<String>()
    groups.values.forEach { list -> list.forEach { if (it.key in selectedKeys) out.addAll(it.qids) } }
    return out.toList()
}

fun selectedGroupQuestionCount(groups: Map<String, List<QuestionGroup>>, selectedKeys: Set<String>): Int =
    groups.values.sumOf { list -> list.filter { it.key in selectedKeys }.sumOf { it.qids.size } }

/** 汇总文案：空选/全选 → 全部章节；恰好选完一个题型 → 题型名；否则 已选 N 组。 */
fun groupSelectionLabel(groups: Map<String, List<QuestionGroup>>, selectedKeys: Set<String>): String {
    if (selectedKeys.isEmpty()) return "全部章节"
    val all = groups.values.flatten()
    if (all.isNotEmpty() && selectedKeys.containsAll(all.map { it.key })) return "全部章节"
    val byChapter = all.filter { it.key in selectedKeys }.groupBy { it.chapter }
    if (byChapter.size == 1) {
        val chapter = byChapter.keys.first()
        if (byChapter[chapter]!!.size == groups[chapter]?.size) return chapter
    }
    return "已选 ${selectedKeys.size} 组"
}
