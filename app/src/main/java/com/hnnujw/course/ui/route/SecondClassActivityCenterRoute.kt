package com.hnnujw.course.ui.route

import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.hnnujw.course.manager.UserManager
import com.hnnujw.course.secondclass.SecondClassDeepLink
import com.hnnujw.course.secondclass.SecondClassDeepLinkNavigation
import com.hnnujw.course.secondclass.SecondClassScanCodec
import com.hnnujw.course.secondclass.SecondClassScanPayload
import com.hnnujw.course.secondclass.SecondClassActivitySort
import com.hnnujw.course.secondclass.SecondClassActivityStatus
import com.hnnujw.course.secondclass.SecondClassApplication
import com.hnnujw.course.secondclass.SecondClassEnrollAnswer
import com.hnnujw.course.secondclass.SecondClassException
import com.hnnujw.course.secondclass.SecondClassMessageDestination
import com.hnnujw.course.secondclass.SecondClassMessageNavigation
import com.hnnujw.course.secondclass.SecondClassroomClient
import com.hnnujw.course.secondclass.SecondClassroomRepository
import com.hnnujw.course.secondclass.SecondClassroomStore
import com.hnnujw.course.secondclass.decodeQrFromImage
import com.hnnujw.course.secondclass.readSecondClassClipboard
import com.hnnujw.course.ui.document.DocumentViewerActivity
import com.hnnujw.course.ui.system.GlassToaster
import com.hnnujw.course.ui.screen.SecondClassActivityCenterScreen
import com.hnnujw.course.ui.screen.SecondClassActivityCenterUi
import com.hnnujw.course.ui.screen.SecondClassActivityDetailUi
import com.hnnujw.course.ui.system.GlassSubpage
import com.hnnujw.course.ui.system.SystemConfirmDialog
import com.hnnujw.course.ui.system.scan.InAppQrScanner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 活动中心链路日志标签（列表加载 / 筛选 / 本人院系）。 */
private const val TAG = "SecondClassActivity"

