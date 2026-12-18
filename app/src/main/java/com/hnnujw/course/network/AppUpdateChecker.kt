package com.hnnujw.course.network

import android.util.Log
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** 更新源。Gitee 与 GitHub 是并列的两条更新路线。 */
enum class UpdatePlatform(val label: String, val releasePage: String) {
    GITEE("Gitee", AppUpdateChecker.GITEE_RELEASE_PAGE),
    GITHUB("GitHub", AppUpdateChecker.GITHUB_RELEASE_PAGE)
}

/** 下载线路；同一版本可以同时具备 Gitee、GitHub 加速与 GitHub 直连。 */
enum class UpdateRoute(val label: String) {
    GITEE("Gitee"),
    GITHUB_MIRROR("GitHub 加速"),
    GITHUB("GitHub")
}

/** 一条可用的 APK 下载地址。 */
data class AppUpdateRoute(
    val route: UpdateRoute,
    val url: String
)

/** 最新 Release 的摘要（两端合并后的结果）。 */
data class AppUpdateInfo(
    /** 版本名，如 "1.1.8"（tag 的 v 前缀已剥掉）。 */
    val versionName: String,
    /** Release 说明，已剥掉 Markdown 符号，可直接纯文本展示。 */
    val notes: String,
    /** 首选 APK 直链；找不到 .apk 资产时退回 Release 网页。 */
    val downloadUrl: String,
    /**
     * 强制更新：弹窗不可关闭，必须走一次下载安装才能继续用。
     *
     * 用来兜"不升级就没法用"的版本（例如教务端改了协议、旧版的登录直接失败）。
     * 这**不是**安全边界 —— 用户永远可以直接杀掉进程，它只表达"请务必更新"。
     */
    val forceUpdate: Boolean = false,
    /**
     * 发布说明里声明的安装包 SHA-256（小写，64 位）；没写就是 null。
     *
     * 有了它，装之前就能核对"下下来的包确实是我发布的那个包"。强制更新意味着
     * 用户没有拒绝的余地，那这件事就必须能被证明，而不能只相信 URL 没被改。
     * 解析见 [AppUpdateIntegrity.parseDeclaredSha256]。
     */
    val declaredSha256: String? = null,
    /** 应用内下载按顺序尝试的 APK 直链；没有直链时为空。 */
    val downloadRoutes: List<AppUpdateRoute> = emptyList(),
    /** 本次更新采用的 Release 页面。 */
    val releasePage: String = AppUpdateChecker.GITEE_RELEASE_PAGE,
)

/**
 * 「检查更新」：并行从 Gitee 与 GitHub 拉取最新 Release 后合并。
 *
 * 两个接口都是公开仓库的匿名最新 Release：
 *  - Gitee:  GET /api/v5/repos/{owner}/{repo}/releases/latest
 *  - GitHub: GET /repos/{owner}/{repo}/releases/latest
 *
 * 两端都拿不到时返回失败；只有一端可用时照样能检查与下载。两端都有
 * 同一版本时，会把 Gitee、GitHub 加速、GitHub 直连的 APK 线路合并到一起，
 * 避免把某个平台的临时故障变成所有用户的更新故障。
 *
 * 版本比较按点分段逐段比数字（1.2.10 > 1.2.9），任何一段不是数字就保守地
 * 判为"不提示"，避免把 `beta`、`rc1` 之类的 tag 误报成更新。
 */
object AppUpdateChecker {

    private const val TAG = "AppUpdateChecker"

    const val GITEE_RELEASE_PAGE = "https://gitee.com/Elisoar/hnnu-jiaowu-app/releases"
    const val GITHUB_RELEASE_PAGE = "https://github.com/Elisoar111/hnnu-jiaowu-app/releases"
    const val GITHUB_ACCELERATOR_PREFIX = "https://gh-proxy.com/"

