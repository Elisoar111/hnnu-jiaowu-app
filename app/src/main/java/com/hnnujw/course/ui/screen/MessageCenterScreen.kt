package com.hnnujw.course.ui.screen

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hnnujw.course.academic.AcademicCookieSync
import com.hnnujw.course.academic.AcademicMessage
import com.hnnujw.course.academic.AcademicMessageDetail
import com.hnnujw.course.academic.MessageCenterManager
import com.hnnujw.course.academic.MessageCenterNotifier
import com.hnnujw.course.academic.MessageCenterResult
import com.hnnujw.course.model.SchoolConfig
import com.hnnujw.course.manager.UserManager
import com.hnnujw.course.ui.system.GlassPageScaffold
import com.hnnujw.course.ui.system.GlassToaster
import com.hnnujw.course.ui.system.PagePadding
import com.hnnujw.course.ui.system.SystemIconButton
import com.hnnujw.course.ui.system.SystemLoadingState
import com.hnnujw.course.ui.system.SystemPrimaryButton
import com.hnnujw.course.ui.system.SystemSegmentedControl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 列表页的错误态：需要登录 / 解析失败（可回退网页）。 */
private sealed class MessageError {
    abstract val message: String
    data class NeedLogin(override val message: String) : MessageError()
    data class Failure(override val message: String, val webUrl: String) : MessageError()
}

/** 详情页状态。 */
private sealed class DetailState {
    data object Loading : DetailState()
    data class Content(val detail: AcademicMessageDetail) : DetailState()
    data class Error(val message: String) : DetailState()
}

