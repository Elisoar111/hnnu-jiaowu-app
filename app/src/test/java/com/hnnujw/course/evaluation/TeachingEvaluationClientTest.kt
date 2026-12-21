package com.hnnujw.course.evaluation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLEncoder

class TeachingEvaluationClientTest {

    @Test
    fun `请求字段与教务网页结构一致`() {
        val detail = sampleDetail()
        val fields = TeachingEvaluationClient.buildRequestFields(
            detail = detail,
            selections = mapOf("0-0-0" to "OPT_A", "0-0-1" to "OPT_C"),
            comments = mapOf("MB1" to "老师很认真 + 负责")
        ).toMap()

        assertEquals("100", fields["ztpjbl"])
        assertEquals("0", fields["jszdpjbl"])
        assertEquals("0", fields["xykzpjbl"])
        assertEquals("JXB1", fields["jxb_id"])
        assertEquals("KCH1", fields["kch_id"])
        assertEquals("JGH1", fields["jgh_id"])
        assertEquals("01", fields["xsdm"])

        assertEquals("MB1", fields["modelList[0].pjmbmcb_id"])
        assertEquals("01", fields["modelList[0].pjdxdm"])
        assertEquals("0.3", fields["modelList[0].fxzgf"])
        assertEquals("FB1", fields["modelList[0].xspfb_id"])

        val encodedComment = URLEncoder.encode("老师很认真 + 负责", Charsets.UTF_8.name())
            .replace("+", "%20")
            .replace("%7E", "~")
        assertEquals(encodedComment, fields["modelList[0].py"])

        assertEquals("OPT_A", fields["modelList[0].xspjList[0].childXspjList[0].pfdjdmxmb_id"])
        assertEquals("R1", fields["modelList[0].xspjList[0].childXspjList[0].pjzbxm_id"])
        assertEquals("PD1", fields["modelList[0].xspjList[0].childXspjList[0].pfdjdmb_id"])
        assertEquals("MB1", fields["modelList[0].xspjList[0].childXspjList[0].zsmbmcb_id"])
        assertEquals("OPT_C", fields["modelList[0].xspjList[0].childXspjList[1].pfdjdmxmb_id"])
        assertEquals("S1", fields["modelList[0].xspjList[0].pjzbxm_id"])
        assertEquals("1", fields["modelList[0].pjzt"])
    }

