package com.hnnujw.course.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 版本比较与「强制更新」标记的解析。
 *
 * 这几条都是**纯函数**，也正是最容易悄悄改坏的地方：标记漏识别会让一个
 * 「不升就用不了」的版本变成可选更新，标记误识别会让正常版本弹窗关不掉。
 */
class AppUpdateCheckerTest {

    // ── 强制更新标记 ────────────────────────────────────────────────────────

    @Test
    fun `独立一行的方括号标记被识别为强制更新`() {
        val body = "[force-update]\n修好了登录失败的问题"
        assertTrue(AppUpdateChecker.isForceUpdate(body))
    }

    @Test
    fun `标记前后有空格也能识别`() {
        assertTrue(AppUpdateChecker.isForceUpdate("说明第一行\n   [FORCE-UPDATE]  \n说明第二行"))
    }

    @Test
    fun `正文里提到这个词但不独立成行时不算强制更新`() {
        val body = "本次不是 [force-update] 版本，只是普通修复"
        assertFalse(AppUpdateChecker.isForceUpdate(body))
    }

    @Test
    fun `普通更新说明不会被误判`() {
        assertFalse(AppUpdateChecker.isForceUpdate("· 修复了课表在跨周时的显示问题\n· 优化启动速度"))
    }

    @Test
    fun `展示给用户的说明里会剥掉标记行`() {
        val notes = AppUpdateChecker.notesForDisplay("[force-update]\n· 修复了登录失败\n· 优化启动速度")
        assertFalse("标记不该出现在用户可见的说明里: $notes", notes.contains("force-update"))
        assertTrue(notes.contains("修复了登录失败"))
        assertTrue(notes.contains("优化启动速度"))
    }

    // ── 版本比较 ───────────────────────────────────────────────────────────

    @Test
    fun `逐段比数字而不是按字符串比`() {
        // 字符串比较会把 "1.2.10" 判成小于 "1.2.9"，这是最经典的一次误判。
        assertTrue(AppUpdateChecker.isNewer("1.2.10", "1.2.9"))
        assertFalse(AppUpdateChecker.isNewer("1.2.9", "1.2.10"))
    }

    @Test
    fun `段数不同时短的那边按零补`() {
        assertTrue(AppUpdateChecker.isNewer("1.3", "1.2.9"))
        assertFalse(AppUpdateChecker.isNewer("1.2", "1.2.0"))
    }

    @Test
    fun `相同版本不算更新`() {
        assertFalse(AppUpdateChecker.isNewer("1.2.5", "1.2.5"))
    }

    @Test
    fun `带非数字段的版本保守判为不更新`() {
        // beta / rc1 这类 tag 宁可漏报，也不能把预发布版当成正式更新推给所有人。
        assertFalse(AppUpdateChecker.isNewer("1.3.0-beta", "1.2.5"))
        assertFalse(AppUpdateChecker.isNewer("1.3.0", "1.2.5-rc1"))
    }

    // ── 交给更新弹窗的说明（现在由 MarkdownText 渲染，标记要留着）────────────

    @Test
    fun `Markdown 标记原样留给弹窗渲染，不再剥成纯文本`() {
        // 弹窗已经能渲染 Markdown，这里再剥一次等于把写说明的人想表达的层次抹掉。
        val notes = AppUpdateChecker.notesForDisplay("## 更新内容\n\n**重要**：修复了崩溃\n\n- 细节一")
        assertEquals("## 更新内容\n\n**重要**：修复了崩溃\n\n- 细节一", notes)
    }

    @Test
    fun `摘掉标记行后不会留下连续空行`() {
        val notes = AppUpdateChecker.notesForDisplay("第一段\n\n[force-update]\n\n第二段")
        assertFalse("标记不该出现在用户可见的说明里: $notes", notes.contains("force-update"))
        assertEquals("第一段\n\n第二段", notes)
    }

    // ── 双源合并：Gitee 与 GitHub 并列 ───────────────────────────────────────

    private fun release(
        platform: UpdatePlatform,
        version: String,
        apkUrl: String? = "https://example.com/v$version/app-release.apk",
        notes: String = "$platform $version 更新",
        force: Boolean = false,
        sha: String? = null,
    ) = AppUpdateChecker.SourceRelease(
        platform = platform,
        versionName = version,
        notes = notes,
        forceUpdate = force,
        declaredSha256 = sha,
        apkUrl = apkUrl,
    )

    private fun ok(release: AppUpdateChecker.SourceRelease) =
        AppUpdateChecker.SourceResult.Success(release)

    private fun failed(message: String) = AppUpdateChecker.SourceResult.Failure(message)

