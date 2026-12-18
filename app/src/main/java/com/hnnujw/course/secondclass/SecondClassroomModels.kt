package com.hnnujw.course.secondclass

/**
 * 第二课堂（共青团成绩单系统）数据模型。
 *
 * 站点与教务系统不同域、不同会话：教务用 Cookie + 直登表单，第二课堂用
 * `POST /token` 换 access_token，之后所有请求带 `Authorization` 头。
 * 因此这里的数据结构刻意不复用 [com.hnnujw.course.academic] 的任何类型。
 */

/** 排行榜层级。`level` 是站点前端写死的取值，不要自行推断。 */
enum class SecondClassRankLevel(val level: Int, val label: String) {
    Classmates(10, "班级"),
    Major(9, "专业"),
    College(8, "院系"),
    School(6, "全校");

    companion object {
        /** 与站点下拉顺序一致：班级 → 专业 → 院系 → 全校。 */
        val all: List<SecondClassRankLevel> get() = listOf(Classmates, Major, College, School)

        fun ofLevel(level: Int): SecondClassRankLevel? = entries.firstOrNull { it.level == level }
    }
}

/** 成绩单表头信息，来自 `/student/achievement/detail` 的 `user`。 */
data class SecondClassProfile(
    val name: String = "",
    val code: String = "",
    val collegeName: String = "",
    /**
     * 本人所在院系的 id。
     *
     * 用途只有一处：活动中心「本院系可报」筛选（比对活动的 `collegeLimit` 院系列表）。
     * 取不到时为 0，此时筛选**一律放行**而不是全筛掉 —— 见
     * [SecondClassActivity.enrollableForCollege] 的说明。
     */
    val collegeId: Int = 0,
    val majorName: String = "",
    val grade: String = "",
    /** 总积分。单位见 [scoreUnit]（学校可能配成"学分"或"分数"）。 */
    val score: Double = 0.0,
    /** 学时。单位见 [hourUnit]。 */
    val hours: Double = 0.0,
    val scoreUnit: String = "",
    val hourUnit: String = "",
    val avatar: String = "",
    val gender: Int = 0,
) {
    val hasIdentity: Boolean get() = name.isNotBlank() || code.isNotBlank()
}

/** 单个模块（分类）的积分状况。 */
data class SecondClassModule(
    val name: String,
    val mine: Double,
    /** 学校要求的最低值；0 表示该校没配下限。 */
    val required: Double,
    /** 全校参考值，用于对比。 */
    val average: Double,
) {
    /** 0..1；没有要求时按"无上限"处理，返回 null 让界面不画进度条。 */
    val progress: Float? get() = if (required > 0.0) (mine / required).toFloat().coerceIn(0f, 1f) else null
}

/**
 * 学校成绩单口径的一条「分类达标」要求（`GET /student/user/transcript` 的一行）。
 *
 * 与 [SecondClassModule] 的区别：模块是站点首页给的「我的值 / 全校参考值」两个数；
 * 这里是学校正式成绩单 —— 同时给学时与折算积分两套要求，并且带 `isQualified`
 * 这个**服务端结论**。
 *
 * 实测（2026-12）7 行：`{type:"必修", name:"必修", classifyName:"思想政治素养",
 * minHours:10, minScore:0, rtHours:11, rtScore:2.2, isQualified:1}`。
 * 注意 `minScore` 普遍为 0，真正常用的是 `minHours`；两者都为 0 表示该项无下限。
 */
data class SecondClassCreditStandard(
    /** 要求类型：必修 / 选修 / 实践…… 站点原样返回。 */
    val type: String,
    /** 要求名称；通常与 [type] 相同，界面上优先显示 [classifyName]。 */
    val name: String,
    /** 所属分类（如「思想政治素养」）。 */
    val classifyName: String,
    /** 要求学时；0 = 无下限。 */
    val requiredHours: Double,
    /** 要求折算积分；0 = 无下限。 */
    val requiredScore: Double,
    /** 已获学时。 */
    val hours: Double,
    /** 已获折算积分。 */
    val score: Double,
    /** 服务端结论：是否达标。 */
    val qualified: Boolean,
) {
    /**
     * 0..1 的进度；优先按学时算，只有积分要求时按积分算，都没有则 null（不画进度条）。
     *
     * ⚠️ 进度条只表示「差多远」，达标与否一律看 [qualified]：站点对学时/积分的
     * 舍入规则不可见，客户端自己比大小会出现「数字够了却未达标」。
     */
    val progress: Float?
        get() = when {
            requiredHours > 0.0 -> (hours / requiredHours).toFloat().coerceIn(0f, 1f)
            requiredScore > 0.0 -> (score / requiredScore).toFloat().coerceIn(0f, 1f)
            else -> null
        }

    /** 还差多少学时；已达标或无下限时为 0。 */
    val gapHours: Double get() = (requiredHours - hours).coerceAtLeast(0.0)

    /** 界面主标题：分类比 name 更有信息量，空时逐级退回。 */
    val displayName: String get() = classifyName.ifBlank { name.ifBlank { type } }
}

