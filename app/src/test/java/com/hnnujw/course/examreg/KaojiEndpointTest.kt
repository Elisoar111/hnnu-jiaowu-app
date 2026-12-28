package com.hnnujw.course.examreg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 考级模块的每个接口都必须带 `gnmkdm=N2510`。
 *
 * 这是 1.4.0 之后线上反馈「页面能打开但无法报名」的直接原因：入口页带了
 * gnmkdm，而报名前置检查 / 表单 / 提交 / 已报名查询 / 退报都漏了，正方会回
 * 「HTTP请求参数gnmkdm不能为空！」。
 */
class KaojiEndpointTest {

    @Test
    fun `无查询参数的接口补上 gnmkdm`() {
        assertEquals(
            "kjgl/kjbm_cxJcXskjbm.html?gnmkdm=N2510",
            KaojiClient.endpoint("kjgl/kjbm_cxJcXskjbm.html")
        )
    }

    @Test
    fun `已有查询参数的接口追加 gnmkdm`() {
        assertEquals(
            "kjgl/kjbm_zjXskjbm.html?xmbmsz_id=123&gnmkdm=N2510",
            KaojiClient.endpoint("kjgl/kjbm_zjXskjbm.html", "xmbmsz_id" to "123")
        )
    }

    @Test
    fun `入口页带上 layout default`() {
        val url = KaojiClient.endpoint(
            "kjgl/kjbm_cxXskjbm.html",
            "xmlbfl" to "1001",
            "layout" to "default",
        )
        assertTrue(url.contains("xmlbfl=1001"))
        assertTrue(url.contains("layout=default"))
        assertTrue(url.endsWith("gnmkdm=N2510"))
    }

    @Test
    fun `空值参数保留等号`() {
        assertEquals(
            "kjgl/kjbm_cxXskjbm.html?doType=query&pkey=&xmlbfl=1001&gnmkdm=N2510",
            KaojiClient.endpoint(
                "kjgl/kjbm_cxXskjbm.html",
                "doType" to "query",
                "pkey" to "",
                "xmlbfl" to "1001",
            )
        )
    }

    @Test
    fun `前置检查返回的 JSON 字符串 0 视为可报名`() {
        // 实测 kjbm_cxJcXskjbm.html 返回 Content-Type: application/json 的 "\"0\""。
        assertEquals("0", KaojiClient.normalizeJsonText("\"0\""))
        assertEquals("0", KaojiClient.normalizeJsonText("  \"0\"  "))
        assertEquals("0", KaojiClient.normalizeJsonText("0"))
    }

    @Test
    fun `前置检查返回的其他提示保留原文`() {
        assertEquals("当前不在报名时间", KaojiClient.normalizeJsonText("\"当前不在报名时间\""))
        assertEquals("不符合报名条件", KaojiClient.normalizeJsonText("不符合报名条件"))
    }
}
