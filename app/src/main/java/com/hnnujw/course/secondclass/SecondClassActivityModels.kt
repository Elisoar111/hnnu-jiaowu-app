package com.hnnujw.course.secondclass

import org.json.JSONArray
import org.json.JSONObject

/**
 * 第二课堂「活动」模块数据模型。
 *
 * 与成绩单模型分开一个文件：活动模块的字段数量与语义都独立于成绩单，
 * 混在一起会让 [SecondClassroomModels] 变成杂物间。
 *
 * ## 字段来源（全部为 2026-09-21 线上构建反解，非猜测）
 *
 * - 列表：`GET /activity/list` → `data.{list,total,lastPage}`
 * - 详情：`GET /activity/detail/participant`（已报名）/ `GET /activity/detail/non-member`（未报名）
 * - 分类：`GET /dict/activity/classify/list{parentId:0}` → `data` 即数组
 * - 我的活动：`GET /activity/my-list` → `data.{list,total,lastPage}`
 * - 报名：`POST /activity/enroll/person {id, personMaterial:[{key,value,filedValueTitle}]}`
 * - 取消报名：`POST /activity/enroll/cancel/person {id, applyInfo}`
 * - 打卡记录：`POST /activity/sign/one/list {userId, activityId}`、`GET /activity/my-sign-in-out-list`
 * - 签到/签退：`POST /activity/sign/in-out {id, userId, type, sp}`，`type` 2=签到签退，1=等待签到
 *
 * 站点时间字段是 **epoch 毫秒数**（前端直接 `new Date(x)` 再相减做倒计时），
 * 所以这里统一用 [Long]，不要当字符串解析。
 */

// ── 活动分类字典 ──────────────────────────────────────────────────────────

/** `GET /dict/activity/classify/list` 的一项。`id` 在站点上是数字，这里统一按字符串保存。 */
data class SecondClassActivityCategory(
    val id: String,
    val name: String,
)

// ── 活动列表排序 ──────────────────────────────────────────────────────────

/**
 * 列表排序方式。取值来自站点下拉框（`sortType`）：
 * 空串=默认排序，1=最新发布时间，2=最近活动时间，3=学时由高到低。
 */
enum class SecondClassActivitySort(val value: String, val label: String) {
    Default("", "默认排序"),
    Latest("1", "最新发布"),
    Recent("2", "最近活动"),
    HoursDesc("3", "学时最高"),
}

// ── 报名状态（客户端归一）────────────────────────────────────────────────

/**
 * 我在某个活动里的报名状态。
 *
 * 站点用两个字段表达：[SecondClassActivity.applyStatus] 与 `cancelStatus`。
 * - `applyStatus`：1=待审核，2=已通过，3=被驳回（文案实测："报名待审核"/"报名已通过"/"报名被驳回"）
 * - `cancelStatus != null`：已取消（覆盖 `applyStatus`）
 *
 * **未知取值一律归到 [Unknown]，且界面按"不可报名"处理** —— 宁可不给按钮，
 * 也不要让用户点下去才从服务端拿到一个失败。
 */
enum class SecondClassEnrollState(val label: String) {
    /** 未报名（未报名者视角的详情里 applyStatus 为 0/缺省）。 */
    NotEnrolled("未报名"),
    Pending("报名审核中"),
    Approved("报名已通过"),
    Rejected("报名被驳回"),
    Canceled("已取消报名"),
    Unknown("状态未知"),
    ;

    /** 是否处于"已报名成功"的状态（决定能不能扫码签到/取消报名）。 */
    val isEnrolled: Boolean get() = this == Approved
}

// ── 活动阶段（按时间算，不依赖服务端的 status 枚举）──────────────────────

/**
 * 活动的展示阶段。
 *
 * 站点把阶段塞在数字 `status` 里（实测出现 5/6/7/8/9/10/11/12 等），
 * 但**没有一个权威的取值表**。与其猜一组数字，这里按活动起止时间现算 ——
 * 时间字段是确定的，算出来的阶段也一定和用户看到的月份一致。
 */
enum class SecondClassActivityPhase(val label: String) {
    NotStarted("待开始"),
    Running("进行中"),
    Ended("已结束"),
    Unknown(""),
    ;

    companion object {
        /**
         * @param now 当前时间（毫秒），显式传入以便单测固定时间。
         */
        fun of(startTime: Long, endTime: Long, now: Long): SecondClassActivityPhase = when {
            startTime <= 0L && endTime <= 0L -> Unknown
            now < startTime -> NotStarted
            endTime > 0L && now > endTime -> Ended
            else -> Running
        }
    }
}

// ── 活动综合状态（报名态 × 时间阶段）──────────────────────────────────────

/**
 * 卡片和详情页上显示的**活动状态**：把「我的报名状态」和「活动时间阶段」
 * 合成一个用户能直接读懂的结果。
 *
 * 为什么不再单用 [SecondClassEnrollState]：那个枚举只回答"我报没报上"，
 * 报上了之后"活动还没开始 / 正在开 / 已经结束"完全看不出来；
 * 已报名清单里十几条活动全长一个"已报名"，等于没有状态。
 *
 * 也不依赖服务端的 `status` 数字（没有权威取值表），阶段一律按起止时间现算，
 * 只有 `status` 明确是 11/12 时才额外认定"已结束"（对齐网页端的分组口径）。
 */
enum class SecondClassActivityStatus(val label: String) {
    /** 未报名，报名窗口开着且没满 —— 可以报名。 */
    Enrolling("报名中"),

    /** 未报名，报名还没开始。 */
    EnrollNotStarted("报名未开始"),

    /** 未报名，报名窗口已过。 */
    EnrollEnded("报名已截止"),

    /** 未报名，名额已满。 */
    QuotaFull("名额已满"),

    /** 已提交报名，等待审核。 */
    Pending("审核中"),

    /** 报名被驳回。 */
    EnrollRejected("已驳回"),

    /** 主动取消过报名。 */
    Canceled("已取消"),

    /** 报名通过，活动还没开始。 */
    WaitingStart("待开始"),

    /** 报名通过，活动正在进行（该签到/签退了）。 */
    Running("进行中"),

    /** 报名通过，活动已结束（可以看学时）。 */
    Ended("已结束"),

    /** 报名通过，但起止时间缺失，只能显示"已报名"。 */
    Approved("已报名"),

    Unknown("状态未知"),
    ;

    /** 我在这条活动里已经报上名（含已结束）。 */
    val isEnrolled: Boolean get() = this == WaitingStart || this == Running || this == Ended || this == Approved