/** 排行榜里的一行。 */
data class SecondClassRankEntry(
    /**
     * 名次，**由客户端按分数重算**（`SecondClassroomClient.rerank`）：同分并列、
     * 名次号 = 排在我前面的人数 + 1，最大值不会超过总人数。
     *
     * 不要把它换成服务端的 `rownum` —— 那个值并列时会**跳号**
     * （实测班级 37 人最大只到 35），而且部分层级是浮点。
     */
    val rank: Int,
    val name: String,
    val majorName: String,
    val score: Double,
    val avatar: String = "",
    val gender: Int = 0,
    val isSelf: Boolean = false,
    /**
     * 学号。站点榜单里**评分并列**时 `rownum` 会重复（实测班级 37 人里
     * 第 29、35 名各出现两次），所以去重与列表 key 都不能用名次，
     * 只能用学号。旧数据没有这一项时为空串。
     */
    val code: String = "",
) {
    /** 稳定的行标识：优先学号，退化到「名次-姓名」。 */
    val identity: String get() = code.ifBlank { "$rank-$name" }
}

/** 某一层级的榜单。 */
data class SecondClassRankBoard(
    val level: SecondClassRankLevel,
    val entries: List<SecondClassRankEntry> = emptyList(),
    /** 我的名次；没进榜时为 null。 */
    val myRank: SecondClassRankEntry? = null,
    val total: Int = 0,
)

/** 页面一次性需要的全部数据。任何一段失败都只让该段为空，不影响其余部分。 */
data class SecondClassSnapshot(
    val profile: SecondClassProfile = SecondClassProfile(),
    val modules: List<SecondClassModule> = emptyList(),
    val boards: Map<SecondClassRankLevel, SecondClassRankBoard> = emptyMap(),
)

// ── 积分明细（「分类与学期统计」，1.2.6）──────────────────────────────────
//
// 「每一分有迹可循」= 总积分必须能拆回一条条来源记录。
// 站点把同一份账按两个维度各切一遍：
//   · 按分类  `/student/achievement/by-classify-list`
//   · 按学期  `/student/achievement/by-term-list`
// 两条链路的记录**字段不完全一致**（学期维度多带 `classifyName`，分类维度多带
// `amount` / `sourceType` / `relationId`），所以统一收敛到 [SecondClassPointRecord]，
// 缺什么就是空值 —— 而不是为两个维度各写一套模型 + 两套界面。

/**
 * 一条积分来源记录（一笔"账"）。
 *
 * 两个维度共用的最小公倍数：分类维度提供 `amount` / `sourceType`，学期维度提供
 * `classifyName`。所以同一条记录在两个 Tab 下的信息量可以不同，
 * **但 `hours` 与 `time` 一定都在** —— 它们是"这一分从哪来、什么时候到账"的判据。
 */
