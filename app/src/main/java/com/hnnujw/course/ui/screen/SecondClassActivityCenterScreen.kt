package com.hnnujw.course.ui.screen

import android.graphics.Bitmap
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.hnnujw.course.secondclass.SecondClassActivity
import com.hnnujw.course.secondclass.SecondClassActivityDetail
import com.hnnujw.course.secondclass.SecondClassActivityNotice
import com.hnnujw.course.secondclass.SecondClassActivityPhase
import com.hnnujw.course.secondclass.SecondClassActivitySort
import com.hnnujw.course.secondclass.SecondClassActivityStage
import com.hnnujw.course.secondclass.SecondClassActivityStatus
import com.hnnujw.course.secondclass.SecondClassAnnouncementDetail
import com.hnnujw.course.secondclass.SecondClassAttachment
import com.hnnujw.course.secondclass.SecondClassAuditRecord
import com.hnnujw.course.secondclass.SecondClassEnrollAnswer
import com.hnnujw.course.secondclass.SecondClassEnrollField
import com.hnnujw.course.secondclass.SecondClassHistoryActivityDetail
import com.hnnujw.course.secondclass.resolveActivityCoverUrl
import com.hnnujw.course.secondclass.secondClassHtmlToPlainText
import com.hnnujw.course.ui.system.GlassDatePickerDialog
import com.hnnujw.course.ui.system.GlassOptionWheelDialog
import com.hnnujw.course.ui.system.GlassPageScaffold
import com.hnnujw.course.ui.system.GlassProgressBar
import com.hnnujw.course.ui.system.GlassTextField
import com.hnnujw.course.ui.system.InsetGroupedSection
import com.hnnujw.course.ui.system.PagePadding
import com.hnnujw.course.ui.system.SystemCard
import com.hnnujw.course.ui.system.SystemConfirmDialog
import com.hnnujw.course.ui.system.SystemDialog
import com.hnnujw.course.ui.system.SystemEmptyState
import com.hnnujw.course.ui.system.SystemActionMenu
import com.hnnujw.course.ui.system.SystemIconButton
import com.hnnujw.course.ui.system.SystemLoadingState
import com.hnnujw.course.ui.system.SystemMenuAction
import com.hnnujw.course.ui.system.SystemPrimaryButton
import com.hnnujw.course.ui.system.SystemSecondaryButton
import com.hnnujw.course.ui.system.SystemSegmentedControl
import com.hnnujw.course.ui.theme.SemanticDanger
import com.hnnujw.course.ui.theme.SemanticSuccess
import com.hnnujw.course.ui.theme.SemanticWarning
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 活动列表本地筛选的日志标签（与 Route 侧同名前缀，便于一起过滤 logcat）。 */
private const val FILTER_TAG = "SecondClassActivity"

/**
 * 第二课堂「活动中心」的全部可渲染状态。由 [com.hnnujw.course.ui.route.SecondClassActivityCenterRoute] 组装。
 */
data class SecondClassActivityCenterUi(
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val loadingMore: Boolean = false,
    /**
     * 上一页拉取失败。为 true 时**停止自动翻页**，由用户点页脚「加载失败，点击重试」再发起，
     * 否则 loadingMore 在 true/false 之间翻转会把尾部的 LaunchedEffect 反复唤醒 → 请求风暴。
     */
    val loadMoreError: Boolean = false,
    val error: String = "",
    /**
     * 二课凭据缺失或已失效。为 true 时空列表要显示「去绑定」引导，
     * 而不是那句会误导人的「没有符合条件的活动」—— 用户会以为真没活动可报。
     */
    val needBind: Boolean = false,
    /** 0 活动 / 1 已报 / 2 申报 / 3 消息 / 4 成绩单（见 [TABS] 的说明，别按旧下标理解） */
    val tab: Int = 0,
    val keyword: String = "",
    val categories: List<com.hnnujw.course.secondclass.SecondClassActivityCategory> = emptyList(),
    val classifyId: String = "",
    val sort: SecondClassActivitySort = SecondClassActivitySort.Default,
    val activities: List<SecondClassActivity> = emptyList(),
    val hasMore: Boolean = false,
    val myActivities: List<SecondClassActivity> = emptyList(),
    val myHasMore: Boolean = false,
    /**
     * 「已取消」的报名（站点 `/activity/my-cancel-list`）。
     *
     * 不能从 [myActivities] 里筛：`/activity/my-list` 的 `status` 是**活动阶段码**
     * （4/5/6/7/8–12），已取消的报名在那边根本不出现，站点也是单开一个 tab。
     */
    val myCanceled: List<SecondClassActivity> = emptyList(),
    /** 已取消清单拉过一次就不再自动重拉（分段来回切不该反复打接口）。 */
    val myCanceledLoaded: Boolean = false,
    val myCanceledLoading: Boolean = false,
    /** 我的签到状态：activityId → 「已签到」/「已签退」/「未签到」；只含开启了签到的活动。 */
    val signLabels: Map<Int, String> = emptyMap(),
    /** 「消息」页（/message/notice/list）。 */
    val messages: List<com.hnnujw.course.secondclass.SecondClassMessage> = emptyList(),
    val msgHasMore: Boolean = false,
    /** 未读消息数（驱动一键已读按钮显隐）。 */
    val msgUnread: Int = 0,
    /** 「申报」页：我的申报记录（来自 `/project/request/list1`）。 */
    val applications: List<com.hnnujw.course.secondclass.SecondClassApplication> = emptyList(),
    /** 申报分类（六大能力模块，classifyId），「分类」下拉的数据源。 */
    val appCategories: List<com.hnnujw.course.secondclass.SecondClassActivityCategory> = emptyList(),
    /** 申报**类型**（`/dict/school/system-para/list?fieldType=honor`，「类别」下拉的数据源）。 */
    val declareTypes: List<com.hnnujw.course.secondclass.SecondClassActivityCategory> = emptyList(),
    /** 「申报 · 未申报」项目列表（`/project/home/page/list`）。 */
    val declareProjects: List<com.hnnujw.course.secondclass.SecondClassDeclareProject> = emptyList(),
    val declareHasMore: Boolean = false,
    /** 0 = 未申报（项目列表）/ 1 = 已申报（我的申报记录）。 */
    val declareSegment: Int = 0,
    /** 申报**类型**（categoryId，对应站点「类别」下拉；空 = 全部）。 */
    val declareCategory: String = "",
    /** 申报分类（classifyId，对应站点「分类」下拉；空 = 全部）。 */
    val declareClassify: String = "",
    /** 0 = 最新 / 1 = 最热（站点 sortType）。 */
    val declareSort: Int = 0,
    /** 申报项目搜索词（防抖后由 Route 发请求）。 */
    val declareKeyword: String = "",
)

/** 活动详情（含报名表单与签到信息）。 */
data class SecondClassActivityDetailUi(
    val loading: Boolean = false,
    val acting: Boolean = false,
    val error: String = "",
    val message: String = "",
    val bundle: com.hnnujw.course.secondclass.SecondClassActivityDetailBundle? = null,
    val notices: List<SecondClassActivityNotice> = emptyList(),
    /** 我在本活动里的 userId（签到提交要用）。 */
    val myUserId: String = "",
    /** 我的等待签到码内容（`qutuo://waitSign?...`）。 */
    val mySignCode: String = "",
    /**
     * 我在本活动里**已提交**的作业；null = 还没交。
     *
     * 只有 [com.hnnujw.course.secondclass.SecondClassActivityDetail.requiresWork] 的活动才会去拉它
     * —— 其余活动这个字段永远是 null，UI 也就不会出现作业入口。
     */
    val work: com.hnnujw.course.secondclass.SecondClassActivityWork? = null,
)

/**
 * 「申报」填报页（站点 `creditProject` 路由的同构实现）：
 * 选奖项 → 起止日期 → 总结报告 → 证明材料 → 提交。
 */
data class SecondClassDeclareFormUi(
    val project: com.hnnujw.course.secondclass.SecondClassDeclareProject,
    val detail: com.hnnujw.course.secondclass.SecondClassDeclareProjectDetail? = null,
    val loadingDetail: Boolean = false,
    /** 选中的奖项（档位）id；0 = 未选。 */
    val optionId: Int = 0,
    val startTime: Long = 0L,
    val endTime: Long = 0L,
    val report: String = "",
    /** 关联活动（可选）。 */
    val relateActivity: SecondClassActivity? = null,
    /** 弹窗里临时选中的活动：点一下只高亮，按「确认」才写回 relateActivity。 */
    val relatePending: SecondClassActivity? = null,
    val relateKeyword: String = "",
    val relateOptions: List<SecondClassActivity> = emptyList(),
    val relateSearching: Boolean = false,
    /** 是否已经搜过一次（空态提示只在搜过之后出现，打开就喊「没找到」很突兀）。 */
    val relateSearched: Boolean = false,
    val relateDialog: Boolean = false,
    /** 已上传的证明材料。 */
    val materials: List<com.hnnujw.course.secondclass.SecondClassDeclareMaterial> = emptyList(),
    val uploading: Boolean = false,
    val submitting: Boolean = false,
    val error: String = "",
    /**
     * 项目开始日期的下限：本学期开始（站点「项目开始日期必须大于本学期开始日期」）。
     * 取不到时为 0 = 不校验 —— 这个接口挂了不该让整个填报页没法用。
     */
    val termStart: Long = 0L,
) {
    val selectedOption: com.hnnujw.course.secondclass.SecondClassDeclareOption?
        get() = detail?.options?.firstOrNull { it.id == optionId }
}

/**
 * 「申报详情」页的状态（`#/MyProjectShow` 的同构实现）。
 *
 * 列表接口（`/project/request/list1`）只给一行摘要，总结报告、审批轨迹、
 * 驳回理由都在 `/project/apply/info_3_0_1` 里 —— 所以打开详情必须再拉一次。
 */
data class SecondClassApplicationDetailUi(
    /** 列表里那一条（先把已知字段显示出来，详情到了再补）。 */
    val application: com.hnnujw.course.secondclass.SecondClassApplication,
    val detail: com.hnnujw.course.secondclass.SecondClassApplicationDetail? = null,
    val loading: Boolean = true,
    val error: String = "",
    /** 从消息主键直达时没有列表摘要，详情到达前不能猜状态。 */
    val summaryKnown: Boolean = true,
    /** 正在撤销 / 删除（按钮置灰用）。 */
    val acting: Boolean = false,
    /** 撤销 / 删除失败的提示。 */
    val actionError: String = "",
) {
    /** 状态码优先用详情里的（更权威），退回列表项。 */
    val status: Int get() = detail?.status ?: application.status
}

/** 历史活动通知点击后的详情页状态。 */
data class SecondClassHistoryActivityDetailUi(
    val activityId: Int,
    val detail: SecondClassHistoryActivityDetail? = null,
    val loading: Boolean = true,
    val error: String = "",
)

/** 公告消息点击后的详情页状态。 */
data class SecondClassAnnouncementDetailUi(
    val noticeId: String,
    val detail: SecondClassAnnouncementDetail? = null,
    val loading: Boolean = true,
    val error: String = "",
)

/**
 * 「交作业」填报页（站点 `#/assignment/:id` 的同构实现）。
 *
 * 站点侧约束：正文 ≤300 字、附件 ≤9 个、图片单张 ≤8M；已提交过再进来就是"修改作业"
 * （站点复用同一个提交接口覆盖，所以这里只需要一个 [alreadySubmitted] 改文案）。
 */
data class SecondClassWorkFormUi(
    val activityId: Int = 0,
    val activityTitle: String = "",
    /** 作业正文。 */
    val introduce: String = "",
    /** 附件；与申报材料共用同一个模型（站点附件结构完全一致）。 */
    val attachments: List<com.hnnujw.course.secondclass.SecondClassDeclareMaterial> = emptyList(),
    /** true = 之前已经交过，本次是修改。 */
    val alreadySubmitted: Boolean = false,
    /** 正在拉取已交内容（进入页面时的首屏）。 */
    val loading: Boolean = false,
    val uploading: Boolean = false,
    val submitting: Boolean = false,
    val error: String = "",
) {
    /** 正文上限（站点 `max:300`）。 */
    val introduceLimit: Int get() = MAX_INTRODUCE
    /** 附件上限。 */
    val attachmentLimit: Int get() = MAX_ATTACHMENTS
    val canSubmit: Boolean
        get() = !loading && !submitting && !uploading &&
            (introduce.isNotBlank() || attachments.isNotEmpty())

    companion object {
        const val MAX_INTRODUCE = 300
        const val MAX_ATTACHMENTS = 9
    }
}

/**
 * 活动中心的分段标签。
 *
 * ⚠️ 下标是有语义的，插项必须同步所有 `when (tab)`：
 * 0 = 活动 / 1 = 已报 / **2 = 申报**（1.2.4 新增，插在「已报」右边）/ 3 = 消息 / 4 = 成绩单。
 * 「成绩单」由宿主注入内容，它挪到 4 之后，`SecondClassActivityCenterRoute` 里
 * 判断"要不要去拉成绩单数据"的下标也要跟着改。
 */
private val TABS = listOf("活动", "已报", "申报", "消息", "成绩单")

