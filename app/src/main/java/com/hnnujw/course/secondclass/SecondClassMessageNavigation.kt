package com.hnnujw.course.secondclass

/**
 * 第二课堂消息点击后的目标页。
 *
 * 规则来自站点消息页的 `onClick`：消息本身没有现成的路由字段，而是由
 * `type` / `subType` 决定页面种类，再由 `extras.jumpInfo` 提供目标主键。
 * 这里把网页端的分支收成一个纯函数，界面层只负责执行跳转。
 */
sealed class SecondClassMessageDestination {
    data class Activity(val activityId: Int) : SecondClassMessageDestination()
    data class Application(val applicationId: Int) : SecondClassMessageDestination()
    data class HistoricalActivity(val activityId: Int) : SecondClassMessageDestination()
    data class Announcement(val noticeId: String) : SecondClassMessageDestination()
    data object Messages : SecondClassMessageDestination()
    data class Unsupported(val type: Int, val subType: Int) : SecondClassMessageDestination()
}

object SecondClassMessageNavigation {
    fun resolve(message: SecondClassMessage): SecondClassMessageDestination =
        resolve(message.type, message.subType, message.jumpInfo)

    internal fun resolve(type: Int, subType: Int, jumpInfo: String): SecondClassMessageDestination {
        val raw = jumpInfo.trim()
        return when {
            // 网页端活动通知：subType=34 回到消息列表，其余进入活动详情。
            type == 2 && subType == 34 -> SecondClassMessageDestination.Messages
            type == 2 -> positiveInt(raw)
                ?.let(SecondClassMessageDestination::Activity)
                ?: unsupported(type, subType)

            // 网页端积分申报通知进入 #/MyProjectShow/:id；subType=128 是“已删除申报”列表，
            // App 暂未内置该列表，不能错误地当成一条正常申报打开。
            type == 4 && subType == 128 -> unsupported(type, subType)
            type == 4 -> positiveInt(raw)
                ?.let(SecondClassMessageDestination::Application)
                ?: unsupported(type, subType)

            // 历史活动通知使用独立详情接口，jumpInfo 是历史活动 id。
            type == 135 -> positiveInt(raw)
                ?.let(SecondClassMessageDestination::HistoricalActivity)
                ?: unsupported(type, subType)

            // 公告的 jumpInfo 是完整网页地址（末尾为公告 id），也可以直接是 id。
            type == 131 -> noticeId(raw)
                ?.let(SecondClassMessageDestination::Announcement)
                ?: unsupported(type, subType)

            else -> unsupported(type, subType)
        }
    }

    private fun positiveInt(raw: String): Int? =
        raw.toIntOrNull()?.takeIf { it > 0 }

    private fun noticeId(raw: String): String? =
        raw.substringAfterLast('/')
            .substringBefore('?')
            .substringBefore('#')
            .trim()
            .takeIf { it.isNotEmpty() }

    private fun unsupported(type: Int, subType: Int) =
        SecondClassMessageDestination.Unsupported(type, subType)
}

/** 公告正文是富文本；详情页只做纯文本展示，这里负责保留段落换行并去掉 HTML 标签。 */
internal fun secondClassHtmlToPlainText(html: String): String {
    if (html.isBlank()) return ""
    val withBreaks = html
        .replace(Regex("(?i)<br\\s*/?>"), "\n")
        .replace(Regex("(?i)</(p|div|li|h[1-6]|tr|section)>"), "\n")
    return withBreaks
        .replace(Regex("(?s)<[^>]+>"), "")
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace(Regex("[\\t ]+"), " ")
        .replace(Regex("\\n[ \\t]+"), "\n")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()
}
