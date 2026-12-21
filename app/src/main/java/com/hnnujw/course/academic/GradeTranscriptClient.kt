package com.hnnujw.course.academic

import com.hnnujw.course.model.SchoolConfig
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URI

/**
 * 教务系统「学生成绩总表打印」（bysxxcx/xscjzbdy_*，gnmkdm=N558020）客户端。
 *
 * 成绩页原有的导出是本地 CSV/Excel；这里补上教务官方生成的**学生成绩总表 PDF**：
 *  1. 查询本人行（接口只返回当前登录学生）；
 *  2. `xscjzbdy_cxXsCount` 确认可打印；
 *  3. `xscjzbdy_cxGswjlx` 读取文件类型（学校配置为 pdf）；
 *  4. `xscjzbdy_dyList` 让服务端生成打印文件并返回路径；
 *  5. 用同一会话下载二进制 PDF。
 *
 * 全程复用已登录的教务会话与 [AcademicHttpTransport] 的域名白名单；
 * 只是生成/下载成绩表，不改任何数据。
 */
object GradeTranscriptClient {

    const val GNMKDM = "N558020"

    /** 页面下拉框里「学生成绩总表格式」的默认代码（淮南师范学院）。 */
    const val DEFAULT_FORMAT = "10381-zw-mrgs"

    const val INDEX_PATH = "bysxxcx/xscjzbdy_cxXscjzbdyIndex.html"
    private const val QUERY_PATH = "bysxxcx/xscjzbdy_cxXscjzbdyIndex.html?doType=query&gnmkdm=$GNMKDM"
    private const val COUNT_PATH = "bysxxcx/xscjzbdy_cxXsCount.html"
    private const val FORMAT_PATH = "bysxxcx/xscjzbdy_cxGswjlx.html"
    private const val LIST_PATH = "bysxxcx/xscjzbdy_dyList.html"

    private const val PAGE_SIZE = 100

    /** 查询结果里当前学生的一行。 */
    data class StudentRow(
        val xhId: String,
        val xh: String,
        val xm: String,
        val njdmId: String
    )

    suspend fun fetchPdf(transport: AcademicHttpTransport, school: SchoolConfig): ByteArray {
        val referer = transport.appUrl("$INDEX_PATH?gnmkdm=$GNMKDM&layout=default")
        val index = transport.get(referer)
        ensureLoggedIn(index.text)

        val query = transport.postForm(
            transport.appUrl("$QUERY_PATH&_=${System.currentTimeMillis()}"),
            listOf(
                "queryModel.showCount" to PAGE_SIZE.toString(),
                "queryModel.currentPage" to "1",
                "queryModel.sortName" to "",
                "queryModel.sortOrder" to "asc"
            ),
            referer = referer,
            ajax = true
        )
        ensureLoggedIn(query.text)
        val student = parseStudentRow(query.text)
            ?: throw AcademicException(AcademicStatus.PAGE_CHANGED, "没有找到可打印成绩总表的学生信息，请稍后重试")

        val params = buildPrintParams(student).toMutableList()

        val count = transport.postForm(transport.appUrl(COUNT_PATH), params, referer = referer, ajax = true)
        ensureLoggedIn(count.text)
        if (!count.text.contains("可打印")) {
            throw AcademicException(
                AcademicStatus.VALIDATION_FAILED,
                decodeJsonString(count.text).ifBlank { "当前无法打印学生成绩总表" }.take(120)
            )
        }

        val format = transport.postForm(transport.appUrl(FORMAT_PATH), params, referer = referer, ajax = true)
        ensureLoggedIn(format.text)
        val fileType = parseFileType(format.text)
        if (fileType != "pdf") {
            throw AcademicException(
                AcademicStatus.PAGE_CHANGED,
                "学校当前返回的成绩总表格式为 ${fileType.ifBlank { "未知" }}，暂不支持直接导出 PDF"
            )
        }

        params += "wjlx" to fileType
        val generated = transport.postForm(transport.appUrl(LIST_PATH), params, referer = referer, ajax = true)
        ensureLoggedIn(generated.text)
        val filePath = parseGeneratedPath(generated.text)
        val fileUrl = resolveFileUrl(school, filePath)
        val bytes = transport.getBytes(fileUrl, referer = referer)
        if (!isPdf(bytes)) {
            throw AcademicException(AcademicStatus.PAGE_CHANGED, "教务系统未返回有效的 PDF 文件，请稍后重试")
        }
        return bytes
    }

