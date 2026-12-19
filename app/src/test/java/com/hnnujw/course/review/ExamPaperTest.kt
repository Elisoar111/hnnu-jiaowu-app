package com.hnnujw.course.review

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExamPaperTest {

    private fun question(
        chapter: String,
        id: String,
        type: String = ReviewQuestion.TYPE_SINGLE
    ) = ReviewQuestion(
        id = id,
        type = type,
        stem = "题干$id",
        options = if (type == ReviewQuestion.TYPE_FILL) emptyList() else listOf("A项", "B项", "C项", "D项"),
        answer = if (type == ReviewQuestion.TYPE_FILL) "答案" else "A",
        chapter = chapter,
        explanation = "",
        bankId = "bank"
    )

    @Test
    fun `推荐卷按题池比例分配且不超过题池`() {
        val quotas = defaultExamQuotas(
            listOf("单项选择题" to 226, "判断题" to 68, "填空题" to 140),
            targetTotal = 20
        )

        assertEquals(20, examQuotaTotal(quotas))
        assertEquals(listOf("单项选择题", "判断题", "填空题"), quotas.map { it.chapter })
        assertEquals(listOf(10, 3, 7), quotas.map { it.count })
    }

    @Test
    fun `题池不足目标题数时全部纳入`() {
        val quotas = defaultExamQuotas(
            listOf("单项选择题" to 5, "填空题" to 2),
            targetTotal = 20
        )

        assertEquals(listOf(ExamQuota("单项选择题", 5), ExamQuota("填空题", 2)), quotas)
    }

    @Test
    fun `按题型抽取指定数量并排除未配置题型`() {
        val pool = listOf(
            question("单项选择题", "s1"),
            question("单项选择题", "s2"),
            question("单项选择题", "s3"),
            question("单项选择题", "s4"),
            question("填空题", "f1", ReviewQuestion.TYPE_FILL),
            question("填空题", "f2", ReviewQuestion.TYPE_FILL),
            question("填空题", "f3", ReviewQuestion.TYPE_FILL)
        )
        val paper = buildExamPaper(
            pool = pool,
            quotas = listOf(ExamQuota("单选题", 0), ExamQuota("单项选择题", 2), ExamQuota("填空题", 1)),
            seed = 42L
        )

        assertEquals(3, paper.size)
        assertEquals(2, paper.count { it.chapter == "单项选择题" })
        assertEquals(1, paper.count { it.chapter == "填空题" })
        assertEquals(paper.size, paper.map { it.bankId to it.id }.toSet().size)
    }

    @Test
    fun `同一种子恢复同一套试卷且新种子重新抽题`() {
        val pool = (1..30).map { question("单项选择题", it.toString()) }
        val quotas = listOf(ExamQuota("单项选择题", 10))

        val first = buildExamPaper(pool, quotas, seed = 100L)
        val restored = buildExamPaper(pool, quotas, seed = 100L)
        val next = buildExamPaper(pool, quotas, seed = 101L)

        assertEquals(first.map { it.id }, restored.map { it.id })
        assertNotEquals(first.map { it.id }, next.map { it.id })
    }

    @Test
    fun `随机抽题不会按题号连续成块`() {
        val pool = (1..120).map { question("单项选择题", it.toString()) }
        val quotas = listOf(ExamQuota("单项选择题", 10))

        for (seed in 1L..20L) {
            val selected = buildExamPaper(pool, quotas, seed).map { it.id.toInt() }.sorted()
            var run = 1
            var longestRun = 1
            for (index in 1 until selected.size) {
                run = if (selected[index] == selected[index - 1] + 1) run + 1 else 1
                longestRun = maxOf(longestRun, run)
            }
            assertEquals("seed=$seed 出现连续题号：$selected", 1, longestRun)
        }
    }

    @Test
    fun `整卷顺序会混合不同题型`() {
        val pool = (1..20).map { question("单项选择题", "s$it") } +
            (1..20).map { question("填空题", "f$it", ReviewQuestion.TYPE_FILL) }
        val paper = buildExamPaper(
            pool = pool,
            quotas = listOf(ExamQuota("单项选择题", 10), ExamQuota("填空题", 10)),
            seed = 42L
        )

        assertTrue(paper.map { it.chapter }.zipWithNext().any { (left, right) -> left != right })
    }

    @Test
    fun `没有题型配额时兼容单一题数上限`() {
        val pool = (1..12).map { question("第一章", it.toString()) }
        val paper = buildExamPaper(pool, emptyList(), seed = 7L, fallbackLimit = 5)

        assertEquals(5, paper.size)
        assertEquals(5, paper.map { it.id }.toSet().size)
        assertTrue(paper.all { it.chapter == "第一章" })
    }
}
