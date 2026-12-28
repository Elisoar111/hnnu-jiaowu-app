package com.hnnujw.course.secondclass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 规则取自网页版消息页 onClick：type/subType 决定页面，extras.jumpInfo 决定主键。 */
class SecondClassMessageNavigationTest {

    @Test
    fun `活动通知打开活动详情`() {
        assertEquals(
            SecondClassMessageDestination.Activity(8228),
            SecondClassMessageNavigation.resolve(type = 2, subType = 6, jumpInfo = "8228"),
        )
    }

    @Test
    fun `活动消息 subtype 34 回到消息列表`() {
        assertEquals(
            SecondClassMessageDestination.Messages,
            SecondClassMessageNavigation.resolve(type = 2, subType = 34, jumpInfo = ""),
        )
    }

    @Test
    fun `学时申请结果打开申报详情`() {
        assertEquals(
            SecondClassMessageDestination.Application(154670),
            SecondClassMessageNavigation.resolve(type = 4, subType = 14, jumpInfo = "154670"),
        )
    }

    @Test
    fun `已删除申报通知不误当成正常申报`() {
        val target = SecondClassMessageNavigation.resolve(type = 4, subType = 128, jumpInfo = "154670")
        assertTrue(target is SecondClassMessageDestination.Unsupported)
    }

    @Test
    fun `历史活动通知打开历史活动详情`() {
        assertEquals(
            SecondClassMessageDestination.HistoricalActivity(84892),
            SecondClassMessageNavigation.resolve(type = 135, subType = 136, jumpInfo = "84892"),
        )
    }

    @Test
    fun `公告地址取出末尾公告 id`() {
        assertEquals(
            SecondClassMessageDestination.Announcement("16"),
            SecondClassMessageNavigation.resolve(
                type = 131,
                subType = 132,
                jumpInfo = "https://2kt.9xueqi.com/#/noticeAppInfor/16",
            ),
        )
    }

    @Test
    fun `无法识别的消息安全落到不支持`() {
        val target = SecondClassMessageNavigation.resolve(type = 131, subType = 132, jumpInfo = "")
        assertTrue(target is SecondClassMessageDestination.Unsupported)
        val unknown = SecondClassMessageNavigation.resolve(type = 999, subType = 0, jumpInfo = "1")
        assertTrue(unknown is SecondClassMessageDestination.Unsupported)
    }

    @Test
    fun `公告富文本转纯文本保留段落`() {
        val html = "<p>时间：10月16日</p><p>地点：<span>大舜广场</span></p>"
        assertEquals("时间：10月16日\n地点：大舜广场", secondClassHtmlToPlainText(html))
    }
}
