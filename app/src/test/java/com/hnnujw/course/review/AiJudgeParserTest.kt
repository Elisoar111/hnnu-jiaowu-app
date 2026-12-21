package com.hnnujw.course.review

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiJudgeParserTest {

    @Test
    fun `解析标准 JSON 结论`() {
        val verdict = AiJudgeParser.parse(
            """{"correct": true, "score": 100, "reason": "与参考答案一致", "blanks": [{"correct": true, "reason": "正确"}]}"""
        )
        assertNotNull(verdict)
        assertTrue(verdict!!.correct)
        assertEquals(100, verdict.score)
        assertEquals("与参考答案一致", verdict.reason)
        assertEquals(1, verdict.blanks.size)
        assertEquals(true, verdict.blanks[0].correct)
        assertEquals("正确", verdict.blanks[0].reason)
    }

    @Test
    fun `解析代码块包裹的 JSON`() {
        val verdict = AiJudgeParser.parse(
            "以下是判题结果：\n```json\n{\"correct\": false, \"score\": 40, \"reason\": \"第二空错误\"}\n```\n"
        )
        assertNotNull(verdict)
        assertFalse(verdict!!.correct)
        assertEquals(40, verdict.score)
        assertEquals("第二空错误", verdict.reason)
    }

    @Test
    fun `没有总判定时按逐空全部正确计算`() {
        val ok = AiJudgeParser.parse(
            """{"blanks": [{"correct": true}, {"correct": true, "reason": "ok"}]}"""
        )
        assertNotNull(ok)
        assertTrue(ok!!.correct)

        val bad = AiJudgeParser.parse(
            """{"blanks": [{"correct": true}, {"correct": false, "reason": "错了"}]}"""
        )
        assertNotNull(bad)
        assertFalse(bad!!.correct)
    }

    @Test
    fun `支持中文字段与别名字段`() {
        val verdict = AiJudgeParser.parse("""{"正确": "是", "得分": "90", "理由": "语义接近"}""")
        assertNotNull(verdict)
        assertTrue(verdict!!.correct)
        assertEquals(90, verdict.score)
        assertEquals("语义接近", verdict.reason)
    }

    @Test
    fun `非 JSON 输出用正则兜底`() {
        val verdict = AiJudgeParser.parse("correct: false，因为第二空写错了")
        assertNotNull(verdict)
        assertFalse(verdict!!.correct)
        assertTrue(verdict.reason.contains("第二空写错了"))
    }

    @Test
    fun `无法解析时返回 null`() {
        assertNull(AiJudgeParser.parse(""))
        assertNull(AiJudgeParser.parse("我觉得这个答案还可以"))
        assertNull(AiJudgeParser.parse("""{"score": 80}"""))
    }

    @Test
    fun `得分越界时收敛到 0 到 100`() {
        assertEquals(100, AiJudgeParser.parse("""{"correct": true, "score": 150}""")!!.score)
        assertEquals(0, AiJudgeParser.parse("""{"correct": false, "score": -10}""")!!.score)
    }
}