    @Deprecated("请按平台使用 GITEE_RELEASE_PAGE / GITHUB_RELEASE_PAGE")
    const val RELEASE_PAGE = GITEE_RELEASE_PAGE

    private const val GITEE_LATEST_API =
        "https://gitee.com/api/v5/repos/Elisoar/hnnu-jiaowu-app/releases/latest"
    private const val GITHUB_LATEST_API =
        "https://api.github.com/repos/Elisoar111/hnnu-jiaowu-app/releases/latest"

    private val USER_AGENT =
        "Mozilla/5.0 (Linux; Android ${android.os.Build.VERSION.RELEASE}) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

    sealed class Result {
        data class Update(val info: AppUpdateInfo) : Result()
        data class UpToDate(val versionName: String) : Result()
        data class Failure(val message: String) : Result()
    }

    /** 单个更新源解析后的原始 Release。 */
    internal data class SourceRelease(
        val platform: UpdatePlatform,
        val versionName: String,
        val notes: String,
        val forceUpdate: Boolean,
        val declaredSha256: String?,
        val apkUrl: String?,
    )

    /** 两个更新源合并后的结果。 */
    internal data class MergedRelease(
        val versionName: String,
        val notes: String,
        val forceUpdate: Boolean,
        val declaredSha256: String?,
        val routes: List<AppUpdateRoute>,
        val releasePage: String,
    )

    internal sealed interface SourceResult {
        data class Success(val release: SourceRelease) : SourceResult
        data class Failure(val message: String) : SourceResult
    }

    /**
     * 「强制更新」标记。在 `release-notes/` 的 `## notes` 区块里独立占一行写上它，
     * 这一版就会被所有客户端当成必须更新的版本。
     *
     * 标记只认**独立成行**（前后可以留空白），所以正文里正常提到这个词不会被误判；
     * 展示给用户的说明里这一行会被 [notesForDisplay] 摘掉，不会露出一串方括号。
     *
     * 选方括号而不是 `#` 开头，是因为 `scripts/release_notes.sh` 的 `notes_violations`
     * 会拒绝行首带 `#` 的说明（`## notes` 区块靠 `^## <段名>` 切分，notes 里出现
     * `### xxx` 会让剩下的内容在抽取时被整段丢掉）。
     */
    const val FORCE_UPDATE_MARKER = "[force-update]"

    private val forceUpdateLine = Regex("(?im)^[ \\t]*\\[force-update][ \\t]*$")

    /** Release 正文里是否声明了强制更新。 */
    fun isForceUpdate(body: String): Boolean = forceUpdateLine.containsMatchIn(body)

    suspend fun check(currentVersion: String): Result = withContext(Dispatchers.IO) {
        val client = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
        try {
            val (gitee, github) = coroutineScope {
                val giteeTask = async { fetchSource(UpdatePlatform.GITEE, client) }
                val githubTask = async { fetchSource(UpdatePlatform.GITHUB, client) }
                giteeTask.await() to githubTask.await()
            }

            val merged = mergeSourceResults(gitee, github) ?: run {
                val messages = listOf(gitee, github)
                    .filterIsInstance<SourceResult.Failure>()
                    .map { it.message }
                    .distinct()
                return@withContext Result.Failure(
                    messages.singleOrNull() ?: "Gitee：${messages.getOrElse(0) { "不可用" }}；" +
                        "GitHub：${messages.getOrElse(1) { "不可用" }}"
                )
            }

            if (!isNewer(merged.versionName, currentVersion)) {
                return@withContext Result.UpToDate(merged.versionName)
            }

            Result.Update(
                AppUpdateInfo(
                    versionName = merged.versionName,
                    notes = merged.notes,
                    downloadUrl = merged.routes.firstOrNull()?.url ?: merged.releasePage,
                    forceUpdate = merged.forceUpdate,
                    declaredSha256 = merged.declaredSha256,
                    downloadRoutes = merged.routes,
                    releasePage = merged.releasePage,
                )
            )
        } catch (e: Exception) {
            Log.w(TAG, "check update failed", e)
            Result.Failure(if (e.message.isNullOrBlank()) "网络异常，请稍后重试" else e.message ?: "网络异常")
        }
    }

