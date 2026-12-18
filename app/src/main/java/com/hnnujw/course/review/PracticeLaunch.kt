package com.hnnujw.course.review

/**
 * 一次「开练」请求。
 *
 * 开练的参数此前是一条长长的函数签名（bankId / chapter / mode / onlyWrong / onlyFavorite /
 * durationSeconds），已经 6 个位置参数；这一轮又加了「背题」等开关，再往
 * 位置参数上堆就会变成"第 5 个参数到底是哪个布尔"的噩梦 —— 而且位置参数**传错了不报错**。
 *
 * 收成一个具名数据类之后：
 *  - 每个开关都有名字，调用点一眼看得出在开什么；
 *  - 新增开关只改这里 + 实际用到的地方，签名不再膨胀；
 *  - 默认值集中一处，语义（0 秒 = 不限时、非背题 = 练习）不必在每个调用点重复表达。
 *
 * 本类刻意保持**纯数据、无 Android 依赖**，便于单测与后续序列化。
 */
data class PracticeLaunch(
    /** 目标题库；null = 跨题库（例如首页的"错题本 / 收藏"）。 */
    val bankId: String?,
    /**
     * 只练这些章节；**空列表 = 全部章节**（不按章节过滤）。
     *
     * 2026-10 用户要求「多选章节答题」，于是从 `String?` 改成集合 —— 一次能把
     * 「第一章 + 第二章」放一起练，而不是只能一章一章刷。
     * 空集合与原来的 `null` 语义**完全一致**，因此"只选一章"的行为与从前逐字相同。
     */
    val chapters: List<String> = emptyList(),
    val mode: ReviewMode = ReviewMode.SEQUENTIAL,
    /** 只练未掌握的错题。 */
    val onlyWrong: Boolean = false,
    /** 只练收藏。 */
    val onlyFavorite: Boolean = false,
    /** 只练**今日到期**的错题（间隔复习）。与 [onlyWrong] 类似但多一层 `due_at` 过滤。 */
    val dueOnly: Boolean = false,
    /** 限时考试时长（秒）；<= 0 = 不限时（普通练习）。 */
    val durationSeconds: Int = 0,
    /** 背题模式：直接看答案，不计入统计。 */
    val memorize: Boolean = false,
    /**
     * **考试模式**从题库里抽多少题；`0` = 全部（不截断）。
     *
     * 为什么放在 [PracticeLaunch] 而不是塞进 [PracticeLaunch.durationSeconds] 那一层：
     * 抽题数量决定了这一轮"一共有几题"，而题数是 [PracticeSession] 建会话时就要定下来的
     * —— 练习页的进度条、交卷判定、进程重建后的重抽全都依赖它。放进会话参数里、由
     * [ReviewDatabase.pickQuestions] 的 `limit` 落地，就同时覆盖了"实时抽题"和
     * "进程被杀后按同一组参数重抽"两条路径（后者见 [PracticeResume] 的说明）。
     *
     * 其余模式一律传 0：顺序/乱序/背题是"把题库刷一遍"，用户没要求限量，
     * 悄悄截断反而会让"刷完这个库"变成不可能。
     */
    val questionLimit: Int = 0,
    /** 只练这些 qid（「题型 → 每 50 题一组」的分组选择）；空列表 = 不按题过滤。 */
    val questionIds: List<String> = emptyList(),
    /**
     * 模拟考试的按题型题量；空列表时退回 [questionLimit] 的旧口径。
     * 每个 [ExamQuota.chapter] 对应题库里同一分组（通常就是单选/填空/判断等题型）。
     */
    val examQuotas: List<ExamQuota> = emptyList(),
    /**
     * 模拟卷的随机种子。每次新开考生成一次，并随本对象持久化：
     * 续答或进程重建按同一种子重算，才能找回同一套试卷。
     */
    val examSeed: Long = 0L
) {
    /** 限时考试 = 有时长 且 不是背题（背题本身不计时）。 */
    val isTimedExam: Boolean get() = durationSeconds > 0 && !memorize

    /** 本次考试实际申请的总题数；按题型配额优先，旧版单一题数兜底。 */
    val examQuestionCount: Int
        get() = if (examQuotas.isNotEmpty()) examQuotaTotal(examQuotas) else questionLimit.coerceAtLeast(0)

    /**
     * 开练时给这一轮起的标题（列表页顶部用）。
     *
     * 章节名要先滤掉空白项：`chapters = listOf("")` 这种脏值会让标题变成空串
     * （上一版判的是 `!chapter.isNullOrBlank()`，换成集合后必须显式再滤一次）。
     */
    fun title(): String {
        if (memorize) return "背题"
        if (isTimedExam) {
            return if (examQuestionCount > 0) "考试 · ${examQuestionCount} 题" else "考试"
        }
        // 错题本/收藏也可以按章节缩小范围：只在真的选了章节时才带上章名，
        // 否则标题会从「错题本」变成「错题本 · 全部章节」这种同义反复。
        val scoped = chapters.filter { it.isNotBlank() }
        val suffix = when {
            scoped.isEmpty() -> ""
            scoped.size == 1 -> " · " + scoped.first()
            else -> " · 已选 " + scoped.size + " 章"
        }
        if (onlyWrong) return "错题本" + suffix
        if (onlyFavorite) return "收藏" + suffix
        if (dueOnly) return "今日待复习" + suffix
        val named = scoped
        return when {
            // 单章时直接用章节名（与从前逐字一致）；多章点不出具体名字，报数量。
            named.size == 1 -> named.first()
            named.isNotEmpty() -> "已选 ${named.size} 章"
            // 考试限题时把题数写进标题：练习页顶部只看得到这个标题，
            // 不写的话用户中途会以为"题库就这么点题"。
            else -> if (examQuestionCount > 0) "${mode.label} · ${examQuestionCount} 题" else mode.label
        }
    }

    /**
     * 编码成一个字符串（进 `rememberSaveable` / SharedPreferences）。
     *
     * 字段分隔用 `\u001E`、列表元素用 `\u001F`：都是 ASCII 控制字符，中文章节名里
     * 不可能出现（题库数据里的引号、顿号、全角括号都不冲突）。
     */
    fun encode(): String = listOf(
        bankId.orEmpty(),
        chapters.joinToString(ITEM_SEP.toString()),
        mode.name,
        onlyWrong.toString(),
        onlyFavorite.toString(),
        dueOnly.toString(),
        durationSeconds.toString(),
        memorize.toString(),
        questionLimit.toString(),
        questionIds.joinToString(ITEM_SEP.toString()),
        examQuotas.joinToString(GROUP_SEP.toString()) {
            it.chapter + VALUE_SEP + it.count.coerceAtLeast(0)
        },
        examSeed.toString()
    ).joinToString(FIELD_SEP.toString())

    companion object {
        private const val FIELD_SEP = '\u001E'
        private const val ITEM_SEP = '\u001F'
        private const val GROUP_SEP = '\u001D'
        private const val VALUE_SEP = '\u001C'

        /**
         * 解析 [encode] 的产物；解析失败返回 null。
         *
         * 字段数必须**严格相等**：格式换代后（如还带着已删除的斩题字段的旧串）直接拒收，
         * 宁可让用户重新开练，也不能错位读出一个错误的练习模式。
         */
        /**
         * 字段数：当前 12 个（最后两位是 [examQuotas] 与 [examSeed]）。
         *
         * 同时**兼容 8 个字段的旧串**：那一版没有抽题数量，解出来按"全部题目"处理 ——
         * 否则 App 升级一次，用户手上"继续上次练习"的存档和进程重建用的开练参数会一起失效
         * （都靠这个串活着）；10 字段版带分组 qid。其余字段数拒收：那只能是被改过或被截断的脏数据，
         * 错位读出一个错误的练习模式比让用户重开一轮更糟。
         */
        fun decode(raw: String): PracticeLaunch? {
            if (raw.isBlank()) return null
            val f = raw.split(FIELD_SEP)
            if (f.size != 12 && f.size != 10 && f.size != 9 && f.size != 8) return null
            return PracticeLaunch(
                bankId = f[0].ifBlank { null },
                chapters = if (f[1].isEmpty()) emptyList() else f[1].split(ITEM_SEP),
                mode = runCatching { ReviewMode.valueOf(f[2]) }.getOrDefault(ReviewMode.SEQUENTIAL),
                onlyWrong = f[3].toBooleanStrictOrNull() ?: false,
                onlyFavorite = f[4].toBooleanStrictOrNull() ?: false,
                dueOnly = f[5].toBooleanStrictOrNull() ?: false,
                durationSeconds = f[6].toIntOrNull() ?: 0,
                memorize = f[7].toBooleanStrictOrNull() ?: false,
                // 8 字段的旧串没有这一位 —— 缺省 0（全部题目）。
                questionLimit = (f.getOrNull(8)?.toIntOrNull() ?: 0).coerceAtLeast(0),
                // 10 字段起带分组 qid；9/8 字段旧串缺省空（不按 qid 过滤）。
                questionIds = if (f.size >= 10 && f[9].isNotEmpty()) f[9].split(ITEM_SEP) else emptyList(),
                examQuotas = if (f.size >= 12 && f[10].isNotEmpty()) {
                    f[10].split(GROUP_SEP).mapNotNull { entry ->
                        val splitAt = entry.lastIndexOf(VALUE_SEP)
                        if (splitAt <= 0) return@mapNotNull null
                        val chapter = entry.substring(0, splitAt)
                        val count = entry.substring(splitAt + 1).toIntOrNull()?.coerceAtLeast(0) ?: 0
                        if (chapter.isBlank() || count <= 0) null else ExamQuota(chapter, count)
                    }
                } else {
                    emptyList()
                },
                examSeed = f.getOrNull(11)?.toLongOrNull() ?: 0L
            )
        }
    }
}