data class SecondClassPointRecord(
    /** 来源名称（活动名 / 申报项目名）。 */
    val name: String,
    /** 本笔记账的积分（站点 `hours`）。 */
    val hours: Double,
    /** 折算前的原始值（站点 `amount`）；分类维度才有，缺省时取 0 表示"站点没给"。 */
    val amount: Double = 0.0,
    /** 记账时间（epoch 毫秒）；站点没给时为 0。 */
    val time: Long = 0,
    /** 所属分类（学期维度才有；分类维度由外层分组补上）。 */
    val classifyName: String = "",
    /**
     * 来源类型码（站点 `sourceType`）。
     *
     * ⚠️ 站点没有下发类型文案，也**没有**权威取值表，所以这里只保留原值，
     * **不在界面上展示** —— 见 [sourceLabel]。
     */
    val sourceType: Int = 0,
    /** 关联实体 id（站点 `relationId`），用于同一笔记录在两个维度间对齐。 */
    val relationId: String = "",
) {
    /**
     * 来源类型码的**裸文案**（形如 `来源 3`）。
     *
     * ⚠️ **刻意不在界面展示**（[com.hnnujw.course.ui.screen.SecondClassPointStatsContent]
     * 的记录行已移除该字段）。原因：站点不给类型文案、也没有取值表，渲染出来就是
     * 一行行读不懂的数字 —— 实测大量记录的 `sourceType` 恰好是 `3`，用户看到的就是
     * "每个数字后面都有个 3"，纯噪声，还会把有用的分类/时间挤掉。
     *
     * 保留本属性只为了**可诊断性**（日志/调试时仍能看到原值），
     * 并把"为什么不显示"这个决策留在代码里，避免日后又被加回界面。
     */
    val sourceLabel: String get() = when (sourceType) {
        0 -> ""
        else -> "来源 $sourceType"
    }

    /**
     * 稳定标识：用于列表 key 与"同一笔账"的跨维度比对（[SecondClassPointLedger.reconcile]）。
     *
     * 必须把 `hours` 也算进去：同名活动可能被记两次账（不同档位 / 不同学期），
     * 只按名字去重会把真实的两笔合成一笔，那反而让账"对不上"。
     */
    val identity: String
        get() = listOf(name.trim(), hourKey(hours), time.toString(), relationId).joinToString("|")

    /** 小数比较的容差键：去掉浮点尾差，避免 3.0 与 3.0000001 被当成两条。 */
    private fun hourKey(value: Double): String =
        String.format(java.util.Locale.ROOT, "%.2f", value)
}

/**
 * 一个分组（一个分类 / 一个学期）的积分小计。
 *
 * [total] 有两个来源，优先级：**站点小计 > 本地记录求和**。
 * 站点给的小计是权威值（它还会算上没下发记录的账），本地求和只是兜底。
 * 两者不一致时由 [SecondClassPointLedger.reconcile] 标出来 —— 那正是
 * "有账对不上"的信号，应该让用户看见，而不是悄悄用本地值盖掉。
 */
data class SecondClassPointGroup(
    /** 分组名（分类名 / 学期名）。 */
    val name: String,
    /** 站点的 `classifyHours` / `termHours`；站点没给时为 null。 */
    val siteTotal: Double? = null,
    /** 学校要求的下限（分类维度有 `minHours`；学期维度没有）。 */
    val required: Double = 0.0,
    /** 明细记录。 */
    val records: List<SecondClassPointRecord> = emptyList(),
    /** 学期维度才有：学期序号（`termNumber`）。 */
    val termNumber: String = "",
    /** 学期维度才有：该学期积分的展示单位（`termHoursUnit`）。 */
    val unit: String = "",
) {
    /** 本地明细求和。[records] 为空时是 0 —— 调用方要看 [hasRecords] 再决定显示什么。 */
    val detailSum: Double get() = records.sumOf { it.hours }

    /** 展示用合计：站点小计优先，缺失才退回本地求和。 */
    val total: Double get() = siteTotal ?: detailSum

    val hasRecords: Boolean get() = records.isNotEmpty()

    /**
     * 站点小计与本地明细是否对得上（差 > 0.005 视为不一致）。
     * 站点没给小计时无从比较，返回 true（不误报）。
     */
    val reconciled: Boolean
        get() = siteTotal == null || kotlin.math.abs(siteTotal - detailSum) <= 0.005
}

/**
 * 一次「分类与学期统计」加载的完整结果。
 *
 * 两个维度是同一份账的两种切法，所以**必须一起加载**：
 * 只有一个维度时 [SecondClassPointLedger.reconcile]（跨维度对账）就没法做，
 * 而"每一分有迹可循"的核心正是这次对账。
 */
