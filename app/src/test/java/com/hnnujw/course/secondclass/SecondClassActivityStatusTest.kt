package com.hnnujw.course.secondclass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 活动综合状态（[SecondClassActivityStatus]）的取表测试。
 *
 * 这张表是界面角标、报名按钮开关、已报名清单分组三处共用的唯一判据，
 * 任何一条判定漂移都会让用户看到「角标说已截止、按钮还能点」这种自相矛盾。
 */
class SecondClassActivityStatusTest {

    /** 约定为「现在」的时刻。 */
    private val now = 1_796_000_000_000L
    private val day = 86_400_000L

    private fun status(
        enrollState: SecondClassEnrollState,
        start: Long = now - day,
        end: Long = now + day,
        enrollStart: Long = 0L,
        enrollEnd: Long = 0L,
        full: Boolean = false,
        endedByServer: Boolean = false,
    ) = secondClassStatusOf(
        enrollState = enrollState,
        enrollStartTime = enrollStart,
        enrollEndTime = enrollEnd,
        startTime = start,
        endTime = end,
        full = full,
        endedByServer = endedByServer,
        now = now,
    )

    @Test
    fun approvedActivityFollowsItsTimeWindow() {
        assertEquals(SecondClassActivityStatus.WaitingStart, status(SecondClassEnrollState.Approved, start = now + day, end = now + 2 * day))
        assertEquals(SecondClassActivityStatus.Running, status(SecondClassEnrollState.Approved))
        assertEquals(SecondClassActivityStatus.Ended, status(SecondClassEnrollState.Approved, start = now - 2 * day, end = now - day))
    }

    @Test
    fun serverEndedFlagWinsOverTimeWindow() {
        // 起止时间缺失或还没到，但服务端明确说结束了（status 11/12）
        assertEquals(SecondClassActivityStatus.Ended, status(SecondClassEnrollState.Approved, endedByServer = true))
        assertEquals(SecondClassActivityStatus.Ended, status(SecondClassEnrollState.NotEnrolled, endedByServer = true))
    }

    @Test
    fun approvedWithoutAnyTimeStillReadsAsEnrolled() {
        // 时间字段缺失时不能退化成「报名中」或「状态未知」
        assertEquals(
            SecondClassActivityStatus.Approved,
            status(SecondClassEnrollState.Approved, start = 0L, end = 0L),
        )
    }

    @Test
    fun preEnrollStatesNeverBecomeRunning() {
        // 待审核 / 驳回 / 取消 是确定事实，活动时间不改变它们的标签
        assertEquals(SecondClassActivityStatus.Pending, status(SecondClassEnrollState.Pending))
        assertEquals(SecondClassActivityStatus.EnrollRejected, status(SecondClassEnrollState.Rejected))
        assertEquals(SecondClassActivityStatus.Canceled, status(SecondClassEnrollState.Canceled))
        assertEquals(SecondClassActivityStatus.Unknown, status(SecondClassEnrollState.Unknown))
    }

    @Test
    fun notEnrolledFollowsEnrollWindowThenQuota() {
        assertEquals(
            SecondClassActivityStatus.Enrolling,
            status(SecondClassEnrollState.NotEnrolled, enrollStart = now - day, enrollEnd = now + day),
        )
        assertEquals(
            SecondClassActivityStatus.EnrollNotStarted,
            status(SecondClassEnrollState.NotEnrolled, enrollStart = now + day, enrollEnd = now + 2 * day),
        )
        assertEquals(
            SecondClassActivityStatus.EnrollEnded,
            status(SecondClassEnrollState.NotEnrolled, enrollStart = now - 2 * day, enrollEnd = now - day),
        )
        assertEquals(
            SecondClassActivityStatus.QuotaFull,
            status(SecondClassEnrollState.NotEnrolled, enrollStart = now - day, enrollEnd = now + day, full = true),
        )
    }

    @Test
    fun endedActivityOutranksOpenEnrollWindow() {
        // 报名窗口写错了（还没关）但活动本身已经结束：一律显示已结束，别让人点报名
        val s = status(
            SecondClassEnrollState.NotEnrolled,
            start = now - 2 * day,
            end = now - day,
            enrollStart = now - 3 * day,
            enrollEnd = now + day,
        )
        assertEquals(SecondClassActivityStatus.Ended, s)
        assertFalse(s.canEnrollNow)
    }

    @Test
    fun enrolledFlagCoversWaitingRunningAndEnded() {
        assertTrue(SecondClassActivityStatus.WaitingStart.isEnrolled)
        assertTrue(SecondClassActivityStatus.Running.isEnrolled)
        assertTrue(SecondClassActivityStatus.Ended.isEnrolled)
        assertTrue(SecondClassActivityStatus.Approved.isEnrolled)
        assertFalse(SecondClassActivityStatus.Enrolling.isEnrolled)
        assertFalse(SecondClassActivityStatus.Pending.isEnrolled)
        assertTrue(SecondClassActivityStatus.Enrolling.canEnrollNow)
        assertFalse(SecondClassActivityStatus.EnrollEnded.canEnrollNow)
    }

    @Test
    fun modelExposesSameVerdictAsHelper() {
        val activity = SecondClassActivity(
            id = 1,
            name = "活动",
            startTime = now - day,
            endTime = now + day,
            applyStatus = 2,
        )
        assertEquals(SecondClassActivityStatus.Running, activity.statusOf(now))
        // cancelStatus 非 null 一律已取消，覆盖 applyStatus
        assertEquals(
            SecondClassActivityStatus.Canceled,
            activity.copy(cancelStatus = 1).statusOf(now),
        )
    }
}