    /** 现在点一下就能报名（含驳回/取消后的重新报名在界面层另行判断）。 */
    val canEnrollNow: Boolean get() = this == Enrolling
}

/**
 * 「我的活动」分组用的六段阶段（站点那边也是这六段：待报名 / 报名中 / 待开始 / 进行中 / 已结束 / 已取消）。
 *
 * 与 [SecondClassActivityStatus] 的分工：那个是**卡片角标**的综合状态（掺了「名额已满 / 审核中 /
 * 报名未开始」这些报名侧的细节，同一个活动会出现十几种角标）；这里是**清单分组**，只按活动走到哪一步
 * 归一段，一段一个桶，条数才有意义。
 *
 * 与 [SecondClassActivityStage.stageOf] 一致：服务端 `status` 4/5/6/7/8-12 直接对应前四段与「已结束」，
 * 其余码（0/1/3 等含义不明）退回按起止时间现算。
 */
enum class SecondClassActivityStage(val label: String) {
    /** 还没到报名时间（status = 4）。 */
    PendingEnroll("待报名"),

    /** 报名窗口开着（status = 5）。 */
    Enrolling("报名中"),

    /** 报上了，活动还没开始（status = 6）。 */
    WaitingStart("待开始"),

    /** 活动正在进行（status = 7）。 */
    Running("进行中"),

    /** 活动已结束（status >= 8，12 = 完结归档）。 */
    Ended("已结束"),

    /** 我取消过报名。 */
    Canceled("已取消"),
}

// ── 活动（列表项 / 我的活动项）────────────────────────────────────────────

/** 活动列表里的一条。列表接口与「我的活动」接口返回的形状一致。 */
data class SecondClassActivity(
    val id: Int,
    val name: String,
    val address: String = "",
    val hours: Double = 0.0,
    /** 已发放的学时（积分）。详情/我的活动接口返回；列表缺省按 0，展示时回退到 [hours]。 */
    val grantHours: Double = 0.0,
    val organizationName: String = "",
    val startTime: Long = 0L,
    val endTime: Long = 0L,
    val enrollStartTime: Long = 0L,
    val enrollEndTime: Long = 0L,
    /** 活动封面。站点上可能是相对路径或 aliyun 地址，交给图片库自行处理，失败走占位。 */
    val logo: String = "",
    val classifyName: String = "",
    val peopleLimit: Int = 0,
    val joinMemberCount: Int = 0,
    /** 见 [SecondClassEnrollState]。 */
    val applyStatus: Int = 0,
    /** 服务端阶段码，仅用于透传展示，界面阶段以 [phaseOf] 为准。 */
    val status: Int = 0,
    /** 非 null 表示已取消报名。 */
    val cancelStatus: Int? = null,
    val introduce: String = "",
    /**
     * 服务端给的复合「可报名」判定（`/page/activity/list` 返回）。
     *
     * ⚠️ **不要拿它当「本院系可报」用**。2026-09-21 用真实账号只读拉取做过对照：
     * `collegeLimit="0"`（对全校开放）的活动里，既有 `isAbleEnroll=1` 也有 `isAbleEnroll=0`
     * —— 它把年级 / 诚信分 / 名额 / 报名时间等条件一起揉进去了。用它当院系筛选，
     * 会把「不限院系、只是名额已满或年级不符」的活动整片误杀。
     *
     * 按院系筛选请用 [collegeLimit] + [enrollableForCollege]。
     */
    val isAbleEnroll: Boolean = true,
    /**
     * 院系限制，活动的**原始配置**（`/page/activity/list` 返回）。
     *
     * 取值实测两种形态：
     * - `"0"` 或空串 = **不限院系**（对应站点建活动表单里的 `collegeLimitTemp="0"`），全校都能报；
     * - 其余 = **逗号分隔的院系 id 列表**，只有 id 命中列表里的院系才可报。
     *
     * 与 [isAbleEnroll] 的区别：这个字段只表达「院系」这一个维度，是筛选的唯一依据。
     * 旧接口没有此字段时为空串 —— 按「不限院系」放行（宁多显示，不把列表筛空）。
     */
    val collegeLimit: String = "",
    /**
     * 是否开启了签到（列表接口带 `signSwitch` 时才有值，0 = 未开启）。
     *
     * 「我的活动」卡片靠它区分「这个活动不需要签到」和「需要签到但我还没签」：
     * 没有它，未签到的人只能靠翻签到记录去猜，卡片上不敢标「未签到」。
     * 缺省 0（老接口没这个字段）→ 当作不需要签到，宁可不标也不误标。
     */
    val signSwitch: Int = 0,
) {
    /** 我在这个活动里的报名状态。 */
    val enrollState: SecondClassEnrollState get() = enrollStateOf(applyStatus, cancelStatus)

    /** 名额进度；[peopleLimit] 为 0（不限）时返回 null，界面不画进度条。 */
    val quotaProgress: Float?
        get() = if (peopleLimit > 0) (joinMemberCount.toFloat() / peopleLimit).coerceIn(0f, 1f) else null

    /** 报名人数是否已满（peopleLimit 为 0 表示不限名额，永远不算满）。 */
    val isFull: Boolean
        get() = peopleLimit > 0 && joinMemberCount >= peopleLimit

    /** 网页端「我的活动」把 status 11/12 归为已结束，其余为进行中。 */
    /**
     * 服务端阶段码是否表示已结束。
     *
     * 站点实测（2026-12-04 真账号）：4 待报名 / 5 报名中 / 6 待开始 / 7 进行中 /
     * **8–12 已结束**（12 = 完结归档）；「已结束」tab 传的正是 `8,9,10,11,12`。
     * 早先只认 11/12，靠结束时间兜底才没出错。
     */
    val endedByStatus: Boolean
        get() = status >= 8

    /**
     * 这条活动落在「我的活动」的哪一段（分组依据，见 [SecondClassActivityStage]）。
     *
     * 优先用服务端 `status`：站点实测（2026-12-04 真账号）4 待报名 / 5 报名中 / 6 待开始 /
     * 7 进行中 / 8–12 已结束；「我的活动」列表传的 status 正是 `1,3,4,5,6,7,8,9,10,11,12`。
     * `1` 和 `3` 的含义没有权威取值表（站点前端也没有把它们单独分组），落到 `else` 分支按起止时间现算，
     * 算不出来一律算「报名中」—— 宁可放进最活跃的一段让人看到，也不要悄悄塞进「已结束」里沉底。
     *
     * [cancelStatus] 非空表示我取消过，直接归「已取消」。
     */
    fun stageOf(now: Long): SecondClassActivityStage = when {
        cancelStatus != null -> SecondClassActivityStage.Canceled
        status == 4 -> SecondClassActivityStage.PendingEnroll
        status == 5 -> SecondClassActivityStage.Enrolling
        status == 6 -> SecondClassActivityStage.WaitingStart
        status == 7 -> SecondClassActivityStage.Running
        status >= 8 -> SecondClassActivityStage.Ended
        else -> when (statusOf(now)) {
            SecondClassActivityStatus.Ended -> SecondClassActivityStage.Ended
            // 起止时间缺失时 statusOf 只会给 Approved，落到「待开始」是最不容易误报的一段
            SecondClassActivityStatus.WaitingStart,
            SecondClassActivityStatus.Approved,
            -> SecondClassActivityStage.WaitingStart
            SecondClassActivityStatus.Running -> SecondClassActivityStage.Running
            else -> SecondClassActivityStage.Enrolling
        }
    }

    /** 已到手的学时（积分）：优先用服务端发的 [grantHours]，没发过就按活动标称 [hours]。 */
    val earnedHours: Double
        get() = if (grantHours > 0) grantHours else hours

    fun phaseOf(now: Long): SecondClassActivityPhase = SecondClassActivityPhase.of(startTime, endTime, now)

    /** 卡片角标显示的综合状态（报名态 + 时间阶段，见 [SecondClassActivityStatus]）。 */
    fun statusOf(now: Long): SecondClassActivityStatus = secondClassStatusOf(
        enrollState = enrollState,
        enrollStartTime = enrollStartTime,
        enrollEndTime = enrollEndTime,
        startTime = startTime,
        endTime = endTime,
        full = isFull,
        endedByServer = endedByStatus,
        now = now,
    )

    /**
     * 报名窗口是否**已经截止**。`enrollEndTime` 缺省（0）表示不限期，视作未截止。
     *
     * 列表要据此把已经报不了名的活动剔除 —— 窗口关了还摆在列表上只会误导（点进去也报不了名）。
     * 与详情模型的 enrollmentOpenOf 的区别：这里只关心"截止"这一头，
     * "还没开始报名"的活动仍要留在列表里（详情页会显示禁用的「报名未开始」）。
     */
    fun enrollmentEndedOf(now: Long): Boolean = enrollEndTime > 0L && now > enrollEndTime

    /**
     * 这个活动是否属于「我所在院系」的视野（活动中心「本院系可报」筛选的唯一判据）。
     *
     * 两道判据，缺一不可：
     * 1. **主办单位**是别的学院（[organizationName] 以「学院」结尾且不等于本人院系名）→ 排除。
     * 2. **院系限制** [collegeLimit] 显式列了院系 id 列表 → 本人的 id 必须命中。
     *
     * 为什么必须加第 1 条：站点实测（2026-12-03，collegeId=7 金融与数学学院）
     * `/page/activity/list` 里 `collegeLimit="0"`（对全校开放）的活动有大量是**别的学院办的**
     * —— 法学院、化学与材料工程学院、文学与传播学院、马克思主义学院 …。
     * 只按 `collegeLimit` 放行，这些活动就全留在列表里，用户看到的就是
     * 「筛了本院系却混进其它学院的活动」。
     *
     * 只认「学院」结尾的主办单位：图书馆 / 校团委 / 各类社团是校级单位，
     * 不属于「其它学院」，照常显示（把它们一起筛掉等于把全校活动删光）。
     *
     * 兜底原则仍是「宁可多显示、不可筛空」：
     * - [myCollegeId] <= 0 **且** [myCollegeName] 为空（二课没绑定 / 接口失败）→ 一律放行；
     * - `collegeLimit` 里解析不出数字的项跳过，不影响其它项判定。
     *
     * @param myCollegeId 本人院系 id，来自二课 `/student/achievement/detail` 的 `user.collegeId`。
     * @param myCollegeName 本人院系名，同接口的 `user.collegeName`；空串 = 不做主办单位判定。
     */
    fun enrollableForCollege(myCollegeId: Int, myCollegeName: String = ""): Boolean {
        val mine = myCollegeName.trim()
        if (myCollegeId <= 0 && mine.isEmpty()) return true
        val host = organizationName.trim()
        if (mine.isNotEmpty() && host.endsWith("学院") && host != mine) return false
        val raw = collegeLimit.trim()
        if (raw.isEmpty() || raw == "0") return true
        if (myCollegeId <= 0) return true
        return raw.split(',').any { it.trim().toIntOrNull() == myCollegeId }
    }
}

