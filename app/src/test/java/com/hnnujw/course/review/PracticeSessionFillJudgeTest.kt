package com.hnnujw.course.review

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 多空填空会话状态与 AI 判题覆写的单元测试。 */
class PracticeSessionFillJudgeTest {

    private fun multi() = ReviewQuestion(
        id = "f1",
        type = ReviewQuestion.TYPE_FILL,
        stem = "对象具有____和____两个特征。",
        options = emptyList(),
        answer = "属性、行为",
        chapter = "章",
        bankId = "b1"
    )

    @Test
    fun `逐空填写写入同一份作答`() {
        val session = PracticeSession(listOf(multi()))
        val q = session.questions[0]
        assertTrue(session.setFillBlankAnswer(q, 0, "属性"))
        assertEquals(listOf("属性", ""), session.fillAnswerTexts(q))
        assertFalse(session.isAnswerComplete(q))
        assertTrue(session.setFillBlankAnswer(q, 1, "行为"))
        assertEquals(listOf("属性", "行为"), session.fillAnswerTexts(q))
        assertTrue(session.isAnswerComplete(q))
        assertTrue(session.judge(q))
        assertEquals(1, session.judgedCount)
        assertEquals(1f, session.accuracy, 0f)
    }

    @Test
    fun `全空时从作答表移除`() {
        val session = PracticeSession(listOf(multi()))
        val q = session.questions[0]
        session.setFillBlankAnswer(q, 0, "属性")
        assertEquals(1, session.answeredCount)
        session.setFillBlankAnswer(q, 0, "")
        assertEquals("", session.answerOf(q))
        assertEquals(0, session.answeredCount)
    }

    @Test
    fun `AI 判对覆盖精确比对错误`() {
        val session = PracticeSession(listOf(multi()))
        val q = session.questions[0]
        session.setFillBlankAnswer(q, 0, "对象")
        session.setFillBlankAnswer(q, 1, "实例")
        assertFalse(judgeAnswer(q, session.answerOf(q)))
        assertTrue(session.judge(q, aiVerdictCorrect = true))
        assertTrue(session.isCorrect(q))
        assertEquals(1, session.judgedCount)
        assertEquals(1f, session.accuracy, 0f)
    }

    @Test
    fun `AI 判错时按错题处理`() {
        val session = PracticeSession(listOf(multi()))
        val q = session.questions[0]
        session.setFillBlankAnswer(q, 0, "属性")
        session.setFillBlankAnswer(q, 1, "行动")
        assertFalse(session.judge(q, aiVerdictCorrect = false))
        assertFalse(session.isCorrect(q))
        assertEquals(1, session.judgedCount)
        assertEquals(0f, session.accuracy, 0f)
    }

    @Test
    fun `再想一下会撤销 AI 判对标记`() {
        val session = PracticeSession(listOf(multi()))
        val q = session.questions[0]
        session.setFillBlankAnswer(q, 0, "对象")
        session.setFillBlankAnswer(q, 1, "实例")
        session.judge(q, aiVerdictCorrect = true)
        assertEquals(1f, session.accuracy, 0f)
        session.unjudge(q)
        assertEquals(0, session.judgedCount)
        assertEquals(0f, session.accuracy, 0f)
        assertFalse(session.isCorrect(q))
        assertFalse(session.judge(q))
    }

    @Test
    fun `未填完的空判分按错题记录`() {
        val session = PracticeSession(listOf(multi()))
        val q = session.questions[0]
        session.setFillBlankAnswer(q, 0, "属性")
        assertFalse(session.judge(q))
        assertTrue(session.isJudged(q))
        assertEquals(1, session.judgedCount)
        assertEquals(0f, session.accuracy, 0f)
    }

    @Test
    fun `快照恢复保留多空作答与 AI 判对`() {
        val source = PracticeSession(listOf(multi()))
        val q = source.questions[0]
        source.setFillBlankAnswer(q, 0, "对象")
        source.setFillBlankAnswer(q, 1, "实例")
        source.judge(q, aiVerdictCorrect = true)
        val raw = source.exportState()

        val restored = PracticeSession(listOf(multi()))
        restored.restoreState(raw)
        val rq = restored.questions[0]
        assertEquals(listOf("对象", "实例"), restored.fillAnswerTexts(rq))
        assertTrue(restored.isJudged(rq))
        assertTrue(restored.isCorrect(rq))
        assertEquals(1f, restored.accuracy, 0f)
    }
}
