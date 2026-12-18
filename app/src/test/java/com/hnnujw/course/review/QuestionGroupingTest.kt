package com.hnnujw.course.review

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuestionGroupingTest {

    private fun ids(chapter: String, from: Int, to: Int) = (from..to).map { chapter to it.toString() }

    @Test
    fun `每50题一组_整除与余数`() {
        val g = buildQuestionGroups(ids("单项选择题", 1, 101))
        assertEquals(1, g.size)
        val list = g["单项选择题"]!!
        assertEquals(listOf(50, 50, 1), list.map { it.count })
        assertEquals(1, list[0].start); assertEquals(50, list[0].end)
        assertEquals(51, list[1].start); assertEquals(100, list[1].end)
        assertEquals(101, list[2].start); assertEquals(101, list[2].end)
        assertEquals("第 1–50 题", list[0].label)
        assertEquals("第 101 题", list[2].label)
    }

    @Test
    fun `不超过50题只有一组`() {
        val g = buildQuestionGroups(ids("判断题", 1, 30))
        assertEquals(1, g["判断题"]!!.size)
        assertEquals(30, g["判断题"]!![0].count)
    }

    @Test
    fun `选择与计数`() {
        val g = buildQuestionGroups(ids("单项选择题", 1, 101) + ids("填空题", 1, 30))
        val keys = setOf(g["单项选择题"]!![0].key, g["单项选择题"]!![2].key)
        assertEquals(51, selectedGroupQuestionCount(g, keys))
        assertEquals(51, selectedGroupQuestionIds(g, keys).size)
        assertEquals("已选 2 组", groupSelectionLabel(g, keys))
        assertEquals("全部章节", groupSelectionLabel(g, emptySet()))
    }

    @Test
    fun `Java题库实际分组_50一组`() {
        val path = java.io.File("src/main/assets/review/java_programming_tutorial.json")
        val f = if (path.isFile) path else java.io.File("app/src/main/assets/review/java_programming_tutorial.json")
        val bank = parseJsonBank(f.readText(Charsets.UTF_8))
        // 用 JSON 里的顺序（等同 DB rowid 的导入顺序）作为 chapter→qid 原顺序
        val g = buildQuestionGroups(bank.questions.map { it.chapter to it.id })
        assertEquals(listOf(50, 50, 50, 50, 26), g["单项选择题"]!!.map { it.count })
        assertEquals(listOf(50, 18), g["判断题"]!!.map { it.count })
        assertEquals(listOf(50, 50, 40), g["填空题"]!!.map { it.count })
        assertTrue(g["单项选择题"]!!.first().qids.first() == "1")
    }
}
