package com.hnnujw.course.evaluation

import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

/**
 * 教务「学生评价」页面解析（`xspj_cxXspjIndex` 查询 JSON 与 `xspj_cxXspjDisplay` 详情 HTML）。
 *
 * 所有解析函数都是纯函数，方便单测；只读取页面数据，不产生任何写请求。
 */
object TeachingEvaluationParser {

    fun parseCourses(body: String): List<EvaluationCourse> {
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        val items = root.optJSONArray("items") ?: return emptyList()
        val result = ArrayList<EvaluationCourse>(items.length())
        for (index in 0 until items.length()) {
            val row = items.optJSONObject(index) ?: continue
            val jxbId = row.optString("jxb_id")
            if (jxbId.isBlank()) continue
            val tjzt = row.optString("tjzt")
            result += EvaluationCourse(
                jxbId = jxbId,
                kchId = row.optString("kch_id"),
                jghId = row.optString("jgh_id"),
                xsdm = row.optString("xsdm"),
                tjzt = tjzt,
                pjztLabel = row.optString("tjztmc").ifBlank { statusLabel(tjzt) },
                courseName = row.optString("kcmc"),
                teacherName = row.optString("jzgmc"),
                className = row.optString("jxbmc"),
                studentTypeName = row.optString("xsmc"),
                collegeName = row.optString("jgmc"),
                titleName = row.optString("zcmc"),
                timeText = row.optString("sksj"),
                sfcjlrjs = row.optString("sfcjlrjs"),
                pjmbmcbId = row.optString("pjmbmcb_id")
            )
        }
        return result
    }

    fun parseDetail(html: String): EvaluationDetail? {
        val document = runCatching { Jsoup.parse(html) }.getOrNull() ?: return null
        val body = document.selectFirst("div.xspj-body") ?: return null
        val commentMax = document.selectFirst("#xspjpyzskz")?.attr("value")?.toIntOrNull()
            ?.takeIf { it > 0 } ?: 500
        val commentRequired = document.selectFirst("#xspjpybtkz")?.attr("value") == "1"
        val panels = body.select("div.panel-pjdx").mapIndexedNotNull { panelIndex, panel ->
            parsePanel(panel, panelIndex, commentMax, commentRequired)
        }
        return EvaluationDetail(
            ztpjbl = body.attr("data-ztpjbl"),
            jszdpjbl = body.attr("data-jszdpjbl"),
            xykzpjbl = body.attr("data-xykzpjbl"),
            jxbId = body.attr("data-jxb_id"),
            kchId = body.attr("data-kch_id"),
            jghId = body.attr("data-jgh_id"),
            xsdm = body.attr("data-xsdm"),
            panels = panels,
            tjzt = document.selectFirst("#tjzt")?.attr("value").orEmpty()
        )
    }

    private fun parsePanel(
        panel: Element,
        panelIndex: Int,
        commentMaxLength: Int,
        commentRequired: Boolean
    ): EvaluationPanel? {
        val templateId = panel.attr("data-pjmbmcb_id")
        if (templateId.isBlank()) return null
        val pjdxdm = panel.attr("data-pjdxdm")
        val title = panel.selectFirst(".panel-title")?.text()?.trim().orEmpty().ifBlank {
            if (pjdxdm == "01") "教师评价" else "评价对象"
        }
        val commentBox = panel.selectFirst("textarea[name=py]") ?: panel.selectFirst("textarea")
        val commentPlaceholder = commentBox?.attr("placeholder")?.trim().orEmpty().ifBlank { "评语（选填）" }

        val sections = ArrayList<EvaluationSection>()
        var sectionTitle = ""
        var sectionIndex = 0
        panel.select("blockquote, table.table-xspj").forEach { element ->
            if (!element.hasClass("table-xspj")) {
                sectionTitle = element.text().trim()
                return@forEach
            }
            val table = element
            val rows = ArrayList<EvaluationRow>()
            table.select("tr.tr-xspj").forEachIndexed { rowIndex, tr ->
                val dtlx = tr.attr("data-dtlx")
                val inputs = tr.select("input.radio-pjf")
                val options = if (inputs.isNotEmpty()) inputs.mapNotNull { input ->
                    val valueId = input.attr("data-pfdjdmxmb_id")
                    if (valueId.isBlank()) return@mapNotNull null
                    val label = (input.closest("label") ?: input.parent())?.text()?.trim().orEmpty()
                    val score = input.attr("data-dyf")
                    EvaluationOption(
                        label = label.ifBlank { score.ifBlank { "选项" } },
                        valueId = valueId,
                        score = score,
                        selected = input.hasAttr("checked")
                    )
                } else if (dtlx == "2") {
                    parseReadOnlyRating(tr)
                } else {
                    emptyList()
                }
                val prompt = tr.selectFirst("td")?.text()?.trim()
                    ?.trimStart('*', ' ', '\u00A0').orEmpty()
                val isSubjective = dtlx == "1" ||
                    (options.isEmpty() && tr.selectFirst("textarea") != null)
                val subjectiveText = if (isSubjective) {
                    tr.selectFirst("textarea")?.text().orEmpty()
                } else {
                    ""
                }
                rows += EvaluationRow(
                    key = "$panelIndex-$sectionIndex-$rowIndex",
                    pjzbxmId = tr.attr("data-pjzbxm_id"),
                    pfdjdmbId = tr.attr("data-pfdjdmb_id"),
                    zsmbmcbId = tr.attr("data-zsmbmcb_id"),
                    prompt = prompt,
                    required = tr.attr("data-sfbt") == "1",
                    options = options,
                    isSubjective = isSubjective,
                    xzgs = tr.attr("data-xzgs").toIntOrNull() ?: 1,
                    initialSubjectiveText = subjectiveText
                )
            }
            sections += EvaluationSection(
                pjzbxmId = table.attr("data-pjzbxm_id"),
                title = sectionTitle,
                rows = rows
            )
            sectionIndex++
        }

        return EvaluationPanel(
            pjmbmcbId = templateId,
            pjdxdm = pjdxdm,
            xspfbId = panel.attr("data-xspfb_id"),
            fxzgf = panel.attr("data-fxzgf"),
            title = title,
            commentPlaceholder = commentPlaceholder,
            commentMaxLength = commentMaxLength,
            commentRequired = commentRequired,
            sections = sections,
            initialComment = commentBox?.text().orEmpty()
        )
    }

    private fun parseReadOnlyRating(tr: Element): List<EvaluationOption> {
        val text = tr.select("td").lastOrNull()?.text()
            ?.replace('\u00A0', ' ')
            ?.trim()
            .orEmpty()
        if (text.isBlank()) return emptyList()
        val label = Regex("优秀|良好|中等|及格|不及格|合格|不合格|满意|较满意|比较满意|不满意")
            .find(text)?.value
            ?: text
        return listOf(
            EvaluationOption(
                label = label,
                valueId = "",
                score = "",
                selected = true
            )
        )
    }

    private fun statusLabel(tjzt: String): String = when (tjzt) {
        "0" -> "已保存"
        "1" -> "已提交"
        "-1" -> "未评"
        else -> ""
    }
}