    /**
     * 从单个平台拉取最新 Release。任何异常都转成 [SourceResult.Failure]，
     * 这样一端故障不会取消另一端的并发请求。
     */
    private fun fetchSource(platform: UpdatePlatform, client: OkHttpClient): SourceResult {
        val api = when (platform) {
            UpdatePlatform.GITEE -> GITEE_LATEST_API
            UpdatePlatform.GITHUB -> GITHUB_LATEST_API
        }
        val request = Request.Builder()
            .url(api)
            .header("User-Agent", USER_AGENT)
            .apply {
                if (platform == UpdatePlatform.GITHUB) {
                    header("Accept", "application/vnd.github+json")
                    header("X-GitHub-Api-Version", "2022-11-28")
                }
            }
            .build()
        return try {
            client.newCall(request).execute().use { resp ->
                // 两个平台的 releases/latest 在仓库还没有任何已发布 Release 时都返回 404，
                // 这不是网络故障，给出明确提示而不是笼统的"检查更新失败"。
                when {
                    resp.code == 404 ->
                        SourceResult.Failure("${platform.label} 仓库还没有发布任何版本")
                    platform == UpdatePlatform.GITHUB && resp.code == 403 ->
                        SourceResult.Failure("GitHub 接口请求受限（403），请稍后重试")
                    !resp.isSuccessful ->
                        SourceResult.Failure("${platform.label} 服务返回 ${resp.code}")
                    else -> {
                        val body = resp.body?.string().orEmpty()
                        val release = parseRelease(platform, body)
                        if (release == null) {
                            SourceResult.Failure("${platform.label} 未解析到版本号")
                        } else {
                            SourceResult.Success(release)
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "fetch ${platform.label} release failed", e)
            SourceResult.Failure(
                "${platform.label} 连接失败：" +
                    (e.message?.takeIf { it.isNotBlank() } ?: "网络异常，请稍后重试")
            )
        }
    }

    /** 把单个平台的 Release JSON 转成 [SourceRelease]；解析不出 tag 时返回 null。 */
    internal fun parseRelease(platform: UpdatePlatform, body: String): SourceRelease? = runCatching {
        val json = JSONObject(body)
        val tag = json.optString("tag_name", "").removePrefix("v").removePrefix("V").trim()
        if (tag.isEmpty()) return null
        val rawBody = json.optString("body", "")
        // 只有 .apk 资产才是安装包。同一个 Release 下还会自动挂上源码压缩包，
        // 它们排在前面的可能性不小，所以必须按扩展名严格挑，绝不能把源码包当安装包下下来。
        val apkUrl = json.optJSONArray("assets")?.let { arr ->
            (0 until arr.length()).asSequence()
                .mapNotNull { arr.optJSONObject(it) }
                .firstOrNull { it.optString("name", "").endsWith(".apk", ignoreCase = true) }
                ?.optString("browser_download_url")
                ?.takeIf { it.isNotBlank() }
        }
        SourceRelease(
            platform = platform,
            versionName = tag,
            notes = notesForDisplay(rawBody),
            forceUpdate = isForceUpdate(rawBody),
            declaredSha256 = AppUpdateIntegrity.parseDeclaredSha256(rawBody),
            apkUrl = apkUrl,
        )
    }.getOrNull()

    /** GitHub 直链的加速地址：在原始 URL 前拼接加速前缀。 */
    internal fun acceleratedGithubUrl(url: String): String = GITHUB_ACCELERATOR_PREFIX + url

    /** 为某个平台的 APK 直链生成下载路线（GitHub 额外附带加速线路）。 */
    internal fun routesFor(platform: UpdatePlatform, apkUrl: String?): List<AppUpdateRoute> {
        if (apkUrl.isNullOrBlank()) return emptyList()
        return when (platform) {
            UpdatePlatform.GITEE -> listOf(AppUpdateRoute(UpdateRoute.GITEE, apkUrl))
            UpdatePlatform.GITHUB -> listOf(
                AppUpdateRoute(UpdateRoute.GITHUB_MIRROR, acceleratedGithubUrl(apkUrl)),
                AppUpdateRoute(UpdateRoute.GITHUB, apkUrl),
            )
        }
    }

    /**
     * 合并两个平台的检查结果。
     *
     * - 两端都失败返回 null；
     * - 只有一端成功就用那一端；
     * - 两端成功且版本相同，合并说明与全部下载路线（Gitee → GitHub 加速 → GitHub 直连）；
     * - 两端版本不同，取版本更高的那端，避免把旧发布当成最新版。
     */
    internal fun mergeSourceResults(
        gitee: SourceResult,
        github: SourceResult,
    ): MergedRelease? {
        val g = (gitee as? SourceResult.Success)?.release
        val h = (github as? SourceResult.Success)?.release
        if (g == null && h == null) return null
        if (g == null) return h!!.toMerged()
        if (h == null) return g.toMerged()

        val pickGithub = isNewer(h.versionName, g.versionName)
        val pickGitee = isNewer(g.versionName, h.versionName)
        if (pickGithub) return h.toMerged()
        if (pickGitee) return g.toMerged()

        // 版本相同：两条更新路线都保留，Gitee 排前面以兼容旧版本用户。
        val routes = buildList {
            addAll(routesFor(UpdatePlatform.GITEE, g.apkUrl))
            addAll(routesFor(UpdatePlatform.GITHUB, h.apkUrl))
        }.distinctBy { it.url }
        return MergedRelease(
            versionName = g.versionName,
            notes = g.notes.ifBlank { h.notes },
            forceUpdate = g.forceUpdate || h.forceUpdate,
            declaredSha256 = g.declaredSha256 ?: h.declaredSha256,
            routes = routes,
            releasePage = UpdatePlatform.GITEE.releasePage,
        )
    }

    private fun SourceRelease.toMerged(): MergedRelease = MergedRelease(
        versionName = versionName,
        notes = notes,
        forceUpdate = forceUpdate,
        declaredSha256 = declaredSha256,
        routes = routesFor(platform, apkUrl),
        releasePage = platform.releasePage,
    )

    fun isNewer(remote: String, current: String): Boolean {
        val r = remote.split('.').map { it.trim().toIntOrNull() }
        val c = current.split('.').map { it.trim().toIntOrNull() }
        if (r.any { it == null } || c.any { it == null }) return false
        for (i in 0 until maxOf(r.size, c.size)) {
            val rv = r.getOrElse(i) { 0 } ?: 0
            val cv = c.getOrElse(i) { 0 } ?: 0
            if (rv != cv) return rv > cv
        }
        return false
    }

    /**
     * Release 正文里给用户看的那一半：只摘掉 [FORCE_UPDATE_MARKER] 标记行，其余原样保留。
     *
     * 以前这里会把 Markdown 一律剥成纯文本（标题号、`**加粗**`、行内代码、链接语法，
     * 列表符号换成「·」），因为弹窗那时只能用普通 `Text` 渲染，留着标记就会露出一串
     * 星号和井号。现在弹窗走 `MarkdownText`，**保留标记才是对的**：说明里写加粗和列表
     * 就是为了让层次看得出来，剥掉等于白写。
     *
     * 唯一必须剥的仍然只有标记行——那是给机器看的。
     */
    fun notesForDisplay(body: String): String = body
        .replace(forceUpdateLine, "")
        // 校验和行同理：机器读的，露出来只是一串十六进制。
        .let(AppUpdateIntegrity::stripDeclaredSha256)
        .lines()
        .joinToString("\n")
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()
}
