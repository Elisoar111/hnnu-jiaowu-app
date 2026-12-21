package com.hnnujw.course.evaluation

import com.hnnujw.course.academic.AcademicException
import com.hnnujw.course.academic.AcademicHtml
import com.hnnujw.course.academic.AcademicHttpTransport
import com.hnnujw.course.academic.AcademicStatus
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URLEncoder

/**
 * 教务「学生评价」客户端（`xspjgl/xspj_*`，gnmkdm=N401605）。
 *
 * 支持列表查询、详情读取、保存草稿与正式提交：
 *  - `xspj_cxXspjIndex.html?doType=query`
 *  - `xspj_cxXspjDisplay.html`
 * 保存/提交请求字段与网页端 `buildRequestMap` 保持一致。任何调用方都不得在
 * 「一键优秀」等本地操作中自动调用 [submit]；只有用户明确确认后才能提交。
 */
object TeachingEvaluationClient {

    const val GNMKDM = "N401605"
    const val INDEX_PATH = "xspjgl/xspj_cxXspjIndex.html"
    const val DISPLAY_PATH = "xspjgl/xspj_cxXspjDisplay.html"
    const val SAVE_PATH = "xspjgl/xspj_bcXspj.html"
    const val SUBMIT_PATH = "xspjgl/xspj_tjXspj.html"

    private const val PAGE_SIZE = 100

    suspend fun listCourses(transport: AcademicHttpTransport): List<EvaluationCourse> {
        val referer = transport.appUrl("$INDEX_PATH?doType=details&gnmkdm=$GNMKDM")
        val page = transport.get(referer)
        ensureLoggedIn(page.text)

        val query = transport.postForm(
            transport.appUrl("$INDEX_PATH?doType=query&gnmkdm=$GNMKDM&_=${System.currentTimeMillis()}"),
            listOf(
                "queryModel.showCount" to PAGE_SIZE.toString(),
                "queryModel.currentPage" to "1",
                "queryModel.sortName" to "kcmc,jzgmc",
                "queryModel.sortOrder" to "asc"
            ),
            referer = referer,
            ajax = true
        )
        ensureLoggedIn(query.text)
        if (runCatching { JSONObject(query.text) }.isFailure) {
            throw AcademicException(AcademicStatus.PAGE_CHANGED, "教学评价列表解析失败，请稍后重试")
        }
        return TeachingEvaluationParser.parseCourses(query.text)
    }

    suspend fun loadDetail(
        transport: AcademicHttpTransport,
        course: EvaluationCourse
    ): EvaluationDetail {
        val referer = transport.appUrl("$INDEX_PATH?doType=details&gnmkdm=$GNMKDM")
        val response = transport.postForm(
            transport.appUrl("$DISPLAY_PATH?gnmkdm=$GNMKDM"),
            listOf(
                "jxb_id" to course.jxbId,
                "kch_id" to course.kchId,
                "xsdm" to course.xsdm,
                "jgh_id" to course.jghId,
                "tjzt" to course.tjzt,
                "pjmbmcb_id" to course.pjmbmcbId,
                "sfcjlrjs" to course.sfcjlrjs
            ),
            referer = referer,
            ajax = true
        )
        ensureLoggedIn(response.text)
        return TeachingEvaluationParser.parseDetail(response.text)
            ?: throw AcademicException(AcademicStatus.PAGE_CHANGED, "教学评价详情解析失败，请稍后重试")
    }

    /**
     * 保存草稿（`tjzt=0`）。只写草稿，不提交。
     */
    suspend fun saveDraft(
        transport: AcademicHttpTransport,
        detail: EvaluationDetail,
        selections: Map<String, String>,
        subjectiveTexts: Map<String, String> = emptyMap(),
        comments: Map<String, String> = emptyMap()
    ): String = write(
        transport = transport,
        detail = detail,
        selections = selections,
        subjectiveTexts = subjectiveTexts,
        comments = comments,
        submitted = false
    )

    /**
     * 正式提交（`tjzt=1`）。这是不可逆写操作，只能在用户点击提交并二次确认后调用。
     */
    suspend fun submit(
        transport: AcademicHttpTransport,
        detail: EvaluationDetail,
        selections: Map<String, String>,
        subjectiveTexts: Map<String, String> = emptyMap(),
        comments: Map<String, String> = emptyMap()
    ): String = write(
        transport = transport,
        detail = detail,
        selections = selections,
        subjectiveTexts = subjectiveTexts,
        comments = comments,
        submitted = true
    )