data class SecondClassPointLedger(
    val byClassify: List<SecondClassPointGroup> = emptyList(),
    val byTerm: List<SecondClassPointGroup> = emptyList(),
    /** 站点表头的总积分；用来和两个维度的小计再对一次。 */
    val profileScore: Double = 0.0,
    /** 分页游标：还有更多记录时由界面上的「继续加载」触发。 */
    val termHasMore: Boolean = false,
    val classifyHasMore: Boolean = false,
) {
    val isEmpty: Boolean get() = byClassify.isEmpty() && byTerm.isEmpty()

    /** 两个维度各自的合计（用于对账卡片）。 */
    val classifyTotal: Double get() = byClassify.sumOf { it.total }
    val termTotal: Double get() = byTerm.sumOf { it.total }

    /** 记录总条数 —— "有迹可循"的最直观指标。 */
    val recordCount: Int get() = (byClassify.sumOf { it.records.size }) + (byTerm.sumOf { it.records.size })

    companion object {
        /**
         * 跨维度对账。
         *
         * 判据是**分类维度的小计** vs **学期维度的小计**，因为它们是同一份账的两种
         * 切法，正常必然相等。差 > [TOLERANCE] 说明其中一边漏了记录（站点常见：
         * 学期维度不含补录的历史账），此时界面应该如实提示，而不是随便挑一个显示。
         *
         * 任一维度为空时不做判断（数据没拉全，比了也是错的）。
         */
        const val TOLERANCE: Double = 0.005

        fun reconcile(ledger: SecondClassPointLedger): Boolean {
            if (ledger.byClassify.isEmpty() || ledger.byTerm.isEmpty()) return true
            return kotlin.math.abs(ledger.classifyTotal - ledger.termTotal) <= TOLERANCE
        }
    }
}

/**
 * 一条「我的申报」记录（`/project/request/list1`）。
 *
 * 字段名取自实测响应。⚠️ **`status` 只有原始状态码，站点没有下发任何状态文案**
 * —— 实测该账号唯一一条记录是 `status = 2`，且传 `status=2` 能把它筛出来。
 * 在没有各状态的真实样本之前不臆造「已通过 / 已驳回」这种结论：
 * [statusLabel] 如实显示数字，等拿到样本再补映射。
 */
data class SecondClassApplication(
    val id: Int,
    /** 申报项目名（实测如「B类赛事受到校级及以上表彰」）。 */
    val projectName: String,
    /** 申报的具体档位（实测如「校级三等奖」）。 */
    val optionName: String,
    /** 所属模块（思想政治素养 / 创新创业能力 …）。 */
    val classifyName: String,
    /** 认定学时。实测与 [optionHours] 同值。 */
    val hours: Double,
    val optionHours: Double,
    /** 原始状态码，见类注释。 */
    val status: Int,
    val startTime: Long,
    val endTime: Long,
    /** 最近一次操作时间（站点的 `ltime`）。 */
    val lastTime: Long,
    val remark: String,
    /** 必修 / 选修（`projectLimitType.name`）。 */
    val limitTypeName: String,
) {
    val statusLabel: String get() = when (status) {
        0 -> "已撤销"
        1 -> "待审核"
        2 -> "已通过"
        3 -> "被驳回"
        else -> "状态 $status"
    }

    /**
     * 站点「我的申报」行内的操作条件（chunk223 实测）：
     * 待审核（1）可撤销 / 修改；已撤销（0）与被驳回（3）可删除；已通过（2）只能看。
     */
    val canRepeal: Boolean get() = status == 1

    val canModify: Boolean get() = status == 1

    val canDelete: Boolean get() = status == 0 || status == 3

    /** 列表 key：同一项目可能有多档，只有 id 唯一。 */
    val identity: String get() = id.toString()
}

/** 第二课堂站点的业务异常。 [sessionExpired] 为真时上层应清掉本地 token 并提示重新登录。 */
class SecondClassException(
    message: String,
    val sessionExpired: Boolean = false,
) : Exception(message)

// ── 奖励申报（/service/declare，1.2.5）──────────────────────────────────

/**
 * 申报项目（未申报列表项，`/project/home/page/list`）。
 *
 * 站点每行展示：项目名 + 所属模块（classifyName）+ 「共 N 个奖项」，
 * 点「立即申请」进入填报页。
 */
data class SecondClassDeclareProject(
    val id: Int,
    val name: String,
    val classifyId: String = "",
    val classifyName: String = "",
    /** 该项目下可选的奖项（档位）数量。 */
    val optionsCount: Int = 0,
    /** 申报限制类型（`projectLimitType.name`：必修 / 选修…）。 */
    val limitTypeName: String = "",
    /** 状态：站点行内按钮据此显示「立即申请」或「已截止」。 */
    val status: Int = 0,
    /** 截止时的说明（站点 confirm 弹窗里给用户看的那句）。 */
    val closeApplyRemark: String = "",
) {
    /** 稳定的列表 key。 */
    val identity: String get() = id.toString()

    /** true = 站点标了「已截止」（status == 2，与 chunk26 的判定一致）。 */
    val closed: Boolean get() = status == 2
}

