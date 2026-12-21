package com.hnnujw.course.academic

import com.hnnujw.course.model.SchoolConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** 「学生成绩总表打印」客户端的纯解析测试（不联网）。 */
class GradeTranscriptClientTest {

    private val school = SchoolConfig("hnnu", "淮南师范学院", "211.70.176.172", "http")

    @Test
    fun `解析学生行`() {
        val row = GradeTranscriptClient.parseStudentRow(
            """{"currentPage":1,"items":[{"xh_id":"2505050111","xh":"2505050111","xm":"张三","njdm_id":"2025"}]}"""
        )
        assertNotNull(row)
        assertEquals("2505050111", row!!.xhId)
        assertEquals("2505050111", row.xh)
        assertEquals("张三", row.xm)
        assertEquals("2025", row.njdmId)
    }

    @Test
    fun `没有学号的行被跳过`() {
        val row = GradeTranscriptClient.parseStudentRow(
            """{"items":[{},{"xh_id":"2505050111","xh":"2505050111","xm":"张三"}]}"""
        )
        assertEquals("2505050111", row!!.xhId)
        assertNull(GradeTranscriptClient.parseStudentRow("""{"items":[{}]}"""))
        assertNull(GradeTranscriptClient.parseStudentRow("not json"))
    }

    @Test
    fun `打印参数包含学号 id 与格式`() {
        val student = GradeTranscriptClient.StudentRow("ID123", "2505050111", "张三", "2025")
        val map = GradeTranscriptClient.buildPrintParams(student).toMap()
        assertEquals("ID123", map["ids"])
        assertEquals(GradeTranscriptClient.DEFAULT_FORMAT, map["gsdygx"])
        assertEquals("", map["jg_id"])
        assertEquals(12, map.size)
    }

    @Test
    fun `解析生成文件路径`() {
        val path = GradeTranscriptClient.parseGeneratedPath(
            """"\/jwglxt\/templete\/scorePrint\/score_1_20261221.pdf#成功""""
        )
        assertEquals("/jwglxt/templete/scorePrint/score_1_20261221.pdf", path)
    }

    @Test
    fun `生成失败时抛出教务错误`() {
        val error = assertThrows(AcademicException::class.java) {
            GradeTranscriptClient.parseGeneratedPath("当前不在打印时间")
        }
        assertTrue(error.message!!.contains("当前不在打印时间"))
    }

    @Test
    fun `解析文件类型`() {
        assertEquals("pdf", GradeTranscriptClient.parseFileType("\"pdf\""))
        assertEquals("excel", GradeTranscriptClient.parseFileType("\"EXCEL\""))
    }

    @Test
    fun `文件路径解析为站点根路径`() {
        assertEquals(
            "http://211.70.176.172/jwglxt/templete/scorePrint/score.pdf",
            GradeTranscriptClient.resolveFileUrl(school, "/jwglxt/templete/scorePrint/score.pdf")
        )
        assertEquals(
            "https://example.com/a.pdf",
            GradeTranscriptClient.resolveFileUrl(school, "https://example.com/a.pdf")
        )
    }

    @Test
    fun `PDF 魔数校验`() {
        assertTrue(GradeTranscriptClient.isPdf("%PDF-1.4".toByteArray()))
        assertFalse(GradeTranscriptClient.isPdf("<html>".toByteArray()))
        assertFalse(GradeTranscriptClient.isPdf(ByteArray(0)))
    }
}