/** 「消息」页的一条站内消息（`/message/notice/list`）。 */
data class SecondClassMessage(
    val id: Long = 0L,
    val type: Int = 0,
    val subType: Int = 0,
    val typeName: String = "",
    val subTypeName: String = "",
    val content: String = "",
    /** 毫秒时间戳；解析失败为 0。 */
    val time: Long = 0L,
    /** 0 = 未读，1 = 已读。 */
    val isRead: Boolean = false,
    /** 跳转目标（活动 id 等），当前仅用于展示，不自动跳页。 */
    val jumpInfo: String = "",
)

/** 历史活动详情（站点 `GET /activity/historyDeatil`）。 */
data class SecondClassHistoryActivityDetail(
    val id: Int = 0,
    val name: String = "",
    val organizationName: String = "",
    val administratorName: String = "",
    val activityLimitTypeName: String = "",
    val classifyName: String = "",
    val introduce: String = "",
    val activityTime: Long = 0L,
    val hours: Double = 0.0,
    val grantHours: Double = 0.0,
)

/** 公告详情（站点 `GET /announcement/detail`）。 */
data class SecondClassAnnouncementDetail(
    val id: String = "",
    val title: String = "",
    val contentHtml: String = "",
    val publishedAt: Long = 0L,
)

/** 一页站内消息（`/message/notice/list`）。 */
data class SecondClassMessagePage(
    val items: List<SecondClassMessage> = emptyList(),
    val total: Int = 0,
    val lastPage: Boolean = false,
) {
    val hasMore: Boolean get() = !lastPage && items.isNotEmpty()
}

