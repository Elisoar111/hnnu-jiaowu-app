package com.hnnujw.course.review.ui

import com.hnnujw.course.review.ReviewDatabase
import com.hnnujw.course.review.ReviewQuestion
import org.junit.Assert.assertTrue
import org.junit.Test

class WrongBookExportTest {

    private val fixedTime = 1_767_225_600_000L // 2026-01-01 08:00:00 +08:00 附近，只断言格式

    private fun entry(
        id: String,
        stem: String = "题干 $id",
        options: List<String> = listOf("甲", "乙"),
        answer: String = "A",
        explanation: String = "解析 $id"
    ) = ReviewDatabase.WrongBookEntry(
        question = ReviewQuestion(
            id = id,
            type = ReviewQuestion.TYPE_SINGLE,
            stem = stem,
            options = options,
            answer = answer,
            chapter = "第一章",
            explanation = explanation,
            bankId = "bank-1"
        ),
        wrongCount = 2,
        mastered = false,
        streak = 1,
        dueAt = 0L,
        lastWrongAt = 123L
    )

    @Test
    fun `导出文件名包含错题本前缀与 txt 后缀`() {
        val name = wrongBookExportFileName("Java 程序设计/教程", fixedTime)
        assertTrue(name.startsWith("错题本-Java_程序设计_教程-"))
        assertTrue(name.endsWith(".txt"))
    }

    @Test
    fun `空题库名使用默认名称且非法字符被替换`() {
        val name = wrongBookExportFileName("   ", fixedTime)
        assertTrue(name.startsWith("错题本-全部题库-"))
        assertTrue(name.endsWith(".txt"))
        val sanitized = wrongBookExportFileName("""a\b/c:d*e?f"g<h>i|j""", fixedTime)
        assertTrue(sanitized.contains("a_b_c_d_e_f_g_h_i_j"))
    }

    @Test
    fun `导出文本包含题号选项答案解析与统计信息`() {
        val text = buildWrongBookExportText(
            "测试题库",
            listOf(
                entry("q1", stem = "第一道题", options = listOf("甲", "乙"), answer = "A", explanation = "这是解析"),
                entry("q2", stem = "第二道题", options = listOf("丙", "丁"), answer = "B", explanation = "")
            ),
            fixedTime
        )
        assertTrue(text.contains("错题本 · 测试题库"))
        assertTrue(text.contains("共 2 题"))
        assertTrue(text.contains("1. [第一章] 第一道题"))
        assertTrue(text.contains("A. 甲"))
        assertTrue(text.contains("B. 乙"))
        assertTrue(text.contains("正确答案：A"))
        assertTrue(text.contains("解析：这是解析"))
        assertTrue(text.contains("2. [第一章] 第二道题"))
        assertTrue(text.contains("错误 2 次"))
    }
}