    /**
     * 校验当前输入；通过时无返回值，不通过时抛出带用户可读提示的
     * [IllegalArgumentException]。
     */
    fun validate(
        detail: EvaluationDetail,
        selections: Map<String, String>,
        subjectiveTexts: Map<String, String> = emptyMap(),
        comments: Map<String, String> = emptyMap()
    ) {
        buildRequestFields(detail, selections, subjectiveTexts, comments)
    }

    /**
     * 与网页端 `buildRequestMap` 对齐的纯字段构造函数（不含 `tjzt`）。
     *
     * 注意：网页端先把评语 `encodeURIComponent`，再由 jQuery 表单编码一次。
     * 因此这里的 `py` 字段值也要先编码，交给 [AcademicHttpTransport.postForm]
     * 后再编码一次，才能与原生网页的提交值完全一致。
     */
    fun buildRequestFields(
        detail: EvaluationDetail,
        selections: Map<String, String>,
        subjectiveTexts: Map<String, String> = emptyMap(),
        comments: Map<String, String> = emptyMap()
    ): List<Pair<String, String>> {
        validateInput(detail, selections, subjectiveTexts, comments)

        val fields = ArrayList<Pair<String, String>>()
        fields += "ztpjbl" to detail.ztpjbl
        fields += "jszdpjbl" to detail.jszdpjbl
        fields += "xykzpjbl" to detail.xykzpjbl
        fields += "jxb_id" to detail.jxbId
        fields += "kch_id" to detail.kchId
        fields += "jgh_id" to detail.jghId
        fields += "xsdm" to detail.xsdm

        detail.panels.forEachIndexed { panelIndex, panel ->
            fields += "modelList[$panelIndex].pjmbmcb_id" to panel.pjmbmcbId
            fields += "modelList[$panelIndex].pjdxdm" to panel.pjdxdm
            fields += "modelList[$panelIndex].fxzgf" to panel.fxzgf
            fields += "modelList[$panelIndex].py" to
                encodeCommentForLegacyServer(commentFor(panel, comments))
            fields += "modelList[$panelIndex].xspfb_id" to panel.xspfbId

            val panelRows = panel.sections.flatMap { it.rows }
            val requiredRows = panelRows.filter { it.required }
            val completedRequired = requiredRows.count { row ->
                rowHasValue(row, selections, subjectiveTexts)
            }

            panel.sections.forEachIndexed { sectionIndex, section ->
                section.rows.forEachIndexed { rowIndex, row ->
                    val prefix = "modelList[$panelIndex].xspjList[$sectionIndex]" +
                        ".childXspjList[$rowIndex]"
                    if (row.options.isNotEmpty()) {
                        selectionFor(row, selections)?.let { selectedId ->
                            fields += "$prefix.pfdjdmxmb_id" to selectedId
                        }
                    } else if (row.isSubjective) {
                        fields += "$prefix.zgpj" to subjectiveFor(row, subjectiveTexts)
                    }
                    fields += "$prefix.pjzbxm_id" to row.pjzbxmId
                    fields += "$prefix.pfdjdmb_id" to row.pfdjdmbId
                    fields += "$prefix.zsmbmcb_id" to row.zsmbmcbId
                }
                fields += "modelList[$panelIndex].xspjList[$sectionIndex].pjzbxm_id" to
                    section.pjzbxmId
            }
            fields += "modelList[$panelIndex].pjzt" to
                if (completedRequired == requiredRows.size) "1" else "0"
        }
        return fields
    }