/** 一页活动。站点列表接口的 `total` 是过滤后的总数，`lastPage` 为真表示没有下一页。 */
data class SecondClassActivityPage(
    val items: List<SecondClassActivity> = emptyList(),
    val total: Int = 0,
    val pageNum: Int = 1,
    val pageSize: Int = 20,
    val lastPage: Boolean = false,
) {
    /** 是否还能继续翻页。 */
    val hasMore: Boolean get() = !lastPage && items.isNotEmpty() && (total <= 0 || items.size < total)
}

// ── 活动详情 ──────────────────────────────────────────────────────────────

/**
 * 活动详情。字段取自 `/activity/detail/participant` 与 `/activity/detail/non-member`。
 *
 * 两个端点的差别是「我」的视角字段（`applyStatus` / `isManager` / `isSigner` /
 * `signInCount` …），活动本身的字段一致。
 */
data class SecondClassActivityDetail(
    val id: Int,
    val name: String,
    val address: String = "",
    val introduce: String = "",
    val logo: String = "",
    val classifyName: String = "",
    val organizationName: String = "",
    val managerName: String = "",
    val contact: String = "",
    val startTime: Long = 0L,
    val endTime: Long = 0L,
    val enrollStartTime: Long = 0L,
    val enrollEndTime: Long = 0L,
    val peopleLimit: Int = 0,
    val joinMemberCount: Int = 0,
    val hours: Double = 0.0,
    val grantHours: Double = 0.0,
    val gradeList: List<String> = emptyList(),
    val collegeList: List<String> = emptyList(),
    val genderLimit: Int = 0,
    val applyStatus: Int = 0,
    val status: Int = 0,
    val cancelStatus: Int? = null,
    /** 报名被驳回时的理由。 */
    val applyRejectReason: String = "",
    /** 我是否是本活动的管理者（决定是否展示组织侧信息，**不含任何组织侧写操作**）。 */
    val isManager: Boolean = false,
    /** 我是否是本活动的签到员。 */
    val isSigner: Boolean = false,
    /** 是否开启了签到。0 = 未开启。 */
    val signSwitch: Int = 0,
    /**
     * 已启用的签到方式，**字符串位掩码**（实测站点用 `signWay.indexOf("n")` 判断）：
     * 含 `"1"` / `"2"` = 支持二维码/扫码签到签退；含 `"3"` = 支持定位打卡。
     */
    val signWay: String = "",
    /** 报名人数限制方式：0=不限，1=个人，2=团队。 */
    val signLimit: Int = 0,
    val signInCount: Int = 0,
    val signOutCount: Int = 0,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    /** 活动是否配置了需要采集的材料。 */
    val isHaveCollect: Boolean = false,
    /**
     * 是否需要「交作业」：站点详情接口的 `isSubmitWork`。
     *
     * 实测取值 **1 = 需要交作业，2 = 不需要**（列表接口的 `isPostHomework` 与它不等价，
     * 只能以详情为准）。0 是缺省值，按"不需要"处理。
     */
    val isSubmitWork: Int = 0,
    /** 活动附件（通知、报名表、说明文档…）。站点字段是 `attachment[]`。 */
    val attachments: List<SecondClassAttachment> = emptyList(),
) {
    val enrollState: SecondClassEnrollState get() = enrollStateOf(applyStatus, cancelStatus)

    fun phaseOf(now: Long): SecondClassActivityPhase = SecondClassActivityPhase.of(startTime, endTime, now)

    /** 详情页头部显示的综合状态（报名态 + 时间阶段，见 [SecondClassActivityStatus]）。 */
    fun statusOf(now: Long): SecondClassActivityStatus = secondClassStatusOf(
        enrollState = enrollState,
        enrollStartTime = enrollStartTime,
        enrollEndTime = enrollEndTime,
        startTime = startTime,
        endTime = endTime,
        full = (quotaProgress ?: 0f) >= 1f,
        endedByServer = status >= 8,
        now = now,
    )

    /**
     * 是否支持"二维码 / 扫码"这一路签到。
     *
     * 对齐站点条件：`signSwitch != 0` 且 `signWay` 含 `"1"` 或 `"2"`
     * （站点用完全相同的判断决定是否显示「扫一扫」与「二维码」两个入口）。
     */
    val supportsCodeSign: Boolean
        get() = signSwitch != 0 && (signWay.contains("1") || signWay.contains("2"))

    /** 是否只支持定位打卡（`signWay` 含 `"3"`）。App 不做定位打卡，只做引导。 */
    val supportsLocationSign: Boolean get() = signSwitch != 0 && signWay.contains("3")

    /** 名额进度；[peopleLimit] 为 0 时返回 null。 */
    val quotaProgress: Float?
        get() = if (peopleLimit > 0) (joinMemberCount.toFloat() / peopleLimit).coerceIn(0f, 1f) else null

    /** 报名窗口是否还开着；两个时间都缺省时按"不限"处理。 */
    fun enrollmentOpenOf(now: Long): Boolean = when {
        enrollStartTime > 0L && now < enrollStartTime -> false
        enrollEndTime > 0L && now > enrollEndTime -> false
        else -> true
    }

    /** 活动是否要求交作业（详情 `isSubmitWork == 1`）。 */
    val requiresWork: Boolean get() = isSubmitWork == 1

    /**
     * 报名条件，摊平成「标签 → 值」，界面直接逐行显示。
     *
     * 只翻译接口真的给了的维度：年级 [gradeList]、院系 [collegeList]、性别 [genderLimit]。
     * 站点**没有**「政治面貌」这类字段，这里也不凭空造一行。
     * [genderLimit] 的编码含义（0 不限 / 1 男 / 2 女）是 App 侧按站点表单惯例推断的，
     * 仓库里没有可复核的实测记录；只映射 1、2，其它码一律不显示，避免指错方向。
     * 三者全空返回空表 → 界面整块不渲染：接口分不清「不限」和「没给」，
     * 给每个活动都挂一张空条件卡只是噪声。
     */
    fun enrollConditions(): List<Pair<String, String>> = buildList {
        readableCondition("年级", gradeList)?.let(::add)
        readableCondition("院系", collegeList)?.let(::add)
        when (genderLimit) {
            1 -> add("性别" to "限男生")
            2 -> add("性别" to "限女生")
        }
    }

    /**
     * 年级 / 院系列表项的清洗。
     *
     * 接口给的**不是**纯文本，而是对象序列化后的字符串，实测形如 `{"name":"金融与数学学院"}`；
     * 也见过纯文本形态（老活动）。直接 joinToString 会把 `{"name":…}` 原样贴到界面上，
     * 所以这里取 `name` 的值再拼；一个名字都取不到时退回原文，宁可难看也别把条件丢了。
     */
    private fun readableCondition(label: String, raw: List<String>): Pair<String, String>? {
        val names = raw.mapNotNull(::conditionItemName)
        val shown = names.ifEmpty { raw.map { it.trim() }.filter { it.isNotEmpty() } }
        return if (shown.isEmpty()) null else label to shown.distinct().joinToString("、")
    }
}

