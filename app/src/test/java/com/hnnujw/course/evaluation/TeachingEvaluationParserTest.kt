package com.hnnujw.course.evaluation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TeachingEvaluationParserTest {

    private val sampleHtml = """
        <html><body>
        <input type="hidden" name="xspjpyzskz" value="500" id="xspjpyzskz"/>
        <input type="hidden" name="xspjpybtkz" value="0" id="xspjpybtkz"/>
        <div class="panel-body xspj-body" data-ztpjbl="100" data-jszdpjbl="0" data-xykzpjbl="0"
             data-jgh_id="JGH1" data-xsdm="01" data-kch_id="KCH1" data-jxb_id="JXB1">
          <div class="panel panel-default panel-pjdx" data-pjmbmcb_id="MB1" data-pjdxdm="01"
               data-xspfb_id="" data-fxzgf="">
            <div class="panel-heading"><h4 class="panel-title">评价对象（教师）</h4></div>
            <div class="panel-body">
              <blockquote><p>教学态度</p></blockquote>
              <table class="table table-bordered table-xspj" data-qzz=".3" data-pjzbxm_id="Z1">
                <tbody>
                  <tr class="tr-xspj" data-zsmbmcb_id="MB1" data-pjzbxm_id="Z11"
                      data-pfdjdmb_id="PD1" data-xzgs="1" data-qzz=".33"
                      data-dtlx="2" data-sfbt="1">
                    <td><span class="red">*</span>为人师表，严格遵守教学纪律</td>
                    <td>
                      <div class="form-group">
                        <div class="radio-inline"><label><input class="radio-pjf" type="radio"
                          data-pfdjdmxmb_id="OPT_A" data-dyf="95" data-sfzd="1" name="n1"/>优秀&nbsp;</label></div>
                        <div class="radio-inline"><label><input class="radio-pjf" type="radio"
                          data-pfdjdmxmb_id="OPT_B" data-dyf="85" data-sfzd="0" name="n1"/>良好&nbsp;</label></div>
                        <div class="radio-inline"><label><input class="radio-pjf" type="radio"
                          data-pfdjdmxmb_id="OPT_C" data-dyf="75" data-sfzd="0" name="n1"/>中等&nbsp;</label></div>
                      </div>
                    </td>
                  </tr>
                  <tr class="tr-xspj" data-zsmbmcb_id="MB1" data-pjzbxm_id="Z12"
                      data-pfdjdmb_id="PD1" data-xzgs="1" data-qzz=".33"
                      data-dtlx="2" data-sfbt="1">
                    <td>备课充分，上课精神饱满</td>
                    <td>
                      <div class="form-group">
                        <div class="radio-inline"><label><input class="radio-pjf" type="radio"
                          data-pfdjdmxmb_id="OPT_D" data-dyf="95" data-sfzd="1" name="n2"/>优秀&nbsp;</label></div>
                        <div class="radio-inline"><label><input class="radio-pjf" type="radio"
                          data-pfdjdmxmb_id="OPT_E" data-dyf="85" data-sfzd="0" name="n2"/>良好&nbsp;</label></div>
                      </div>
                    </td>
                  </tr>
                </tbody>
              </table>
              <blockquote><p>教学内容</p></blockquote>
              <table class="table table-bordered table-xspj" data-qzz=".3" data-pjzbxm_id="Z2">
                <tbody>
                  <tr class="tr-xspj" data-zsmbmcb_id="MB1" data-pjzbxm_id="Z21"
                      data-pfdjdmb_id="PD2" data-xzgs="1" data-qzz=".5"
                      data-dtlx="2" data-sfbt="1">
                    <td>内容充实，重点突出</td>
                    <td>
                      <div class="form-group">
                        <div class="radio-inline"><label><input class="radio-pjf" type="radio"
                          data-pfdjdmxmb_id="OPT_F" data-dyf="95" data-sfzd="1" name="n3"/>优秀&nbsp;</label></div>
                        <div class="radio-inline"><label><input class="radio-pjf" type="radio"
                          data-pfdjdmxmb_id="OPT_G" data-dyf="85" data-sfzd="0" name="n3"/>良好&nbsp;</label></div>
                      </div>
                    </td>
                  </tr>
                </tbody>
              </table>
              <textarea class="form-control" rows="4" id="MB1_py" name="py"
                placeholder="请输入评语(500字以内)"></textarea>
            </div>
          </div>
        </div>
        </body></html>
    """.trimIndent()

    @Test
    fun `解析列表 JSON`() {
        val courses = TeachingEvaluationParser.parseCourses(
            """{"totalResult":"2","items":[
                {"jxb_id":"JXB1","kch_id":"KCH1","jgh_id":"JGH1","xsdm":"01","tjzt":"-1","tjztmc":"未评",
                 "kcmc":"Java语言程序设计","jzgmc":"陈金林","jxbmc":"Java语言程序设计-0001",
                 "xsmc":"讲课","jgmc":"金融与数学学院","zcmc":"讲师",
                 "sksj":"星期二第1-2节{1-16周}","sfcjlrjs":"1"},
                {"jxb_id":"","kcmc":"脏数据"}
            ]}"""
        )
        assertEquals(1, courses.size)
        val course = courses[0]
        assertEquals("JXB1", course.jxbId)
        assertEquals("Java语言程序设计", course.courseName)
        assertEquals("陈金林", course.teacherName)
        assertEquals("未评", course.pjztLabel)
        assertEquals("-1", course.tjzt)
        assertEquals("1", course.sfcjlrjs)
    }

    @Test
    fun `空列表与非法 JSON`() {
        assertTrue(TeachingEvaluationParser.parseCourses("""{"items":[]}""").isEmpty())
        assertTrue(TeachingEvaluationParser.parseCourses("not json").isEmpty())
        assertTrue(TeachingEvaluationParser.parseCourses("""{"msg":"x"}""").isEmpty())
    }

    @Test
    fun `解析详情 HTML`() {
        val detail = TeachingEvaluationParser.parseDetail(sampleHtml)
        assertNotNull(detail)
        detail!!
        assertEquals("100", detail.ztpjbl)
        assertEquals("JXB1", detail.jxbId)
        assertEquals("KCH1", detail.kchId)
        assertEquals("JGH1", detail.jghId)
        assertEquals("01", detail.xsdm)
        assertEquals(1, detail.panels.size)

        val panel = detail.panels[0]
        assertEquals("MB1", panel.pjmbmcbId)
        assertEquals("评价对象（教师）", panel.title)
        assertEquals(500, panel.commentMaxLength)
        assertFalse(panel.commentRequired)
        assertTrue(panel.commentPlaceholder.contains("500"))
        assertEquals(2, panel.sections.size)
        assertEquals("教学态度", panel.sections[0].title)
        assertEquals("Z1", panel.sections[0].pjzbxmId)
        assertEquals(2, panel.sections[0].rows.size)
        assertEquals("教学内容", panel.sections[1].title)
        assertEquals("Z2", panel.sections[1].pjzbxmId)

        val first = panel.sections[0].rows[0]
        assertEquals("0-0-0", first.key)
        assertEquals("Z11", first.pjzbxmId)
        assertEquals("PD1", first.pfdjdmbId)
        assertEquals("MB1", first.zsmbmcbId)
        assertEquals("为人师表，严格遵守教学纪律", first.prompt)
        assertTrue(first.required)
        assertFalse(first.isSubjective)
        assertEquals(1, first.xzgs)
        assertEquals(3, first.options.size)
        assertEquals("优秀", first.options[0].label)
        assertEquals("OPT_A", first.options[0].valueId)
        assertEquals("95", first.options[0].score)
    }

    @Test
    fun `一键优秀选中每一行的优秀选项`() {
        val detail = TeachingEvaluationParser.parseDetail(sampleHtml)!!
        val selection = detail.excellentSelection()
        assertEquals(mapOf("0-0-0" to "OPT_A", "0-0-1" to "OPT_D", "0-1-0" to "OPT_F"), selection)
        val (answered, total) = detail.progress(selection)
        assertEquals(3, answered)
        assertEquals(3, total)
    }

    @Test
    fun `评语必填开关来自隐藏字段`() {
        val html = sampleHtml.replace(
            """name="xspjpybtkz" value="0" id="xspjpybtkz""",
            """name="xspjpybtkz" value="1" id="xspjpybtkz""""
        )
        assertTrue(TeachingEvaluationParser.parseDetail(html)!!.panels[0].commentRequired)
    }

    @Test
    fun `解析已保存的评分与评语`() {
        val html = sampleHtml
            .replace("""name="n1"/>优秀""", """name="n1" checked/>优秀""")
            .replace(
                """placeholder="请输入评语(500字以内)"></textarea>""",
                """placeholder="请输入评语(500字以内)">已有评语</textarea>"""
            )
        val detail = TeachingEvaluationParser.parseDetail(html)!!
        assertEquals("OPT_A", detail.initialSelections()["0-0-0"])
        assertEquals("已有评语", detail.initialComments()["MB1"])
    }

    @Test
    fun `解析已评完后的只读评分`() {
        val html = """
            <html><body>
            <input type="hidden" id="tjzt" value="1"/>
            <div class="xspj-body" data-ztpjbl="100" data-jszdpjbl="0" data-xykzpjbl="0"
                 data-jgh_id="JGH1" data-xsdm="01" data-kch_id="KCH1" data-jxb_id="JXB1">
              <div class="panel panel-pjdx" data-pjmbmcb_id="MB1" data-pjdxdm="01"
                   data-xspfb_id="FB1" data-fxzgf="0.3">
                <table class="table table-xspj" data-pjzbxm_id="S1">
                  <tr class="tr-xspj" data-zsmbmcb_id="MB1" data-pjzbxm_id="R1"
                      data-pfdjdmb_id="PD1" data-xzgs="1" data-dtlx="2" data-sfbt="1">
                    <td>教学态度</td>
                    <td>优秀&nbsp;</td>
                  </tr>
                </table>
              </div>
            </div>
            </body></html>
        """.trimIndent()
        val detail = TeachingEvaluationParser.parseDetail(html)!!
        assertEquals("1", detail.tjzt)
        val row = detail.rows.single()
        assertEquals(1, row.options.size)
        assertEquals("优秀", row.options.single().label)
        assertTrue(row.options.single().selected)
        assertEquals("", detail.initialSelections()[row.key])
    }

    @Test
    fun `缺少评价主体时解析失败`() {
        assertNull(TeachingEvaluationParser.parseDetail("<html><body>请重新登录</body></html>"))
    }
}