/** 活动中心整页。列表与详情在同一层级里切换（与公告中心同构）。 */
@Composable
fun SecondClassActivityCenterScreen(
    ui: SecondClassActivityCenterUi,
    detail: SecondClassActivityDetailUi?,
    /** null = 作为底栏 Tab 使用（不显示返回箭头）；非 null = 子页，点返回即整页关闭。 */
    onClose: (() -> Unit)?,
    onTab: (Int) -> Unit,
    onKeyword: (String) -> Unit,
    onCategory: (String) -> Unit,
    onSort: (SecondClassActivitySort) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    /**
     * 「已报 · 已取消」分段首次打开时拉清单（Route 侧自己防重入，Screen 只管叫）。
     *
     * 单开一个回调而不是塞进 [onLoadMore]：两者分页语义不同，取消记录只拉第一页。
     */
    onLoadCanceled: () -> Unit = {},
    onOpenDetail: (Int) -> Unit,
    onCloseDetail: () -> Unit,    onEnroll: (List<SecondClassEnrollAnswer>) -> Unit,
    onCancelEnroll: (String) -> Unit,
    onScan: () -> Unit,
    onScanFromGallery: () -> Unit = {},
    /** 一键已读：把「消息」页全部消息标为已读（服务端）。 */
    onReadAllMessages: () -> Unit = {},
    /** 点击一条消息（Route 负责把未读标记为已读）。 */
    onOpenMessage: (com.hnnujw.course.secondclass.SecondClassMessage) -> Unit = {},
    // ── 申报（1.2.5）────────────────────────────────────────────────────
    /** 任一申报筛选项变化：segment（0 未申报 / 1 已申报）、类型、分类、排序。 */
    onDeclareFilters: (segment: Int, category: String, classify: String, sort: Int) -> Unit = { _, _, _, _ -> },
    /** 申报项目搜索词（Route 里防抖）。 */
    onDeclareKeyword: (String) -> Unit = {},
    /** 点项目行 / 「立即申请」：Route 拉项目详情并打开填报页。 */
    onOpenDeclareProject: (com.hnnujw.course.secondclass.SecondClassDeclareProject) -> Unit = {},
    /** 选证明材料（Route 持有选图 launcher）。 */
    onPickDeclareMaterial: () -> Unit = {},
    /** 删除一份已上传的证明材料。 */
    onRemoveDeclareMaterial: (String) -> Unit = {},
    /** 关联活动搜索（弹窗里输入关键词）。 */
    onSearchRelateActivity: (String) -> Unit = {},
    /**
     * 「申报 · 填报页」状态，**状态提升到 Route**（提交/上传/详情拉取都在 Route 发请求，
     * 状态必须与请求方同层 —— 之前 Screen 里自己 remember 一份、Route 改的是自己那份，
     * 两边永不相等，点「立即申请」就永远打不开填报页）。
     */
    declareForm: SecondClassDeclareFormUi? = null,
    onDeclareFormChange: (SecondClassDeclareFormUi?) -> Unit = {},
    /** 详情拉取失败后的重试（只重拉 detail，不动已上传的材料）。 */
    onRetryDeclareDetail: (SecondClassDeclareFormUi) -> Unit = {},
    /** 提交申报。 */
    onSubmitDeclare: () -> Unit = {},
    // ── 申报详情（我的申报 → 点一条）────────────────────────────────────
    /** 打开一条申报记录：Route 拉 `info_3_0_1` 并打开详情页。 */
    onOpenApplication: (com.hnnujw.course.secondclass.SecondClassApplication) -> Unit = {},
    applicationDetail: SecondClassApplicationDetailUi? = null,
    onCloseApplication: () -> Unit = {},
    onRetryApplicationDetail: () -> Unit = {},
    /** 撤销（仅待审核）。 */
    onRepealApplication: () -> Unit = {},
    /** 删除（已撤销 / 被驳回）。 */
    onDeleteApplication: () -> Unit = {},
    // ── 消息跳转的历史活动 / 公告详情 ────────────────────────────────────
    historyActivityDetail: SecondClassHistoryActivityDetailUi? = null,
    onCloseHistoryActivity: () -> Unit = {},
    onRetryHistoryActivity: () -> Unit = {},
    announcementDetail: SecondClassAnnouncementDetailUi? = null,
    onCloseAnnouncement: () -> Unit = {},
    onRetryAnnouncement: () -> Unit = {},
    /**
     * 「交作业」填报页状态，同样提升在 Route 外部（提交/上传都在那边发请求）。
     * null = 没打开。
     */
    workForm: SecondClassWorkFormUi? = null,
    onWorkFormChange: (SecondClassWorkFormUi?) -> Unit = {},
    /**
     * 从活动详情进入交作业页：Route 会先拉一次"我交过的作业"填进去。
     *
     * 参数：活动 id / 活动名称 / 是否已交过。
     */
    onOpenWork: (activityId: Int, activityTitle: String, alreadySubmitted: Boolean) -> Unit = { _, _, _ -> },
    /** 选作业附件（Route 持有选图 launcher）。 */
    onPickWorkAttachment: () -> Unit = {},
    /** 删掉一份已上传的作业附件。 */
    onRemoveWorkAttachment: (String) -> Unit = {},
    /** 提交 / 修改作业。 */
    onSubmitWork: () -> Unit = {},
    coverBase: String = "",
    onOpenAttachment: (SecondClassAttachment) -> Unit,
    /**
     * 「成绩单」Tab 的内容，由 [SecondClassActivityCenterRoute] 的宿主注入：
     * 二课的会话与快照在 [com.hnnujw.course.ui.route.SecondClassroomRoute] 手里，
     * 活动中心这条加载链路只认识活动与消息。
     */
    transcriptContent: @Composable () -> Unit = {},
    /** 「成绩单」Tab 的顶栏刷新（与活动列表不是同一份数据）。 */
    onTranscriptRefresh: () -> Unit = {},
    /** 凭据缺失 / 失效时「去绑定」：拉起二课登录框（由宿主提供）。 */
    onBindSecondClass: () -> Unit = {},
    /**
     * 本人院系 id（来自二课 `/student/achievement/detail` 的 `user.collegeId`）。
     * 0 = 还没拿到，此时「本院系可报」按**不限院系**放行，而不是把列表筛空。
     */
    myCollegeId: Int = 0,
    /** 本人院系名称，仅用于筛选条的说明文案。 */
    myCollegeName: String = "",
    /** 正在拉取本人院系（筛选条上给个即时反馈，别让用户以为没反应）。 */
    collegeLoading: Boolean = false,
    /** 用户打开「本院系可报」开关时调一次：宿主按需去取本人院系。 */
    onRequestCollegeInfo: () -> Unit = {},
) {
    val currentDetail = detail
    // 扫码入口合并成一个图标：点开**直接**进扫码弹窗（弹窗内自带相册识别）
    // 活动筛选弹窗：只看未报满 / 只看本院系可报
    var showFilterSheet by rememberSaveable { mutableStateOf(false) }
    var filterNotFull by rememberSaveable { mutableStateOf(false) }
    var filterAbleEnroll by rememberSaveable { mutableStateOf(false) }
    // 「我的」的分段：0 待报名 / 1 报名中 / 2 待开始 / 3 进行中 / 4 已结束 / 5 已取消（放页面级，切 Tab 回来保持）
    // 默认落在「进行中」：进「我的」最想知道的是"现在该去参加什么"，待报名一般寥寥几条
    var mySegment by rememberSaveable { mutableIntStateOf(3) }
    // applicationDetail（申报详情页）与 declareForm（填报页）的状态都提升在 Route：
    // 两者都要发请求（详情 / 撤销 / 删除 / 上传），状态必须与请求方同层。


    GlassPageScaffold(
        title = when {
            // 交作业页是从详情页里点进去的，详情仍然开着 —— 顺序必须把它排在详情之前
            workForm != null -> if (workForm.alreadySubmitted) "修改作业" else "交作业"
            announcementDetail != null -> "公告详情"
            historyActivityDetail != null -> "历史活动详情"
            currentDetail != null -> "活动详情"
            applicationDetail != null -> "申报详情"
            declareForm != null -> "奖励申报"
            else -> "第二课堂"
        },
        subtitle = if (
            currentDetail == null &&
            applicationDetail == null &&
            declareForm == null &&
            workForm == null &&
            historyActivityDetail == null &&
            announcementDetail == null
        ) {
            when (ui.tab) {
                1 -> "我报名的活动"
                2 -> "类型 · 分类 · 奖励申报"
                3 -> if (ui.msgUnread > 0) "未读 ${ui.msgUnread}" else "站内消息"
                4 -> "模块积分与排行榜"
                else -> null
            }
        } else {
            null
        },
        // 详情打开时永远显示返回（回列表）；列表层级是否显示返回取决于 onClose 是否为 null（Tab 模式隐藏）
        onBack = when {
            // 交作业页的返回只是关掉它自己：详情页还开着，就回到了详情
            workForm != null -> ({ onWorkFormChange(null) })
            announcementDetail != null -> ({ onCloseAnnouncement() })
            historyActivityDetail != null -> ({ onCloseHistoryActivity() })
            currentDetail != null -> ({ onCloseDetail() })
            applicationDetail != null -> ({ onCloseApplication() })
            declareForm != null -> ({ onDeclareFormChange(null) })
            else -> onClose
        },
        actions = {
            if (
                currentDetail == null &&
                applicationDetail == null &&
                declareForm == null &&
                workForm == null &&
                historyActivityDetail == null &&
                announcementDetail == null
            ) {
                when (ui.tab) {
                    0 -> {
                        // 活动页的动作收进「更多」菜单（与课表顶栏同款交互）：
                        // 筛选 / 刷新 / 扫码，不再占顶栏一排图标位。
                        SystemActionMenu(
                            description = "更多活动操作",
                            actions = listOf(
                                SystemMenuAction("筛选活动", Icons.Outlined.FilterList, onClick = { showFilterSheet = true }),
                                SystemMenuAction("刷新", Icons.Outlined.Refresh, onClick = { onRefresh() }),
                                // 直接进扫码：以前这里再弹一层"相机扫码 / 从相册识别"的选择框，
                            // 等于为必然动作多点一次；相册入口已经做进扫码弹窗里了。
                            SystemMenuAction("扫码签到", Icons.Outlined.QrCodeScanner, onClick = onScan)
                            )
                        )
                    }
                    2 -> SystemIconButton(
                        icon = Icons.Outlined.Refresh,
                        contentDescription = "刷新申报记录",
                        onClick = onRefresh,
                    )
                    1 -> SystemIconButton(
                        icon = Icons.Outlined.Refresh,
                        contentDescription = "刷新",
                        onClick = onRefresh,
                    )
                    3 -> {
                        // 一键已读（同消息中心 DoneAll 图标，仅点击、无长按）：常显，无未读时点了只提示
                        SystemIconButton(
                            icon = Icons.Default.DoneAll,
                            contentDescription = "一键已读",
                            onClick = onReadAllMessages,
                        )
                        SystemIconButton(
                            icon = Icons.Outlined.Refresh,
                            contentDescription = "刷新",
                            onClick = onRefresh,
                        )
                    }
                    4 -> SystemIconButton(
                        icon = Icons.Outlined.Refresh,
                        contentDescription = "刷新成绩单",
                        onClick = onTranscriptRefresh,
                    )
                }
            }
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            val openApplication = applicationDetail
            val openDeclareForm = declareForm
            if (workForm != null) {
                WorkFormBody(
                    state = workForm,
                    onState = onWorkFormChange,
                    onPickAttachment = onPickWorkAttachment,
                    onRemoveAttachment = onRemoveWorkAttachment,
                    onSubmit = onSubmitWork,
                )
            } else if (currentDetail != null) {
                ActivityDetailBody(
                    ui = currentDetail,
                    coverBase = coverBase,
                    onEnroll = onEnroll,
                    onCancelEnroll = onCancelEnroll,
                    onOpenAttachment = onOpenAttachment,
                    onScan = onScan,
                    onOpenWork = onOpenWork,
                )
            } else if (openApplication != null) {
                ApplicationDetailBody(
                    state = openApplication,
                    onRetry = onRetryApplicationDetail,
                    onRepeal = onRepealApplication,
                    onDelete = onDeleteApplication,
                    onOpenAttachment = onOpenAttachment,
                )
            } else if (openDeclareForm != null) {
                DeclareFormBody(
                    state = openDeclareForm,
                    onState = onDeclareFormChange,
                    onPickMaterial = onPickDeclareMaterial,
                    onRemoveMaterial = onRemoveDeclareMaterial,
                    onSearchRelate = onSearchRelateActivity,
                    onRetryDetail = { onRetryDeclareDetail(openDeclareForm) },
                    onSubmit = onSubmitDeclare,
                )
            } else if (announcementDetail != null) {
                AnnouncementDetailBody(
                    state = announcementDetail,
                    onRetry = onRetryAnnouncement,
                )
            } else if (historyActivityDetail != null) {
                HistoryActivityDetailBody(
                    state = historyActivityDetail,
                    onRetry = onRetryHistoryActivity,
                )
            } else {
                ActivityListBody(
                    ui = ui,
                    coverBase = coverBase,
                    filterNotFull = filterNotFull,
                    filterAbleEnroll = filterAbleEnroll,
                    myCollegeId = myCollegeId,
                    myCollegeName = myCollegeName,
                    mySegment = mySegment,
                    onMySegment = { mySegment = it },
                    onLoadCanceled = onLoadCanceled,
                    onTab = onTab,
                    onKeyword = onKeyword,
                    onCategory = onCategory,
                    onSort = onSort,
                    onRefresh = onRefresh,
                    onLoadMore = onLoadMore,
                    onOpenDetail = onOpenDetail,
                    onOpenApplication = onOpenApplication,
                    onDeclareSegment = { onDeclareFilters(it, ui.declareCategory, ui.declareClassify, ui.declareSort) },
                    onDeclareCategory = { onDeclareFilters(ui.declareSegment, it, ui.declareClassify, ui.declareSort) },
                    onDeclareClassify = { onDeclareFilters(ui.declareSegment, ui.declareCategory, it, ui.declareSort) },
                    onDeclareSort = { onDeclareFilters(ui.declareSegment, ui.declareCategory, ui.declareClassify, it) },
                    onDeclareKeyword = onDeclareKeyword,
                    onOpenProject = onOpenDeclareProject,
                    onOpenMessage = onOpenMessage,
                    transcriptContent = transcriptContent,
                    onBindSecondClass = onBindSecondClass,
                )
            }
        }
    }

    // 详情打开时拦一下系统返回键：先回列表，而不是直接退出（与顶栏箭头一致）
    BackHandler(enabled = currentDetail != null) {
        onCloseDetail()
    }
    // 申报详情同理：返回键先回申报列表
    BackHandler(enabled = applicationDetail != null) {
        onCloseApplication()
    }
    // 申报填报页：返回键先回申报列表
    BackHandler(enabled = declareForm != null) {
        onDeclareFormChange(null)
    }
    // 交作业页：返回键关掉它本身；若是从详情进来的，详情还留着
    BackHandler(enabled = workForm != null) {
        onWorkFormChange(null)
    }
    BackHandler(enabled = historyActivityDetail != null) {
        onCloseHistoryActivity()
    }
    BackHandler(enabled = announcementDetail != null) {
        onCloseAnnouncement()
    }


    // 活动筛选：报名人数已满 / 本院系可报（本地过滤）
    if (showFilterSheet) {
        SystemDialog(onDismissRequest = { showFilterSheet = false }, title = {
            Text(
                text = "筛选活动",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterSwitchRow(
                    title = "只看未报满",
                    subtitle = null,
                    checked = filterNotFull,
                    onChange = { filterNotFull = it },
                )
                FilterSwitchRow(
                    title = "只看本院系",
                    subtitle = when {
                        collegeLoading -> "正在获取你的院系…"
                        myCollegeName.isNotBlank() ->
                            "只显示「$myCollegeName」与校级活动"
                        myCollegeId > 0 -> "只显示本院系与校级活动"
                        // 拿不到院系时要说清楚：否则用户会以为开关坏了
                        else -> "暂时无法获取院系"
                    },
                    checked = filterAbleEnroll,
                    onChange = { on ->
                        filterAbleEnroll = on
                        // 打开开关才去取本人院系：不点就一个请求都不发
                        if (on) onRequestCollegeInfo()
                    },
                )
                SystemPrimaryButton(
                    text = "完成",
                    onClick = { showFilterSheet = false },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
            }
        }
    }
}

// ── 列表 ──────────────────────────────────────────────────────────────────

@Composable
private fun ActivityListBody(
    ui: SecondClassActivityCenterUi,
    coverBase: String,
    filterNotFull: Boolean,
    filterAbleEnroll: Boolean,
    myCollegeId: Int,
    myCollegeName: String,
    mySegment: Int,
    onMySegment: (Int) -> Unit,
    onLoadCanceled: () -> Unit = {},
    onTab: (Int) -> Unit,
    onKeyword: (String) -> Unit,
    onCategory: (String) -> Unit,
    onSort: (SecondClassActivitySort) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenDetail: (Int) -> Unit,
    /** 打开一条申报记录的页内详情（只读，不再发请求）。 */
    onOpenApplication: (com.hnnujw.course.secondclass.SecondClassApplication) -> Unit = {},
    onDeclareSegment: (Int) -> Unit = {},
    onDeclareCategory: (String) -> Unit = {},
    onDeclareClassify: (String) -> Unit = {},
    onDeclareSort: (Int) -> Unit = {},
    onDeclareKeyword: (String) -> Unit = {},
    onOpenProject: (com.hnnujw.course.secondclass.SecondClassDeclareProject) -> Unit = {},
    onOpenMessage: (com.hnnujw.course.secondclass.SecondClassMessage) -> Unit,
    transcriptContent: @Composable () -> Unit = {},
    onBindSecondClass: () -> Unit = {},
) {
    Column(modifier = Modifier.fillMaxSize()) {
        SystemSegmentedControl(
            options = TABS,
            selectedIndex = ui.tab,
            onSelect = onTab,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PagePadding, vertical = 8.dp),
            height = 44.dp,
        )
        when (ui.tab) {
            0 -> ActivityTab(
                ui = ui,
                coverBase = coverBase,
                filterNotFull = filterNotFull,
                filterAbleEnroll = filterAbleEnroll,
                myCollegeId = myCollegeId,
                myCollegeName = myCollegeName,
                onKeyword = onKeyword,
                onCategory = onCategory,
                onSort = onSort,
                onLoadMore = onLoadMore,
                onOpenDetail = onOpenDetail,
                onRefresh = onRefresh,
                onBindSecondClass = onBindSecondClass,
            )
            1 -> MyActivityTab(
                ui = ui,
                coverBase = coverBase,
                segment = mySegment,
                onSegment = onMySegment,
                onLoadCanceled = onLoadCanceled,
                onLoadMore = onLoadMore,
                onOpenDetail = onOpenDetail,
                onRefresh = onRefresh,
                onBindSecondClass = onBindSecondClass,
            )
            2 -> ApplicationTab(
                ui = ui,
                onRefresh = onRefresh,
                onLoadMore = onLoadMore,
                onOpenDetail = onOpenApplication,
                onBindSecondClass = onBindSecondClass,
                onDeclareSegment = onDeclareSegment,
                onDeclareCategory = onDeclareCategory,
                onDeclareClassify = onDeclareClassify,
                onDeclareSort = onDeclareSort,
                onDeclareKeyword = onDeclareKeyword,
                onOpenProject = onOpenProject,
            )
            // 「成绩单」现在是最右边的第 5 个 Tab：宿主注入的内容直接占据余下空间
            4 -> Box(Modifier.weight(1f)) { transcriptContent() }
            // 3 = 消息
            else -> MessageTab(
                ui = ui,
                onLoadMore = onLoadMore,
                onOpenMessage = onOpenMessage,
                onRefresh = onRefresh,
                onBindSecondClass = onBindSecondClass,
            )
        }
        // 列表有内容时失败只剩这一行轻提示（不抢内容位置）；列表空着的情况由各 Tab
        // 自己的错误态完整交代，这里就不再重复一遍。
        val listEmpty = when (ui.tab) {
            1 -> ui.myActivities.isEmpty()
            2 -> if (ui.declareSegment == 0) ui.declareProjects.isEmpty() else ui.applications.isEmpty()
            3 -> ui.messages.isEmpty()
            // 成绩单的错误由它自己的加载链路负责
            4 -> true
            else -> ui.activities.isEmpty()
        }
        if (ui.error.isNotBlank() && !listEmpty) {
            Text(
                text = ui.error,
                style = MaterialTheme.typography.labelMedium,
                color = SemanticDanger,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = PagePadding, vertical = 8.dp),
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * 列表层的失败态 / 未绑定态。
 *
 * 以前这两种情况都会落进各 Tab 的「没有符合条件的活动」「还没有报名任何活动」空态里 ——
 * 用户看到的是"真没东西"，实际是凭据失效或请求失败。现在明确区分：未绑定给「去绑定」，
 * 其它失败给「重试」。
 */
@Composable
private fun ListFailureState(
    ui: SecondClassActivityCenterUi,
    onRefresh: () -> Unit,
    onBindSecondClass: () -> Unit,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        SystemEmptyState(
            title = if (ui.needBind) "尚未绑定第二课堂" else "加载失败",
            message = ui.error.ifBlank {
                if (ui.needBind) {
                    "绑定后可查看活动与消息。"
                } else {
                    "网络或学校服务暂时不可用。"
                }
            },
        ) {
            if (ui.needBind) {
                SystemPrimaryButton(text = "去绑定", onClick = onBindSecondClass)
            } else {
                SystemPrimaryButton(text = "重试", onClick = onRefresh)
            }
        }
    }
}

@Composable
private fun ActivityTab(
    ui: SecondClassActivityCenterUi,
    coverBase: String,
    filterNotFull: Boolean,
    filterAbleEnroll: Boolean,
    myCollegeId: Int,
    myCollegeName: String,
    onKeyword: (String) -> Unit,
    onCategory: (String) -> Unit,
    onSort: (SecondClassActivitySort) -> Unit,
    onLoadMore: () -> Unit,
    onOpenDetail: (Int) -> Unit,
    onRefresh: () -> Unit,
    onBindSecondClass: () -> Unit,
) {
    // 报名已截止的活动直接剔除：窗口关了还摆在列表上只会误导，点进去也报不了名。
    // 时间基准与分区都 remember：此前每次重组都读时钟 + O(n) partition，而截止是
    // 分钟级的事，列表内容没变时结果不可能不同。
    val now = remember(ui.activities) { System.currentTimeMillis() }
    val (endedActivities, openActivities) = remember(ui.activities, now) {
        ui.activities.partition { it.enrollmentEndedOf(now) }
    }
    // 本地筛选：只看未报满 / 只看本院系可报。
    //
    // 「本院系可报」**只认活动的 `collegeLimit` 原始院系配置**（不限院系 或 含本人院系）。
    // 以前这里用的是服务端的 `isAbleEnroll`，那个字段把年级 / 诚信分 / 名额 / 时间
    // 一起揉进了复合判定 —— 一个"对全校开放、只是名额已满"的活动会被它判 false，
    // 于是开关一开就整片误杀。实测见 `SecondClassActivity.isAbleEnroll` 的注释。
    val filtered = openActivities.filter { activity ->
        (!filterNotFull || !activity.isFull) &&
            (!filterAbleEnroll || activity.enrollableForCollege(myCollegeId, myCollegeName))
    }
    // 筛选结果落一条日志：开关打开后列表空了、或条数对不上时，能一眼看出是
    // "被报名截止剔掉"还是"院系不匹配"，不用再猜。
    LaunchedEffect(filterNotFull, filterAbleEnroll, myCollegeId, ui.activities.size) {
        if (filterNotFull || filterAbleEnroll) {
            Log.d(
                FILTER_TAG,
                "活动列表筛选：原始 ${ui.activities.size} 条 → 剔除已截止 ${endedActivities.size} 条" +
                    " → 显示 ${filtered.size} 条" +
                    "（未报满=$filterNotFull，本院系可报=$filterAbleEnroll，collegeId=$myCollegeId）",
            )
        }
    }
    Column(modifier = Modifier.fillMaxSize()) {
        GlassTextField(
            value = ui.keyword,
            onValueChange = onKeyword,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PagePadding, vertical = 4.dp),
            placeholder = "搜索活动名称",
        )
        CategoryChips(
            categories = ui.categories,
            selected = ui.classifyId,
            sort = ui.sort,
            onSelect = onCategory,
            onSort = onSort,
        )
        when {
            ui.loading && ui.activities.isEmpty() -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                SystemLoadingState("正在获取活动列表…")
            }
            // 拉取失败（凭据失效 / 网络不通）时不能落到"没有符合条件的活动"上：
            // 那是在告诉用户"确实没有活动"，而真相是"没拉到"。
            filtered.isEmpty() && (ui.error.isNotBlank() || ui.needBind) -> Box(Modifier.weight(1f)) {
                ListFailureState(ui = ui, onRefresh = onRefresh, onBindSecondClass = onBindSecondClass)
            }
            filtered.isEmpty() -> Box(Modifier.weight(1f)) {
                // 全部被过滤掉但还有下一页时给一条继续加载的路：否则用户会卡在一张空页上，
                // 既看不到内容、也没有触发下一页的入口。
                val loadMoreAction: (@Composable () -> Unit)? = if (ui.hasMore && ui.activities.isNotEmpty()) {
                    {
                        SystemPrimaryButton(
                            text = "继续加载",
                            onClick = onLoadMore,
                            enabled = !ui.loadingMore,
                        )
                    }
                } else null
                SystemEmptyState(
                    title = "没有符合条件的活动",
                    message = if (endedActivities.isNotEmpty()) {
                        "已截止 ${endedActivities.size} 个活动。"
                    } else {
                        "试试更换关键词或筛选条件。"
                    },
                    action = loadMoreAction,
                )
            }
            else -> ActivityList(
                items = filtered,
                coverBase = coverBase,
                hasMore = ui.hasMore,
                loadingMore = ui.loadingMore,
                loadMoreError = ui.loadMoreError,
                loadedPageHint = listOfNotNull(
                    "已隐藏 ${endedActivities.size} 个报名已截止的活动".takeIf { endedActivities.isNotEmpty() },
                    "已按筛选条件显示 ${filtered.size} 条".takeIf { filterNotFull || filterAbleEnroll },
                ).joinToString("；"),
                onLoadMore = onLoadMore,
                onOpenDetail = onOpenDetail,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun CategoryChips(
    categories: List<com.hnnujw.course.secondclass.SecondClassActivityCategory>,
    selected: String,
    sort: SecondClassActivitySort,
    onSelect: (String) -> Unit,
    onSort: (SecondClassActivitySort) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = PagePadding, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val options = buildList {
            add("" to "全部")
            categories.forEach { add(it.id to it.name) }
        }
        options.forEach { (id, name) ->
            val isSelected = id == selected
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    )
                    .clickable { onSelect(id) }
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        Spacer(modifier = Modifier.width(4.dp))
        // 排序循环切换：默认 → 最新 → 近期 → 学时最多
        val next = when (sort) {
            SecondClassActivitySort.Default -> SecondClassActivitySort.Latest
            SecondClassActivitySort.Latest -> SecondClassActivitySort.Recent
            SecondClassActivitySort.Recent -> SecondClassActivitySort.HoursDesc
            SecondClassActivitySort.HoursDesc -> SecondClassActivitySort.Default
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                .clickable { onSort(next) }
                .padding(horizontal = 14.dp, vertical = 7.dp)
        ) {
            Text(
                text = "排序：${sort.label}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ActivityList(
    items: List<SecondClassActivity>,
    coverBase: String,
    hasMore: Boolean,
    loadingMore: Boolean,
    onLoadMore: () -> Unit,
    onOpenDetail: (Int) -> Unit,
    modifier: Modifier = Modifier,
    loadedPageHint: String = "",
    pageHint: String = "",
    loadMoreError: Boolean = false,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = PagePadding, vertical = 8.dp
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // key 用「id-下标」而不是裸 id：服务端翻页时插入新数据会让同一条出现在两页里，
        // 裸 id 会撞 key 直接崩（LazyColumn 要求 key 唯一）
        items(items.size, key = { index -> "${items[index].id}-$index" }) { index ->
            ActivityCard(items[index], coverBase = coverBase, onClick = { onOpenDetail(items[index].id) })
        }
        item {
            // 上拉分页：滚到底自动加载下一页（1、2、3…页），无需手动点击。
            // 失败后必须停下来等用户点重试：否则 loadingMore 翻转会让这个 effect 反复触发 → 请求风暴
            val footerModifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 14.dp)
                .let { if (loadMoreError) it.clickable { onLoadMore() } else it }
            LaunchedEffect(hasMore, loadingMore, loadMoreError, items.size) {
                if (hasMore && !loadingMore && !loadMoreError && items.isNotEmpty()) onLoadMore()
            }
            Box(modifier = footerModifier, contentAlignment = Alignment.Center) {
                Text(
                    text = when {
                        loadingMore -> "正在加载…"
                        loadMoreError -> "加载失败，点击重试"
                        hasMore -> "上拉加载更多"
                        else -> if (pageHint.isNotBlank()) pageHint else "没有更多了"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = if (loadMoreError) SemanticDanger else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (loadedPageHint.isNotBlank()) {
                Text(
                    text = loadedPageHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun ActivityCard(
    activity: SecondClassActivity,
    coverBase: String,
    /** 我的签到状态（已签到/已签退/未签到）；null = 这个活动不需要签到，不显示。 */
    signLabel: String? = null,
    /** 倒计时（距报名开始/截止、距开始/结束）；null = 这一段没有可数的节点，不显示。 */
    countdown: String? = null,
    onClick: () -> Unit,
) {
    val coverUrl = resolveActivityCoverUrl(activity.logo, coverBase)
    val now = System.currentTimeMillis()
    val status = activity.statusOf(now)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (coverUrl.isNotBlank()) {
            Box {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = "活动封面",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
                if ((activity.quotaProgress ?: 0f) >= 1f) {
                    // 名额已满：直接盖在封面图上，不用点进详情就知道报不了名
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(50))
                            .background(SemanticDanger.copy(alpha = 0.92f))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "已满",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                        )
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = activity.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            StatusBadge(status)
            if (status == SecondClassActivityStatus.Ended && activity.grantHours > 0) {
                // 已结束的活动：直接亮出到手积分（服务端发了 grantHours 用实发，否则按标称学时）
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(SemanticSuccess.copy(alpha = 0.14f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "已获得 ${formatHoursValue(activity.grantHours)} 积分",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = SemanticSuccess,
                    )
                }
            }
        }
        if (countdown != null || signLabel != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (countdown != null) CountdownChip(countdown)
                if (signLabel != null) SignStateChip(signLabel)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Outlined.AccessTime, contentDescription = null,
                modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "${formatRange(activity.startTime, activity.endTime)} · ${formatHours(activity.hours)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (activity.address.isNotBlank()) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.Place, contentDescription = null,
                    modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = activity.address,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (activity.classifyName.isNotBlank()) {
                Text(
                    text = activity.classifyName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            activity.quotaProgress?.let { progress ->
                Icon(
                    Icons.Outlined.Group, contentDescription = null,
                    modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                GlassProgressBar(
                    progress = progress,
                    modifier = Modifier.width(64.dp),
                    height = 5.dp,
                    tint = if (progress >= 1f) SemanticDanger else MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

/**
 * 活动状态角标。
 *
 * 显示的是 [SecondClassActivityStatus]（报名态 × 时间阶段合成的结果），
 * 不是裸的报名态 —— 否则已报名清单里「还没开始 / 正在进行 / 已结束」的活动
 * 全长一个「已报名」，状态等于没显示。
 */
@Composable
private fun StatusBadge(status: SecondClassActivityStatus) {
    val color = when (status) {
        SecondClassActivityStatus.Enrolling -> MaterialTheme.colorScheme.primary
        SecondClassActivityStatus.Running -> SemanticSuccess
        SecondClassActivityStatus.WaitingStart -> SemanticWarning
        SecondClassActivityStatus.Pending -> SemanticWarning
        SecondClassActivityStatus.Approved -> SemanticSuccess
        SecondClassActivityStatus.EnrollNotStarted -> MaterialTheme.colorScheme.onSurfaceVariant
        SecondClassActivityStatus.EnrollEnded -> MaterialTheme.colorScheme.onSurfaceVariant
        SecondClassActivityStatus.QuotaFull -> MaterialTheme.colorScheme.onSurfaceVariant
        SecondClassActivityStatus.Ended -> MaterialTheme.colorScheme.onSurfaceVariant
        SecondClassActivityStatus.EnrollRejected -> SemanticDanger
        SecondClassActivityStatus.Canceled -> SemanticDanger
        SecondClassActivityStatus.Unknown -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = status.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = color,
        )
    }
}

/**
 * 「我的活动」卡片上的倒计时小标：距报名开始 / 距报名截止 / 距开始 / 距结束。
 *
 * 只用主色，不做紧迫变红 —— 红色留给「名额已满」和「报名被驳回」这类真的拦人的状态，
 * 倒计时红了反而没人当回事。
 */
@Composable
private fun CountdownChip(label: String) {
    val tint = MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(tint.copy(alpha = 0.12f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = tint,
        )
    }
}

/**
 * 这一段的卡片该显示什么倒计时；没有可数的节点（时间缺省、已经过了）返回 null。
 *
 * 时间字段缺省为 0，所以「报名不限期」的活动在这里自然拿不到文案，不会显示「距报名截止 -3 天」。
 */
private fun myCountdownText(activity: SecondClassActivity, now: Long): String? {
    val (prefix, target) = when (activity.stageOf(now)) {
        SecondClassActivityStage.PendingEnroll -> "距报名开始" to activity.enrollStartTime
        SecondClassActivityStage.Enrolling -> "距报名截止" to activity.enrollEndTime
        SecondClassActivityStage.WaitingStart -> "距开始" to activity.startTime
        SecondClassActivityStage.Running -> "距结束" to activity.endTime
        else -> return null
    }
    if (target <= now) return null
    return "$prefix ${formatCountdown(target - now)}"
}

/** 把剩余毫秒说成人话：不足 1 小时 / N 小时 / N 天。 */
private fun formatCountdown(remaining: Long): String {
    val hours = remaining / 3_600_000L
    return when {
        hours < 1L -> "不足 1 小时"
        hours < 48L -> "$hours 小时"
        else -> "${hours / 24} 天"
    }
}

/** 卡片上的签到状态小标；颜色区分「已签到」（绿）、「已签退」（主色）、「未签到」（灰）。 */
@Composable
private fun SignStateChip(label: String) {
    val tint = when {
        label.contains("签退") -> MaterialTheme.colorScheme.primary
        label.contains("签到") -> SemanticSuccess
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(tint.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = tint,
        )
    }
}

/**
 * 「我的活动」六段的顺序，与 [SecondClassActivityStage] 一一对应。
 *
 * 段内分组在本地 `groupBy { stageOf }` 算完，不为每一段单独发一次请求 —— 一份 my-list 就够分六段。
 * 唯一的例外是「已取消」：它的数据在 `/activity/my-cancel-list`，切进那一段才拉。
 */
private val MY_ACTIVITY_STAGES = listOf(
    SecondClassActivityStage.PendingEnroll,
    SecondClassActivityStage.Enrolling,
    SecondClassActivityStage.WaitingStart,
    SecondClassActivityStage.Running,
    SecondClassActivityStage.Ended,
    SecondClassActivityStage.Canceled,
)

/** 「已取消」段的下标：数据来自取消清单，不参与自动翻页。 */
private const val MY_SEGMENT_CANCELED = 5

@Composable
private fun MyActivityTab(
    ui: SecondClassActivityCenterUi,
    coverBase: String,
    /** 0 待报名 / 1 报名中 / 2 待开始 / 3 进行中 / 4 已结束 / 5 已取消（见 [MY_ACTIVITY_STAGES]）。 */
    segment: Int,
    onSegment: (Int) -> Unit,
    /** 首次切到「已取消」时叫 Route 去拉清单（Route 防重入）。 */
    onLoadCanceled: () -> Unit = {},
    onLoadMore: () -> Unit,    onOpenDetail: (Int) -> Unit,
    onRefresh: () -> Unit,
    onBindSecondClass: () -> Unit,
) {
    when {
        ui.loading && ui.myActivities.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            SystemLoadingState("正在读取我的活动…")
        }
        ui.myActivities.isEmpty() && (ui.error.isNotBlank() || ui.needBind) -> ListFailureState(
            ui = ui,
            onRefresh = onRefresh,
            onBindSecondClass = onBindSecondClass,
        )
        ui.myActivities.isEmpty() -> SystemEmptyState(
            title = "还没有报名任何活动",
            message = "可在「活动」中报名。",
        )
        else -> {
            // 分组口径与卡片角标一致：按活动实际阶段现算（见 SecondClassActivity.stageOf）
            val now = System.currentTimeMillis()
            val byStage = ui.myActivities.groupBy { it.stageOf(now) }
            // 「已取消」的数据不在 my-list 里（那边 status 是活动阶段码），切进来才拉
            LaunchedEffect(segment, ui.myCanceledLoaded, ui.myCanceledLoading) {
                if (segment == MY_SEGMENT_CANCELED && !ui.myCanceledLoaded && !ui.myCanceledLoading) onLoadCanceled()
            }
            fun stageItems(index: Int): List<SecondClassActivity> =
                if (index == MY_SEGMENT_CANCELED) ui.myCanceled else byStage[MY_ACTIVITY_STAGES[index]].orEmpty()
            val visible = stageItems(segment)
            // 条数直接拼进胶囊标签；0 条的段不显示 0，只留段名
            val stageOptions = MY_ACTIVITY_STAGES.mapIndexed { index, stage ->
                val size = stageItems(index).size
                if (size == 0) stage.label else "${stage.label} $size"
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = PagePadding, vertical = 8.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "my-segment") {
                    // 六段带条数，等宽分段会把标签挤成省略号，改成横向滚动胶囊
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MY_ACTIVITY_STAGES.forEachIndexed { index, _ ->
                            FilterPill(
                                label = stageOptions[index],
                                selected = index == segment,
                                onClick = { onSegment(index) },
                            )
                        }
                    }
                }
                if (visible.isEmpty()) {
                    item(key = "my-empty") {
                        Box(
                            Modifier.fillMaxWidth().padding(top = 48.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = when {
                                    segment == MY_SEGMENT_CANCELED && ui.myCanceledLoading -> "正在读取已取消的报名…"
                                    segment == MY_SEGMENT_CANCELED -> "没有取消过的报名"
                                    else -> "暂无${MY_ACTIVITY_STAGES[segment].label}的活动"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    items(visible.size, key = { index -> "${visible[index].id}-$index" }) { index ->
                        ActivityCard(
                            activity = visible[index],
                            coverBase = coverBase,
                            signLabel = ui.signLabels[visible[index].id],
                            countdown = myCountdownText(visible[index], now),
                            onClick = { onOpenDetail(visible[index].id) },
                        )
                    }
                }
                item {
                    // 失败即停（等用户点重试），避免 loadingMore 翻转触发请求风暴
                    LaunchedEffect(segment, ui.myHasMore, ui.loadingMore, ui.loadMoreError, ui.myActivities.size) {
                        // 已取消只拉一页，不参与自动翻页
                        if (segment != MY_SEGMENT_CANCELED && ui.myHasMore && !ui.loadingMore && !ui.loadMoreError && ui.myActivities.isNotEmpty()) onLoadMore()
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp)
                            .let { if (ui.loadMoreError) it.clickable { onLoadMore() } else it },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = when {
                                segment == MY_SEGMENT_CANCELED -> if (ui.myCanceledLoading) "正在加载…" else "已取消的报名只显示最近一页"
                                ui.loadingMore -> "正在加载…"
                                ui.loadMoreError -> "加载失败，点击重试"
                                ui.myHasMore -> "上拉加载更多"
                                else -> "没有更多了"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (ui.loadMoreError) SemanticDanger else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

// ── 消息 ──────────────────────────────────────────────────────────────────

/**
 * 申报 Tab：**类型 / 分类筛选 + 未申报项目列表 + 已申报记录**。
 *
 * 与站点 `/service/declare`（奖励申报）页同构：顶部分段切「未申报 / 已申报」，
 * 未申报里先选**类型**（类别）与**分类**，再从项目列表点「立即申请」进填报页。
 */
@Composable
private fun ApplicationTab(
    ui: SecondClassActivityCenterUi,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenDetail: (com.hnnujw.course.secondclass.SecondClassApplication) -> Unit,
    onBindSecondClass: () -> Unit,
    onDeclareSegment: (Int) -> Unit,
    onDeclareCategory: (String) -> Unit,
    onDeclareClassify: (String) -> Unit,
    onDeclareSort: (Int) -> Unit,
    onDeclareKeyword: (String) -> Unit,
    onOpenProject: (com.hnnujw.course.secondclass.SecondClassDeclareProject) -> Unit,
) {
    when {
        ui.loading && ui.applications.isEmpty() && ui.declareProjects.isEmpty() ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                SystemLoadingState("正在读取申报信息…")
            }
        (ui.applications.isEmpty() && ui.declareProjects.isEmpty()) && (ui.error.isNotBlank() || ui.needBind) ->
            ListFailureState(
                ui = ui,
                onRefresh = onRefresh,
                onBindSecondClass = onBindSecondClass,
            )
        else -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                horizontal = PagePadding, vertical = 8.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                SystemSegmentedControl(
                    options = listOf("未申报", "已申报"),
                    selectedIndex = ui.declareSegment,
                    onSelect = onDeclareSegment,
                    modifier = Modifier.fillMaxWidth(),
                    height = 44.dp,
                )
            }
            if (ui.declareSegment == 0) {
                // 类型（类别）+ 分类：用户点名要求的「选择类型来申报，查看类型」
                item {
                    FilterChipRow(
                        title = "类型",
                        options = ui.declareTypes,
                        selectedId = ui.declareCategory,
                        onSelect = onDeclareCategory,
                    )
                }
                item {
                    FilterChipRow(
                        title = "分类",
                        options = ui.appCategories,
                        selectedId = ui.declareClassify,
                        onSelect = onDeclareClassify,
                    )
                }
                item {
                    GlassTextField(
                        value = ui.keyword,
                        onValueChange = onDeclareKeyword,
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = "搜索申报项目名称",
                        singleLine = true,
                    )
                }
                if (ui.declareProjects.isEmpty()) {
                    item {
                        SystemEmptyState(
                            title = if (ui.error.isNotBlank()) "项目加载失败" else "没有可申报的项目",
                            message = if (ui.error.isNotBlank()) {
                                ui.error
                            } else {
                                "试一试其他类型或分类。"
                            },
                            action = if (ui.error.isNotBlank()) {
                                {
                                    SystemPrimaryButton(
                                        text = "重试",
                                        onClick = onRefresh,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            } else {
                                null
                            },
                        )
                    }
                } else {
                    items(ui.declareProjects.size, key = { ui.declareProjects[it].identity }) { index ->
                        DeclareProjectRow(
                            project = ui.declareProjects[index],
                            onClick = { onOpenProject(ui.declareProjects[index]) },
                        )
                    }
                    if (ui.declareHasMore) {
                        item {
                            SystemSecondaryButton(
                                text = "加载更多",
                                enabled = !ui.loadingMore && !ui.loading,
                                onClick = onLoadMore,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    item {
                        Text(
                            text = "申报结果以第二课堂为准。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 16.sp,
                        )
                    }
                }
            } else {
                if (ui.applications.isEmpty()) {
                    item {
                        SystemEmptyState(
                            title = "还没有申报记录",
                            message = "提交的申报会显示在这里。",
                        )
                    }
                } else {
                    items(ui.applications.size, key = { index -> ui.applications[index].identity }) { index ->
                        ApplicationRow(ui.applications[index]) { onOpenDetail(ui.applications[index]) }
                    }
                }
            }
        }
    }
}

/** 一行横向滚动的筛选胶囊（类型 / 分类共用）；首位是「全部」。 */
@Composable
private fun FilterChipRow(
    title: String,
    options: List<com.hnnujw.course.secondclass.SecondClassActivityCategory>,
    selectedId: String,
    onSelect: (String) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterPill(label = "全部", selected = selectedId.isBlank()) { onSelect("") }
            options.forEach { option ->
                FilterPill(label = option.name, selected = option.id == selectedId) { onSelect(option.id) }
            }
        }
    }
}

@Composable
private fun FilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (selected) {
            SemanticSuccess.copy(alpha = 0.16f)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
        },
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) SemanticSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

/** 申报项目行：项目名 + 模块 + 奖项数；行尾「立即申请」或「已截止」。 */
@Composable
private fun DeclareProjectRow(
    project: com.hnnujw.course.secondclass.SecondClassDeclareProject,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = project.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(if (project.closed) "已截止" else "立即申请")
            }
            val meta = listOfNotNull(
                project.classifyName.takeIf { it.isNotBlank() },
                if (project.optionsCount > 0) "共 ${project.optionsCount} 个奖项" else null,
                project.limitTypeName.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (project.closed && project.closeApplyRemark.isNotBlank()) {
                Text(
                    text = project.closeApplyRemark,
                    style = MaterialTheme.typography.labelSmall,
                    color = SemanticWarning,
                    lineHeight = 16.sp,
                )
            }
        }
    }
}

@Composable
private fun ApplicationRow(
    application: com.hnnujw.course.secondclass.SecondClassApplication,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = application.projectName.ifBlank { "申报记录" },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                ApplicationStatusChip(application.status)
            }
            if (application.optionName.isNotBlank()) {
                Text(
                    text = application.optionName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val meta = listOfNotNull(
                application.classifyName.takeIf { it.isNotBlank() },
                if (application.hours > 0) "${trimDecimal(application.hours)} 学时" else null,
                application.limitTypeName.takeIf { it.isNotBlank() },
                if (application.lastTime > 0) formatFull(application.lastTime) else null,
            ).joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            // 站点把撤销 / 删除做成行内按钮；这里收进详情页，行内只提示「点进去能做什么」，
            // 免得列表里一字排开三个按钮、误触就撤掉一条申报。
            val hint = when (application.status) {
                1 -> "待审核：可以撤销或修改"
                3 -> "被驳回：可以删除后重新申报"
                else -> ""
            }
            if (hint.isNotBlank()) {
                Text(
                    text = hint,
                    style = MaterialTheme.typography.labelSmall,
                    color = applicationStatusColor(application.status),
                )
            }
        }
    }
}

// ── 申报 · 填报页（站点 creditProject 的同构实现）────────────────────────

/**
 * 申报填报页：选奖项 → 起止日期 → 总结报告 → 证明材料 → 提交。
 *
 * 校验口径与站点一致：奖项、开始、结束、总结报告、证明材料**都必填**；
 * 开始不得早于本学期开始（由站点校验，这里只做先后顺序）、结束不早于开始。
 */
/**
 * 「交作业」填报表单（站点 `#/assignment/:id` 的同构实现）。
 *
 * 不做二次确认弹窗：提交是"覆盖式"的，交错了当场再改一次即可，
 * 反倒省掉一次多余的点击（站点本身也是点「提交」就发请求）。
 */
@Composable
private fun WorkFormBody(
    state: SecondClassWorkFormUi,
    onState: (SecondClassWorkFormUi) -> Unit,
    onPickAttachment: () -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = PagePadding, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state.loading) {
            Box(Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                SystemLoadingState("正在读取已提交的作业…")
            }
            return@Column
        }
        if (state.error.isNotBlank()) {
            Text(
                text = state.error,
                style = MaterialTheme.typography.bodySmall,
                color = SemanticDanger,
                lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
        if (state.activityTitle.isNotBlank()) {
            InsetGroupedSection(header = "所属活动") {
                Column(Modifier.padding(16.dp)) {
                    ApplicationInfoLine("活动名称", state.activityTitle)
                }
            }
        }
        InsetGroupedSection(
            header = "作业内容",
            footer = "最多 " + state.introduceLimit + " 字；正文与附件至少填一项。",
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassTextField(
                    value = state.introduce,
                    onValueChange = { text ->
                        if (text.length <= state.introduceLimit) {
                            onState(state.copy(introduce = text))
                        }
                    },
                    placeholder = "记得交作业哟~",
                    singleLine = false,
                    minHeight = 120.dp,
                )
                Text(
                    text = state.introduce.length.toString() + "/" + state.introduceLimit,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.End,
                )
            }
        }
        InsetGroupedSection(
            header = "附件",
            footer = "最多 " + state.attachmentLimit + " 个；图片单张不超过 8M。",
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                state.attachments.forEach { material ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = material.name,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "删除",
                            style = MaterialTheme.typography.labelMedium,
                            color = SemanticDanger,
                            modifier = Modifier.clickable(
                                enabled = !state.uploading && !state.submitting,
                            ) { onRemoveAttachment(material.url) },
                        )
                    }
                }
                SystemSecondaryButton(
                    text = if (state.uploading) "正在上传…" else "添加附件",
                    onClick = onPickAttachment,
                    enabled = !state.uploading && !state.submitting &&
                        state.attachments.size < state.attachmentLimit,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        SystemPrimaryButton(
            text = if (state.alreadySubmitted) "保存修改" else "提交作业",
            onClick = onSubmit,
            enabled = state.canSubmit,
            modifier = Modifier.fillMaxWidth(),
        )
        if (state.submitting) {
            Text(
                text = "正在提交…",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun DeclareFormBody(
    state: SecondClassDeclareFormUi,
    onState: (SecondClassDeclareFormUi) -> Unit,
    onPickMaterial: () -> Unit,
    onRemoveMaterial: (String) -> Unit,
    onSearchRelate: (String) -> Unit,
    onRetryDetail: () -> Unit,
    onSubmit: () -> Unit,
) {
    val detail = state.detail
    var picker by remember { mutableStateOf<String?>(null) }
    var confirmSubmit by remember { mutableStateOf(false) }
    val dateFormat = remember { SimpleDateFormat("yyyy-MM-dd", Locale.CHINA) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state.error.isNotBlank()) {
            Text(
                text = state.error,
                style = MaterialTheme.typography.bodySmall,
                color = SemanticDanger,
                lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = PagePadding),
            )
        }
        InsetGroupedSection(header = "申报项目") {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ApplicationInfoLine("项目名称", state.project.name)
                ApplicationInfoLine("所属分类", state.project.classifyName)
                ApplicationInfoLine("申报类型", state.project.limitTypeName)
                if (!detail?.explains.isNullOrBlank()) {
                    ApplicationInfoLine("填写说明", detail!!.explains)
                }
            }
        }
        InsetGroupedSection(header = "认定档位与时间") {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // 奖项名称（档位）：站点是 picker，这里是玻璃滚轮弹窗；
                // 详情没拉到时点这一行改为触发重试，绝不让用户停在死路上
                Row(
                    Modifier.fillMaxWidth().clickable(
                        // 档位全报满时这一行不再可点（站点是把每个满额档位置灰，含义相同）
                        enabled = !state.loadingDetail && (detail == null || detail.options.any { !it.exhausted }),
                    ) {
                        if (detail == null) onRetryDetail() else picker = "option"
                    },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "奖项名称 *",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.width(84.dp),
                    )
                    Text(
                        text = when {
                            state.loadingDetail -> "正在读取档位…"
                            detail == null -> "档位读取失败，点按重试"
                            detail.options.isEmpty() -> "该项目暂无可选档位"
                            detail.options.all { it.exhausted } -> "档位都已报满"
                            else -> state.selectedOption?.label ?: "请选择奖项名称"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (state.selectedOption != null) FontWeight.Medium else FontWeight.Normal,
                        color = if (state.selectedOption != null) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                // 名额（站点在档位滚轮里给的就是这份信息：本学期/本学年/在校期已报几次）
                val selectedOption = state.selectedOption
                if (selectedOption != null && selectedOption.quotaHint.isNotBlank()) {
                    Text(
                        text = selectedOption.quotaHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selectedOption.exhausted) {
                            SemanticWarning
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        lineHeight = 16.sp,
                    )
                }
                Row(
                    Modifier.fillMaxWidth().clickable { picker = "start" },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "开始日期 *",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.width(84.dp),
                    )
                    Text(
                        text = if (state.startTime > 0) dateFormat.format(Date(state.startTime)) else "请选择开始日期",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (state.startTime > 0) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    Modifier.fillMaxWidth().clickable { picker = "end" },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "结束日期 *",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.width(84.dp),
                    )
                    Text(
                        text = if (state.endTime > 0) dateFormat.format(Date(state.endTime)) else "请选择结束日期",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (state.endTime > 0) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        InsetGroupedSection(header = "总结报告") {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassTextField(
                    value = state.report,
                    onValueChange = { onState(state.copy(report = it)) },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = "请输入总结报告（必填）",
                    singleLine = false,
                    minHeight = 120.dp,
                )
                // 关联活动（可选）：站点申请页的搜索选择
                Row(
                    Modifier.fillMaxWidth().clickable {
                        onState(state.copy(relateDialog = true, relateKeyword = "", relatePending = state.relateActivity))
                        // 空关键词时站点回「最近的活动」，先铺一屏总比空白等用户打字强。
                        onSearchRelate("")
                    },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "关联活动",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.width(84.dp),
                    )
                    Text(
                        text = state.relateActivity?.name ?: "选填，点击搜索关联的活动",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (state.relateActivity != null) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        },
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (state.relateActivity != null) {
                        Text(
                            text = "清除",
                            style = MaterialTheme.typography.labelMedium,
                            color = SemanticDanger,
                            modifier = Modifier.clickable { onState(state.copy(relateActivity = null, relatePending = null)) },
                        )
                    }
                }
            }
        }
        InsetGroupedSection(
            header = "证明材料",
            footer = "单张不超过 8M，至少 1 份。",
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                state.materials.forEach { material ->
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = material.name,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "删除",
                            style = MaterialTheme.typography.labelMedium,
                            color = SemanticDanger,
                            modifier = Modifier.clickable { onRemoveMaterial(material.url) },
                        )
                    }
                }
                SystemSecondaryButton(
                    text = if (state.uploading) "正在上传…" else "添加图片",
                    onClick = onPickMaterial,
                    enabled = !state.uploading && !state.submitting,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        SystemPrimaryButton(
            text = when {
                state.submitting -> "正在提交…"
                else -> "提交申报"
            },
            onClick = { confirmSubmit = true },
            enabled = !state.submitting && !state.uploading && !state.loadingDetail,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = "提交后请在「已申报」查看审核进度。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            lineHeight = 16.sp,
        )
        Spacer(Modifier.height(8.dp))
    }

    when (picker) {
        "option" -> {
            // 满额档位不进滚轮（站点置灰不可选，这里直接不列，免得选完提交才被拒）
            val options = detail?.options.orEmpty().filterNot { it.exhausted }
            if (options.isEmpty()) {
                picker = null
            } else {
                GlassOptionWheelDialog(
                    title = "选择奖项名称",
                    options = options.map { it.label },
                    selectedIndex = options.indexOfFirst { it.id == state.optionId }.coerceAtLeast(0),
                    onConfirm = { index ->
                        onState(state.copy(optionId = options[index].id))
                        picker = null
                    },
                    onDismiss = { picker = null },
                )
            }
        }
        "start" -> GlassDatePickerDialog(
            title = "项目开始日期",
            initialMillis = state.startTime.takeIf { it > 0 } ?: System.currentTimeMillis(),
            onConfirm = { onState(state.copy(startTime = it)); picker = null },
            onDismiss = { picker = null },
        )
        "end" -> GlassDatePickerDialog(
            title = "项目结束日期",
            initialMillis = state.endTime.takeIf { it > 0 } ?: System.currentTimeMillis(),
            onConfirm = { onState(state.copy(endTime = it)); picker = null },
            onDismiss = { picker = null },
        )
    }

    if (state.relateDialog) {
        SystemDialog(onDismissRequest = { onState(state.copy(relateDialog = false)) }, title = {
            Text(
                text = "关联活动",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // 关联活动的语义是「这条奖励对应哪个活动记录」，站点提交的是 relateActivityId，
                // 所以候选只能是站点里真实存在的活动。填写说明里点名的那几个竞赛是最可能的目标，
                // 点一下直接拿去搜，省掉手打（自定义名字仍然可以在下面的输入框里搜）。
                // 候选只负责「填进搜索框」，与「选中某条活动」是两件事，别混在一起。
                val candidates = detail?.activityCandidates().orEmpty()
                if (candidates.isNotEmpty()) {
                    Text(
                        text = "推荐活动",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // 单列紧凑行、只铺前 4 条：两列等宽芯片会把「全国大学生数学建模竞赛」截成「全国大学生数学建…」，
                    // 而这些名字正是要点的那一下；剩下的用一行提示指向下面的输入框。
                    val shown = candidates.take(4)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        shown.forEach { candidate ->
                            Text(
                                text = candidate,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                                    .clickable {
                                        onState(state.copy(relateKeyword = candidate))
                                        onSearchRelate(candidate)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                            )
                        }
                    }
                    if (candidates.size > shown.size) {
                        Text(
                            text = "另有 ${candidates.size - shown.size} 个，可在下方搜索。",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassTextField(
                        value = state.relateKeyword,
                        onValueChange = { onState(state.copy(relateKeyword = it)) },
                        modifier = Modifier.weight(1f),
                        placeholder = "输入活动名称搜索",
                        singleLine = true,
                    )
                    SystemSecondaryButton(
                        text = "搜索",
                        onClick = { onSearchRelate(state.relateKeyword) },
                        modifier = Modifier.width(88.dp),
                        compact = true,
                    )
                }
                when {
                    state.relateSearching -> SystemLoadingState("搜索中…")
                    !state.relateSearched -> Unit
                    state.relateOptions.isEmpty() -> Text(
                        // 搜索是「活动名包含关键词」，填写说明里的竞赛名（全国大学生数学建模竞赛之类）
                        // 站内常常并没有同名活动，这时空结果很正常，别让用户以为是自己搜错了。
                        text = "没有匹配的活动。关联活动为选填。",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    else -> {
                        Text(
                            text = if (state.relateKeyword.isBlank()) "最近的活动" else "搜索结果 · ${state.relateOptions.size} 条",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Column(
                            Modifier.fillMaxWidth().heightIn(max = 240.dp).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            state.relateOptions.forEach { option ->
                                // 搜索结果只有 id / 名字 / 起止时间（站点精简数组），
                                // 同名活动靠时间区分，所以把时间段一起画出来。
                                val selected = state.relatePending?.id == option.id
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .then(
                                            if (selected) {
                                                Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                                            } else {
                                                Modifier
                                            }
                                        )
                                        // 点一下只是「选中」，按下面的「确认」才写回：手滑点到别的活动不会把已选的改掉。
                                        .clickable { onState(state.copy(relatePending = option)) }
                                        .padding(horizontal = 8.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = option.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (option.startTime > 0 || option.endTime > 0) {
                                        val start = if (option.startTime > 0) dateFormat.format(Date(option.startTime)) else "?"
                                        val end = if (option.endTime > 0) dateFormat.format(Date(option.endTime)) else "?"
                                        Text(
                                            text = "$start ~ $end",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (selected) {
                                        Text(
                                            text = "已选择",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                // 关联活动是选填，但点了某条之后必须有一个明确的「写进去」动作：
                // 所以对话框底部固定「取消 / 确认」，没选中时「确认」不可按。
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SystemSecondaryButton(
                        text = "取消",
                        onClick = { onState(state.copy(relateDialog = false, relatePending = null)) },
                        modifier = Modifier.weight(1f),
                    )
                    SystemPrimaryButton(
                        text = "确认",
                        onClick = {
                            onState(
                                state.copy(
                                    relateActivity = state.relatePending,
                                    relateDialog = false,
                                    relatePending = null,
                                )
                            )
                        },
                        modifier = Modifier.weight(1f),
                        enabled = state.relatePending != null,
                    )
                }
            }
        }
    }

    if (confirmSubmit) {
        val problem = declareFormProblem(state)
        if (problem != null) {
            confirmSubmit = false
            onState(state.copy(error = problem))
        } else {
            SystemConfirmDialog(
                title = "提交申报",
                text = buildString {
                    append("项目：").append(state.project.name).append('\n')
                    state.selectedOption?.let { append("档位：").append(it.name).append('\n') }
                    if (state.startTime > 0) append("开始：").append(dateFormat.format(Date(state.startTime))).append('\n')
                    if (state.endTime > 0) append("结束：").append(dateFormat.format(Date(state.endTime))).append('\n')
                    append("材料：").append(state.materials.size).append(" 份\n\n确认提交？")
                },
                confirmText = "确认提交",
                onConfirm = {
                    confirmSubmit = false
                    onSubmit()
                },
                onDismiss = { confirmSubmit = false },
            )
        }
    }
}

/** 提交前的本地校验，与站点 submit() 的判定一致（学期起点由站点校验）。 */
internal fun declareFormProblem(state: SecondClassDeclareFormUi): String? = when {
    state.optionId <= 0 -> "请选择奖项名称"
    state.startTime <= 0L -> "请选择项目开始日期"
    // 站点判定是 startTime < startDate 就拦（/dict/term/startTime），这里跟着拦一次
    state.termStart > 0L && state.startTime < state.termStart ->
        "项目开始日期必须晚于本学期开始日期（" +
            java.text.SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date(state.termStart)) + "）"
    state.endTime <= 0L -> "请选择项目结束日期"
    state.endTime < state.startTime -> "结束日期不能小于开始日期"
    state.report.isBlank() -> "请输入总结报告"
    state.materials.isEmpty() -> "请上传证明材料"
    else -> null
}

/**
 * 申报详情页（站点 `#/MyProjectShow` 的同构实现）。
 *
 * 列表接口只给一行摘要，总结报告 / 审批轨迹 / 驳回理由 / 证明材料都在
 * `info_3_0_1` 里 —— 所以这一页自带 loading 与失败重试，而不是假设数据已经到手。
 */
@Composable
private fun ApplicationDetailBody(
    state: SecondClassApplicationDetailUi,
    onRetry: () -> Unit,
    onRepeal: () -> Unit,
    onDelete: () -> Unit,
    onOpenAttachment: (SecondClassAttachment) -> Unit,
) {
    val application = state.application
    val detail = state.detail
    // 0 = 没有弹窗，1 = 撤销确认，2 = 删除确认：两个操作都不可撤销，必须二次确认。
    var confirmAction by remember(application.id) { mutableIntStateOf(0) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = PagePadding, vertical = 12.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ── 头部：项目名 + 状态 + 模块 / 档位 / 学时 ──────────────────────
        item {
            val classifyName = detail?.classifyName?.ifBlank { application.classifyName }
                ?: application.classifyName
            val optionName = detail?.optionName?.ifBlank { application.optionName }
                ?: application.optionName
            val limitTypeName = detail?.limitTypeName?.ifBlank { application.limitTypeName }
                ?: application.limitTypeName
            val hours = detail?.hours?.takeIf { it > 0.0 } ?: application.hours
            val statusKnown = detail != null || state.summaryKnown
            val accent = if (statusKnown) {
                applicationStatusColor(state.status)
            } else {
                MaterialTheme.colorScheme.primary
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = detail?.projectName?.ifBlank { application.projectName }
                                ?: application.projectName.ifBlank { "申报记录" },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        if (statusKnown) {
                            ApplicationStatusChip(state.status)
                        }
                    }
                    val meta = listOf(classifyName, optionName, limitTypeName)
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                    if (meta.isNotBlank()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (hours > 0.0) {
                        Text(
                            text = trimDecimal(hours) + " 学时",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = accent,
                        )
                    }
                }
            }
        }

        if (state.loading) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text(
                        text = "正在读取详情…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                    )
                }
            }
        }

        if (state.error.isNotBlank()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "详情没有拉下来",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = state.error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 20.sp,
                        )
                        SystemSecondaryButton(
                            text = "重试",
                            onClick = onRetry,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !state.loading,
                        )
                    }
                }
            }
        }

        if (detail != null) {
            // ── 申报信息 ────────────────────────────────────────────────
            item {
                ApplicationSection(title = "申报信息") {
                    ApplicationInfoLine(
                        "申报开始",
                        if (detail.startTime > 0) formatFull(detail.startTime) else "",
                    )
                    ApplicationInfoLine(
                        "申报截止",
                        if (detail.endTime > 0) formatFull(detail.endTime) else "",
                    )
                    ApplicationInfoLine(
                        "提交时间",
                        if (detail.createTime > 0) formatFull(detail.createTime) else "",
                    )
                    ApplicationInfoLine("关联活动", detail.relateActivityName)
                    ApplicationInfoLine(
                        "参与次数",
                        if (detail.joinNumber > 1) detail.joinNumber.toString() else "",
                    )
                }
            }

            // ── 审核意见（驳回时就是理由） ───────────────────────────────
            if (detail.auditRemark.isNotBlank()) {
                item {
                    // 站点把 auditRemark 存成「最近一条带意见的审核」，所以被驳回后又重新提交、
                    // 现在处于待审核时，这里显示的仍是上一轮被驳回的理由。标题要如实区分，
                    // 否则用户会以为这一次也被拒了。
                    val lastRemarkBlank = detail.flow.lastOrNull()?.remark?.isBlank() ?: true
                    val historicalRemark = detail.status == 1 && lastRemarkBlank
                    val reasonColor = if (detail.status == 3) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = reasonColor.copy(alpha = 0.10f),
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Column(
                            Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = when {
                                    detail.status == 3 -> "驳回理由"
                                    historicalRemark -> "上一轮审核意见"
                                    else -> "审核意见"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = reasonColor,
                            )
                            Text(
                                text = detail.auditRemark,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                lineHeight = 22.sp,
                            )
                            if (historicalRemark) {
                                Text(
                                    text = "这次申请还在待审核，以上是上一轮的意见。",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // ── 总结报告 ────────────────────────────────────────────────
            if (detail.report.isNotBlank()) {
                item {
                    ApplicationSection(title = "总结报告") {
                        Text(
                            text = detail.report,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            lineHeight = 22.sp,
                        )
                    }
                }
            }

            // ── 审批轨迹 ────────────────────────────────────────────────
            if (detail.flow.isNotEmpty()) {
                item {
                    ApplicationSection(title = "审批轨迹") {
                        detail.flow.forEachIndexed { index, record ->
                            ApplicationAuditRow(
                                record = record,
                                isLast = index == detail.flow.lastIndex,
                            )
                        }
                    }
                }
            }

            // ── 证明材料 ────────────────────────────────────────────────
            if (detail.materials.isNotEmpty()) {
                item {
                    ApplicationSection(title = "证明材料") {
                        detail.materials.forEach { material ->
                            AttachmentRow(
                                attachment = SecondClassAttachment(
                                    name = material.name,
                                    url = material.url,
                                    attachmentType = material.type,
                                ),
                                showDivider = false,
                                onClick = {
                                    onOpenAttachment(
                                        SecondClassAttachment(
                                            name = material.name,
                                            url = material.url,
                                            attachmentType = material.type,
                                        )
                                    )
                                },
                            )
                        }
                    }
                }
            }

            // ── 操作 ────────────────────────────────────────────────────
            if (detail.canRepeal || detail.canDelete) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (detail.canRepeal) {
                            SystemSecondaryButton(
                                text = if (state.acting) "正在撤销…" else "撤销申请",
                                onClick = { confirmAction = 1 },
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !state.acting,
                            )
                        }
                        if (detail.canDelete) {
                            SystemSecondaryButton(
                                text = if (state.acting) "正在删除…" else "删除记录",
                                onClick = { confirmAction = 2 },
                                modifier = Modifier.fillMaxWidth(),
                                enabled = !state.acting,
                            )
                        }
                        if (state.actionError.isNotBlank()) {
                            Text(
                                text = state.actionError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                lineHeight = 20.sp,
                            )
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "状态与学时以第二课堂为准。撤销后需重新上传证明材料。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 16.sp,
            )
        }
    }

    when (confirmAction) {
        1 -> SystemConfirmDialog(
            title = "撤销这次申报",
            text = "撤销后这条记录会变成「已撤销」，需要重新申报并重新上传证明材料。",
            confirmText = "撤销申请",
            onConfirm = {
                confirmAction = 0
                onRepeal()
            },
            onDismiss = { confirmAction = 0 },
        )
        2 -> SystemConfirmDialog(
            title = "删除这条记录",
            text = "删除后记录不再出现在「我的申报」里，不能恢复。",
            confirmText = "删除",
            onConfirm = {
                confirmAction = 0
                onDelete()
            },
            onDismiss = { confirmAction = 0 },
        )
    }
}

@Composable
private fun HistoryActivityDetailBody(
    state: SecondClassHistoryActivityDetailUi,
    onRetry: () -> Unit,
) {
    when {
        state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            SystemLoadingState("正在读取历史活动…")
        }
        state.detail == null -> MessageLinkDetailFailure(
            title = "历史活动详情拿不到",
            message = state.error.ifBlank { "该历史活动可能已经不存在。" },
            onRetry = onRetry,
        )
        else -> {
            val detail = state.detail
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = PagePadding, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ApplicationSection("活动信息") {
                    Text(
                        text = detail.name.ifBlank { "历史活动" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    val summary = buildList {
                        add("已完结")
                        if (detail.grantHours > 0.0) {
                            add("获得 ${trimDecimal(detail.grantHours)} 积分")
                        }
                        if (detail.hours > 0.0) {
                            add("活动积分 ${trimDecimal(detail.hours)}")
                        }
                    }.joinToString(" · ")
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = SemanticSuccess,
                        fontWeight = FontWeight.SemiBold,
                    )
                    DetailRow(
                        Icons.Outlined.AccessTime,
                        "活动时间",
                        if (detail.activityTime > 0) formatFull(detail.activityTime) else "",
                    )
                    DetailRow(null, "主办单位", detail.organizationName)
                    DetailRow(null, "活动类别", detail.classifyName)
                    DetailRow(null, "限定类型", detail.activityLimitTypeName)
                    DetailRow(null, "管理员", detail.administratorName)
                }
                if (detail.introduce.isNotBlank()) {
                    ApplicationSection("活动简介") {
                        Text(
                            text = detail.introduce,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            lineHeight = 22.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AnnouncementDetailBody(
    state: SecondClassAnnouncementDetailUi,
    onRetry: () -> Unit,
) {
    when {
        state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            SystemLoadingState("正在读取公告…")
        }
        state.detail == null -> MessageLinkDetailFailure(
            title = "公告详情拿不到",
            message = state.error.ifBlank { "该公告可能已经下线。" },
            onRetry = onRetry,
        )
        else -> {
            val detail = state.detail
            val content = remember(detail.contentHtml) {
                secondClassHtmlToPlainText(detail.contentHtml)
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = PagePadding, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ApplicationSection("公告信息") {
                    Text(
                        text = detail.title.ifBlank { "公告" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (detail.publishedAt > 0L) {
                        Text(
                            text = "发布于 ${formatFull(detail.publishedAt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (content.isNotBlank()) {
                    ApplicationSection("公告正文") {
                        Text(
                            text = content,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            lineHeight = 22.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageLinkDetailFailure(
    title: String,
    message: String,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = PagePadding, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ApplicationSection(title) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 20.sp,
            )
            SystemSecondaryButton(
                text = "重试",
                onClick = onRetry,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** 申报详情里的一段：标题 + 若干行。 */
@Composable
private fun ApplicationSection(title: String, content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            content()
        }
    }
}

/** 一条审批轨迹：左侧状态点 + 竖线，右侧状态 / 审核人 / 时间 / 意见。 */
@Composable
private fun ApplicationAuditRow(record: SecondClassAuditRecord, isLast: Boolean) {
    val tint = applicationStatusColor(record.status)
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .padding(top = 4.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(tint)
            )
            if (!isLast) {
                Box(
                    Modifier
                        .padding(top = 3.dp)
                        .width(2.dp)
                        .height(30.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                )
            }
        }
        Column(
            Modifier.weight(1f).padding(bottom = if (isLast) 0.dp else 6.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = record.statusLabel.ifBlank { "审核" },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = tint,
                )
                if (record.auditUser.isNotBlank()) {
                    Text(
                        text = record.auditUser,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (record.time > 0) {
                Text(
                    text = formatFull(record.time),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (record.remark.isNotBlank()) {
                Text(
                    text = record.remark,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    lineHeight = 20.sp,
                )
            }
        }
    }
}

/** 申报状态色：已通过绿、待审核蓝、被驳回红、已撤销灰。 */
@Composable
private fun applicationStatusColor(status: Int): Color = when (status) {
    2 -> SemanticSuccess
    1 -> MaterialTheme.colorScheme.primary
    3 -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

/** 状态下发带色的胶囊（0 已撤销 / 1 待审核 / 2 已通过 / 3 被驳回）。 */
@Composable
private fun ApplicationStatusChip(status: Int) {
    val tint = applicationStatusColor(status)
    val label = when (status) {
        0 -> "已撤销"
        1 -> "待审核"
        2 -> "已通过"
        3 -> "被驳回"
        else -> "状态 " + status
    }
    Surface(
        color = tint.copy(alpha = 0.14f),
        shape = RoundedCornerShape(50),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = tint,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
        )
    }
}

/** 一行「标签 + 值」；值为空时整行不渲染。 */
@Composable
private fun ApplicationInfoLine(label: String, value: String) {
    if (value.isBlank()) return
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(72.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            lineHeight = 20.sp,
        )
    }
}

/** 中性状态胶囊。站点没给状态文案，所以这里不做颜色语义（不臆造"已通过"用绿色）。 */
@Composable
private fun StatusChip(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(8.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

/** `3.0 → "3"`、`2.5 → "2.5"`：学时在站点上是浮点，整数时不显示多余小数位。 */
private fun trimDecimal(value: Double): String {
    val asLong = value.toLong()
    return if (value == asLong.toDouble()) asLong.toString() else value.toString()
}

@Composable
private fun MessageTab(
    ui: SecondClassActivityCenterUi,
    onLoadMore: () -> Unit,
    onOpenMessage: (com.hnnujw.course.secondclass.SecondClassMessage) -> Unit,
    onRefresh: () -> Unit,
    onBindSecondClass: () -> Unit,
) {
    when {
        ui.loading && ui.messages.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            SystemLoadingState("正在读取消息…")
        }
        ui.messages.isEmpty() && (ui.error.isNotBlank() || ui.needBind) -> ListFailureState(
            ui = ui,
            onRefresh = onRefresh,
            onBindSecondClass = onBindSecondClass,
        )
        ui.messages.isEmpty() -> SystemEmptyState(
            title = "暂无消息",
            message = "报名审核结果、学时发放等通知都会出现在这里。",
        )
        else -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                horizontal = PagePadding, vertical = 8.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(ui.messages.size, key = { index -> "${ui.messages[index].id}-$index" }) { index ->
                MessageRow(ui.messages[index], onClick = { onOpenMessage(ui.messages[index]) })
            }
            item {
                // 失败即停（等用户点重试），避免 loadingMore 翻转触发请求风暴
                LaunchedEffect(ui.msgHasMore, ui.loadingMore, ui.loadMoreError, ui.messages.size) {
                    if (ui.msgHasMore && !ui.loadingMore && !ui.loadMoreError && ui.messages.isNotEmpty()) onLoadMore()
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp)
                        .let { if (ui.loadMoreError) it.clickable { onLoadMore() } else it },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = when {
                            ui.loadingMore -> "正在加载…"
                            ui.loadMoreError -> "加载失败，点击重试"
                            ui.msgHasMore -> "上拉加载更多"
                            else -> "没有更多了"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (ui.loadMoreError) SemanticDanger else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun MessageRow(
    message: com.hnnujw.course.secondclass.SecondClassMessage,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
        shape = RoundedCornerShape(16.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (message.isRead) Spacer(Modifier.width(8.dp)) else Box(
                Modifier.size(8.dp).padding(top = 6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = message.content.ifBlank { message.subTypeName.ifBlank { message.typeName } },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (message.isRead) FontWeight.Normal else FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = listOfNotNull(
                    message.subTypeName.ifBlank { message.typeName }.takeIf { it.isNotBlank() },
                    if (message.time > 0) formatFull(message.time) else null,
                ).joinToString(" · ")
                if (meta.isNotBlank()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterSwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/**
 * 详情页里的「作业」区（只有 `isSubmitWork == 1` 的活动才会被调用）。
 *
 * 站点的交互是「详情页 → 绿色交作业按钮 → 表单页」，这里保持一致：
 * 未交时按钮写「交作业」，已交时写「查看 / 修改作业」并就地展示正文摘要与附件数量。
 */
@Composable
private fun WorkSummarySection(
    work: com.hnnujw.course.secondclass.SecondClassActivityWork?,
    enabled: Boolean,
    onOpen: () -> Unit,
    onOpenAttachment: (SecondClassAttachment) -> Unit,
) {
    InsetGroupedSection(
        header = "作业",
        footer = if (work == null) {
            "正文不超过 300 字，附件最多 9 个。"
        } else {
            "再次提交会覆盖原内容。"
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = if (work == null) "还未提交作业" else "已提交作业",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = if (work == null) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            if (work != null) {
                if (work.introduce.isNotBlank()) {
                    Text(
                        text = work.introduce,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (work.attachments.isNotEmpty()) {
                    // 附件直接给行内入口：本站的附件 url 是直链（站点自己也是 window.open），
                    // 不需要带 Authorization，所以复用详情页那套 AttachmentRow。
                    work.attachments.forEachIndexed { index, material ->
                        AttachmentRow(
                            attachment = SecondClassAttachment(
                                name = material.name,
                                url = material.url,
                                attachmentType = material.type,
                            ),
                            showDivider = index != work.attachments.lastIndex,
                            onClick = {
                                onOpenAttachment(
                                    SecondClassAttachment(
                                        name = material.name,
                                        url = material.url,
                                        attachmentType = material.type,
                                    ),
                                )
                            },
                        )
                    }
                }
            }
            SystemSecondaryButton(
                text = if (work == null) "交作业" else "查看 / 修改作业",
                onClick = onOpen,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

// ── 详情 ──────────────────────────────────────────────────────────────────

@Composable
private fun ActivityDetailBody(
    ui: SecondClassActivityDetailUi,
    coverBase: String,
    onEnroll: (List<SecondClassEnrollAnswer>) -> Unit,
    onCancelEnroll: (String) -> Unit,
    onOpenAttachment: (SecondClassAttachment) -> Unit,
    onScan: () -> Unit,
    onOpenWork: (activityId: Int, activityTitle: String, alreadySubmitted: Boolean) -> Unit,
) {
    val bundle = ui.bundle
    when {
        ui.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            SystemLoadingState("正在读取活动详情…")
        }
        bundle == null -> SystemEmptyState(
            title = "活动详情拿不到",
            message = ui.error.ifBlank { "活动可能已经下线，或不在你所在的年级/学院开放范围内。" },
        )
        else -> DetailContent(
            ui = ui,
            detail = bundle.detail,
            coverBase = coverBase,
            enrollFields = bundle.enrollFields,
            onEnroll = onEnroll,
            onCancelEnroll = onCancelEnroll,
            onOpenAttachment = onOpenAttachment,
            onScan = onScan,
            onOpenWork = onOpenWork,
        )
    }
}

@Composable
private fun DetailContent(
    ui: SecondClassActivityDetailUi,
    detail: SecondClassActivityDetail,
    coverBase: String,
    enrollFields: List<SecondClassEnrollField>,
    onEnroll: (List<SecondClassEnrollAnswer>) -> Unit,
    onCancelEnroll: (String) -> Unit,
    onOpenAttachment: (SecondClassAttachment) -> Unit,
    onScan: () -> Unit,
    onOpenWork: (activityId: Int, activityTitle: String, alreadySubmitted: Boolean) -> Unit,
) {
    var showEnrollDialog by rememberSaveable { mutableStateOf(false) }
    var showCancelDialog by rememberSaveable { mutableStateOf(false) }
    var showMyCode by rememberSaveable { mutableStateOf(false) }

    // 整页共用一个 now：头部角标和底部按钮必须对同一时刻做判断，
    // 否则跨过报名截止那一秒会出现「角标已截止、按钮还能点」。
    val now = System.currentTimeMillis()
    val status = detail.statusOf(now)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = PagePadding, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 封面
        val coverUrl = resolveActivityCoverUrl(detail.logo, coverBase)
        if (coverUrl.isNotBlank()) {
            AsyncImage(
                model = coverUrl,
                contentDescription = "活动封面",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .clip(RoundedCornerShape(16.dp)),
            )
        }
        // 头部信息
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = detail.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                StatusBadge(status)
            }
            DetailRow(Icons.Outlined.AccessTime, "活动时间", formatRange(detail.startTime, detail.endTime))
            DetailRow(
                Icons.Outlined.AccessTime,
                "报名时间",
                formatRange(detail.enrollStartTime, detail.enrollEndTime).ifBlank { "不限" },
            )
            if (detail.address.isNotBlank()) DetailRow(Icons.Outlined.Place, "地点", detail.address)
            DetailRow(Icons.Outlined.Group, "名额", quotaText(detail.peopleLimit, detail.joinMemberCount))
            if (detail.hours > 0.0) {
                DetailRow(Icons.Outlined.Group, "学时", formatHours(detail.grantHours.takeIf { it > 0 } ?: detail.hours))
            }
            if (detail.organizationName.isNotBlank()) DetailRow(null, "主办", detail.organizationName)
            if (detail.managerName.isNotBlank()) DetailRow(null, "负责人", detail.managerName)
            if (detail.contact.isNotBlank()) DetailRow(null, "联系", detail.contact)
        }

        detail.quotaProgress?.let { progress ->
            GlassProgressBar(progress = progress, tint = if (progress >= 1f) SemanticDanger else MaterialTheme.colorScheme.primary)
        }

        // 报名条件：接口给了哪个维度就摊开哪个；全空不渲染（见 SecondClassActivityDetail.enrollConditions）
        val enrollConditions = detail.enrollConditions()
        if (enrollConditions.isNotEmpty()) {
            InsetGroupedSection(
                header = "报名条件",
                footer = "条件由主办方设置；不满足时报名会被驳回，拿不准就先联系负责人。",
            ) {
                enrollConditions.forEachIndexed { index, condition ->
                    if (index > 0) {
                        HorizontalDivider(
                            thickness = 0.5.dp,
                            modifier = Modifier.padding(horizontal = 16.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = condition.first,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(56.dp),
                        )
                        Text(
                            text = condition.second,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        if (detail.applyRejectReason.isNotBlank()) {
            Text(
                text = "驳回原因：${detail.applyRejectReason}",
                style = MaterialTheme.typography.bodySmall,
                color = SemanticDanger,
            )
        }

        // 附件
        if (detail.attachments.isNotEmpty()) {
            InsetGroupedSection(header = "附件（${detail.attachments.size}）") {
                detail.attachments.forEachIndexed { index, attachment ->
                    AttachmentRow(
                        attachment = attachment,
                        showDivider = index != detail.attachments.lastIndex,
                        onClick = { onOpenAttachment(attachment) },
                    )
                }
            }
        }

        // 简介
        if (detail.introduce.isNotBlank()) {
            InsetGroupedSection(header = "活动介绍") {
                Text(
                    text = detail.introduce,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }

        // 签到
        if (detail.supportsCodeSign) {
            InsetGroupedSection(
                header = "签到",
                footer = if (detail.supportsLocationSign) "本活动要求定位打卡，请到现场页面完成。" else null,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SystemSecondaryButton(
                        text = "扫码签到",
                        onClick = onScan,
                        modifier = Modifier.weight(1f),
                        enabled = !ui.acting,
                    )
                    if (ui.mySignCode.isNotBlank()) {
                        SystemSecondaryButton(
                            text = "我的签到码",
                            onClick = { showMyCode = true },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        // 通知
        if (ui.notices.isNotEmpty()) {
            InsetGroupedSection(header = "活动通知") {
                ui.notices.forEachIndexed { index, notice ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = notice.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = notice.content,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (index != ui.notices.lastIndex) {
                        Box(
                            Modifier
                                .padding(horizontal = 16.dp)
                                .fillMaxWidth()
                                .height(0.5.dp)
                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        )
                    }
                }
            }
        }

        // ── 作业 ────────────────────────────────────────────────────────
        //
        // 站点只在 isSubmitWork == 1 的活动上给"交作业"入口（截图里那颗绿色按钮），
        // 列表接口的 isPostHomework 与它不等价，所以判据统一用详情里的 isSubmitWork。
        if (detail.requiresWork) {
            WorkSummarySection(
                work = ui.work,
                enabled = !ui.acting,
                onOpen = { onOpenWork(detail.id, detail.name, ui.work != null) },
                onOpenAttachment = onOpenAttachment,
            )
        }

        // 底部操作
        //
        // 旧实现只有「已满 / 已截止 / 未开始 / 立即报名 / 取消报名」五个分支，
        // 驳回、已取消、状态未知、活动已结束这几种情况会**一个按钮都不渲染**，
        // 详情页底部一片空白，用户根本不知道现在能不能操作。这里补成全覆盖：
        // 任何状态都至少有一颗按钮或一条说明，且状态判定与头部角标同源。
        val enrollWindowOpen = detail.enrollmentOpenOf(now)
        val canApply = !status.isEnrolled &&
            status != SecondClassActivityStatus.Pending &&
            status != SecondClassActivityStatus.Ended &&
            status != SecondClassActivityStatus.QuotaFull &&
            enrollWindowOpen
        val reApply = status == SecondClassActivityStatus.EnrollRejected ||
            status == SecondClassActivityStatus.Canceled
        when {
            canApply -> SystemPrimaryButton(
                text = when {
                    reApply -> "重新报名"
                    enrollFields.isEmpty() -> "立即报名"
                    else -> "填写报名信息"
                },
                onClick = {
                    if (enrollFields.isEmpty()) onEnroll(emptyList()) else showEnrollDialog = true
                },
                enabled = !ui.acting,
                modifier = Modifier.fillMaxWidth(),
            )

            // 已经报上名（或审核中）：活动没结束就给「取消报名」，结束了就只说明结果
            status.isEnrolled || status == SecondClassActivityStatus.Pending -> {
                if (status == SecondClassActivityStatus.Ended) {
                    SystemSecondaryButton(
                        text = "活动已结束",
                        onClick = {},
                        enabled = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    SystemSecondaryButton(
                        text = "取消报名",
                        onClick = { showCancelDialog = true },
                        enabled = !ui.acting,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            else -> SystemSecondaryButton(
                text = when (status) {
                    SecondClassActivityStatus.QuotaFull -> "名额已满"
                    SecondClassActivityStatus.EnrollEnded -> "报名已截止"
                    SecondClassActivityStatus.EnrollNotStarted -> "报名未开始"
                    SecondClassActivityStatus.Ended -> "活动已结束"
                    SecondClassActivityStatus.EnrollRejected -> "报名被驳回"
                    SecondClassActivityStatus.Canceled -> "已取消报名"
                    else -> "暂不可报名"
                },
                onClick = {},
                enabled = false,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (ui.acting) {
            Text(
                text = "正在提交…",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
        if (ui.message.isNotBlank()) {
            Text(
                text = ui.message,
                style = MaterialTheme.typography.labelMedium,
                color = SemanticSuccess,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
        if (ui.error.isNotBlank()) {
            Text(
                text = ui.error,
                style = MaterialTheme.typography.labelMedium,
                color = SemanticDanger,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
        Spacer(modifier = Modifier.height(24.dp))
    }

    // 报名表单弹窗
    if (showEnrollDialog) {
        EnrollFieldsDialog(
            fields = enrollFields,
            onDismiss = { showEnrollDialog = false },
            onConfirm = { answers ->
                showEnrollDialog = false
                onEnroll(answers)
            },
        )
    }
    // 取消报名
    if (showCancelDialog) {
        CancelEnrollDialog(
            onDismiss = { showCancelDialog = false },
            onConfirm = { reason ->
                showCancelDialog = false
                onCancelEnroll(reason)
            },
        )
    }
    // 我的签到码：二维码必须画在弹窗内容里（放在 Dialog 外会被弹窗挡住）
    if (showMyCode && ui.mySignCode.isNotBlank()) {
        SystemDialog(onDismissRequest = { showMyCode = false }, title = {
            Text(
                text = "我的签到码",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                QrCodeImage(content = ui.mySignCode, modifier = Modifier.size(220.dp))
                Text(
                    text = "约 10 秒刷新一次。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                SystemPrimaryButton(text = "关闭", onClick = { showMyCode = false }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun DetailRow(icon: androidx.compose.ui.graphics.vector.ImageVector?, label: String, value: String) {
    if (value.isBlank()) return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(56.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun AttachmentRow(
    attachment: SecondClassAttachment,
    showDivider: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            Icons.Outlined.AttachFile,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = attachment.name,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (attachment.canPreviewInApp) {
                    "点击在应用内查看"
                } else {
                    attachment.unsupportedReason
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (attachment.canPreviewInApp) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
    if (showDivider) {
        Box(
            Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .height(0.5.dp)
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        )
    }
}

@Composable
private fun EnrollFieldsDialog(
    fields: List<SecondClassEnrollField>,
    onDismiss: () -> Unit,
    onConfirm: (List<SecondClassEnrollAnswer>) -> Unit,
) {
    // 🔴 必须是 SnapshotStateList：普通 Array 的元素写不触发重组，必填校验的提示与
    // 按钮禁用态会停在旧值（此前"能用"只是 TextField 内部缓冲在兜底）。
    val values = remember(fields) {
        androidx.compose.runtime.mutableStateListOf(*Array(fields.size) { "" })
    }
    SystemDialog(onDismissRequest = onDismiss, title = {
        Text(
            text = "填写报名信息",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            fields.forEachIndexed { index, field ->
                GlassTextField(
                    value = values[index],
                    onValueChange = { values[index] = it },
                    placeholder = field.name + if (field.required) "（必填）" else "",
                    singleLine = !field.multiline,
                )
            }
            // 必填本地拦截：此前 required 只用于 placeholder 文案，空字段会原样上报。
            val missingRequired = fields.withIndex().count { (index, field) ->
                field.required && values[index].isBlank()
            }
            if (missingRequired > 0) {
                Text(
                    text = "还有 $missingRequired 个必填项未填写",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            SystemPrimaryButton(
                text = "提交报名",
                enabled = missingRequired == 0,
                onClick = {
                    onConfirm(fields.mapIndexed { index, field ->
                        SecondClassEnrollAnswer(
                            key = field.key,
                            value = values[index],
                            title = field.title.ifBlank { field.name },
                        )
                    })
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun CancelEnrollDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var reason by rememberSaveable { mutableStateOf("") }
    SystemDialog(onDismissRequest = onDismiss, title = {
        Text(
            text = "取消报名",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            GlassTextField(
                value = reason,
                onValueChange = { reason = it },
                placeholder = "取消原因（选填）",
                singleLine = false,
            )
            SystemPrimaryButton(text = "确认取消", onClick = { onConfirm(reason) }, modifier = Modifier.fillMaxWidth())
            SystemSecondaryButton(text = "再想想", onClick = onDismiss, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun QrCodeImage(content: String, modifier: Modifier = Modifier) {
    val bitmap = remember(content) { makeQrBitmap(content, 512) }
    if (bitmap != null) {
        Image(bitmap = bitmap.asImageBitmap(), contentDescription = "我的签到二维码", modifier = modifier)
    }
}

private fun makeQrBitmap(content: String, size: Int): Bitmap? = try {
    val matrix = QRCodeWriter().encode(
        content, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 1)
    )
    val pixels = IntArray(size * size) { index ->
        if (matrix.get(index % size, index / size)) android.graphics.Color.BLACK else android.graphics.Color.WHITE
    }
    Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
} catch (t: Throwable) {
    null
}

// ── 格式化 ────────────────────────────────────────────────────────────────

private val rangeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
private val shortFormat = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA)

private fun formatFull(millis: Long): String =
    if (millis <= 0L) "" else rangeFormat.format(Date(millis))

// 缓存的 formatter：ActivityCard 每行每次重组都会调 formatRange —— 每次新建
// 三个 SimpleDateFormat 是列表滚动的热点（对象分配 + 日历初始化）。仅主线程使用，无并发问题。
private val dayKeyFormat = SimpleDateFormat("yyyyMMdd", Locale.CHINA)
private val timeOnlyFormat = SimpleDateFormat("HH:mm", Locale.CHINA)

private fun formatRange(start: Long, end: Long): String = when {
    start <= 0 && end <= 0 -> ""
    start <= 0 -> "至 ${formatFull(end)}"
    end <= 0 -> formatFull(start)
    // 同一天只显示一次日期
    dayKeyFormat.format(Date(start)) == dayKeyFormat.format(Date(end)) ->
        "${shortFormat.format(Date(start))} ~ ${timeOnlyFormat.format(Date(end))}"
    else -> "${formatFull(start)} ~ ${formatFull(end)}"
}

private fun formatHours(hours: Double): String =
    if (hours <= 0.0) "" else if (hours == hours.toLong().toDouble()) "${hours.toLong()} 学时" else "$hours 学时"

/** 纯数值的学时（积分）：2.0 → "2"、0.5 → "0.5"。 */
private fun formatHoursValue(hours: Double): String =
    if (hours == hours.toLong().toDouble()) hours.toLong().toString() else hours.toString()

private fun quotaText(limit: Int, joined: Int): String = when {
    limit <= 0 -> if (joined > 0) "不限 · 已报 $joined" else "不限"
    else -> "$joined / $limit"
}