    internal fun actionMessage(body: String): String {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return ""
        val parsed = runCatching { JSONTokener(trimmed).nextValue() }.getOrNull()
        val raw = when (parsed) {
            is String -> parsed
            is JSONObject -> sequenceOf("message", "msg", "operateStatus", "result")
                .firstNotNullOfOrNull { key ->
                    parsed.opt(key)?.takeUnless { it == JSONObject.NULL }?.toString()
                }
                ?: trimmed
            is Boolean -> if (parsed) "操作成功" else "操作失败"
            else -> trimmed
        }
        return raw.replace(Regex("<[^>]+>"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    internal fun isActionSuccess(message: String): Boolean = message.contains("成功")

    internal fun writeUrlPath(submitted: Boolean): String {
        val path = if (submitted) SUBMIT_PATH else SAVE_PATH
        return "$path?gnmkdm=$GNMKDM"
    }

    private fun validateInput(
        detail: EvaluationDetail,
        selections: Map<String, String>,
        subjectiveTexts: Map<String, String>,
        comments: Map<String, String>
    ) {
        val missingObjective = detail.rows.count { row ->
            row.options.isNotEmpty() &&
                row.required &&
                selectionFor(row, selections).isNullOrBlank()
        }
        if (missingObjective > 0) {
            throw IllegalArgumentException("请完成所有必填评价项（还差 $missingObjective 项）")
        }

        val invalidOption = detail.rows.firstOrNull { row ->
            val selected = selectionFor(row, selections) ?: return@firstOrNull false
            row.options.isNotEmpty() && row.options.none { it.valueId == selected }
        }
        if (invalidOption != null) {
            throw IllegalArgumentException("评价选项已变化，请刷新后重试")
        }

        val missingSubjective = detail.rows.firstOrNull { row ->
            row.isSubjective && row.required && subjectiveFor(row, subjectiveTexts).isBlank()
        }
        if (missingSubjective != null) {
            throw IllegalArgumentException("请填写必填的主观评价项")
        }

        val unsupported = detail.rows.firstOrNull { row ->
            row.required && row.options.isEmpty() && !row.isSubjective
        }
        if (unsupported != null) {
            throw IllegalArgumentException("包含暂不支持填写的必填评价项，请刷新后重试")
        }

        detail.panels.forEach { panel ->
            val comment = commentFor(panel, comments)
            if (panel.commentRequired && comment.isBlank()) {
                throw IllegalArgumentException("请填写「${panel.title}」评语")
            }
            if (comment.length > panel.commentMaxLength) {
                throw IllegalArgumentException("评语不能超过 ${panel.commentMaxLength} 字")
            }
        }

        detail.rows
            .filter { it.options.isNotEmpty() && it.xzgs >= 2 && it.pfdjdmbId.isNotBlank() }
            .groupBy { it.pfdjdmbId }
            .forEach { (_, rows) ->
                val minimumSpread = rows.maxOf { it.xzgs }
                if (rows.size >= minimumSpread) {
                    val chosen = rows.map { row -> selectionFor(row, selections) }
                    if (chosen.all { !it.isNullOrBlank() } && chosen.distinct().size == 1) {
                        throw IllegalArgumentException("同一类评分项不能全部选择同一等级，请调整至少一项")
                    }
                }
            }
    }

    private fun rowHasValue(
        row: EvaluationRow,
        selections: Map<String, String>,
        subjectiveTexts: Map<String, String>
    ): Boolean = when {
        row.options.isNotEmpty() -> !selectionFor(row, selections).isNullOrBlank()
        row.isSubjective -> subjectiveFor(row, subjectiveTexts).isNotBlank()
        else -> false
    }

    private fun selectionFor(row: EvaluationRow, selections: Map<String, String>): String? =
        selections[row.key] ?: row.options.firstOrNull { it.selected }?.valueId

    private fun subjectiveFor(
        row: EvaluationRow,
        subjectiveTexts: Map<String, String>
    ): String = subjectiveTexts[row.key] ?: row.initialSubjectiveText

    private fun commentFor(panel: EvaluationPanel, comments: Map<String, String>): String =
        comments[panel.pjmbmcbId] ?: panel.initialComment

    private fun encodeCommentForLegacyServer(value: String): String =
        URLEncoder.encode(value, Charsets.UTF_8.name())
            .replace("+", "%20")
            .replace("%7E", "~")

    private suspend fun write(
        transport: AcademicHttpTransport,
        detail: EvaluationDetail,
        selections: Map<String, String>,
        subjectiveTexts: Map<String, String>,
        comments: Map<String, String>,
        submitted: Boolean
    ): String {
        val fields = buildRequestFields(detail, selections, subjectiveTexts, comments) +
            ("tjzt" to if (submitted) "1" else "0")
        val referer = transport.appUrl("$DISPLAY_PATH?gnmkdm=$GNMKDM")
        val response = transport.postForm(
            transport.appUrl(writeUrlPath(submitted)),
            fields,
            referer = referer,
            ajax = true
        )
        ensureLoggedIn(response.text)
        val message = actionMessage(response.text)
        if (!isActionSuccess(message)) {
            val fallback = if (submitted) "教学评价提交失败，请稍后重试" else "教学评价保存失败，请稍后重试"
            throw AcademicException(AcademicStatus.PAGE_CHANGED, message.ifBlank { fallback })
        }
        return message
    }

    private fun ensureLoggedIn(text: String) {
        if (AcademicHtml.isLoginPage(text)) {
            throw AcademicException(AcademicStatus.SESSION_EXPIRED, "登录已失效，请重新登录")
        }
    }
}