/**
 * 从年级 / 院系列表项里取名字：`{"name":"金融与数学学院"}` → `金融与数学学院`。
 *
 * 纯文本项原样返回；取不到返回 null（交给调用方退回原文）。
 * 没上 org.json：这里只是从一个已知形状的字符串里摘字段，为它引入解析器反而多一层失败可能。
 */
private fun conditionItemName(item: String): String? {
    val text = item.trim()
    if (text.isEmpty()) return null
    if (!text.startsWith("{")) return text
    val key = "\"name\""
    val at = text.indexOf(key)
    if (at < 0) return null
    val colon = text.indexOf(':', at + key.length)
    if (colon < 0) return null
    val start = text.indexOf('"', colon + 1)
    if (start < 0) return null
    val end = text.indexOf('"', start + 1)
    if (end < 0) return null
    return text.substring(start + 1, end).takeIf { it.isNotBlank() }
}

/**
 * 我在某个活动里**已经提交**的作业。
 *
 * 站点 `GET /activity/query/work_3_0_1` 在未提交时返回 `code=10002, msg=还未提交作业`，
 * 客户端把这种情况收敛成 `null`（见 [SecondClassroomClient.activityWork]），
 * 所以"有对象 = 已交、null = 未交"，不需要额外的状态位。
 */
data class SecondClassActivityWork(
    val activityId: Int = 0,
    /** 作业正文（站点限制 300 字）。 */
    val introduce: String = "",
    /** 已提交的附件，字段与申报材料完全一致，直接复用那套模型。 */
    val attachments: List<SecondClassDeclareMaterial> = emptyList(),
)

// ── 报名材料字段 ──────────────────────────────────────────────────────────

/**
 * 报名需要填写的采集字段，来自 `GET /activity/material/list`。
 *
 * 站点字段名是 `filedId` / `filedName` / `filedType` / `filedValueTitle`
 * （"filed" 是服务端自己的拼写，照抄以免对不上）。
 * **绝大多数活动该接口返回空数组** —— 那样的报名体就是 `{id, personMaterial:[]}`。
 */
data class SecondClassEnrollField(
    /** 提交时的 `key`，对应站点的 `filedId`。 */
    val key: String,
    /** 字段显示名，对应 `filedName`。 */
    val name: String,
    /** 提交时回显的标题，对应 `filedValueTitle`。 */
    val title: String = "",
    /** 输入类型（站点是 `filedType`，常见为 text 类）。 */
    val type: String = "",
    /** 是否必填。站点未给必填位，按"有值的都传、空的不传"处理，故默认 false。 */
    val required: Boolean = false,
) {
    /** 是否是多行文本（按类型名粗判，仅影响输入框行数）。 */
    val multiline: Boolean get() = type.contains("area", ignoreCase = true) || type.contains("text")
}

/** 一条报名答案，可直接序列化成站点要求的 `personMaterial` 元素。 */
data class SecondClassEnrollAnswer(
    val key: String,
    val value: String,
    val title: String,
) {
    /**
     * 站点原样字段名（实测反解 `collectData.map(...)`）：
     * `{key: filedId, value: filedValue, filedValueTitle: filedValueTitle}`。
     * 注意是 `value` 而不是 `filedValue` —— 这是站点的实际契约，不要"修正"。
     */
    fun toJson(): JSONObject = JSONObject()
        .put("key", key)
        .put("value", value)
        .put("filedValueTitle", title)
}

// ── 打卡记录 ──────────────────────────────────────────────────────────────

/**
 * 一条签到/签退记录。
 *
 * 记录接口的字段名站点没有文档，这里做**宽松解析**：常见命名都试一遍，
 * 实在认不出来的标量字段收进 [extras] 原样展示 —— 宁可丑一点，
 * 也不要因为字段改名而给用户一个空白列表。
 */
data class SecondClassSignRecord(
    val id: String = "",
    val activityId: Int = 0,
    val activityName: String = "",
    val userName: String = "",
    /** "签到" / "签退" / 其它服务端原文。 */
    val typeLabel: String = "",
    /** epoch 毫秒；0 表示服务端没给可解析的时间。 */
    val time: Long = 0L,
    val address: String = "",
    /** 未能映射的字段，按原样 key → value 展示。 */
    val extras: List<Pair<String, String>> = emptyList(),
)

// ── 签到计数（二维码的 sp 种子）─────────────────────────────────────────────

/**
 * `GET /activity/sign/count` 的返回。
 *
 * 站点用它做两件事：`data` 作为"签到人数"展示，`timestamp` 作为**动态二维码的 `sp` 初值**
 * （之后每 10 秒 `timestamp += 10000`，即 `sp` 是一个毫秒时间戳）。
 * 少了这个种子，动态码就与签到员那端的计数对不上。
 */
data class SecondClassSignCount(
    val value: Int = 0,
    val timestamp: Long = 0L,
)

// ── 活动通知 ──────────────────────────────────────────────────────────────

/** 活动通知，来自 `GET /activity/noticeList` 的 `data.list`。 */
data class SecondClassActivityNotice(
    val id: String = "",
    val title: String = "",
    val content: String = "",
    val createTime: Long = 0L,
    val publisher: String = "",
)

// ── 附件 ──────────────────────────────────────────────────────────────────

/** 附件的粗分类。数值来自站点的 `attachmentType`（其前端按它挑图标）。 */
enum class SecondClassAttachmentKind(val label: String) {
    Image("图片"),
    Word("Word 文档"),
    Excel("Excel 表格"),
    Pdf("PDF 文档"),
    Text("文本"),
    Unknown("文件");

    companion object {
        /**
         * @param type 站点的 `attachmentType`：1=图片，3=Word，4=Excel，5=PDF，6=未知。
         * @param extension 小写扩展名，作为站点没给类型时的兜底（站点自己也用后缀判 txt）。
         */
        fun of(type: Int, extension: String): SecondClassAttachmentKind = when {
            type == 1 -> Image
            type == 3 -> Word
            type == 4 -> Excel
            type == 5 -> Pdf
            extension in IMAGE_EXTENSIONS -> Image
            extension in WORD_EXTENSIONS -> Word
            extension in SHEET_EXTENSIONS -> Excel
            extension == "pdf" -> Pdf
            extension == "txt" -> Text
            else -> Unknown
        }

        private val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp")
        private val WORD_EXTENSIONS = setOf("doc", "docx")
        private val SHEET_EXTENSIONS = setOf("xls", "xlsx", "csv")
    }
}