@Composable
fun MessageCenterScreen(
    school: SchoolConfig?,
    accountKey: String,
    onOpenWeb: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var messages by remember { mutableStateOf<List<AcademicMessage>>(emptyList()) }
    var error by remember { mutableStateOf<MessageError?>(null) }
    var loading by remember { mutableStateOf(true) }
    var detail by remember { mutableStateOf<DetailState?>(null) }
    // 🔴 详情页打开时拦一下系统返回键（返回键 / 侧滑）：先回消息列表，
    // 而不是让默认行为 finish 整个 Activity 把用户踢回「我的」页 ——
    // 与顶栏返回箭头（detail != null 时回列表）同一口径。
    BackHandler(enabled = detail != null) { detail = null }
    /**
     * 顶部筛选：0 = 未读（默认，在左）、1 = 已读。
     *
     * 为什么默认停在未读：进消息中心的人是想看**还有什么没看**，
     * 已读那一堆是"查旧账"时才翻的，不该抢默认位。
     */
    var filterTab by remember { mutableIntStateOf(0) }

    // 未读数走全局 state：在详情里读掉一条之后，「我的」页入口的红点也当帧消失
    val unread = MessageCenterManager.unread

    suspend fun reload() {
        loading = true
        error = null
        // 本轮刷新会让服务端**续期 Cookie**（正方每访问一次可能下发新值，旧的作废）。
        // 拿住 token：请求结束后要把新 Cookie 落盘，否则下次冷启动会从持久化
        // 恢复出一张已作废的旧票 —— 表现为「刚在消息中心刷新成功，重进却提示登录失效」。
        val token = UserManager.getInstance().sessionState.token
        val result = MessageCenterManager.load(context, school, accountKey)
        withContext(Dispatchers.IO) { AcademicCookieSync.persistAfter(school, token) }
        withContext(Dispatchers.Main) {
            when (result) {
                is MessageCenterResult.Success -> {
                    messages = result.messages
                    // 用户已经看到这批消息了：只更新播报基线，不要再弹一次系统通知
                    MessageCenterNotifier.markSeen(context, accountKey, result.messages)
                }
                is MessageCenterResult.NeedLogin -> {
                    error = MessageError.NeedLogin(result.message)
                    MessageCenterManager.publishUnread(messages)
                }
                is MessageCenterResult.Failure -> {
                    error = MessageError.Failure(result.message, result.webUrl)
                    MessageCenterManager.publishUnread(messages)
                }
            }
            loading = false
        }
    }

    fun openMessage(message: AcademicMessage) {
        // 乐观标记已读：写回缓存 + 刷新未读计数
        messages = messages.map { if (it.id == message.id) it.copy(read = true) else it }
        // 写盘走 IO：别让一条 JSON 落盘卡在点击回调的主线程里。
        scope.launch(Dispatchers.IO) {
            MessageCenterManager.writeCache(context, accountKey, messages)
        }
        MessageCenterManager.publishUnread(messages)
        // 列表接口里已经带了正文（正方 `xxnr`）：这种消息没有独立详情页，
        // 就地展示即可，不必再打一次网络，也不会撞上"无法加载消息详情"。
        if (message.detailUrl.isBlank()) {
            detail = DetailState.Content(
                AcademicMessageDetail(
                    title = message.title,
                    sender = message.sender,
                    sendTime = message.sendTime,
                    content = message.content.ifBlank { message.summary }
                )
            )
            return
        }
        detail = DetailState.Loading
        scope.launch(Dispatchers.IO) {
            val loaded = MessageCenterManager.loadDetail(school, accountKey, message.detailUrl)
            withContext(Dispatchers.Main) {
                detail = if (loaded != null && loaded.content.isNotBlank()) {
                    DetailState.Content(loaded)
                } else {
                    // 详情页取不到（链接过期 / 结构变了）时，退回列表里带的正文，
                    // 而不是给用户一句"无法加载"
                    DetailState.Content(
                        AcademicMessageDetail(
                            title = loaded?.title?.ifBlank { message.title } ?: message.title,
                            sender = message.sender,
                            sendTime = message.sendTime,
                            content = message.content.ifBlank { message.summary }
                        )
                    )
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        // 离线优先：先展示缓存，再刷新。读盘走 IO —— 缓存是几十条带正文的 JSON。
        val cached = withContext(Dispatchers.IO) {
            MessageCenterManager.readCache(context, accountKey)
        }
        cached?.let {
            MessageCenterManager.publishUnread(it)
            messages = it
            loading = false
        }
        reload()
    }

    GlassPageScaffold(
        title = if (detail != null) "消息详情" else "消息中心",
        subtitle = if (detail == null && unread > 0) "未读 $unread" else null,
        onBack = {
            if (detail != null) detail = null else onBack()
        },
        actions = {
            if (detail == null) {
                // 一键已读：把当前列表里的消息全部标为已读（本地），红点随之消失。
                // 常显（同二课消息页的 DoneAll 图标，仅点击无长按），无未读时点了只提示。
                SystemIconButton(Icons.Default.DoneAll, "一键已读", {
                    if (unread > 0) {
                        scope.launch(Dispatchers.IO) {
                            MessageCenterManager.markAllRead(context, accountKey, messages)
                        }
                        messages = messages.map { if (it.read) it else it.copy(read = true) }
                        // 与二课消息页同一句反馈：标完已读必须有回音，否则用户会怀疑没生效
                        GlassToaster.show("已全部标为已读")
                    } else {
                        GlassToaster.show("没有未读消息")
                    }
                })
                SystemIconButton(Icons.Default.Refresh, "刷新", {
                    scope.launch(Dispatchers.IO) {
                        // 手动刷新先用最新登录状态：正方 Cookie 轮换后旧值可能已作废。
                        com.hnnujw.course.utils.SessionRenewer.refreshCookieForManualRefresh()
                        reload()
                    }
                })
            }
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = PagePadding, vertical = 12.dp)
        ) {
            when (val d = detail) {
                is DetailState.Loading -> {
                    // 全站统一的玻璃加载态（不再是裸 Material 转圈）：带文案，观感一致
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        SystemLoadingState("正在读取消息正文…")
                    }
                }
                is DetailState.Content -> DetailView(d.detail)
                is DetailState.Error -> ErrorView(d.message, webUrl = school?.getFullBasePath()?.trimEnd('/').orEmpty(), onOpenWeb)
                null -> when {
                    loading && messages.isEmpty() && error == null -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            SystemLoadingState("正在读取消息…")
                        }
                    }
                    error != null -> {
                        val e = error!!
                        ErrorView(
                            message = e.message,
                            webUrl = if (e is MessageError.Failure) e.webUrl else school?.getFullBasePath()?.trimEnd('/').orEmpty(),
                            onOpenWeb = onOpenWeb
                        )
                    }
                    messages.isEmpty() -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("暂无消息", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    else -> {
                        // 排序：组内按时间倒序（最新在最上）。
                        // 列表来源（缓存 / 网络）可能没排过序，这里再排一次，
                        // 保证"最新消息在最上方"在任何数据来源下都成立。
                        val ordered = messages.sortedByDescending { it.sendTime }
                        val unreadList = ordered.filter { !it.read }
                        val readList = ordered.filter { it.read }
                        val visible = if (filterTab == 0) unreadList else readList
                        Column(
                            Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // 未读 / 已读 切换。走全站统一的液态玻璃分段控件：
                            // 轨道是 Navigation 档材质、指示片是 Interactive 档，
                            // 33+ 走真折射、31/32 走离屏折射、更低版本退回模糊 + 色散。
                            SystemSegmentedControl(
                                options = listOf(
                                    if (unreadList.isEmpty()) "未读" else "未读 ${unreadList.size}",
                                    if (readList.isEmpty()) "已读" else "已读 ${readList.size}"
                                ),
                                selectedIndex = filterTab,
                                onSelect = { filterTab = it },
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (visible.isEmpty()) {
                                Box(
                                    Modifier.fillMaxWidth().padding(top = 48.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        if (filterTab == 0) "暂无未读消息" else "暂无已读消息",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                visible.forEach { MessageRow(it, ::openMessage) }
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailView(detail: AcademicMessageDetail) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (detail.title.isNotBlank()) {
            Text(detail.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
        }
        val meta = listOfNotNull(
            detail.sender.takeIf { it.isNotBlank() },
            detail.sendTime.takeIf { it.isNotBlank() }
        ).joinToString(" · ")
        if (meta.isNotBlank()) {
            Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                detail.content.ifBlank { "（无正文内容）" },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(14.dp)
            )
        }
    }
}

@Composable
private fun MessageRow(message: AcademicMessage, onClick: (AcademicMessage) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = { onClick(message) }),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (message.read) Spacer(Modifier.width(8.dp)) else Box(
                // 先 padding 再 size：反过来会让 8dp 的圆点在扣掉 6dp 内边距后只剩一条 8x2 的窄片。
                Modifier.padding(top = 6.dp).size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    message.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (message.read) FontWeight.Normal else FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                val sub = listOfNotNull(
                    message.sender.takeIf { it.isNotBlank() },
                    message.sendTime.takeIf { it.isNotBlank() }
                ).joinToString(" · ")
                if (sub.isNotBlank()) {
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                // 站点的 xxbtjc 是「标题简称」，多数时候就是把 xxbt 截断加省略号。
                // 两段都画出来等于同一句话写了两遍，所以只在简称确实不是标题前缀时才显示。
                val summary = message.summary.trim()
                val title = message.title.trim()
                val shortForm = summary.removeSuffix("...").removeSuffix("…").trim()
                if (summary.isNotBlank() && !title.startsWith(shortForm)) {
                    Text(
                        summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun ErrorView(message: String, webUrl: String, onOpenWeb: (String) -> Unit) {
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(48.dp))
        Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (webUrl.isNotBlank()) {
            SystemPrimaryButton("在教务网页查看", { onOpenWeb(webUrl) }, Modifier.fillMaxWidth(0.8f))
        }
    }
}

// 供入口角标复用：读取未读数（不触发网络）。
fun messageCenterUnread(context: Context, accountKey: String): Int {
    MessageCenterManager.refreshUnreadFromCache(context, accountKey)
    return MessageCenterManager.unread
}