    @Test
    fun `必填评价项未完成时不能保存或提交`() {
        val detail = sampleDetail()
        val error = runCatching {
            TeachingEvaluationClient.buildRequestFields(
                detail,
                mapOf("0-0-0" to "OPT_A")
            )
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertTrue(error!!.message!!.contains("还差 1 项"))
    }

    @Test
    fun `必填评语为空时校验失败`() {
        val detail = sampleDetail(commentRequired = true)
        val error = runCatching {
            TeachingEvaluationClient.buildRequestFields(
                detail,
                mapOf("0-0-0" to "OPT_A", "0-0-1" to "OPT_C")
            )
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertTrue(error!!.message!!.contains("评语"))
    }

    @Test
    fun `同一评分类型达到限制时不能全部选同一项`() {
        val detail = sampleDetail(xzgs = 2)
        val error = runCatching {
            TeachingEvaluationClient.buildRequestFields(
                detail,
                mapOf("0-0-0" to "OPT_A", "0-0-1" to "OPT_C")
            )
        }.exceptionOrNull()
        // 两个选项属于同一组，但选项 ID 不同，允许。
        assertEquals(null, error)
    }

    @Test
    fun `同组评分全部相同会被拒绝`() {
        val detail = sampleDetail(
            xzgs = 2,
            secondOptions = listOf(
                EvaluationOption("优秀", "OPT_A", "95"),
                EvaluationOption("良好", "OPT_B2", "85")
            )
        )
        val error = runCatching {
            TeachingEvaluationClient.buildRequestFields(
                detail,
                mapOf("0-0-0" to "OPT_A", "0-0-1" to "OPT_A")
            )
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertTrue(error!!.message!!.contains("不能全部选择同一等级"))
    }

    @Test
    fun `主观题内容进入 zgpj 字段`() {
        val detail = sampleDetail(withSubjective = true)
        val fields = TeachingEvaluationClient.buildRequestFields(
            detail,
            mapOf("0-0-0" to "OPT_A", "0-0-1" to "OPT_C"),
            subjectiveTexts = mapOf("0-0-2" to "建议增加课堂练习")
        ).toMap()
        assertEquals(
            "建议增加课堂练习",
            fields["modelList[0].xspjList[0].childXspjList[2].zgpj"]
        )
    }

    @Test
    fun `识别保存与提交响应`() {
        val save = TeachingEvaluationClient.actionMessage("\"保存成功\"")
        val submit = TeachingEvaluationClient.actionMessage("整体提交成功")
        val failed = TeachingEvaluationClient.actionMessage("{\"message\":\"评价失败：已提交\"}")

        assertEquals("保存成功", save)
        assertEquals("整体提交成功", submit)
        assertTrue(TeachingEvaluationClient.isActionSuccess(save))
        assertTrue(TeachingEvaluationClient.isActionSuccess(submit))
        assertFalse(TeachingEvaluationClient.isActionSuccess(failed))
        assertTrue(failed.contains("已提交"))
    }

    @Test
    fun `保存与提交请求都携带gnmkdm参数`() {
        assertTrue(TeachingEvaluationClient.writeUrlPath(false).endsWith("?gnmkdm=N401605"))
        assertTrue(TeachingEvaluationClient.writeUrlPath(true).endsWith("?gnmkdm=N401605"))
    }

    private fun sampleDetail(
        xzgs: Int = 1,
        commentRequired: Boolean = false,
        withSubjective: Boolean = false,
        secondOptions: List<EvaluationOption> = listOf(
            EvaluationOption("优秀", "OPT_B", "95"),
            EvaluationOption("良好", "OPT_C", "85")
        )
    ): EvaluationDetail {
        val rows = mutableListOf(
            EvaluationRow(
                key = "0-0-0",
                pjzbxmId = "R1",
                pfdjdmbId = "PD1",
                zsmbmcbId = "MB1",
                prompt = "第一项",
                required = true,
                options = listOf(
                    EvaluationOption("优秀", "OPT_A", "95"),
                    EvaluationOption("良好", "OPT_B", "85")
                ),
                xzgs = xzgs
            ),
            EvaluationRow(
                key = "0-0-1",
                pjzbxmId = "R2",
                pfdjdmbId = "PD1",
                zsmbmcbId = "MB1",
                prompt = "第二项",
                required = true,
                options = secondOptions,
                xzgs = xzgs
            )
        )
        if (withSubjective) {
            rows += EvaluationRow(
                key = "0-0-2",
                pjzbxmId = "R3",
                pfdjdmbId = "PD2",
                zsmbmcbId = "MB1",
                prompt = "主观建议",
                required = false,
                options = emptyList(),
                isSubjective = true
            )
        }
        return EvaluationDetail(
            ztpjbl = "100",
            jszdpjbl = "0",
            xykzpjbl = "0",
            jxbId = "JXB1",
            kchId = "KCH1",
            jghId = "JGH1",
            xsdm = "01",
            panels = listOf(
                EvaluationPanel(
                    pjmbmcbId = "MB1",
                    pjdxdm = "01",
                    xspfbId = "FB1",
                    fxzgf = "0.3",
                    title = "评价对象（教师）",
                    commentPlaceholder = "请输入评语",
                    commentMaxLength = 500,
                    commentRequired = commentRequired,
                    sections = listOf(
                        EvaluationSection(
                            pjzbxmId = "S1",
                            title = "教学态度",
                            rows = rows
                        )
                    )
                )
            )
        )
    }
}
