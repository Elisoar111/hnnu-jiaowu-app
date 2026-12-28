package com.hnnujw.course.review

import com.hnnujw.course.review.ui.shouldShowFillBlanksReview
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 背题 / 考试中途不能进入逐空对错明细，否则多空填空会默认显示红色错误。 */
class FillBlanksReviewVisibilityTest {

    @Test
    fun `背题模式未判分时不显示逐空对错`() {
        // 背题模式下 PracticeSession.isJudged 恒为 false（用户从未作答）。
        assertFalse(shouldShowFillBlanksReview(judged = false, hideVerdict = false))
    }

    @Test
    fun `考试中途隐藏判定时不显示逐空对错`() {
        assertFalse(shouldShowFillBlanksReview(judged = true, hideVerdict = true))
    }

    @Test
    fun `普通练习判分后显示逐空对错`() {
        assertTrue(shouldShowFillBlanksReview(judged = true, hideVerdict = false))
    }
}