/**
 * 活动附件。站点字段实测为 `{name, url, attachmentType}`，`url` 是**直链**
 * （站点自己就是 `window.open(url)`），所以下载**不需要**带 Authorization 头。
 */
data class SecondClassAttachment(
    val name: String,
    val url: String,
    val attachmentType: Int = 0,
) {
    /** 小写扩展名，取不到时为空串。 */
    val extension: String get() = name.substringAfterLast('.', "").lowercase()

    val kind: SecondClassAttachmentKind get() = SecondClassAttachmentKind.of(attachmentType, extension)

    /**
     * 能否用内置查看器渲染。
     *
     * 只有 OOXML（`.docx` / `.xlsx`）与 PDF / 图片 / 文本可以：它们分别是
     * ZIP+XML 与位图流，用 JDK 自带的 `java.util.zip` / `XmlPullParser` / `PdfRenderer`
     * 就能读，**不需要任何第三方库**。
     *
     * 旧版 `.doc` / `.xls` 是 OLE2 复合文档 + BIFF/Word97 二进制，需要一整个
     * 解析器（Apache POI 在 Android 上还要拖进 xmlbeans），代价远大于收益 ——
     * 一律引导用户用系统里的 WPS / Office 打开。
     */
    val canPreviewInApp: Boolean
        get() = when (kind) {
            SecondClassAttachmentKind.Image,
            SecondClassAttachmentKind.Pdf,
            SecondClassAttachmentKind.Text,
            -> true

            SecondClassAttachmentKind.Word -> extension == "docx"
            SecondClassAttachmentKind.Excel -> extension == "xlsx" || extension == "csv"
            SecondClassAttachmentKind.Unknown -> false
        }

    /** 内置查看器打不开时给用户的解释。能用内置查看器时为空串。 */
    val unsupportedReason: String
        get() = when {
            canPreviewInApp -> ""
            kind == SecondClassAttachmentKind.Word ->
                "旧版 .doc 是二进制格式，内置查看器只支持 .docx，请用 WPS / Office 打开"
            kind == SecondClassAttachmentKind.Excel ->
                "旧版 .xls 是二进制格式，内置查看器只支持 .xlsx，请用 WPS / Office 打开"
            extension.isBlank() -> "这个附件没有扩展名，无法判断格式"
            else -> "内置查看器暂不支持 .$extension，请用其它应用打开"
        }
}

// ── 扫码载荷 ──────────────────────────────────────────────────────────────

/**
 * 扫到的码解析结果。
 *
 * ## 站点实际格式（2026-09-21 线上构建反解）
 *
 * 签到码是**明文**的（站点 `Encrypts`/`Decrypts` 都是恒等函数
 * `function(t){return t}`，见 app.js 模块 `6Y3k`），形如：
 *
 * ```
 * qutuo://waitSign?activityId=7358&userId=12345&sp=1787823794093?yiban=yiban_scan_result
 * ```
 *
 * 末尾 `?yiban=yiban_scan_result` 是易班扫码器回传时的固定后缀，必须先剥掉。
 *
 * 组织者码（网页版）形如
 * `https://ekta.hnnu.edu.cn/?sourceName=schActivityCode@Xj&activityid=7358`，
 * 学生扫它只是"进入活动页"，不产生签到场次。
 */
sealed interface SecondClassScanPayload {
    /**
     * 签到码。`waitSign == false` 表示正式签到/签退码（提交 `type=2`），
     * `waitSign == true` 表示等待签到码（提交 `type=1`）。
     */
    data class SignCode(
        val activityId: Int,
        val userId: String,
        val sp: String,
        val waitSign: Boolean,
    ) : SecondClassScanPayload {
        /** 站点提交用的 `type`：`indexOf("sign") > -1 ? 2 : 1`。 */
        val submitType: Int get() = if (waitSign) 1 else 2
    }

    /** 组织者展示的活动码 → 打开活动详情。 */
    data class ActivityCode(val activityId: Int) : SecondClassScanPayload

    /** 组织码（`joinOrganization`）→ 本 App 不处理，仅识别。 */
    data class OrganizationCode(val id: String) : SecondClassScanPayload

    /** 不认识的普通文本。 */
    data class Text(val raw: String) : SecondClassScanPayload
}

/**
 * 扫码载荷的解析与生成。**纯函数**，不碰网络，便于单测固定每种形态。
 */
object SecondClassScanCodec {

    /** 易班扫码器附加的后缀，站点在解析前会先 `replace` 掉。 */
    private const val YIBAN_SUFFIX = "yiban=yiban_scan_result"

    /** 站点自己的深链协议。 */
    const val SCHEME = "qutuo"

    /** 检查「我的签到码」时使用的协议前缀。 */
    const val WAIT_SIGN_PREFIX = "qutuo://waitSign?"

    /**
     * 解析扫到的原始字符串。
     *
     * 顺序与站点一致：先剥易班后缀，再按 `?` 后面的 query 取参数。
     * 站点用 `i.split("?")[1]` 取第一段 query，这里更宽容：把所有 query 段合并后再取值，
     * 这样 `...&sp=1?yiban=...` 这种"后缀粘在最后一个参数上"也不会把 sp 弄脏。
     */
    fun parse(raw: String): SecondClassScanPayload {
        val cleaned = raw.trim().removeSuffix("?" + YIBAN_SUFFIX).removeSuffix(YIBAN_SUFFIX)
        if (cleaned.isEmpty()) return SecondClassScanPayload.Text(raw)

        // 站点码：qutuo://sign?activityId=..&userId=..&sp=..
        if (cleaned.contains("$SCHEME://")) {
            val query = parseQuery(cleaned)
            val activityId = query["activityId"]?.toIntOrNull()
            if (activityId != null && activityId > 0) {
                if (cleaned.contains("joinOrganization")) {
                    return SecondClassScanPayload.OrganizationCode(query["id"].orEmpty())
                }
                return SecondClassScanPayload.SignCode(
                    activityId = activityId,
                    userId = query["userId"].orEmpty(),
                    sp = query["sp"].orEmpty(),
                    waitSign = cleaned.contains("waitSign"),
                )
            }
            query["id"]?.takeIf { it.isNotBlank() }?.let {
                return SecondClassScanPayload.OrganizationCode(it)
            }
            return SecondClassScanPayload.Text(raw)
        }

        // 组织者网页码：https://<host>/?sourceName=..&activityid=..  或 ?activityid=..&id=..
        val query = parseQuery(cleaned)
        val activityId = (query["activityid"] ?: query["activityId"])?.toIntOrNull()
        if (activityId != null && activityId > 0) return SecondClassScanPayload.ActivityCode(activityId)
        query["id"]?.takeIf { it.isNotBlank() }?.let {
            if (cleaned.contains("joinOrganization")) return SecondClassScanPayload.OrganizationCode(it)
        }
        return SecondClassScanPayload.Text(raw)
    }