    @Test
    fun `同版本双源合并保留 Gitee、GitHub 加速与 GitHub 直连三条路线`() {
        val gitee = release(
            UpdatePlatform.GITEE,
            "1.3.8",
            apkUrl = "https://gitee.com/Elisoar/hnnu-jiaowu-app/releases/download/v1.3.8/app-release.apk",
        )
        val github = release(
            UpdatePlatform.GITHUB,
            "1.3.8",
            apkUrl = "https://github.com/Elisoar111/hnnu-jiaowu-app/releases/download/v1.3.8/app-release.apk",
        )
        val merged = AppUpdateChecker.mergeSourceResults(ok(gitee), ok(github))!!
        assertEquals("1.3.8", merged.versionName)
        assertEquals(
            listOf(UpdateRoute.GITEE, UpdateRoute.GITHUB_MIRROR, UpdateRoute.GITHUB),
            merged.routes.map { it.route }
        )
        assertEquals(
            "https://gh-proxy.com/https://github.com/Elisoar111/hnnu-jiaowu-app/releases/download/v1.3.8/app-release.apk",
            merged.routes[1].url
        )
    }

    @Test
    fun `加速地址是在 GitHub 直链前拼接前缀`() {
        val direct = "https://github.com/Elisoar111/hnnu-jiaowu-app/releases/download/v1.3.8/app-release.apk"
        assertEquals(
            "https://gh-proxy.com/$direct",
            AppUpdateChecker.acceleratedGithubUrl(direct)
        )
    }

    @Test
    fun `双源版本不同时选择更高版本并只保留其下载路线`() {
        val gitee = release(UpdatePlatform.GITEE, "1.3.7")
        val github = release(UpdatePlatform.GITHUB, "1.3.8")
        val merged = AppUpdateChecker.mergeSourceResults(ok(gitee), ok(github))!!
        assertEquals("1.3.8", merged.versionName)
        assertEquals(
            listOf(UpdateRoute.GITHUB_MIRROR, UpdateRoute.GITHUB),
            merged.routes.map { it.route }
        )
        assertEquals(AppUpdateChecker.GITHUB_RELEASE_PAGE, merged.releasePage)
    }

    @Test
    fun `一端失败时仍使用另一端的更新`() {
        val github = release(UpdatePlatform.GITHUB, "1.3.8")
        val merged = AppUpdateChecker.mergeSourceResults(failed("Gitee 超时"), ok(github))!!
        assertEquals("1.3.8", merged.versionName)
        assertTrue(merged.routes.any { it.route == UpdateRoute.GITHUB })
    }

    @Test
    fun `两端都失败时没有合并结果`() {
        assertEquals(
            null,
            AppUpdateChecker.mergeSourceResults(failed("Gitee 超时"), failed("GitHub 超时"))
        )
    }

    @Test
    fun `同版本合并时强制标记、说明与校验和互补`() {
        val gitee = release(
            UpdatePlatform.GITEE,
            "1.3.8",
            notes = "",
            force = false,
            sha = null,
        )
        val github = release(
            UpdatePlatform.GITHUB,
            "1.3.8",
            notes = "GitHub 说明",
            force = true,
            sha = "a".repeat(64),
        )
        val merged = AppUpdateChecker.mergeSourceResults(ok(gitee), ok(github))!!
        assertEquals("GitHub 说明", merged.notes)
        assertTrue(merged.forceUpdate)
        assertEquals("a".repeat(64), merged.declaredSha256)
    }

    @Test
    fun `解析 Release 时只挑 apk 资产并忽略源码包`() {
        val body = """
            {
              "tag_name": "v1.3.8",
              "body": "更新说明",
              "assets": [
                {"name": "v1.3.8.zip", "browser_download_url": "https://example.com/source.zip"},
                {"name": "v1.3.8.tar.gz", "browser_download_url": "https://example.com/source.tar.gz"},
                {"name": "app-release.apk", "browser_download_url": "https://example.com/app-release.apk"}
              ]
            }
        """.trimIndent()
        val parsed = AppUpdateChecker.parseRelease(UpdatePlatform.GITHUB, body)!!
        assertEquals("1.3.8", parsed.versionName)
        assertEquals("https://example.com/app-release.apk", parsed.apkUrl)
    }

    @Test
    fun `解析 Release 时没有 apk 资产返回空直链`() {
        val body = """
            {
              "tag_name": "1.3.8",
              "body": "仅源码",
              "assets": [
                {"name": "v1.3.8.zip", "browser_download_url": "https://example.com/source.zip"}
              ]
            }
        """.trimIndent()
        val parsed = AppUpdateChecker.parseRelease(UpdatePlatform.GITEE, body)!!
        assertEquals(null, parsed.apkUrl)
        assertTrue(AppUpdateChecker.routesFor(UpdatePlatform.GITEE, parsed.apkUrl).isEmpty())
    }
}
