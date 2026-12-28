package com.hnnujw.course.academic

import com.hnnujw.course.model.SchoolConfig
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import okhttp3.Call
import java.io.IOException
import java.net.URI
import java.nio.charset.Charset
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class AcademicHttpTransport(
    private val school: SchoolConfig,
    private val session: AcademicSession,
    private val client: OkHttpClient = defaultClient(session.cookies),
    /**
     * 每次拿到响应后回调（由 [AcademicGatewayFactory] 用来把轮换后的 Cookie 落盘）。
     * 默认空实现，保证单测里的纯 Transport 行为不变。
     */
    private val onResponse: () -> Unit = {},
) {
    private val allowedHosts = (listOf(school.domain) + school.allowedAcademicHosts)
        .map { it.trim().lowercase().removePrefix("http://").removePrefix("https://").removePrefix(".").substringBefore('/') }
        .filter(String::isNotBlank).toSet()

    fun appUrl(path: String): String {
        if (path.startsWith("http://") || path.startsWith("https://")) return path
        val base = school.getFullBasePath().trimEnd('/') + "/"
        return URI(base).resolve(path.trimStart('/')).toString()
    }

    suspend fun get(url: String, referer: String? = null, ajax: Boolean = false): AcademicResponse = request("GET", url, null, referer, ajax = ajax)

    suspend fun getImage(url: String, referer: String): ByteArray {
        val response = requestBytes("GET", url, null, referer)
        val bytes = response.bytes
        fun startsWith(vararg signature: Int) = bytes.size >= signature.size &&
            signature.indices.all { (bytes[it].toInt() and 0xff) == signature[it] }
        val isImage = startsWith(0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a) ||
            startsWith(0x47, 0x49, 0x46, 0x38, 0x37, 0x61) || startsWith(0x47, 0x49, 0x46, 0x38, 0x39, 0x61) ||
            startsWith(0xff, 0xd8, 0xff) || startsWith(0x42, 0x4d) ||
            (startsWith(0x52, 0x49, 0x46, 0x46) && bytes.size >= 12 && bytes.copyOfRange(8, 12).toString(Charsets.US_ASCII) == "WEBP")
        if (response.code !in 200..299 || !isImage)
            throw AcademicException(AcademicStatus.PAGE_CHANGED, "学校未返回有效的验证码图片，请重新登录")
        return bytes
    }

    /**
     * 下载二进制文件（如教务「学生成绩总表打印」生成的 PDF）。
     *
     * 与 [get] 共用同一会话 Cookie、重定向限制与域名白名单，只是不把响应体按
     * 文本解码 —— PDF 是二进制，按 HTML 字符集解码会直接破坏文件。
     */
    suspend fun getBytes(url: String, referer: String? = null): ByteArray {
        val response = requestBytes("GET", url, null, referer)
        if (response.code !in 200..299) {
            throw AcademicException(
                if (response.code == 401 || response.code == 403) AcademicStatus.SESSION_EXPIRED
                else AcademicStatus.PAGE_CHANGED,
                "教务系统未返回有效文件（HTTP ${response.code}）"
            )
        }
        return response.bytes
    }

        suspend fun postForm(url: String, fields: Iterable<Pair<String, String>>, referer: String? = null, ajax: Boolean = false): AcademicResponse {
        val charset = session.pageCharset ?: runCatching { Charset.forName(school.pageCharset) }.getOrDefault(Charsets.UTF_8)
        val body = FormBody.Builder(charset).apply { fields.forEach { add(it.first, it.second) } }.build()
        return request("POST", url, body, referer, ajax = ajax)
    }

    suspend fun postBody(url: String, body: RequestBody, referer: String? = null): AcademicResponse =
        request("POST", url, body, referer)

    private suspend fun request(method: String, initialUrl: String, body: RequestBody?, referer: String?, ajax: Boolean = false): AcademicResponse {
        val response = requestBytes(method, initialUrl, body, referer, ajax = ajax)
        return AcademicResponse(response.code, response.url, decode(response.bytes, response.contentType), response.headers)
    }

    private data class RawResponse(val code: Int, val url: String, val bytes: ByteArray, val headers: Map<String, List<String>>, val contentType: String?)

    private suspend fun requestBytes(method: String, initialUrl: String, body: RequestBody?, referer: String?, ajax: Boolean = false): RawResponse {
        var url = initialUrl
        var currentMethod = method
        var redirects = 0
        var readRetries = 0
        while (true) {
            session.requireActive()
            val parsed = url.toHttpUrlOrNull()
                ?: throw AcademicException(AcademicStatus.UNTRUSTED_URL, "Invalid academic URL")
            ensureAllowed(parsed)
            val builder = Request.Builder().url(parsed).header("Accept", "text/html,application/json,*/*;q=0.8")
                .header("User-Agent", USER_AGENT)
            if (ajax) builder.header("X-Requested-With", "XMLHttpRequest")
            if (referer != null) builder.header("Referer", referer)
            if (currentMethod == "POST") builder.post(body ?: FormBody.Builder().build()) else builder.get()
            val request = builder.build()
            try {
                execute(request).use {
                session.requireActive()
                if (it.code in 300..399) {
                    val location = it.headers["Location"] ?: throw AcademicException(AcademicStatus.PAGE_CHANGED, "Redirect has no location")

                    if (currentMethod == "POST") {
                        if (it.code == 307 || it.code == 308) throw AcademicException(AcademicStatus.PAGE_CHANGED, "POST redirect requires a new login")
                        currentMethod = "GET"
                    }
                    if (++redirects > 5) throw AcademicException(AcademicStatus.PAGE_CHANGED, "Too many redirects")
                    val next = parsed.resolve(location)?.toString()
                        ?: throw AcademicException(AcademicStatus.UNTRUSTED_URL, "Invalid redirect")
                    ensureAllowed(next.toHttpUrlOrNull() ?: throw AcademicException(AcademicStatus.UNTRUSTED_URL, "Invalid redirect"))
                    url = next
                    continue
                }
                val source = it.body?.source()
                source?.request((MAX_BODY_BYTES + 1).toLong())
                val bytes = source?.buffer?.readByteArray(minOf(source.buffer.size, (MAX_BODY_BYTES + 1).toLong())) ?: ByteArray(0)
                session.requireActive()
                if (bytes.size > MAX_BODY_BYTES) throw AcademicException(AcademicStatus.PAGE_CHANGED, "Academic response is too large")
                if (it.code == 401 || it.code == 403) throw AcademicException(AcademicStatus.SESSION_EXPIRED, "登录已失效，请重新登录")
                if (it.code == 429 || it.code >= 500) throw AcademicException(AcademicStatus.NETWORK_RETRYABLE, "教务系统暂时不可用（HTTP ${it.code}），请稍后重试")
                // 正方会在响应里轮换会话 Cookie，趁这次请求的 token 还有效立刻落盘。
                runCatching { onResponse() }
                return RawResponse(it.code, it.request.url.toString(), bytes, it.headers.toMultimap(), it.headers["Content-Type"])
                }
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                if (readRetries++ < 1) {
                    delay(250)
                    continue
                }
                throw AcademicException(AcademicStatus.NETWORK_RETRYABLE, "无法连接教务系统，请检查网络或稍后重试", e)
            }
        }
    }

    private fun ensureAllowed(url: HttpUrl) {
        // 用「当前实际使用」的协议校验：备用站若为 HTTP，主协议是 HTTPS 会被误判。
        // 这里判定的目的是防意外跨站，不是防用户主动选的备用站。
        val activeProtocol = school.getActiveProtocol()
        val allowed = AcademicUrlPolicy.isAllowed(url.toString(), activeProtocol, allowedHosts)
        if (!allowed) throw AcademicException(AcademicStatus.UNTRUSTED_URL, "请求被拒绝：目标地址不在学校允许范围内（${url.host}）")
        if (activeProtocol.equals("https", true) && url.isHttps.not()) {
            throw AcademicException(AcademicStatus.UNTRUSTED_URL, "当前配置为 HTTPS，不能降级到 HTTP")
        }
    }

    private suspend fun execute(request: Request): Response = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : okhttp3.Callback {
            override fun onFailure(call: Call, e: IOException) { if (continuation.isActive) continuation.resumeWithException(e) }
            override fun onResponse(call: Call, response: Response) { if (continuation.isActive) continuation.resume(response) else response.close() }
        })
    }

    private fun decode(bytes: ByteArray, contentType: String?): String {
        val declaration = Regex("charset\\s*=\\s*['\"]?([A-Za-z0-9_-]+)", RegexOption.IGNORE_CASE)
        val charset = declaration.find(contentType.orEmpty())?.groupValues?.getOrNull(1)
            ?.let { runCatching { Charset.forName(it) }.getOrNull() }
            ?: declaration.find(bytes.take(4096).toByteArray().toString(Charsets.ISO_8859_1))?.groupValues?.getOrNull(1)
                ?.let { runCatching { Charset.forName(it) }.getOrNull() }
            ?: runCatching { Charset.forName(school.pageCharset.ifBlank { "UTF-8" }) }.getOrDefault(Charsets.UTF_8)
        if (contentType.orEmpty().contains("html", true)) session.pageCharset = charset
        return bytes.toString(charset)
    }

    companion object {
        private const val MAX_BODY_BYTES = 5 * 1024 * 1024
        private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 12) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
        private fun defaultClient(cookieJar: okhttp3.CookieJar) = OkHttpClient.Builder().cookieJar(cookieJar)
            .retryOnConnectionFailure(false)
            .followRedirects(false).followSslRedirects(false).connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS).writeTimeout(30, TimeUnit.SECONDS).build()
    }
}