    /**
     * 生成"我的签到码"，内容与站点 `getNormalQrcode` 完全一致：
     * `qutuo://waitSign?activityId=<id>&userId=<uid>&sp=<时间戳>?yiban=yiban_scan_result`
     */
    fun buildWaitSignCode(activityId: Int, userId: String, sp: Long): String =
        "$WAIT_SIGN_PREFIX" + "activityId=$activityId&userId=$userId&sp=$sp" + "?" + YIBAN_SUFFIX

    /**
     * 扫码提交前的判定结果。
     *
     * 把"能不能提交"做成纯函数是本模块最重要的设计：写操作一旦点下去就无法撤回，
     * 而判断依据（码内 userId、我是否已报名、我是不是签到员）全都来自网络数据，
     * 必须先在一个可单测的地方定死。
     */
    sealed interface SignScanDecision {
        /** 可以提交。[type] 即 `/activity/sign/in-out` 的 `type`。 */
        data class Allow(val type: Int, val note: String) : SignScanDecision

        /** 拒绝，[reason] 直接展示给用户。 */
        data class Blocked(val reason: String) : SignScanDecision
    }

    /**
     * 判断这次扫码能否提交签到。
     *
     * ## 站点真实流程（决定了这里的规则，不要凭直觉改）
     *
     * 活动详情页里 `openQrcode` 分两种码：
     *
     * - `isadminQrcode == true`（**签到员**）→ `qutuo://sign?...&userId=<签到员>`，
     *   页面上给的提示是"扫描上方二维码就可签到签退" —— 即**学生扫签到员出示的码**。
     *   这类码里 `userId` 是**签到员的**，提交 `type=2`，服务端按请求者的 token 记账。
     * - `isadminQrcode == false`（普通学生）→ `qutuo://waitSign?...&userId=<我自己>`，
     *   是**我的码，给签到员扫**。这类码里 `userId` 就是码主人的身份，提交 `type=1`。
     *
     * 所以"`userId` 不等于我就一律拒绝"是错的 —— 那会把最主流的
     * "学生扫签到员的码"整条路径堵死。真正需要拦的是**type=1 且码不是我的**：
     * 那是"我替同学提交他自己的码"，也就是代签。
     *
     * @param enrolled 我是否已报名该活动（`applyStatus == 2`）。
     * @param isSigner 我是否是该活动的签到员（详情里的 `isSigner`）。
     */
    fun evaluateSignScan(
        payload: SecondClassScanPayload,
        myUserId: String,
        enrolled: Boolean,
        isSigner: Boolean,
    ): SignScanDecision = when (payload) {
        is SecondClassScanPayload.ActivityCode ->
            SignScanDecision.Blocked("这是活动二维码，请在活动详情页里签到")

        is SecondClassScanPayload.OrganizationCode ->
            SignScanDecision.Blocked("这是组织码，App 暂不支持")

        is SecondClassScanPayload.Text ->
            SignScanDecision.Blocked("无法识别的二维码，请确认扫的是活动签到码")

        is SecondClassScanPayload.SignCode -> when {
            payload.sp.isBlank() ->
                SignScanDecision.Blocked("签到码缺少校验参数，请让组织者刷新二维码后重试")

            !enrolled ->
                SignScanDecision.Blocked("你还没有成功报名这个活动，无法签到")

            // type=2：签到员出示的码。学生扫它签到/签退，是站点设计的主路径。
            !payload.waitSign ->
                SignScanDecision.Allow(payload.submitType, "签到 / 签退")

            // type=1：这是某个学生自己的码。只有当我是本活动签到员时才代为提交。
            payload.userId == myUserId ->
                SignScanDecision.Allow(payload.submitType, "确认本人签到")

            isSigner ->
                SignScanDecision.Allow(payload.submitType, "你是本活动签到员，为该同学补签")

            else ->
                SignScanDecision.Blocked("这是同学的签到码，代他人签到违反考勤规定，已阻止")
        }
    }
}

// ── 共享的工具 ────────────────────────────────────────────────────────────

/**
 * `applyStatus` + `cancelStatus` → [SecondClassEnrollState]。
 *
 * 站点实测映射：1=报名待审核，2=报名已通过，3=报名被驳回；
 * `cancelStatus` 非 null 时一律是"已取消"。
 * 未知取值 → [SecondClassEnrollState.Unknown]（界面据此禁用报名按钮）。
 */
/**
 * 合成 [SecondClassActivityStatus] 的唯一实现，列表项与详情共用，避免两处口径漂移。
 *
 * 判定优先级：报名态优先（待审核/驳回/取消是确定事实），已通过再看时间阶段；
 * 未报名时才轮到报名窗口和名额。服务端 `status` 的取值表已实测确认：
 * 4 待报名 / 5 报名中 / 6 待开始 / 7 进行中 / 8–12 已结束（12 = 完结归档），
 * 所以 `status >= 8` 即可判已结束；其余阶段按起止时间现算，两边互为兜底。
 *
 * @param endedByServer 服务端 `status` 是否表示已结束（`>= 8`）。
 * @param full          名额是否已满（限 0 名时不算满）。
 */