/** 申报项目下的一个奖项（档位），`/project/detail/info` 的 `optionList` 项。 */
data class SecondClassDeclareOption(
    val id: Int,
    val name: String,
    /** 认定学时。 */
    val hours: Double = 0.0,
    /**
     * 可申报范围：1 = 本学期、2 = 本学年、3 = 在校期。
     * 站点选中已满档位时提示「本学期申请已达最大次数」就是用它拼的（chunk225）。
     */
    val awardsValid: Int = 1,
    /** 该档位已申报次数（`applyCount`，实测与 applyNumber 同缺省为 0）。 */
    val applyCount: Int = 0,
    /** 该档位可申报次数上限（`applyNumber`，实测「参加者」= 1、「校级一等奖」= 5）。 */
    val applyNumber: Int = 0,
) {
    val awardsValidLabel: String get() = when (awardsValid) {
        1 -> "本学期"
        2 -> "本学年"
        3 -> "在校期"
        else -> ""
    }

    /** 次数用完：站点据此禁用该档位并提示「…申请已达最大次数」。 */
    val exhausted: Boolean get() = applyNumber > 0 && applyCount >= applyNumber

    val quotaLabel: String get() = if (applyNumber > 0) applyCount.toString() + "/" + applyNumber else ""

    /** 学时文案：站点是浮点（1.0 / 7.0），整数时不带多余的 `.0`。 */
    val hoursText: String
        get() = if (hours == hours.toLong().toDouble()) hours.toLong().toString() else hours.toString()

    /**
     * 名额说明：`本学期已报 1/5`。`applyNumber` 为 0 说明站点没给上限，此时返回空串。
     *
     * 站点在档位滚轮里直接把满额的档位置灰、点了提示「…申请已达最大次数」，所以这里
     * 除了展示还提供了 [exhausted] 供界面过滤。
     */
    val quotaHint: String
        get() = when {
            applyNumber <= 0 -> ""
            exhausted -> awardsValidLabel + "已报 " + quotaLabel + "，已满"
            else -> awardsValidLabel + "已报 " + quotaLabel + "，还可报 " + (applyNumber - applyCount) + " 次"
        }

    val label: String get() = buildString {
        append(name)
        if (hours > 0) append("（").append(hoursText).append(" 学时）")
    }
}

/** 申报项目详情（`/project/detail/info`）。 */
data class SecondClassDeclareProjectDetail(
    val id: Int,
    val name: String,
    /** 填写说明（站点「填写说明」弹窗的内容）。 */
    val explains: String = "",
    val options: List<SecondClassDeclareOption> = emptyList(),
) {
    val optionLabel: String get() = if (options.isEmpty()) "无" else options.size.toString()

    /**
     * 从「填写说明」里抽出可当关联活动去搜的名字。
     *
     * 说明里通常长这样：「B类：具体包括全国大学生数学建模竞赛、中国MEMS传感器应用大赛、…等；
     * 受到校级及以上表彰」。这些都是竞赛名，用户填关联活动时基本就是要在其中挑一个，
     * 但站点要求关联活动必须是**已存在的活动 id**（提交的是 relateActivityId + 名字），
     * 所以这里只把名字当作搜索词，不能直接当结果填进表单。
     *
     * @return 去重后的候选名，最多 12 个；说明里没写名字时返回空表（界面就不显示这一栏）。
     */
    fun activityCandidates(): List<String> {
        if (explains.isBlank()) return emptyList()
        // 只取「包括 …」之后的部分，避免把「B类」「受到校级及以上表彰」这类说明当成活动名。
        val body = explains.substringAfterLast("包括", explains).ifBlank { explains }
        return body
            .split('、', '，', ',', '；', ';', '。', '\n')
            .asSequence()
            .map { it.trim().trimStart(':', '：').trim() }
            .map { it.removeSuffix("等").removeSuffix("等等").trim() }
            .filter { it.length in 4..30 }
            // 说明里除了名字还有规则句（「相同类别只积最高分」「受到校级及以上表彰」），
            // 只留下看着像活动名的：含活动类词根，且不带规则语气。
            .filter { name ->
                ACTIVITY_WORDS.any { name.contains(it) } &&
                    RULE_WORDS.none { name.contains(it) }
            }
            .distinct()
            .take(12)
            .toList()
    }
}

/** 「填写说明」里算得上活动名的词根，用来把规则句筛掉。 */
private val ACTIVITY_WORDS = listOf(
    "竞赛", "大赛", "比赛", "活动", "项目", "计划", "论坛", "讲座", "培训",
    "实践", "志愿", "服务", "社团", "杯", "评比", "评选", "展演", "会议",
)