/**
 * 「继续上次练习」的本地存档。
 *
 * 进程**被杀**时进度由 `rememberSaveable` 兜住（系统会恢复 saved state）；
 * 但**主动退出**练习页时那条链路会被清掉（退出意味着作废这一轮）。
 * 这里补的是第三种情况：用户退回首页、App 还活着，回来时能接着刷 ——
 * 题库练习是典型的"碎片时间做几题"，每次退出去都从第一题重来非常劝退。
 *
 * 只存"重建会话所需的最小信息 + 作答快照"，题目本身仍由
 * `ReviewDatabase.pickQuestions` 用同一组参数确定性重抽（见 PracticeSession 的说明）。
 */
object PracticeResume {

    private const val PREFS = "review_practice_resume"
    private const val KEY_LAUNCH = "launch"
    private const val KEY_STARTED_AT = "started_at"
    private const val KEY_SEED = "seed"
    private const val KEY_TITLE = "title"
    private const val KEY_INDEX = "index"
    private const val KEY_SNAPSHOT = "snapshot"

    /** 一份可恢复的练习进度。 */
    data class Snapshot(
        val launch: PracticeLaunch,
        val startedAt: Long,
        val seed: Long,
        val title: String,
        val index: Int,
        val answers: String
    )

    fun save(context: android.content.Context, snapshot: Snapshot) {
        // 空快照没有恢复价值（刚进来还没答题就走了）。
        if (snapshot.answers.isBlank()) return
        context.applicationContext.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAUNCH, snapshot.launch.encode())
            .putLong(KEY_STARTED_AT, snapshot.startedAt)
            .putLong(KEY_SEED, snapshot.seed)
            .putString(KEY_TITLE, snapshot.title)
            .putInt(KEY_INDEX, snapshot.index)
            .putString(KEY_SNAPSHOT, snapshot.answers)
            .apply()
    }

    fun load(context: android.content.Context): Snapshot? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_LAUNCH, null) ?: return null
        val launch = PracticeLaunch.decode(raw) ?: return null
        val answers = prefs.getString(KEY_SNAPSHOT, null).orEmpty()
        if (answers.isBlank()) return null
        return Snapshot(
            launch = launch,
            startedAt = prefs.getLong(KEY_STARTED_AT, 0L),
            seed = prefs.getLong(KEY_SEED, 0L),
            title = prefs.getString(KEY_TITLE, null).orEmpty().ifBlank { launch.title() },
            index = prefs.getInt(KEY_INDEX, 0),
            answers = answers
        )
    }

    fun clear(context: android.content.Context) {
        context.applicationContext.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
            .edit().clear().apply()
    }
}
