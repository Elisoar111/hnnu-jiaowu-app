package com.hnnujw.course.review

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 多空填空拆分、作答完整性与逐空判分的单元测试。 */
class FillBlankJudgeTest {

    private fun fill(stem: String, answer: String, id: String = "f1") = ReviewQuestion(
        id = id,
        type = ReviewQuestion.TYPE_FILL,
        stem = stem,
        options = emptyList(),
        answer = answer,
        chapter = "章",
        bankId = "b1"
    )

    @Test
    fun `题干下划线数量决定空数`() {
        assertEquals(2, countFillBlanks("对象具有____和____两个特征。"))
        assertEquals(3, countFillBlanks("A____B＿＿C___"))
        assertEquals(1, countFillBlanks("只有____一个空"))
        assertEquals(0, countFillBlanks("没有任何下划线"))
        assertEquals(1, fill("没有下划线", "x").blankCount())
        assertEquals(2, fill("____和____", "甲、乙").blankCount())
        assertTrue(fill("____和____", "甲、乙").isMultiBlank())
        assertFalse(fill("____", "甲").isMultiBlank())
    }

    @Test
    fun `标准答案按顿号逗号分号竖线拆分`() {
        assertEquals(listOf("属性", "行为"), splitFillAnswers("属性、行为", 2))
        assertEquals(listOf("属性", "行为"), splitFillAnswers("属性，行为", 2))
        assertEquals(listOf("属性", "行为"), splitFillAnswers("属性；行为", 2))
        assertEquals(listOf("属性", "行为"), splitFillAnswers("属性|行为", 2))
        // 括号里的逗号不拆
        assertEquals(listOf("max(int a, int b)", "返回值"), splitFillAnswers("max(int a, int b)、返回值", 2))
        // 数量对不上时不强拆
        assertTrue(splitFillAnswers("甲、乙、丙", 2).isEmpty())
        assertTrue(splitFillAnswers("单个答案", 2).isEmpty())
    }

    @Test
    fun `多空逐空判分`() {
        val q = fill("对象具有____和____两个特征。", "属性、行为")
        assertTrue(judgeFillBlanks(q, encodeFillBlanks(listOf("属性", "行为"))))
        assertTrue(judgeFillBlanks(q, encodeFillBlanks(listOf(" 属性 ", "行为"))))
        assertFalse(judgeFillBlanks(q, encodeFillBlanks(listOf("行为", "属性"))))
        assertFalse(judgeFillBlanks(q, encodeFillBlanks(listOf("属性", ""))))
        assertFalse(judgeFillBlanks(q, encodeFillBlanks(listOf("属性", "行动"))))
        // 少一个空的旧数据按未填完处理
        assertFalse(judgeFillBlanks(q, "属性"))
    }

    @Test
    fun `每空答案支持括号备选`() {
        val q = fill("Java 创建对象要经历____和____两个步骤。", "声明、实例化（创建）")
        assertTrue(judgeFillBlanks(q, encodeFillBlanks(listOf("声明", "实例化"))))
        assertTrue(judgeFillBlanks(q, encodeFillBlanks(listOf("声明", "创建"))))
        assertFalse(judgeFillBlanks(q, encodeFillBlanks(listOf("声明", "初始化"))))
    }

    @Test
    fun `标准答案拆不出恰好空数时整条兜底比对`() {
        val q = fill("____和____", "属性行为")
        val expected = q.expectedFillBlanks()
        assertEquals(1, expected.size)
        assertTrue(judgeFillBlanks(q, encodeFillBlanks(listOf("属性", "行为"))))
        assertFalse(judgeFillBlanks(q, encodeFillBlanks(listOf("属性", "行动"))))
    }

    @Test
    fun `作答完整性判断`() {
        val multi = fill("____和____", "甲、乙")
        assertFalse(multi.isAnswerComplete(""))
        assertFalse(multi.isAnswerComplete(encodeFillBlanks(listOf("甲", ""))))
        assertFalse(multi.isAnswerComplete(encodeFillBlanks(listOf("甲", " "))))
        assertTrue(multi.isAnswerComplete(encodeFillBlanks(listOf("甲", "乙"))))
        val single = fill("____", "甲")
        assertFalse(single.isAnswerComplete("  "))
        assertTrue(single.isAnswerComplete("甲"))
    }

    @Test
    fun `每空作答解码补齐空数`() {
        val multi = fill("____和____", "甲、乙")
        assertEquals(listOf("甲", "乙"), multi.decodeUserFillBlanks(encodeFillBlanks(listOf("甲", "乙"))))
        assertEquals(listOf("甲", ""), multi.decodeUserFillBlanks("甲"))
        assertEquals(listOf("", ""), multi.decodeUserFillBlanks(""))
        val single = fill("____", "甲")
        assertEquals(listOf("甲"), single.decodeUserFillBlanks("甲"))
    }

    @Test
    fun `展示文案逐空标号`() {
        val q = fill("对象具有____和____两个特征。", "属性、行为")
        assertEquals("第1空：属性；第2空：行为", displayExpectedFillAnswer(q))
        assertEquals(
            "第1空：属性；第2空：（未填写）",
            displayFillAnswer(q, encodeFillBlanks(listOf("属性", "")))
        )
        val single = fill("____", "甲")
        assertEquals("甲", displayExpectedFillAnswer(single))
        assertEquals("甲", displayFillAnswer(single, "甲"))
    }
}