    // ── 纯解析（可单测） ─────────────────────────────────────────────────

    /** 解析 jqGrid 查询结果，取第一条有学号的行。 */
    fun parseStudentRow(body: String): StudentRow? {
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val items = root.optJSONArray("items") ?: return null
        for (i in 0 until items.length()) {
            val row = items.optJSONObject(i) ?: continue
            val xhId = row.optString("xh_id").ifBlank { row.optString("xh") }
            if (xhId.isBlank()) continue
            return StudentRow(
                xhId = xhId,
                xh = row.optString("xh"),
                xm = row.optString("xm"),
                njdmId = row.optString("njdm_id")
            )
        }
        return null
    }

    /**
     * 与网页端 `dyParamMap` 对齐的打印参数。
     *
     * 未在页面出现的筛选项在网页端会以空值提交，这里同样保留空值；服务端实际
     * 依据的是 `ids`（当前学生的 `xh_id`）与 `gsdygx`（成绩单格式）。
     */
    fun buildPrintParams(student: StudentRow, gsdygx: String = DEFAULT_FORMAT): List<Pair<String, String>> = listOf(
        "jg_id" to "",
        "njdm_id" to "",
        "zyh_id" to "",
        "bh_id" to "",
        "xh" to "",
        "gsdygx" to gsdygx,
        "bmlbdm" to "",
        "ids" to student.xhId,
        "sfby_dm" to "",
        "sfzx" to "",
        "shzt" to "",
        "xwshzt" to ""
    )

    /** 解析 `xscjzbdy_cxGswjlx` 的返回值（JSON 字符串，如 `"pdf"`）。 */
    fun parseFileType(body: String): String = decodeJsonString(body).trim().lowercase()

    /**
     * 解析 `xscjzbdy_dyList` 的返回值。
     *
     * 成功时形如 `"/jwglxt\\/templete\\/scorePrint\\/score_xxx.pdf#成功"`；
     * 失败时可能是纯文本提示，原样作为异常信息透给用户。
     */
    fun parseGeneratedPath(body: String): String {
        val decoded = decodeJsonString(body)
        val path = decoded.substringBefore('#').trim()
        if (path.startsWith("/") || path.startsWith("http://") || path.startsWith("https://")) return path
        throw AcademicException(
            AcademicStatus.VALIDATION_FAILED,
            decoded.ifBlank { "教务系统未返回成绩总表文件" }.take(120)
        )
    }

    /** 把返回的路径解析成完整 URL（`/jwglxt/...` 相对站点根，而不是相对 `/jwglxt/`）。 */
    fun resolveFileUrl(school: SchoolConfig, path: String): String {
        if (path.startsWith("http://") || path.startsWith("https://")) return path
        val base = school.getFullBasePath()
        return if (path.startsWith("/")) URI(base).resolve(path).toString()
        else base.trimEnd('/') + "/" + path
    }

    fun isPdf(bytes: ByteArray): Boolean =
        bytes.size >= 5 && bytes[0] == '%'.code.toByte() && bytes[1] == 'P'.code.toByte() &&
            bytes[2] == 'D'.code.toByte() && bytes[3] == 'F'.code.toByte() && bytes[4] == '-'.code.toByte()

    private fun decodeJsonString(body: String): String {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return ""
        val parsed = runCatching { JSONTokener(trimmed).nextValue() }.getOrNull()
        return when (parsed) {
            is String -> parsed
            is JSONObject -> AcademicJson.string(parsed, "message", "msg", "url", "path")
            else -> trimmed.trim('"')
        }
    }

    private fun ensureLoggedIn(text: String) {
        if (AcademicHtml.isLoginPage(text)) {
            throw AcademicException(AcademicStatus.SESSION_EXPIRED, "登录已失效，请重新登录")
        }
    }
}