@Composable
fun SecondClassActivityCenterRoute(
    /** null = 底栏 Tab 直达模式（顶栏不显示返回箭头）。 */
    onClose: (() -> Unit)? = null,
    /**
     * 「成绩单」Tab 被选中时回调。活动中心自己不认识二课的会话与快照，只能通知宿主
     * （[com.hnnujw.course.ui.route.SecondClassroomRoute]）去加载 —— 按需加载，
     * 不点这个 Tab 就不会平白多发一个请求。
     */
    onTranscriptTabSelected: () -> Unit = {},
    /** 「成绩单」Tab 的刷新（与活动列表不是同一条链路）。 */
    onTranscriptRefresh: () -> Unit = {},
    /** 「成绩单」Tab 的内容，由宿主注入。 */
    transcriptContent: @Composable () -> Unit = {},
    /**
     * 宿主的会话版本号（[SecondClassroomRoute] 的 revision）。
     *
     * 作用只有一个：用户在活动中心里点「去绑定」、由宿主弹窗登录成功之后，宿主会
     * revision++；这里把它并进加载 effect 的 key，才能自动把列表重新拉起来 ——
     * 否则页面会一直停在「尚未绑定第二课堂」上（token 已经在库里了，但没人去读）。
     */
    hostRevision: Int = 0,
    /** 未绑定 / 凭据失效时「去绑定」：由宿主拉起二课登录弹窗。 */
    onBindSecondClass: () -> Unit = {},
) {
    val context = LocalContext.current
    val userManager = remember { UserManager.getInstance() }
    val accountKey = userManager.currentAccountKey
    val school = userManager.currentSchool
    val coverBase = school?.secondClassroomBaseUrl.orEmpty()
    val isDemo = userManager.isDemoMode

    var ui by remember { mutableStateOf(SecondClassActivityCenterUi()) }
    var detail by remember { mutableStateOf<SecondClassActivityDetailUi?>(null) }
    // 刻意不用 by 委托：回调 lambda 里也要读写，State 对象 + .value 更直白
    val openActivityId = remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()
    /** 通过安全闸门、等待用户确认提交的签到码。 */
    var scannedCode by remember { mutableStateOf<SecondClassScanPayload.SignCode?>(null) }
    var revision by remember { mutableStateOf(0) }
    var feedPage by remember { mutableIntStateOf(1) }
    var myPage by remember { mutableIntStateOf(1) }
    var msgPage by remember { mutableIntStateOf(1) }
    /** 申报项目列表翻页游标。 */
    var declarePage by remember { mutableIntStateOf(1) }
    /** 关键词防抖后的真实查询词（输入框每敲一个字就打接口太吵）。 */
    var feedKeyword by remember { mutableStateOf("") }
    /** 已通过安全闸门、等待用户确认的扫码结果。 */
    var scanDecision by remember { mutableStateOf<SecondClassScanCodec.SignScanDecision?>(null) }
    var scanConfirm by remember { mutableStateOf<SecondClassScanCodec.SignScanDecision?>(null) }
    var pendingScanPayload by remember { mutableStateOf<SecondClassScanPayload?>(null) }
    /** 剪贴板 / 深链里识别出的入口，弹提示让用户确认后再处理。 */
    var clipboardPrompt by remember { mutableStateOf<SecondClassDeepLink?>(null) }

    // ── 本人院系（活动中心「本院系可报」筛选用）────────────────────────────
    //
    // 进页就先拉一次（[ensureCollegeInfo]），同一会话内复用。
    // 早先是"打开筛选开关才请求"，结果开关刚打开那一瞬间 collegeId 还是 0、兜底是一律放行，
    // 用户看到的就是「筛了本院系却混进别的学院」—— 现在提前拉，开关一开就已经有判据。
    // 教务侧拿不到院系 —— `CourseParser` 只解析姓名与学号；本人院系唯一来源是二课
    // `/student/achievement/detail` 的 `user.collegeId` / `user.collegeName`。
    var myCollegeId by remember { mutableIntStateOf(0) }
    var myCollegeName by remember { mutableStateOf("") }
    var collegeLoading by remember { mutableStateOf(false) }

    val client: SecondClassroomClient? = remember(accountKey) {
        if (isDemo) null else SecondClassroomStore.clientFor(school)
    }

    // ── 申报（/service/declare，1.2.5）────────────────────────────────────
    /** 「申报 · 填报页」状态；null = 没开。必须先于下面的选图 launcher 声明（局部值不能前向引用）。 */
    var declareForm by remember { mutableStateOf<com.hnnujw.course.ui.screen.SecondClassDeclareFormUi?>(null) }

    /**
     * 「申报 · 详情页」状态；null = 没开。
     *
     * 与填报页同理，状态必须与发请求的代码同层：详情 / 撤销 / 删除都在 Route 发请求，
     * 早先 Screen 里自己 remember 一份「点开的那条列表行」，永远拿不到总结报告与审批轨迹。
     */
    var applicationDetailUi by remember {
        mutableStateOf<com.hnnujw.course.ui.screen.SecondClassApplicationDetailUi?>(null)
    }
    var historyActivityDetailUi by remember {
        mutableStateOf<com.hnnujw.course.ui.screen.SecondClassHistoryActivityDetailUi?>(null)
    }
    var announcementDetailUi by remember {
        mutableStateOf<com.hnnujw.course.ui.screen.SecondClassAnnouncementDetailUi?>(null)
    }

    /**
     * 拉一条申报记录的详情（`/project/apply/info_3_0_1`）。
     *
     * 列表接口（`/project/request/list1`）只给一行摘要，总结报告 / 审批轨迹 /
     * 驳回理由 / 证明材料都在详情接口里 —— 点开一条记录必须再请求一次。
     */
    fun loadApplicationDetail(
        application: com.hnnujw.course.secondclass.SecondClassApplication,
        summaryKnown: Boolean = true,
    ) {
        val c = client ?: return
        applicationDetailUi = com.hnnujw.course.ui.screen.SecondClassApplicationDetailUi(
            application = application,
            summaryKnown = summaryKnown,
        )
        scope.launch {
            try {
                val token = SecondClassroomStore.token(context, accountKey)
                if (token.isBlank()) {
                    applicationDetailUi = applicationDetailUi?.copy(loading = false, error = "请先绑定第二课堂")
                    return@launch
                }
                val detail = withContext(Dispatchers.IO) { c.applicationDetail(token, application.id) }
                applicationDetailUi = applicationDetailUi?.copy(loading = false, detail = detail, error = "")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = SecondClassroomStore.handleFailure(context, accountKey, e)
                applicationDetailUi = applicationDetailUi?.copy(loading = false, error = message)
            }
        }
    }

    /** 消息里只有申报主键时，用占位摘要先打开同一条详情链路。 */
    fun openApplicationById(applicationId: Int) {
        val existing = ui.applications.firstOrNull { it.id == applicationId }
        val application = existing ?: SecondClassApplication(
            id = applicationId,
            projectName = "",
            optionName = "",
            classifyName = "",
            hours = 0.0,
            optionHours = 0.0,
            status = 0,
            startTime = 0L,
            endTime = 0L,
            lastTime = 0L,
            remark = "",
            limitTypeName = "",
        )
        historyActivityDetailUi = null
        announcementDetailUi = null
        loadApplicationDetail(application, summaryKnown = existing != null)
    }

    /** 历史活动通知的详情（站点 `/activity/historyDeatil`）。 */
    fun openHistoryActivityDetail(activityId: Int) {
        val c = client ?: run {
            GlassToaster.show("请先绑定第二课堂")
            return
        }
        historyActivityDetailUi = com.hnnujw.course.ui.screen.SecondClassHistoryActivityDetailUi(
            activityId = activityId,
        )
        announcementDetailUi = null
        scope.launch {
            try {
                val token = SecondClassroomStore.token(context, accountKey)
                if (token.isBlank()) {
                    historyActivityDetailUi = historyActivityDetailUi?.copy(
                        loading = false,
                        error = "请先绑定第二课堂",
                    )
                    return@launch
                }
                val detail = withContext(Dispatchers.IO) {
                    c.historyActivityDetail(token, activityId)
                }
                historyActivityDetailUi = historyActivityDetailUi?.copy(
                    loading = false,
                    detail = detail,
                    error = "",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = SecondClassroomStore.handleFailure(context, accountKey, e)
                historyActivityDetailUi = historyActivityDetailUi?.copy(loading = false, error = message)
            }
        }
    }

    /** 公告详情（站点 `/announcement/detail`）；未读消息再补一次公告已读。 */
    fun openAnnouncementDetail(noticeId: String, markAnnouncementRead: Boolean) {
        val c = client ?: run {
            GlassToaster.show("请先绑定第二课堂")
            return
        }
        announcementDetailUi = com.hnnujw.course.ui.screen.SecondClassAnnouncementDetailUi(
            noticeId = noticeId,
        )
        historyActivityDetailUi = null
        scope.launch {
            try {
                val token = SecondClassroomStore.token(context, accountKey)
                if (token.isBlank()) {
                    announcementDetailUi = announcementDetailUi?.copy(
                        loading = false,
                        error = "请先绑定第二课堂",
                    )
                    return@launch
                }
                val detail = withContext(Dispatchers.IO) {
                    c.announcementDetail(token, noticeId)
                }
                announcementDetailUi = announcementDetailUi?.copy(
                    loading = false,
                    detail = detail,
                    error = "",
                )
                if (markAnnouncementRead) {
                    try {
                        withContext(Dispatchers.IO) { c.announcementRead(token, noticeId) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // 公告正文已经打开；额外的公告已读记账失败不打断阅读。
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = SecondClassroomStore.handleFailure(context, accountKey, e)
                announcementDetailUi = announcementDetailUi?.copy(loading = false, error = message)
            }
        }
    }

    /**
     * 撤销 / 删除一条申报记录。
     *
     * 站点是两个接口（`/project/apply/repeal`、`/project/apply/delete`），成功后界面处理一样：
     * 关掉详情 + 刷新「已申报」清单（revision++）。失败信息留在详情页里，不弹 toast 就算数。
     */
    fun actApplication(repeal: Boolean) {
        val state = applicationDetailUi ?: return
        val c = client ?: return
        if (state.acting) return
        scope.launch {
            applicationDetailUi = state.copy(acting = true, actionError = "")
            try {
                val token = SecondClassroomStore.token(context, accountKey)
                withContext(Dispatchers.IO) {
                    if (repeal) {
                        c.repealApplication(token, state.application.id)
                    } else {
                        c.deleteApplication(token, state.application.id)
                    }
                }
                applicationDetailUi = null
                GlassToaster.show(if (repeal) "申报已撤销" else "记录已删除")
                revision++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = SecondClassroomStore.handleFailure(context, accountKey, e)
                applicationDetailUi = applicationDetailUi?.copy(acting = false, actionError = message)
            }
        }
    }

    // ── 交作业（站点 /activity/submit/work_3_0_1）──────────────────────────
    /** 「交作业 · 填报页」状态；null = 没开。与 declareForm 同理，必须先于选图 launcher 声明。 */
    var workForm by remember { mutableStateOf<com.hnnujw.course.ui.screen.SecondClassWorkFormUi?>(null) }

    /**
     * 列表类请求失败。**不能按「详情是否打开」来分流**：那样详情开着时列表请求失败会把错误
     * 写进详情，而列表自己的 loading/loadingMore 永远停在 true（页脚一直"正在加载…"）。
     */
    fun failList(e: Exception, fromLoadMore: Boolean = false) {
        val message = SecondClassroomStore.handleFailure(context, accountKey, e)
        ui = ui.copy(
            loading = false,
            refreshing = false,
            loadingMore = false,
            // 翻页失败置位：让尾部停下来等用户点「点击重试」，否则会无限重试
            loadMoreError = fromLoadMore,
            error = message,
            // 会话过期 = 凭据已被 store 清掉，再点刷新也没用，得让用户重新绑定
            needBind = (e as? SecondClassException)?.sessionExpired == true,
        )
    }

    /**
     * 拉「已取消」的报名清单（站点 `/activity/my-cancel-list`）。
     *
     * 为什么单开一次请求：`/activity/my-list` 的 `status` 是**活动阶段码**（4/5/6/7/8–12），
     * 已取消的报名在那边根本不出现；站点也是把它做成独立 tab。只拉第一页 ——
     * 取消记录是个"考古"清单，不值得再写一套翻页游标。
     */
    fun loadCanceled() {
        if (ui.myCanceledLoading || ui.myCanceledLoaded) return
        val c = client ?: return
        scope.launch {
            ui = ui.copy(myCanceledLoading = true)
            try {
                val token = SecondClassroomStore.token(context, accountKey)
                if (token.isBlank()) {
                    ui = ui.copy(myCanceledLoading = false)
                    return@launch
                }
                val page = withContext(Dispatchers.IO) { c.myCanceledActivities(token, pageNum = 1) }
                ui = ui.copy(myCanceled = page.items, myCanceledLoaded = true, myCanceledLoading = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ui = ui.copy(myCanceledLoading = false)
                failList(e)
            }
        }
    }

    /** 详情类请求（拉详情 / 报名 / 取消 / 扫码）失败：错误写进详情页；详情页没开时兜底成 Toast。 */
    fun failDetail(e: Exception) {
        val message = SecondClassroomStore.handleFailure(context, accountKey, e)
        val current = detail
        // 从列表页顶栏直接扫码时 detail 为 null：直接写 detail 是 no-op，失败会被
        // 整个吞掉 —— 用户扫了码却毫无反应。任何失败路径都必须有回音。
        if (current == null) {
            GlassToaster.show(message)
        } else {
            detail = current.copy(acting = false, loading = false, error = message)
        }
    }

    /**
     * 按需拉取「本人院系」（活动中心「本院系可报」筛选的判据）。
     *
     * 只在用户打开开关时调一次，成功后缓存在 [myCollegeId] / [myCollegeName] 里，
     * 同一次会话内不再重复请求。失败**静默**：拿不到院系时筛选按"一律放行"处理，
     * 列表照常可用，不该因为一个可选筛选项报错打断用户。
     */
    fun ensureCollegeInfo() {
        if (collegeLoading || myCollegeId > 0) return
        val c = client ?: return
        collegeLoading = true
        scope.launch {
            try {
                val token = SecondClassroomStore.token(context, accountKey)
                if (token.isBlank()) {
                    Log.w(TAG, "取本人院系跳过：二课未绑定")
                    return@launch
                }
                val profile = withContext(Dispatchers.IO) { c.profile(token) }
                myCollegeId = profile.collegeId
                myCollegeName = profile.collegeName
                Log.d(
                    TAG,
                    "本人院系已取到：collegeId=${profile.collegeId}，" +
                        "院系名${if (profile.collegeName.isBlank()) "为空" else "非空"}",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "取本人院系失败，「本院系可报」按不限院系放行：${e.javaClass.simpleName}")
            } finally {
                collegeLoading = false
            }
        }
    }

    // 进页即取本人院系（只取一次，失败也只在 logcat 留一行）：筛选开关"随时可开"，
    // 不能等到用户真的打开它才去请求 —— 那一瞬间还没有判据，筛选等于没筛。
    LaunchedEffect(client != null) {
        if (client != null) ensureCollegeInfo()
    }

    // ── 扫码入口（顶栏 / 详情页按钮共用）───────────────────────────────────
    // 第 15 轮：相机扫码改成**应用内**（原来是 zxing 的 CaptureActivity 外跳）。
    // 外跳那个页面是库自带的白色系统页面，观感跟本应用完全不搭，进入时状态栏还会闪一下。
    // 现在用同一个库已经依赖的 BarcodeView 自己搭一层全屏扫码，零新依赖。
    var showInAppScanner by remember { mutableStateOf(false) }

    fun launchScanner() {
        showInAppScanner = true
    }

    // 「图片导入扫码」：系统相册选图 → 本地解码 → 与相机扫码同一条处理链路。
    // 第 15 轮：GetContent 换成 PickVisualMedia（系统照片选择器），由系统进程代理读图，
    // 应用侧不再需要任何存储/相册权限，也不用处理「部分授权」那种分支。
    val galleryScanLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            val text = runCatching { decodeQrFromImage(context, uri) }.getOrNull()
            launch(Dispatchers.Main) {
                when {
                    text.isNullOrBlank() -> GlassToaster.show("图片里没有识别到二维码，换一张试试")
                    else -> pendingScanPayload = SecondClassScanCodec.parse(text)
                }
            }
        }
    }

    fun scanFromGallery() {
        galleryScanLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    // ── 申报证明材料选图（/import/upload/image 直传）──────────────────────
    val declareMaterialLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val c = client ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        val form = declareForm ?: return@rememberLauncherForActivityResult
        if (form.uploading || form.submitting) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.Main) {
            declareForm = form.copy(uploading = true, error = "")
            val token = SecondClassroomStore.token(context, accountKey)
            if (token.isBlank()) {
                declareForm = declareForm?.copy(uploading = false, error = "请先绑定第二课堂")
                return@launch
            }
            try {
                val pair = withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    val name = runCatching {
                        context.contentResolver.query(
                            uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null,
                        )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                    }.getOrNull() ?: "declare-${System.currentTimeMillis()}.jpg"
                    val mime = context.contentResolver.getType(uri)
                    bytes to (name to mime)
                }
                val bytes = pair?.first
                if (bytes == null || bytes.isEmpty()) {
                    declareForm = declareForm?.copy(uploading = false, error = "读取图片失败，请重试")
                    return@launch
                }
                val (name, mime) = pair.second
                if (bytes.size > 8 * 1024 * 1024) {
                    declareForm = declareForm?.copy(uploading = false, error = "图片超过 8M，请压缩后再上传")
                    return@launch
                }
                val url = withContext(Dispatchers.IO) { c.uploadDeclareMaterial(token, bytes, name, mime) }
                val material = com.hnnujw.course.secondclass.SecondClassDeclareMaterial(
                    url = url,
                    name = name,
                    size = bytes.size.toLong(),
                    type = 1,
                )
                declareForm = declareForm?.copy(
                    uploading = false,
                    materials = (declareForm?.materials.orEmpty()) + material,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = SecondClassroomStore.handleFailure(context, accountKey, e)
                declareForm = declareForm?.copy(uploading = false, error = message)
            }
        }
    }

    // ── 作业附件选文件（同一个 /import/upload/image 直传接口）──────────────
    //
    // 站点允许的附件不止图片（doc/xls/pdf 都收），所以这里用 "*/*" 而不是 "image/*"；
    // 上传接口是图片网关，doc/xls/pdf 同样能过（站点自己也是走这一个接口）。
    val workAttachmentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val c = client ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        val form = workForm ?: return@rememberLauncherForActivityResult
        if (form.uploading || form.submitting) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.Main) {
            workForm = form.copy(uploading = true, error = "")
            val token = SecondClassroomStore.token(context, accountKey)
            if (token.isBlank()) {
                workForm = workForm?.copy(uploading = false, error = "请先绑定第二课堂")
                return@launch
            }
            try {
                val pair = withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    val name = runCatching {
                        context.contentResolver.query(
                            uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null,
                        )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                    }.getOrNull() ?: "work-${System.currentTimeMillis()}"
                    val mime = context.contentResolver.getType(uri)
                    bytes to (name to mime)
                }
                val bytes = pair?.first
                if (bytes == null || bytes.isEmpty()) {
                    workForm = workForm?.copy(uploading = false, error = "读取文件失败，请重试")
                    return@launch
                }
                val (name, mime) = pair.second
                // 站点对图片有 8M 限制；其它文档给它宽一点，仍然拦住明显的超大文件
                val isImage = siteAttachmentType(mime, name) == 1
                val limit = if (isImage) 8L * 1024 * 1024 else 20L * 1024 * 1024
                if (bytes.size > limit) {
                    workForm = workForm?.copy(
                        uploading = false,
                        error = if (isImage) "图片超过 8M，请压缩后再上传" else "文件超过 20M，请换一个",
                    )
                    return@launch
                }
                val url = withContext(Dispatchers.IO) { c.uploadDeclareMaterial(token, bytes, name, mime) }
                val material = com.hnnujw.course.secondclass.SecondClassDeclareMaterial(
                    url = url,
                    name = name,
                    size = bytes.size.toLong(),
                    type = siteAttachmentType(mime, name),
                )
                workForm = workForm?.copy(
                    uploading = false,
                    attachments = (workForm?.attachments.orEmpty()) + material,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = SecondClassroomStore.handleFailure(context, accountKey, e)
                workForm = workForm?.copy(uploading = false, error = message)
            }
        }
    }

    // 扫到码（或深链/剪贴板给了一个码）→ 拉详情判权限 → 过安全闸门
    LaunchedEffect(pendingScanPayload) {
        val payload = pendingScanPayload ?: return@LaunchedEffect
        pendingScanPayload = null
        // 活动码 → 直接打开对应活动详情页：这是「看活动」，不是「签到」，
        // 不进签到闸门，也不需要网络权限判定。
        if (payload is SecondClassScanPayload.ActivityCode) {
            openActivityId.value = payload.activityId
            return@LaunchedEffect
        }
        val c = client
        if (c == null) {
            scanDecision = SecondClassScanCodec.SignScanDecision.Blocked("演示模式不支持签到")
            return@LaunchedEffect
        }
        val token = SecondClassroomStore.token(context, accountKey)
        if (token.isBlank()) {
            scanDecision = SecondClassScanCodec.SignScanDecision.Blocked("请先绑定第二课堂")
            return@LaunchedEffect
        }
        try {
            val activityId = when (payload) {
                is SecondClassScanPayload.SignCode -> payload.activityId
                is SecondClassScanPayload.ActivityCode -> payload.activityId
                is SecondClassScanPayload.OrganizationCode -> 0
                is SecondClassScanPayload.Text -> 0
            }
            if (activityId <= 0) {
                val reason = (payload as? SecondClassScanPayload.Text)?.raw
                    ?.takeIf { it.isNotBlank() } ?: "无法识别的二维码，请确认扫的是活动签到码"
                scanDecision = SecondClassScanCodec.SignScanDecision.Blocked(reason)
                return@LaunchedEffect
            }
            // 判定依据全都要网络数据（是否已报名、我是不是签到员），先取详情
            val bundle = withContext(Dispatchers.IO) {
                SecondClassroomRepository.activityDetailBundle(c, token, activityId)
            }
            val myUserId = withContext(Dispatchers.IO) { runCatching { c.myUserId(token) }.getOrDefault("") }
            // 身份拿不到（网络抖动/会话过期）时不能把「扫自己的码」误判成代签 ——
            // myUserId 为空意味着"我是谁都不知道"，如实报错让用户重试，而不是给出纪律结论。
            if (myUserId.isBlank()) {
                scannedCode = payload as? SecondClassScanPayload.SignCode
                scanDecision = SecondClassScanCodec.SignScanDecision.Blocked("身份校验失败，无法确认签到人，请重试")
                return@LaunchedEffect
            }
            val decision = SecondClassScanCodec.evaluateSignScan(
                payload = payload,
                myUserId = myUserId,
                enrolled = bundle.detail.enrollState.isEnrolled,
                isSigner = bundle.detail.isSigner,
            )
            // pendingScanPayload 在上面已被清空，提交时要从这里拿码
            scannedCode = payload as? SecondClassScanPayload.SignCode
            if (decision is SecondClassScanCodec.SignScanDecision.Allow) {
                scanConfirm = decision
            } else {
                scanDecision = decision
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failDetail(e)
        }
    }

    // 我的等待签到码周期性重算：站点按毫秒时间戳校验新鲜度（弹窗文案写的是
    // 「动态码约 10 秒一变」），而 sp 此前只在详情加载时取一次 —— 弹窗开久了码就
    // 过期，签到员扫不上，用户必须关掉详情重进。服务端给了动态种子时重算结果不变
    // （同样有效），没给种子时用当前时间，码随重算而变。
    LaunchedEffect(openActivityId.value, detail?.myUserId) {
        val activityId = openActivityId.value ?: return@LaunchedEffect
        val uid = detail?.myUserId.orEmpty()
        if (uid.isBlank()) return@LaunchedEffect
        while (true) {
            delay(10_000)
            val sp = detail?.bundle?.signCount?.timestamp ?: System.currentTimeMillis()
            detail = detail?.copy(mySignCode = SecondClassScanCodec.buildWaitSignCode(activityId, uid, sp))
        }
    }

    // ── 深链 / 剪贴板（任务 #13）──────────────────────────────────────────
    // 必须是 LaunchedEffect(pending) 而不是 LaunchedEffect(Unit)：二课 Tab 现在常驻组合中，
    // 用 Unit 的话"已经停在活动中心时又扫一次码/点一次链接"永远不会被处理（pending 一直挂着）。
    LaunchedEffect(SecondClassDeepLinkNavigation.pending) {
        val link = SecondClassDeepLinkNavigation.pending ?: return@LaunchedEffect
        SecondClassDeepLinkNavigation.consume()
        when (link) {
            is SecondClassDeepLink.Activity -> openActivityId.value = link.activityId
            is SecondClassDeepLink.Scan -> pendingScanPayload = link.payload
            SecondClassDeepLink.None -> Unit
        }
    }

    // 剪贴板只在进入页面时读一次：命中才提示，绝不静默处理、不落原文日志
    LaunchedEffect(Unit) {
        val fromClipboard = readSecondClassClipboard(context)
        if (fromClipboard != SecondClassDeepLink.None) clipboardPrompt = fromClipboard
    }

    // ── 列表数据 ──────────────────────────────────────────────────────────
    LaunchedEffect(ui.keyword) {
        delay(400)
        feedKeyword = ui.keyword
    }

    LaunchedEffect(accountKey, client, revision, hostRevision, feedKeyword, ui.classifyId, ui.sort) {
        if (isDemo) {
            ui = ui.copy(loading = false, refreshing = false, error = "演示模式不支持活动中心")
            return@LaunchedEffect
        }
        val c = client ?: return@LaunchedEffect
        val token = SecondClassroomStore.token(context, accountKey)
        if (token.isBlank()) {
            ui = ui.copy(
                loading = false,
                refreshing = false,
                error = "绑定第二课堂后即可浏览活动中心",
                needBind = true,
            )
            return@LaunchedEffect
        }
        ui = ui.copy(
            loading = ui.activities.isEmpty(),
            refreshing = ui.activities.isNotEmpty(),
            error = "",
            // 走到这里说明凭据可用（多半是刚绑定成功）：把"去绑定"态收掉
            needBind = false,
        )
        try {
            val page = withContext(Dispatchers.IO) {
                SecondClassroomRepository.activityFeed(c, token, 1, 20, feedKeyword, ui.classifyId, ui.sort)
            }
            feedPage = 1
            Log.d(
                TAG,
                "活动列表第 1 页：${page.items.size} 条，hasMore=${page.hasMore}，" +
                    "关键词${if (feedKeyword.isBlank()) "空" else "有"}，分类=${ui.classifyId.ifBlank { "全部" }}",
            )
            ui = ui.copy(
                activities = page.items,
                hasMore = page.hasMore,
                loadMoreError = false,
                loading = false,
                refreshing = false,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "活动列表第 1 页拉取失败：${e.javaClass.simpleName}")
            failList(e)
        }
    }

    LaunchedEffect(accountKey, client, revision) {
        if (isDemo) return@LaunchedEffect
        val c = client ?: return@LaunchedEffect
        val token = SecondClassroomStore.token(context, accountKey)
        if (token.isBlank()) return@LaunchedEffect
        // 分类拉不到只是少了筛选条，不该整页报错；失败保持原分类即可
        val categories = try {
            withContext(Dispatchers.IO) { SecondClassroomRepository.activityCategories(c, token) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        if (categories.isNotEmpty()) ui = ui.copy(categories = categories)
    }

    // 切 Tab / 刷新（revision++）时重拉那一页的第一页。
    // 刻意不做 `if (isEmpty())` 短路：报名/取消成功后 revision++ 只能靠这里把新数据带进来，
    // 否则「我的」里永远看不到刚报名的活动。列表非空时静默替换，不打断阅读。
    /**
     * 读「我的签到/签退记录」，给「我的活动」卡片标注签到状态。
     *
     * 列表接口没有「我签没签到」这种字段，唯一来源是 `/activity/my-sign-in-out-list`。
     * 只给**开启了签到**（[SecondClassActivity.signSwitch] 非 0）且还没结束的活动标注：
     * 给一个本来就不用签到的活动打上「未签到」，纯属制造焦虑。
     * 拉不到就整段不标，不弹错 —— 这只是卡片上的一个辅助提示。
     */
    fun loadMySigns(c: SecondClassroomClient, token: String) {
        scope.launch {
            val records = try {
                withContext(Dispatchers.IO) { c.mySignRecords(token, pageNum = 1, pageSize = 50) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return@launch
            }
            // 一个活动最多两条（签到 + 签退），按时间取最后一条
            val latest = records.groupBy { it.activityId }.mapValues { (_, rows) -> rows.maxBy { it.time } }
            val now = System.currentTimeMillis()
            val labels = buildMap {
                ui.myActivities.forEach { activity ->
                    val record = latest[activity.id]
                    // 有记录 → 一定是签过（哪怕活动已结束，也是实况）；
                    // 没记录 → 只有「确实开了签到且还没结束」才敢标未签到。
                    // 列表接口不一定带 signSwitch，那种情况下这里就不标，宁缺勿错。
                    val label = when {
                        record != null -> if (record.typeLabel.contains("退")) "已签退" else "已签到"
                        activity.signSwitch != 0 && activity.statusOf(now) != SecondClassActivityStatus.Ended -> "未签到"
                        else -> null
                    }
                    if (label != null) put(activity.id, label)
                }
            }
            ui = ui.copy(signLabels = labels)
        }
    }

    LaunchedEffect(accountKey, client, revision, ui.tab) {
        if (isDemo) return@LaunchedEffect
        val c = client ?: return@LaunchedEffect
        val token = SecondClassroomStore.token(context, accountKey)
        if (token.isBlank()) return@LaunchedEffect
        try {
            when (ui.tab) {
                1 -> {
                    ui = ui.copy(loading = ui.myActivities.isEmpty(), loadMoreError = false)
                    val page = withContext(Dispatchers.IO) { c.myActivities(token, pageNum = 1) }
                    myPage = 1
                    ui = ui.copy(myActivities = page.items, myHasMore = page.hasMore, loading = false)
                    loadMySigns(c, token)
                }
                2 -> {
                    // 「申报」：我的申报记录（已申报页签）。一次拉全，没有翻页
                    ui = ui.copy(loading = ui.applications.isEmpty(), loadMoreError = false)
                    val applications = withContext(Dispatchers.IO) { c.myApplications(token) }
                    ui = ui.copy(applications = applications, loading = false)
                    // 分类 + 类型字典：拉不到不算失败，静默即可
                    if (ui.appCategories.isEmpty()) {
                        val categories = try {
                            withContext(Dispatchers.IO) { c.applicationCategories(token) }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            emptyList()
                        }
                        if (categories.isNotEmpty()) ui = ui.copy(appCategories = categories)
                    }
                    if (ui.declareTypes.isEmpty()) {
                        val types = try {
                            withContext(Dispatchers.IO) { c.declareTypes(token) }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            emptyList()
                        }
                        if (types.isNotEmpty()) ui = ui.copy(declareTypes = types)
                    }
                }
                3 -> {
                    ui = ui.copy(loading = ui.messages.isEmpty(), loadMoreError = false)
                    val page = withContext(Dispatchers.IO) { c.messages(token, pageNum = 1) }
                    msgPage = 1
                    val unread = withContext(Dispatchers.IO) {
                        runCatching { c.messageUnreadCount(token) }.getOrDefault(0)
                    }
                    ui = ui.copy(
                        messages = page.items,
                        msgHasMore = page.hasMore,
                        msgUnread = unread,
                        loading = false,
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failList(e)
        }
    }

    // ── 申报项目列表（未申报页签）─────────────────────────────────────────
    // 关键词作为 key 重启 effect 自带 400ms 防抖：先 delay 再发请求，
    // 连续按键时旧 effect 直接被取消，不会打请求风暴。
    LaunchedEffect(
        accountKey, client, revision, ui.tab, ui.declareSegment,
        ui.declareCategory, ui.declareClassify, ui.declareSort, ui.keyword,
    ) {
        if (isDemo || ui.tab != 2 || ui.declareSegment != 0) return@LaunchedEffect
        val c = client ?: return@LaunchedEffect
        val token = SecondClassroomStore.token(context, accountKey)
        if (token.isBlank()) return@LaunchedEffect
        delay(400)
        try {
            ui = ui.copy(loading = ui.declareProjects.isEmpty(), error = "")
            val page = withContext(Dispatchers.IO) {
                c.declareProjects(
                    token = token,
                    pageNum = 1,
                    search = ui.keyword,
                    sortType = ui.declareSort,
                    classifyId = ui.declareClassify,
                    category = ui.declareCategory,
                )
            }
            declarePage = 1
            ui = ui.copy(declareProjects = page.items, declareHasMore = page.hasMore, loading = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "申报项目列表拉取失败：${e.javaClass.simpleName}")
            ui = ui.copy(loading = false, error = SecondClassroomStore.handleFailure(context, accountKey, e))
        }
    }

    // ── 详情数据 ──────────────────────────────────────────────────────────
    LaunchedEffect(openActivityId.value, revision) {
        val activityId = openActivityId.value ?: return@LaunchedEffect
        val c = client ?: return@LaunchedEffect
        val token = SecondClassroomStore.token(context, accountKey)
        if (token.isBlank()) return@LaunchedEffect
        detail = SecondClassActivityDetailUi(loading = true)
        try {
            val bundle = withContext(Dispatchers.IO) {
                SecondClassroomRepository.activityDetailBundle(c, token, activityId)
            }
            val myUserId = withContext(Dispatchers.IO) { runCatching { c.myUserId(token) }.getOrDefault("") }
            val notices = withContext(Dispatchers.IO) {
                runCatching { c.activityNotices(token, activityId, pageNum = 1) }.getOrDefault(emptyList())
            }
            // 作业：只有 isSubmitWork == 1 的活动才去查（其它活动查了必然 10002）
            val work = if (bundle.detail.requiresWork) {
                withContext(Dispatchers.IO) {
                    runCatching { c.activityWork(token, activityId) }.getOrNull()
                }
            } else {
                null
            }
            // 我的等待签到码：sp 用站点给的动态种子（没有就取当前时间，站点按毫秒校验）
            val sp = bundle.signCount?.timestamp ?: System.currentTimeMillis()
            detail = SecondClassActivityDetailUi(
                bundle = bundle,
                notices = notices,
                work = work,
                myUserId = myUserId,
                mySignCode = if (myUserId.isNotBlank()) {
                    SecondClassScanCodec.buildWaitSignCode(activityId, myUserId, sp)
                } else {
                    ""
                },
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            detail = SecondClassActivityDetailUi(error = SecondClassroomStore.handleFailure(context, accountKey, e))
        }
    }

    // ── 动作 ──────────────────────────────────────────────────────────────
    fun refreshDetail() {
        revision++
    }

    /** 打开「交作业」页：已交过就先拉回原文与附件预填（站点「修改作业」）。 */
    fun openWork(activityId: Int, activityTitle: String, alreadySubmitted: Boolean) {
        val c = client ?: return
        workForm = com.hnnujw.course.ui.screen.SecondClassWorkFormUi(
            activityId = activityId,
            activityTitle = activityTitle,
            alreadySubmitted = alreadySubmitted,
            loading = alreadySubmitted && detail?.work == null,
        )
        // 详情里已经有内容就直接用，省一次请求；没有（例如从别处进来）才回捞
        detail?.work?.let { work ->
            workForm = workForm?.copy(
                loading = false,
                introduce = work.introduce,
                attachments = work.attachments,
            )
        }
        val form = workForm ?: return
        if (!form.loading) return
        scope.launch {
            val token = SecondClassroomStore.token(context, accountKey)
            if (token.isBlank()) {
                workForm = workForm?.copy(loading = false, error = "请先绑定第二课堂")
                return@launch
            }
            try {
                val work = withContext(Dispatchers.IO) { c.activityWork(token, activityId) }
                workForm = workForm?.copy(
                    loading = false,
                    introduce = work?.introduce.orEmpty(),
                    attachments = work?.attachments.orEmpty(),
                    alreadySubmitted = work != null,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                workForm = workForm?.copy(
                    loading = false,
                    error = SecondClassroomStore.handleFailure(context, accountKey, e),
                )
            }
        }
    }

    SecondClassActivityCenterScreen(
        ui = ui,
        /** 「本院系可报」筛选的判据（0 = 还没拿到，按不限院系放行）。 */
        myCollegeId = myCollegeId,
        myCollegeName = myCollegeName,
        collegeLoading = collegeLoading,
        onRequestCollegeInfo = { ensureCollegeInfo() },
        transcriptContent = transcriptContent,
        onTranscriptRefresh = onTranscriptRefresh,
        onLoadCanceled = { loadCanceled() },
        detail = detail,
        onClose = onClose,
        onTab = {
            ui = ui.copy(tab = it)
            // 活动页与申报页共用同一个搜索框：切 Tab 清掉关键词 —— 在活动页搜过的词
            // 不该继续留在申报页的输入框里（两个列表的搜索语义并不相同）。
            ui = ui.copy(keyword = "")
            // 下标见 SecondClassActivityCenterScreen 的 TABS：4 = 成绩单
            if (it == 4) onTranscriptTabSelected()
        },
        onKeyword = { ui = ui.copy(keyword = it) },
        onCategory = { ui = ui.copy(classifyId = it) },
        onSort = { ui = ui.copy(sort = it) },
        onRefresh = { revision++ },
        onLoadMore = {
            val c = client ?: return@SecondClassActivityCenterScreen
            // 加载更多放在协程里：列表尾部"正在加载…"由 loadingMore 状态驱动
            run {
                scope.launch {
                    // 防重入：列表页脚的自动加载 effect 有守卫，「加载更多」按钮没有 ——
                    // 快速连点会并发两个相同页的请求（distinctBy 能救列表，但白打请求）。
                    if (ui.loadingMore || ui.loading) return@launch
                    val token = SecondClassroomStore.token(context, accountKey)
                    if (token.isBlank()) return@launch
                    // 用户点「重试」进入时先清失败标记，否则守卫会一直拦着
                    ui = ui.copy(loadMoreError = false)
                    try {
                        when (ui.tab) {
                            0 -> {
                                ui = ui.copy(loadingMore = true)
                                val nextPage = feedPage + 1
                                val page = withContext(Dispatchers.IO) {
                                    SecondClassroomRepository.activityFeed(
                                        c, token, nextPage, 20, feedKeyword, ui.classifyId, ui.sort
                                    )
                                }
                                feedPage = nextPage
                                ui = ui.copy(
                                    // 站点分页边界会重复下发同一条：追加前按 id 去重，
                                    // 否则 LazyColumn 会因 key 重复直接崩
                                    activities = (ui.activities + page.items).distinctBy { it.id },
                                    hasMore = page.hasMore,
                                    loadingMore = false,
                                )
                            }
                            1 -> {
                                ui = ui.copy(loadingMore = true)
                                val nextPage = myPage + 1
                                val page = withContext(Dispatchers.IO) { c.myActivities(token, pageNum = nextPage) }
                                myPage = nextPage
                                ui = ui.copy(
                                    myActivities = (ui.myActivities + page.items).distinctBy { it.id },
                                    myHasMore = page.hasMore,
                                    loadingMore = false,
                                )
                            }
                            2 -> {
                                if (ui.declareSegment == 0) {
                                    ui = ui.copy(loadingMore = true)
                                    val nextPage = declarePage + 1
                                    val page = withContext(Dispatchers.IO) {
                                        c.declareProjects(
                                            token = token,
                                            pageNum = nextPage,
                                            search = ui.keyword,
                                            sortType = ui.declareSort,
                                            classifyId = ui.declareClassify,
                                            category = ui.declareCategory,
                                        )
                                    }
                                    declarePage = nextPage
                                    ui = ui.copy(
                                        declareProjects = (ui.declareProjects + page.items).distinctBy { it.id },
                                        declareHasMore = page.hasMore,
                                        loadingMore = false,
                                    )
                                }
                            }
                            // 3 = 消息
                            3 -> {
                                ui = ui.copy(loadingMore = true)
                                val nextPage = msgPage + 1
                                val page = withContext(Dispatchers.IO) { c.messages(token, pageNum = nextPage) }
                                msgPage = nextPage
                                ui = ui.copy(
                                    messages = (ui.messages + page.items).distinctBy { it.id },
                                    msgHasMore = page.hasMore,
                                    loadingMore = false,
                                )
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failList(e, fromLoadMore = true)
                    }
                }
            }
        },
        onOpenDetail = { openActivityId.value = it },
        onCloseDetail = { openActivityId.value = null; detail = null },
        onDeclareFilters = { segment, category, classify, sort ->
            ui = ui.copy(
                declareSegment = segment,
                declareCategory = category,
                declareClassify = classify,
                declareSort = sort,
            )
        },
        onDeclareKeyword = { ui = ui.copy(keyword = it) },
        // 填报页状态提升在 Route：Screen 只读参数 + 回写回调（修复「点立即申请打不开」）
        declareForm = declareForm,
        onDeclareFormChange = { declareForm = it },
        onOpenDeclareProject = { project ->
            val c = client
            if (c == null) {
                GlassToaster.show("请先绑定第二课堂")
            } else if (project.closed) {
                GlassToaster.show(project.closeApplyRemark.ifBlank { "该项目申报已截止" })
            } else {
                declareForm = com.hnnujw.course.ui.screen.SecondClassDeclareFormUi(
                    project = project,
                    loadingDetail = true,
                )
                scope.launch {
                    try {
                        val token = SecondClassroomStore.token(context, accountKey)
                        val detail = withContext(Dispatchers.IO) { c.declareProjectDetail(token, project.id) }
                        declareForm = declareForm?.copy(loadingDetail = false, detail = detail)
                        // 学期起点只用来做开始日期的下限提示（站点：项目开始日期必须晚于学期开始）。
                        // 单独包一层：这个接口挂了也不该把已经拉到的档位一起丢掉。
                        val termStart = runCatching {
                            withContext(Dispatchers.IO) { c.termStart(token) }
                        }.getOrDefault(0L)
                        if (termStart > 0L) {
                            declareForm = declareForm?.copy(termStart = termStart)
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        val message = SecondClassroomStore.handleFailure(context, accountKey, e)
                        declareForm = declareForm?.copy(loadingDetail = false, error = message)
                    }
                }
            }
        },
        onRetryDeclareDetail = { state ->
            val c = client
            if (c == null) {
                GlassToaster.show("请先绑定第二课堂")
            } else {
                scope.launch {
                    declareForm = state.copy(loadingDetail = true, error = "")
                    try {
                        val token = SecondClassroomStore.token(context, accountKey)
                        val detail = withContext(Dispatchers.IO) { c.declareProjectDetail(token, state.project.id) }
                        declareForm = declareForm?.copy(loadingDetail = false, detail = detail)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        val message = SecondClassroomStore.handleFailure(context, accountKey, e)
                        declareForm = declareForm?.copy(loadingDetail = false, error = message)
                    }
                }
            }
        },
        onPickDeclareMaterial = { declareMaterialLauncher.launch("image/*") },
        onRemoveDeclareMaterial = { url ->
            declareForm = declareForm?.copy(
                materials = declareForm?.materials.orEmpty().filterNot { it.url == url },
            )
        },
        onSearchRelateActivity = { keyword ->
            val c = client ?: return@SecondClassActivityCenterScreen
            scope.launch {
                declareForm = declareForm?.copy(relateSearching = true)
                try {
                    val token = SecondClassroomStore.token(context, accountKey)
                    val list = withContext(Dispatchers.IO) { c.searchRelateActivities(token, keyword) }
                    declareForm = declareForm?.copy(relateSearching = false, relateOptions = list, relateSearched = true)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val message = SecondClassroomStore.handleFailure(context, accountKey, e)
                    declareForm = declareForm?.copy(
                        relateSearching = false,
                        relateOptions = emptyList(),
                        relateSearched = true,
                        error = message,
                    )
                }
            }
        },
        onSubmitDeclare = {
            val state = declareForm ?: return@SecondClassActivityCenterScreen
            val c = client ?: return@SecondClassActivityCenterScreen
            val problem = com.hnnujw.course.ui.screen.declareFormProblem(state)
            if (problem != null) {
                declareForm = state.copy(error = problem)
                return@SecondClassActivityCenterScreen
            }
            scope.launch {
                declareForm = state.copy(submitting = true, error = "")
                try {
                    val token = SecondClassroomStore.token(context, accountKey)
                    withContext(Dispatchers.IO) {
                        c.submitDeclareApplication(
                            token,
                            com.hnnujw.course.secondclass.SecondClassDeclareSubmission(
                                projectId = state.project.id,
                                optionId = state.optionId,
                                startTime = state.startTime,
                                endTime = state.endTime,
                                report = state.report,
                                relateActivityId = state.relateActivity?.id,
                                relateActivityName = state.relateActivity?.name.orEmpty(),
                                materials = state.materials,
                            ),
                        )
                    }
                    declareForm = null
                    GlassToaster.show("申报已提交，等待审核")
                    // 刷新「已申报」记录
                    revision++
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val message = SecondClassroomStore.handleFailure(context, accountKey, e)
                    declareForm = declareForm?.copy(submitting = false, error = message)
                }
            }
        },
        // ── 申报详情（「已申报」里点一条）──────────────────────────────────
        onOpenApplication = { application -> loadApplicationDetail(application) },
        applicationDetail = applicationDetailUi,
        onCloseApplication = { applicationDetailUi = null },
        onRetryApplicationDetail = {
            applicationDetailUi?.application?.let { loadApplicationDetail(it) }
        },
        onRepealApplication = { actApplication(repeal = true) },
        onDeleteApplication = { actApplication(repeal = false) },
        historyActivityDetail = historyActivityDetailUi,
        onCloseHistoryActivity = { historyActivityDetailUi = null },
        onRetryHistoryActivity = {
            historyActivityDetailUi?.activityId?.let(::openHistoryActivityDetail)
        },
        announcementDetail = announcementDetailUi,
        onCloseAnnouncement = { announcementDetailUi = null },
        onRetryAnnouncement = {
            announcementDetailUi?.noticeId?.let { openAnnouncementDetail(it, markAnnouncementRead = false) }
        },
        workForm = workForm,
        onWorkFormChange = { workForm = it },
        onOpenWork = { activityId, title, submitted -> openWork(activityId, title, submitted) },
        onPickWorkAttachment = { workAttachmentLauncher.launch("*/*") },
        onRemoveWorkAttachment = { url ->
            workForm = workForm?.copy(
                attachments = workForm?.attachments.orEmpty().filterNot { it.url == url },
            )
        },
        onSubmitWork = {
            val state = workForm ?: return@SecondClassActivityCenterScreen
            val c = client ?: return@SecondClassActivityCenterScreen
            if (!state.canSubmit) return@SecondClassActivityCenterScreen
            scope.launch {
                workForm = state.copy(submitting = true, error = "")
                try {
                    val token = SecondClassroomStore.token(context, accountKey)
                    if (token.isBlank()) {
                        workForm = workForm?.copy(submitting = false, error = "请先绑定第二课堂")
                        return@launch
                    }
                    withContext(Dispatchers.IO) {
                        c.submitActivityWork(
                            token = token,
                            activityId = state.activityId,
                            introduce = state.introduce.trim(),
                            attachments = state.attachments,
                        )
                    }
                    workForm = null
                    GlassToaster.show(if (state.alreadySubmitted) "作业已更新" else "作业已提交")
                    // 详情里的作业摘要要跟着变；revision++ 会连 bundle 一起重拉
                    refreshDetail()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    workForm = workForm?.copy(
                        submitting = false,
                        error = SecondClassroomStore.handleFailure(context, accountKey, e),
                    )
                }
            }
        },
        onEnroll = { answers ->
            val c = client ?: return@SecondClassActivityCenterScreen
            val activityId = openActivityId.value ?: return@SecondClassActivityCenterScreen
            run {
                scope.launch {
                    detail = detail?.copy(acting = true, error = "", message = "")
                    try {
                        val token = SecondClassroomStore.token(context, accountKey)
                        val message = withContext(Dispatchers.IO) { c.activityEnroll(token, activityId, answers) }
                        detail = detail?.copy(acting = false, message = message.ifBlank { "报名已提交" })
                        refreshDetail()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failDetail(e)
                    }
                }
            }
        },
        onCancelEnroll = { reason ->
            val c = client ?: return@SecondClassActivityCenterScreen
            val activityId = openActivityId.value ?: return@SecondClassActivityCenterScreen
            run {
                scope.launch {
                    detail = detail?.copy(acting = true, error = "", message = "")
                    try {
                        val token = SecondClassroomStore.token(context, accountKey)
                        val message = withContext(Dispatchers.IO) { c.activityCancelEnroll(token, activityId, reason) }
                        detail = detail?.copy(acting = false, message = message.ifBlank { "已提交取消申请" })
                        refreshDetail()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failDetail(e)
                    }
                }
            }
        },
        onScan = { launchScanner() },
        onScanFromGallery = { scanFromGallery() },
        onReadAllMessages = {
            // 常显按钮：没有未读就不打接口，只提示一句
            if (ui.msgUnread <= 0) {
                GlassToaster.show("没有未读消息")
            } else {
                val c = client ?: return@SecondClassActivityCenterScreen
                scope.launch {
                    try {
                        val token = SecondClassroomStore.token(context, accountKey)
                        withContext(Dispatchers.IO) { c.messageReadAll(token) }
                        // 本地直接全标已读，不整页刷新，避免列表闪动
                        ui = ui.copy(messages = ui.messages.map { it.copy(isRead = true) }, msgUnread = 0)
                        GlassToaster.show("已全部标为已读")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failList(e)
                    }
                }
            }
        },
        onOpenMessage = { message ->
            val wasUnread = !message.isRead
            if (wasUnread) {
                // 乐观更新：先标已读，再把服务端记账补上
                val unread = (ui.msgUnread - 1).coerceAtLeast(0)
                ui = ui.copy(
                    messages = ui.messages.map { if (it.id == message.id) it.copy(isRead = true) else it },
                    msgUnread = unread,
                )
                client?.let { c ->
                    scope.launch {
                        try {
                            val token = SecondClassroomStore.token(context, accountKey)
                            withContext(Dispatchers.IO) { c.messageRead(token, message.id) }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            // 后台记账失败不打扰用户：界面已按已读渲染，下次刷新以服务端为准
                        }
                    }
                }
            }
            when (val target = SecondClassMessageNavigation.resolve(message)) {
                is SecondClassMessageDestination.Activity -> {
                    openActivityId.value = target.activityId
                }
                is SecondClassMessageDestination.Application -> {
                    openApplicationById(target.applicationId)
                }
                is SecondClassMessageDestination.HistoricalActivity -> {
                    openHistoryActivityDetail(target.activityId)
                }
                is SecondClassMessageDestination.Announcement -> {
                    openAnnouncementDetail(target.noticeId, markAnnouncementRead = wasUnread)
                }
                SecondClassMessageDestination.Messages -> {
                    ui = ui.copy(tab = 3)
                }
                is SecondClassMessageDestination.Unsupported -> {
                    GlassToaster.show("该消息对应的二课页面暂未内置，请在网页端查看")
                }
            }
        },
        coverBase = coverBase,
        onOpenAttachment = { attachment ->
            DocumentViewerActivity.start(context, attachment)
        },
        onBindSecondClass = onBindSecondClass,
    )

    // 应用内扫码：居中玻璃弹窗（外壳走 SystemDialog，卡片里是相机预览 + 相册识别/手电筒）。
    // 先收起扫码弹窗再喂 pendingScanPayload，避免扫码弹窗压着「确认签到」弹窗。
    if (showInAppScanner) {
        InAppQrScanner(
            onDismiss = { showInAppScanner = false },
            onCodeScanned = { text ->
                showInAppScanner = false
                pendingScanPayload = SecondClassScanCodec.parse(text)
            },
        )
    }

    // 扫码结果：拦截原因 / 确认提交
    scanDecision?.let { decision ->
        val reason = (decision as? SecondClassScanCodec.SignScanDecision.Blocked)?.reason.orEmpty()
        SystemConfirmDialog(
            title = "无法签到",
            text = reason,
            confirmText = "知道了",
            showCancel = false,
            onConfirm = { scanDecision = null },
            onDismiss = { scanDecision = null },
        )
    }
    scanConfirm?.let { decision ->
        // 只处理 Allow；后面的提交要用 decision.type，先转型拿到具体类型
        val allow = decision as? SecondClassScanCodec.SignScanDecision.Allow
        if (allow == null) {
            scanConfirm = null
        }
        if (allow != null) SystemConfirmDialog(
            title = "确认签到",
            text = "${allow.note}\n\n提交后无法撤销，确认继续？",
            confirmText = "确认提交",
            onConfirm = {
                scanConfirm = null
                val c = client ?: return@SystemConfirmDialog
                val token = SecondClassroomStore.token(context, accountKey)
                val signCode = scannedCode ?: return@SystemConfirmDialog
                // 提交在协程里做；结果用 detail.message 反馈
                run {
                    scope.launch {
                        try {
                            val message = withContext(Dispatchers.IO) {
                                c.signInOut(token, signCode.activityId, signCode.userId, allow.type, signCode.sp)
                            }
                            // 从列表页顶栏扫码时详情页可能没打开（detail == null），
                            // 此时用 Toast 反馈，否则签到成功用户毫无感知
                            if (detail != null) {
                                detail = detail?.copy(message = message.ifBlank { "签到成功" })
                            } else {
                                GlassToaster.show(message.ifBlank { "签到成功" })
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            failDetail(e)
                        }
                    }
                }
            },
            onDismiss = { scanConfirm = null },
        )
    }

    // 剪贴板提示：用户确认后才处理（绝不静默）
    clipboardPrompt?.let { link ->
        SystemConfirmDialog(
            title = "发现第二课堂内容",
            text = when (link) {
                is SecondClassDeepLink.Activity -> "剪贴板里有一个活动链接，要打开活动详情吗？"
                is SecondClassDeepLink.Scan -> "剪贴板里有一个签到码，要去签到吗？"
                SecondClassDeepLink.None -> ""
            },
            confirmText = "打开",
            onConfirm = {
                clipboardPrompt = null
                when (link) {
                    is SecondClassDeepLink.Activity -> openActivityId.value = link.activityId
                    is SecondClassDeepLink.Scan -> pendingScanPayload = link.payload
                    SecondClassDeepLink.None -> Unit
                }
            },
            onDismiss = { clipboardPrompt = null },
        )
    }
}

/**
 * 站点的附件类型码（实测）：**1 = 图片(png/jpeg/jpg/gif)、3 = doc/docx、4 = xls/xlsx、5 = pdf、6 = 其它**。
 *
 * 注意 webp 会被站点判成 6 而不是 1 —— 它自己的前端就是这么分的，跟着走才不会在站内
 * 显示成"图片"却打不开。
 */
private fun siteAttachmentType(mime: String?, name: String): Int {
    val m = mime.orEmpty().lowercase()
    val n = name.lowercase()
    return when {
        m == "image/png" || m == "image/jpeg" || m == "image/jpg" || m == "image/gif" -> 1
        n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".gif") -> 1
        m.contains("msword") || m.contains("wordprocessingml") || n.endsWith(".doc") || n.endsWith(".docx") -> 3
        m.contains("ms-excel") || m.contains("spreadsheet") || n.endsWith(".xls") || n.endsWith(".xlsx") -> 4
        m.contains("pdf") || n.endsWith(".pdf") -> 5
        else -> 6
    }
}