internal fun secondClassStatusOf(
    enrollState: SecondClassEnrollState,
    enrollStartTime: Long,
    enrollEndTime: Long,
    startTime: Long,
    endTime: Long,
    full: Boolean,
    endedByServer: Boolean,
    now: Long,
): SecondClassActivityStatus {
    val phase = SecondClassActivityPhase.of(startTime, endTime, now)
    val ended = endedByServer || phase == SecondClassActivityPhase.Ended
    return when (enrollState) {
        SecondClassEnrollState.Pending -> SecondClassActivityStatus.Pending
        SecondClassEnrollState.Rejected -> SecondClassActivityStatus.EnrollRejected
        SecondClassEnrollState.Canceled -> SecondClassActivityStatus.Canceled
        SecondClassEnrollState.Unknown -> SecondClassActivityStatus.Unknown
        SecondClassEnrollState.Approved -> when {
            ended -> SecondClassActivityStatus.Ended
            phase == SecondClassActivityPhase.Running -> SecondClassActivityStatus.Running
            phase == SecondClassActivityPhase.NotStarted -> SecondClassActivityStatus.WaitingStart
            else -> SecondClassActivityStatus.Approved
        }
        SecondClassEnrollState.NotEnrolled -> when {
            ended -> SecondClassActivityStatus.Ended
            enrollStartTime > 0L && now < enrollStartTime -> SecondClassActivityStatus.EnrollNotStarted
            enrollEndTime > 0L && now > enrollEndTime -> SecondClassActivityStatus.EnrollEnded
            full -> SecondClassActivityStatus.QuotaFull
            else -> SecondClassActivityStatus.Enrolling
        }
    }
}
/* 活动综合状态合成完毕。 */

internal fun enrollStateOf(applyStatus: Int, cancelStatus: Int?): SecondClassEnrollState {
    if (cancelStatus != null) return SecondClassEnrollState.Canceled
    return when (applyStatus) {
        0 -> SecondClassEnrollState.NotEnrolled
        1 -> SecondClassEnrollState.Pending
        2 -> SecondClassEnrollState.Approved
        3 -> SecondClassEnrollState.Rejected
        else -> SecondClassEnrollState.Unknown
    }
}

/**
 * 合并「未报名视角」与「已报名视角」两份活动详情。
 *
 * `participant` 端点对**没有报名记录**的用户会回一份缺省的报名状态
 * （实测表现为 `applyStatus=3` 且没有驳回原因），直接采信会让每个活动
 * 都顶着"已驳回"角标。因此只有 participant 端点给出**可信证据**时才
 * 采纳它的"我的"字段：
 * - `applyStatus` 1（待审核）/ 2（已通过）直接采信；
 * - 3（驳回）仅在 `applyRejectReason` 非空时采信 —— 真驳回站点都带理由；
 * - 其余取值一律按未报名处理；
 * - `cancelStatus` 只有非 0 才算"已取消"（0 视为缺省值）。
 * 活动本身字段（名称/时间/附件…）以 non-member 那份为准，不做覆盖。
 */
internal fun SecondClassActivityDetail.withParticipantView(mine: SecondClassActivityDetail?): SecondClassActivityDetail {
    if (mine == null) return this
    val cancel = mine.cancelStatus?.takeIf { it != 0 }
    val status = if (cancel != null) {
        mine.applyStatus
    } else {
        when (mine.applyStatus) {
            1, 2 -> mine.applyStatus
            3 -> if (mine.applyRejectReason.isNotBlank()) 3 else 0
            else -> 0
        }
    }
    return copy(
        applyStatus = status,
        cancelStatus = cancel,
        applyRejectReason = if (status == 3) mine.applyRejectReason else "",
        isManager = mine.isManager,
        isSigner = mine.isSigner,
        signInCount = mine.signInCount,
        signOutCount = mine.signOutCount,
    )
}

/**
 * 把活动 `logo` 解析成可直接加载的封面 URL。
 *
 * 站点可能回**绝对地址**（阿里云 OSS），也可能回以 `/` 开头的**站内相对路径**；
 * 相对路径用 API 根地址推断站点源（`scheme://host`）补全。取不到时返回空串，
 * 界面据此走占位图标。
 */
fun resolveActivityCoverUrl(logo: String, apiBaseUrl: String): String {
    val raw = logo.trim()
    if (raw.isEmpty() || raw.equals("null", true)) return ""
    if (raw.startsWith("http://", true) || raw.startsWith("https://", true)) return raw
    val base = apiBaseUrl.trim().trimEnd('/')
    val schemeEnd = base.indexOf("://")
    if (schemeEnd <= 0) return raw
    val hostEnd = base.indexOf('/', schemeEnd + 3)
    val origin = if (hostEnd < 0) base else base.substring(0, hostEnd)
    return if (raw.startsWith("/")) origin + raw else "$origin/$raw"
}

/**
 * 从任意 URL 形态里取出 query 参数。
 *
 * 不能用 `android.net.Uri`：这是纯 Kotlin 工具，且要能在 JVM 单测里跑。
 * 同时把 `qutuo://waitSign?a=1&b=2` 这种"非标准 scheme"也覆盖到
 * （标准 `URLDecoder` 不认它）。
 */
private fun parseQuery(text: String): Map<String, String> {
    val result = LinkedHashMap<String, String>()
    val question = text.indexOf('?')
    val body = if (question >= 0) text.substring(question + 1) else return result
    // 去掉易班后缀可能带来的第二段 query
    body.split('?').forEach { segment ->
        segment.split('&').forEach { pair ->
            if (pair.isEmpty()) return@forEach
            val eq = pair.indexOf('=')
            val key = if (eq >= 0) pair.substring(0, eq) else pair
            val value = if (eq >= 0) pair.substring(eq + 1) else ""
            val decodedKey = decodeLoose(key)
            if (decodedKey.isBlank() || result.containsKey(decodedKey)) return@forEach
            result[decodedKey] = decodeLoose(value)
        }
    }
    return result
}

/**
 * 百分号解码，失败时原样返回。
 *
 * 不用 `URLDecoder.decode` 的原因：它会把 `+` 解成空格，
 * 而这里的值（`schActivityCode@Xj`、时间戳）里 `+` 不该被改写；
 * 且它对非法转义会抛异常，扫码内容不可信，不能让它崩。
 */
private fun decodeLoose(text: String): String {
    if (!text.contains('%')) return text
    val out = StringBuilder(text.length)
    var i = 0
    while (i < text.length) {
        val c = text[i]
        if (c == '%' && i + 2 < text.length) {
            val hex = text.substring(i + 1, i + 3)
            val code = hex.toIntOrNull(16)
            if (code != null) {
                out.append(code.toChar())
                i += 3
                continue
            }
        }
        out.append(c)
        i++
    }
    return out.toString()
}

/** 把任意 JSONArray 元素映射成列表（沿用成绩单模块的容错风格）。 */
internal inline fun <T> JSONArray?.mapItems(transform: (JSONObject) -> T): List<T> {
    if (this == null) return emptyList()
    val list = ArrayList<T>(length())
    for (i in 0 until length()) optJSONObject(i)?.let { list += transform(it) }
    return list
}