/** 规则句常见的语气词，命中就不当活动名。 */
private val RULE_WORDS = listOf("只积", "只计", "不计", "须", "应当", "予以", "表彰", "同一类别")

/** 已上传的证明材料（提交载荷 `subData.urls[]` 的一项，字段与站点完全一致）。 */
data class SecondClassDeclareMaterial(
    val url: String,
    val name: String,
    val size: Long = 0,
    /** 站点的类型码：1 图片 / 3 文档 / 4 表格 / 5 PDF / 6 其它。 */
    val type: Int = 1,
) {
    fun toJson(): org.json.JSONObject = org.json.JSONObject()
        .put("id", 0)
        .put("url", url)
        .put("name", name)
        .put("size", size)
        .put("type", type)
}

/** 申报项目列表的一页（`/project/home/page/list` 的 `data`）。 */
data class SecondClassDeclarePage(
    val items: List<SecondClassDeclareProject> = emptyList(),
    val hasMore: Boolean = false,
)

/** 一次申报提交的载荷（`POST /project/apply/add_3_0_1` 的 `subData`）。 */
data class SecondClassDeclareSubmission(
    val projectId: Int,
    /** 选中的奖项（档位）id。 */
    val optionId: Int,
    /** 项目开始日期（epoch 毫秒，站点传 `new Date(...).getTime()`）。 */
    val startTime: Long,
    /** 项目结束日期（epoch 毫秒）。 */
    val endTime: Long,
    /** 总结报告。 */
    val report: String,
    /** 关联活动（可选；站点默认 null）。 */
    val relateActivityId: Int? = null,
    val relateActivityName: String = "",
    /** 证明材料（站点校验：必须至少 1 份）。 */
    val materials: List<SecondClassDeclareMaterial> = emptyList(),
)

/**
 * 审批轨迹的一步（`/project/apply/info_3_0_1` 的 `project.flowRecordList` 项）。
 *
 * 实测一条被驳回的记录会给出 3 步：班级指导老师待审 → 学院通过 → 校级驳回，
 * 每步带审批人（`auditUser`，形如「俞勇 - 101077」「所在班级 - 指导老师」）、
 * 结论（`auditStatus`，与申报记录状态同一套码）和意见（`auditRemark`，可能为 null）。
 */
data class SecondClassAuditRecord(
    val time: Long = 0L,
    val auditUser: String = "",
    val status: Int = 0,
    val remark: String = "",
) {
    val statusLabel: String get() = when (status) {
        0 -> "已撤销"
        1 -> "待审核"
        2 -> "已通过"
        3 -> "已驳回"
        else -> ""
    }
}

/**
 * 一条申报记录的完整详情（`GET /project/apply/info_3_0_1?id=`）。
 *
 * 站点「我的申报」点进详情看的就是它：总结报告、审批轨迹、证明材料都在这里，
 * 而列表接口（`/project/request/list1`）只给一行摘要。
 */
data class SecondClassApplicationDetail(
    val id: Int = 0,
    val status: Int = 0,
    val projectName: String = "",
    val optionName: String = "",
    val classifyName: String = "",
    val limitTypeName: String = "",
    /** 认定学时：通过后站点回填 `hours`，未通过时为 null（这里落 0）。 */
    val hours: Double = 0.0,
    /** 该档位的默认学时（`defaultHours`），未通过时界面用它说明「通过后可得」。 */
    val defaultHours: Double = 0.0,
    val report: String = "",
    /** 最近一次审核意见（`auditRemark`；被驳回时就是驳回理由）。 */
    val auditRemark: String = "",
    val startTime: Long = 0L,
    val endTime: Long = 0L,
    /** 提交时间（`ctime`）。 */
    val createTime: Long = 0L,
    /** 关联活动名（可选，站点允许为空）。 */
    val relateActivityName: String = "",
    /** 参与次数（站点固定 1，学生端不可改）。 */
    val joinNumber: Int = 1,
    val materials: List<SecondClassDeclareMaterial> = emptyList(),
    val flow: List<SecondClassAuditRecord> = emptyList(),
) {
    val statusLabel: String get() = when (status) {
        0 -> "已撤销"
        1 -> "待审核"
        2 -> "已通过"
        3 -> "被驳回"
        else -> "状态 " + status
    }

    val canRepeal: Boolean get() = status == 1

    val canModify: Boolean get() = status == 1

    val canDelete: Boolean get() = status == 0 || status == 3
}
