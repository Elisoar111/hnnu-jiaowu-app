package com.hnnujw.course.schedule

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.hnnujw.course.MainActivity
import com.hnnujw.course.R
import com.hnnujw.course.manager.UserManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.Calendar
import org.json.JSONArray
import org.json.JSONObject

class ScheduleReminderScheduler private constructor(private val context: Context) : Application.ActivityLifecycleCallbacks {
    private val preferences = context.getSharedPreferences("course_reminders", Context.MODE_PRIVATE)
    private val calendars = ScheduleCalendarStore(preferences)
    private val settingsStore = ReminderSettingsStore(preferences)
    private val alarmManager = context.getSystemService(AlarmManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var started = false
    var revision by mutableIntStateOf(0)
        private set

    companion object {
        const val ACTION = "com.hnnujw.course.action.COURSE_REMINDER"
        /**
         * 提醒频道 id。
         *
         * **v2**（2026-11）：旧频道当年是按 IMPORTANCE_DEFAULT 建的，通知只进通知栏、
         * 不弹横幅也不亮屏，用户以为"提醒没来"。Android 的频道重要性**建好就改不了**，
         * 所以只能换一个 id 重建（旧频道留在系统里，用户下次清数据时自然消失）。
         * 新频道用 IMPORTANCE_HIGH：上课提醒本来就该像闹钟一样把人叫住。
         */
        const val CHANNEL = "course_reminders_v2"
        const val EXTRA_REMINDER_ID = "course_reminder_id"
        const val EXTRA_REVISION = "course_reminder_revision"
        const val EXTRA_TRIGGER = "course_reminder_trigger"

        /**
         * 每日自愈闹钟的 action。
         *
         * 国产 ROM 会在熄屏/清理后台时把「不是当务之急」的闹钟连同 PendingIntent 一起丢掉，
         * 而 PendingIntent 被丢掉之后，[ReminderAlarmPort.exists] 仍然会返回 true（系统还记着
         * 这个 Intent 的身份），reconcile 于是认为"闹钟还在"而不重排 —— 链条就此断掉，
         * 用户看到的就是"只有早上第一节响过，后面全没了"。
         * 这条每天 04:10 的自愈闹钟只做一件事：把整套闹钟推倒重排一次。
         */
        const val ACTION_SELF_HEAL = "com.hnnujw.course.action.COURSE_REMINDER_SELF_HEAL"

        /** 上课自动模式闹钟的 action。与课前提醒分开，两者的失败互不影响。 */
        const val ACTION_AUTO_MODE = "com.hnnujw.course.action.COURSE_AUTO_MODE"
        const val ROLE_START = "start"
        const val ROLE_END = "end"

        /** 判断「此刻是否在上课」时向前回看的时长：一节课不可能比这更长。 */
        private const val AUTO_MODE_LOOKBACK = 24L * 60 * 60 * 1000L

        /** 预排自动模式闹钟的前瞻窗口。 */
        private const val AUTO_MODE_HORIZON = 7L * 24 * 60 * 60 * 1000L

        // 迟到宽限与标题口径都在 ReminderTiming.kt：LATE_GRACE_MS / reminderDelivery /
        // reminderTitleSuffix。放在纯函数里，才能被单测钉住「迟到多久算过期、文案怎么写」。

        @Volatile private var instance: ScheduleReminderScheduler? = null
        @JvmStatic fun get(context: Context): ScheduleReminderScheduler = instance ?: synchronized(this) {
            instance ?: ScheduleReminderScheduler(context.applicationContext).also { instance = it }
        }
    }

    // ---- 设备级提醒偏好（总开关 / 提前量 / 上课自动模式） ----

    fun settings(): ReminderSettings = settingsStore.read()

    fun setMasterEnabled(enabled: Boolean) {
        if (!settingsStore.write(settings().copy(masterEnabled = enabled))) return
        revision++
        reconcile()
    }

    /**
     * 改提前量。按课程的 [CourseReminder.leadMinutes] 是逐条存的，但界面上只有这一个全局值，
     * 所以改完要把已存在的记录一起改过去 —— 否则"设置里显示 30 分钟、实际还按 15 分钟响"。
     */
    fun setLeadMinutes(minutes: Int) {
        if (!settingsStore.write(settings().copy(leadMinutes = minutes))) return
        revision++
        reconcile()
    }

    fun setAutoMode(kind: AutoModeKind) {
        if (!settingsStore.write(settings().copy(autoMode = kind))) return
        revision++
        reconcile()
    }

    /** 勿扰权限（`ACCESS_NOTIFICATION_POLICY`）。没有它 `setInterruptionFilter` 是静默无效的。 */
    fun hasDndAccess(): Boolean =
        context.getSystemService(NotificationManager::class.java)?.isNotificationPolicyAccessGranted == true

    /** 提前量归一：把历史遗留的、与全局值不一致的记录拉齐。 */
    private fun alignLeadMinutes(records: List<CourseReminder>, lead: Int): List<CourseReminder> =
        if (records.all { it.leadMinutes == lead }) records
        else records.map { if (it.leadMinutes == lead) it else it.copy(leadMinutes = lead, revision = it.revision + 1) }

    fun start(application: Application) {
        if (started) return
        started = true
        // Application is created before an alarm Receiver. Restore the account before any
        // reconciliation; the default, uninitialized session would cancel every alarm.
        UserManager.getInstance().init(application)
        application.registerActivityLifecycleCallbacks(this)
        scope.launch {
            UserManager.getInstance().sessionState.state.map { it.token.accountStorageKey to it.expired }
                .distinctUntilChanged().collect { reconcile() }
        }
    }

    private fun activeAccount(): String = UserManager.getInstance().let {
        if (it.isLoggedIn && !it.isDemoMode) it.currentAccountStorageKey else ""
    }

    private fun records() = ReminderJson.decode(preferences.getString("records", null))
    private fun save(records: List<CourseReminder>) {
        preferences.edit().putString("records", ReminderJson.encode(records)).apply()
        revision++
    }

    fun find(key: CourseReminderKey): CourseReminder? = records().firstOrNull { it.key == key }
    fun encodeUndo(records: List<CourseReminder>) = ReminderJson.encode(records)
    fun restoreUndo(value: String) {
        val restore = ReminderJson.decode(value)
        val ids = restore.map { it.key.storageId }.toSet()
        save(records().filter { it.key.storageId !in ids } + restore.map { it.copy(revision = it.revision + 1) })
        reconcile()
    }

    @Synchronized
    fun setEnabled(key: CourseReminderKey, course: ScheduleCourseRecord, enabled: Boolean) {
        val current = records()
        val old = current.firstOrNull { it.key == key }
        val updated = CourseReminder(key, course, enabled, settings().leadMinutes, (old?.revision ?: 0) + 1)
        save(current.filter { it.key != key } + updated)
        reconcile()
    }

    // —— 学期批量开关（第 15 轮） ——
    //
    // 复用 updateSnapshot 存的那份「全量课表快照」（autoModeCoursesKey），不另造一套存储：
    // 那份快照本来就是「本账号本学期的全部课」，正是批量开关要操作的对象。

    /** 读回本学期的课表快照（term, courses）；从未加载过课表时返回 null。 */
    fun semesterCourses(account: String): Pair<String, List<ScheduleCourseRecord>>? =
        autoModeSnapshot(account)

    /**
     * 按学期一键全开 / 全关。
     *
     * 关键：**只调一次 [reconcile]**。循环里逐门调 `setEnabled` 会每次 save + reconcile，
     * 一次"全部开启"几十门课就是几十轮闹钟重排。
     *
     * 判断全在 [SemesterReminderPlan.planSemesterToggle] 纯函数里，这里只做 IO 与落盘。
     *
     * @return 实际变更的记录条数（0 表示无变化，未落盘）。
     */
    @Synchronized
    fun setAllEnabled(account: String, term: String, courses: List<ScheduleCourseRecord>, enabled: Boolean): Int {
        if (account.isBlank() || term.isBlank() || courses.isEmpty()) return 0
        val old = records()
        val updated = SemesterReminderPlan.planSemesterToggle(
            current = old,
            account = account,
            term = term,
            courses = courses,
            enabled = enabled,
            // 提前量取**设备级全局**值（本项目口径），不是逐条继承老记录 —— 见 SemesterReminderPlan 注释
            leadMinutes = settings().leadMinutes
        )
        if (updated == old) return 0
        save(updated)
        reconcile()
        return updated.size - old.size
    }

    /**
     * 本学期提醒概况：已开启数 / 总数 + 按状态分组。
     *
     * 状态逐门用 [status] 现算（含总开关、权限、周次、时间基的判定），
     * 所以「待授权」「周次待核对」这类分组能真实反映当前可提醒状态。
     */
    @Synchronized
    fun semesterSummary(account: String, term: String, courses: List<ScheduleCourseRecord>): SemesterReminderPlan.SemesterReminderSummary {
        val list = records()
        val byId = list.associateBy { it.key.storageId }
        var enabledCount = 0
        val statuses = LinkedHashMap<String, ReminderAvailability>(courses.size)
        for (course in courses.distinctBy { it.id }) {
            if (course.id.isBlank()) continue
            val key = CourseReminderKey(account, term, course.id)
            val record = byId[key.storageId]
            if (record?.enabled == true) enabledCount++
            statuses[course.id] = status(key).availability
        }
        return SemesterReminderPlan.summarize(account, term, enabledCount, statuses)
    }

    @Synchronized
    fun updateSnapshot(account: String, term: String, courses: List<ScheduleCourseRecord>) {
        if (account.isBlank() || term.isBlank()) return
        // 上课自动模式要的是「全部课程」，而 records() 只装用户点过提醒开关的那几门，
        // 所以课表快照另存一份。调用方传进来的 term 恒为当前学期（课表只展示本学期）。
        saveAutoModeCourses(account, term, courses)
        val byId = courses.associateBy { it.id }
        val old = records()
        val updated = old.mapNotNull { reminder ->
            if (reminder.key.account != account || reminder.key.term != term) reminder else {
                byId[reminder.key.courseId]?.let { course ->
                    if (reminder.course == course) reminder else reminder.copy(course = course, revision = reminder.revision + 1)
                }
            }
        }
        if (updated != old) save(updated)
        reconcile()
    }

    @Synchronized
    fun updateCustomCourse(account: String, course: ScheduleCourseRecord) {
        val old = records()
        val updated = old.map { if (it.key.account == account && it.key.courseId == course.id && it.course != course)
            it.copy(course = course, revision = it.revision + 1) else it }
        if (old != updated) save(updated)
        reconcile()
    }

    @Synchronized
    fun removeCourse(account: String, courseId: String): List<CourseReminder> {
        val old = records()
        val removed = old.filter { it.key.account == account && it.key.courseId == courseId }
        save(old - removed.toSet())
        reconcile()
        return removed
    }

    @Synchronized
    fun clearAccount(account: String) {
        save(records().filter { it.key.account != account })
        val editor = preferences.edit()
        preferences.all.keys.filter { it.startsWith("calendar:$account|") }.forEach { editor.remove(it) }
        editor.remove("legacy-calendar-migrated:$account")
        // 课表快照是按账号存的，清账号时必须一起删 —— 否则换账号后自动模式还会按
        // 上一个账号的课表切勿扰。设备级偏好（总开关/提前量/自动模式开关）不动：
        // 它们管的是系统权限，与账号无关。
        editor.remove(autoModeCoursesKey(account))
        editor.apply()
        reconcile()
    }

    /**
     * 提醒规划用的时间基准。
     *
     * 与 `ScheduleRepository.timeBase` 同一口径：**设置里的节次时间打底、日历里存过的值覆盖**。
     *
     * 为什么要合并：提醒日历里的 `periodStarts/periodEnds` 只有当用户手动进过
     * 「课表设置 → 节次时间」之后才会被写入。只写过第一周日期的账号，存下来的是一条
     * 「有日期、无节次」的半截记录；[CourseReminderPlanner] 取不到 `periodStarts[startPeriod]`
     * 就返回 `NeedsTime`，**一条闹钟都不会排** —— 这就是「课程提醒开了却从不响」的根因。
     *
     * 放在读路径而不是只修写路径，是为了让**已经装机的老用户**在下一次 reconcile
     * 就自动恢复，不必等他们重新点一遍课表设置。
     */
    fun timeBase(account: String, term: String): ScheduleTimeBase? {
        val stored = calendars.read(account, term) ?: return null
        if (stored.periodStarts.isNotEmpty() && stored.periodEnds.isNotEmpty()) return stored
        val periods = com.hnnujw.course.manager.ScheduleSettingsManager.getInstance()
            .apply { init(context) }
            .getPeriodTimes()
        return stored.fillMissingPeriodTimes(
            periods.associate { it.period to it.startTime },
            periods.associate { it.period to it.endTime }
        )
    }

    /**
     * 只读日历里的**原始记录**，不做任何默认值合并。
     *
     * 给「要不要回写日期」这类判断用：如果用 [timeBase] 的合并结果去判断有没有存过，
     * 会把设置里的默认节次时间当成"已有值"一起落盘，等于把默认值固化成用户选择。
     */
    internal fun storedTimeBase(account: String, term: String): ScheduleTimeBase? = calendars.read(account, term)

    fun updateTimeBase(account: String, term: String, value: ScheduleTimeBase) {
        if (!calendars.write(account, term, value)) return
        revision++
        reconcile()
    }

    fun migrateLegacyTimeBase(account: String, currentTerm: String, value: ScheduleTimeBase) {
        if (calendars.migrateLegacy(account, currentTerm, value)) { revision++; reconcile() }
    }

    /**
     * 建立（或校正）提醒频道。
     *
     * 必须**在任何通知发出之前**就建好：频道要在 receive() 里才第一次创建的话，
     * Android 13+ 上第一次提醒可能落在"频道刚建、重要性还没生效"的窗口里，
     * 表现为第一条提醒不弹横幅。impedance 只在 reconcile 时校正一次，之后用户手动
     * 改过的设置不会被覆盖（系统的 createNotificationChannel 对已存在频道只更新
     * 名称/描述，不影响用户选择的重要性）。
     */
    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching {
            val channel = NotificationChannel(
                CHANNEL, "课程提醒", NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "上课前的课程提醒"
                enableVibration(true)
                enableLights(true)
                setShowBadge(true)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun permissions(): ReminderPermissions {
        val notifications = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            (Build.VERSION.SDK_INT < 26 || context.getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE)
        return ReminderPermissions(notifications, Build.VERSION.SDK_INT < 31 || alarmManager.canScheduleExactAlarms())
    }

    fun status(key: CourseReminderKey): ReminderStatus {
        // 总开关关掉时，逐门课程的开关不再有任何效果 —— 直接报 Off。
        // 否则课程详情页会显示「下次提醒：X月X日」，而那个闹钟根本不存在。
        if (!settings().masterEnabled) return ReminderStatus(ReminderAvailability.Off)
        return find(key)?.let {
            CourseReminderPlanner.plan(it, timeBase(key.account, key.term), System.currentTimeMillis(), permissions(), activeAccount())
        } ?: ReminderStatus(ReminderAvailability.Off)
    }

    private fun alarmIntent(key: CourseReminderKey) = Intent(context, CourseReminderReceiver::class.java).apply {
        action = ACTION
        data = Uri.Builder().scheme("course-reminder").authority("alarm").appendPath(key.storageId).build()
    }

    private fun scheduledPlans(): Map<String, PlannedReminder> = runCatching {
        val json = JSONArray(preferences.getString("scheduled", "[]"))
        (0 until json.length()).mapNotNull { index -> runCatching {
            val item = json.getJSONObject(index)
            val plan = PlannedReminder(ReminderJson.reminder(item.getJSONObject("reminder")), item.getLong("trigger"), item.getLong("start"))
            plan.reminder.key.storageId to plan
        }.getOrNull() }.toMap()
    }.getOrDefault(emptyMap())

    private fun savePlans(plans: Map<String, PlannedReminder>) {
        preferences.edit().putString("scheduled", JSONArray().apply {
            plans.values.forEach { plan -> put(JSONObject().apply {
                put("reminder", ReminderJson.reminder(plan.reminder)); put("trigger", plan.triggerAt); put("start", plan.startsAt)
            }) }
        }.toString()).apply()
    }

    private val alarms = object : ReminderAlarmPort {
        override fun scheduled() = scheduledPlans()
        override fun exists(key: CourseReminderKey): Boolean = PendingIntent.getBroadcast(context, 0, alarmIntent(key),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE) != null
        override fun schedule(plan: PlannedReminder) {
            val key = plan.reminder.key
            val intent = alarmIntent(key).putExtra(EXTRA_REMINDER_ID, key.storageId)
                .putExtra(EXTRA_REVISION, plan.reminder.revision).putExtra(EXTRA_TRIGGER, plan.triggerAt)
            val pending = PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            setAlarm(pending, plan.triggerAt)
            savePlans(scheduledPlans() + (key.storageId to plan))
        }
        override fun cancel(key: CourseReminderKey) {
            PendingIntent.getBroadcast(context, 0, alarmIntent(key), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)?.let {
                alarmManager.cancel(it); it.cancel()
            }
            savePlans(scheduledPlans() - key.storageId)
            NotificationManagerCompat.from(context).cancel(key.storageId, 1)
        }
    }

    /**
     * 系统「下一个闹钟」入口。`setAlarmClock` 需要一个 PendingIntent 用来跳到应用，
     * 点它就落到主界面（与提醒通知本身的目的地一致）。
     */
    private fun alarmShowIntent(): PendingIntent = PendingIntent.getActivity(context, 0,
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    /**
     * 排一个上课提醒闹钟：**精确 → 允许空闲时精确 → 允许空闲时近似**，绝不静默不排。
     *
     * ⚠️ 这里**不再**用 `setAlarmClock`（2026-12 修复）。
     *
     * 历史上的两段弯路：
     * 1. 只用 `setExactAndAllowWhileIdle`：它只保证「不早于」，不保证「就是」。Doze、
     *    应用待机分组，以及国产 ROM（ColorOS 等）对后台应用的冻结，会把已经到点的闹钟
     *    压到下一次唤醒才派发 —— 设置 45 分钟提前量，通知却在上课前 15 分钟才弹。
     * 2. 于是每条提醒都改成 `setAlarmClock`：它确实是唯一被系统当「用户级闹钟」对待的
     *    API，不进 Doze 延迟队列。但 MIUI / ColorOS 这类 ROM **只有一个
     *    「下一个闹钟」槽位**（状态栏只显示一个闹钟图标），后设的会把前一条挤掉，
     *    表现为「只有上午第一节课前响一次，后面全没了」。
     *
     * 现在的分工：
     * - 所有提醒都走本函数（精确闹钟级，逐级降级），保证一条都不会被挤掉；
     * - 一轮 reconcile 结束后由 [promoteNearestAlarm] 把**最近的那一条**提升成
     *   `setAlarmClock`，只占用 ROM 唯一那个槽位 —— 用户最在意的那一节课因此不受
     *   Doze/ROM 压制，其余提醒靠精确闹钟按时到点。
     *
     * `SCHEDULE_EXACT_ALARM` 在 Android 14+ 会被系统**回收**，回收后精确 API 会抛
     * SecurityException，所以每一级都要 runCatching 兜住。
     */
    private fun setAlarm(pending: PendingIntent, at: Long) {
        val canExact = Build.VERSION.SDK_INT < 31 || alarmManager.canScheduleExactAlarms()
        if (canExact) {
            val exact = runCatching {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            }.isSuccess
            if (exact) return
        }
        runCatching { alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending) }
    }

    /**
     * 把「最近一条还要响的提醒」提升成闹钟级（`setAlarmClock`）。
     *
     * 必须在一轮 reconcile **排完之后**调用：只有那时计划表里才有全部待响时刻，
     * 才挑得出真正最近的那条。同一个 PendingIntent 再设一次会原地替换，
     * 所以这条提醒从「精确闹钟」升到「闹钟级」不会重复排两个。
     *
     * 全场只此一条，ROM 那个唯一的闹钟槽位就不会互相挤掉 —— 这是"只有第一节课
     * 响"的根因修复。
     */
    private fun promoteNearestAlarm(now: Long = System.currentTimeMillis()) {
        if (Build.VERSION.SDK_INT >= 31 && !alarmManager.canScheduleExactAlarms()) return
        val plan = scheduledPlans().values
            .filter { it.triggerAt > now }
            .minByOrNull { it.triggerAt } ?: return
        val key = plan.reminder.key
        val intent = alarmIntent(key).putExtra(EXTRA_REMINDER_ID, key.storageId)
            .putExtra(EXTRA_REVISION, plan.reminder.revision)
            .putExtra(EXTRA_TRIGGER, plan.triggerAt)
        val pending = PendingIntent.getBroadcast(context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        runCatching { alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(plan.triggerAt, alarmShowIntent()), pending) }
    }

    /** 每日自愈闹钟的 Intent（见 [ACTION_SELF_HEAL]）。 */
    private fun selfHealIntent(): Intent = Intent(context, CourseReminderReceiver::class.java).apply {
        action = ACTION_SELF_HEAL
        data = Uri.Builder().scheme("course-reminder").authority("self-heal").build()
    }

    /**
     * 挂一条「明天凌晨 04:10 把整套闹钟重排一遍」的自愈闹钟。
     *
     * 它不弹任何通知，只用来兜住「PendingIntent 被 ROM 悄悄丢掉、exists() 却仍为真」
     * 这种情况 —— 没有它，一次系统清理之后提醒链条就永久断了，用户得自己打开 App 才恢复。
     * 刻意不用 setAlarmClock：那个唯一的槽位要留给 [promoteNearestAlarm]。
     */
    private fun scheduleSelfHeal(now: Long = System.currentTimeMillis()) {
        val pending = PendingIntent.getBroadcast(context, 0, selfHealIntent(),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val at = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 4)
            set(Calendar.MINUTE, 10)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= now) add(Calendar.DAY_OF_YEAR, 1)
        }.timeInMillis
        val canExact = Build.VERSION.SDK_INT < 31 || alarmManager.canScheduleExactAlarms()
        val ok = runCatching {
            if (canExact) alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            else alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        }.isSuccess
        if (!ok) runCatching { alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending) }
    }

    // ---- 上课自动模式（勿扰 / 静音） ----

    private fun autoModeCoursesKey(account: String) = "auto-courses:$account"

    private fun saveAutoModeCourses(account: String, term: String, courses: List<ScheduleCourseRecord>) {
        preferences.edit().putString(
            autoModeCoursesKey(account),
            JSONObject().apply {
                put("term", term)
                put("courses", JSONArray().apply { courses.forEach { put(ReminderJson.course(it)) } })
            }.toString()
        ).apply()
    }

    private fun autoModeSnapshot(account: String): Pair<String, List<ScheduleCourseRecord>>? = runCatching {
        val raw = preferences.getString(autoModeCoursesKey(account), null) ?: return null
        val root = JSONObject(raw)
        val array = root.optJSONArray("courses") ?: JSONArray()
        val courses = (0 until array.length())
            .mapNotNull { runCatching { ReminderJson.course(array.getJSONObject(it)) }.getOrNull() }
        root.optString("term") to courses
    }.getOrNull()

    private fun autoModeIntent(role: String) = Intent(context, AutoModeReceiver::class.java).apply {
        action = ACTION_AUTO_MODE
        data = Uri.Builder().scheme("course-auto-mode").authority("alarm").appendPath(role).build()
    }

    private fun autoModePending(role: String, create: Boolean): PendingIntent? = PendingIntent.getBroadcast(
        context, 0, autoModeIntent(role),
        (if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE) or PendingIntent.FLAG_IMMUTABLE
    )

    private fun autoModeAlarmKey(role: String) = if (role == ROLE_START) "auto.start-at" else "auto.end-at"

    /**
     * 排一个自动模式闹钟。
     *
     * 已经排在同一时刻就跳过 —— [reconcile] 每次 Activity resume 都会跑，
     * 每次 cancel + setExact 只会白白唤醒系统。
     */
    private fun scheduleAutoModeAlarm(role: String, at: Long) {
        val key = autoModeAlarmKey(role)
        if (preferences.getLong(key, Long.MIN_VALUE) == at && autoModePending(role, create = false) != null) return
        val pending = autoModePending(role, create = true) ?: return
        // 自动模式也是「到点就该发生」的事，但没有提醒那么要紧：不占状态栏的闹钟图标，
        // 有精确权限就走精确，没有就退化（别像以前那样 runCatching 吞掉后当它排好了）。
        if (Build.VERSION.SDK_INT < 31 || alarmManager.canScheduleExactAlarms()) {
            runCatching { alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending) }
        } else {
            runCatching { alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending) }
        }
        preferences.edit().putLong(key, at).apply()
    }

    private fun clearAutoModeAlarm(role: String) {
        autoModePending(role, create = false)?.let { alarmManager.cancel(it); it.cancel() }
        preferences.edit().remove(autoModeAlarmKey(role)).apply()
    }

    /** 真正动系统设置的地方。调用前必须已确认勿扰权限在手。 */
    private fun applyAutoMode(kind: AutoModeKind, runtime: AutoModeRuntime): AutoModeRuntime {
        val target = kind.interruptionFilter ?: return runtime
        val manager = context.getSystemService(NotificationManager::class.java) ?: return runtime
        // 只在「我们还没接管」时记下系统档位；否则会把我们自己刚设的那一档当成原样存下来，
        // 之后还原就等于什么都没做。
        val previous = if (runtime.applied == null) manager.currentInterruptionFilter else runtime.previousInterruptionFilter
        manager.setInterruptionFilter(target)
        return AutoModeRuntime(kind, previous)
    }

    /**
     * 还原成我们动之前的那一档，返回是否已还原。
     *
     * 只有**真的还原成功**才清空运行态：权限被撤销时 `setInterruptionFilter` 会抛
     * SecurityException，此时若照样清空，还原目标就永久丢了，手机再也回不到原样。
     * 留着运行态，下一次 reconcile 还会再试一次。
     */
    // 这里的 target 是此前从系统 currentInterruptionFilter 原样捕获的档位（或 UNKNOWN 哨兵），
    // 本就属于合法的 INTERRUPTION_FILTER_* 集合；lint 追不动「持久化 Int」的来源，故显式豁免。
    // （androidx.annotation 不在本项目依赖里，用 Kotlin 自己的 @Suppress —— lint 同样认。）
    @Suppress("WrongConstant")
    private fun restoreAutoMode(runtime: AutoModeRuntime): Boolean {
        val done = runCatching {
            val target = runtime.previousInterruptionFilter
            // 哨兵 = 当初就没读到系统档位，没有可还原的目标，视为完成。
            if (target == AutoModeRuntime.UNKNOWN) true
            else {
                val manager = context.getSystemService(NotificationManager::class.java)
                if (manager == null) false else {
                    manager.setInterruptionFilter(target)
                    true
                }
            }
        }.getOrDefault(false)
        if (done) settingsStore.writeRuntime(AutoModeRuntime())
        return done
    }

    /**
     * 让系统状态与「此刻该不该静音」对齐，并排好下一次上/下课闹钟。
     *
     * 每次 [reconcile] 都会跑，所以「切了勿扰却没还原」最多持续到下一次进 App 或开机。
     */
    @Synchronized
    private fun reconcileAutoMode(settings: ReminderSettings) {
        val now = System.currentTimeMillis()
        val snapshot = autoModeSnapshot(activeAccount())
        val windows = if (snapshot == null) emptyList() else courseWindows(
            snapshot.second, timeBase(activeAccount(), snapshot.first),
            now - AUTO_MODE_LOOKBACK, now + AUTO_MODE_HORIZON
        )
        val inClass = windows.any { now >= it.startsAt && now < it.endsAt }
        val runtime = settingsStore.readRuntime()
        // 总开关关闭 = 应用不做任何自动行为，上课自动模式一并停掉（设置页的提示也是这么写的）。
        // 否则"关掉课程提醒"之后手机还会在课上自己切勿扰，那是很意外的事。
        val kind = if (settings.masterEnabled) settings.autoMode else AutoModeKind.Off
        // 没有勿扰权限时绝不施加 —— 施加了就还原不了，手机只会一直停在勿扰。
        val granted = hasDndAccess()
        when (val action = decideAutoMode(kind, runtime.applied, inClass)) {
            AutoModeAction.None -> Unit
            is AutoModeAction.Apply -> if (granted) settingsStore.writeRuntime(applyAutoMode(action.kind, runtime))
            // 还原不看权限：即使权限刚被撤销也要试，成功了才算数（见 restoreAutoMode）。
            AutoModeAction.Restore -> restoreAutoMode(runtime)
        }
        if (kind == AutoModeKind.Off || !granted) {
            clearAutoModeAlarm(ROLE_START)
            clearAutoModeAlarm(ROLE_END)
        } else {
            windows.firstOrNull { it.startsAt > now }?.let { scheduleAutoModeAlarm(ROLE_START, it.startsAt) }
                ?: clearAutoModeAlarm(ROLE_START)
            windows.firstOrNull { it.endsAt > now }?.let { scheduleAutoModeAlarm(ROLE_END, it.endsAt) }
                ?: clearAutoModeAlarm(ROLE_END)
        }
    }

    @Synchronized
    fun reconcile(resetAlarms: Boolean = false) {
        if (resetAlarms) {
            // 开机 / 改时间 / 升级后只重建闹钟本身。不要走 alarms.cancel：它会顺手把
            // 通知栏里刚弹出的提醒一起撤掉，用户就会觉得「提醒没来」。
            scheduledPlans().values.forEach { plan ->
                PendingIntent.getBroadcast(context, 0, alarmIntent(plan.reminder.key),
                    PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)?.let { alarmManager.cancel(it); it.cancel() }
            }
            savePlans(emptyMap())
        }
        val settings = settings()
        val stored = records()
        // 提前量是全局设置、却逐条存在课程记录里。历史记录可能还是旧值，这里拉齐，
        // 否则会出现「设置里写 30 分钟、实际按 15 分钟响」。
        val aligned = alignLeadMinutes(stored, settings.leadMinutes)
        if (aligned != stored) save(aligned)
        val permission = permissions()
        // 先确保频道存在：通知权限判定里会读这个频道的 importance（见 permissions()），
        // 频道不存在时那一项判定等于"没被关掉"，但真正发通知时又依赖它存在。
        ensureChannel()
        try {
            // 总开关关掉 = 一条提醒都不该排。传空列表让 reconcileCourseReminders 把已排的
            // 全撤掉，比在 plan 里再加一个分支更不容易漏。
            val account = activeAccount()
            // 🔴 登录态为空（会话过期、或进程刚起还没恢复登录）时**不能**按"无账号"重排：
            // 规划器会把每条记录都判成 InactiveAccount，reconcileCourseReminders 随之把
            // 已经排好、还没响的闹钟全部撤掉 —— 用户看到的就是"提醒开着却再也不响"，
            // 而且他自己不做任何操作也可能触发（会话过期是后台发生的）。
            // 总开关关掉时仍然要清空，那是用户的明确意图。
            if (settings.masterEnabled && account.isBlank()) {
                reconcileAutoMode(settings)
                revision++
                return
            }
            val active = if (settings.masterEnabled) aligned else emptyList()
            // timeBase() 会去读「课表设置」里的节次表并合并，每次调用都要解析一次 JSON。
            // reconcile 对每条提醒都会问一次，这里按 (account, term) 记忆，一轮只算一遍。
            val bases = HashMap<String, ScheduleTimeBase?>()
            reconcileCourseReminders(active, account, { key ->
                bases.getOrPut(key.account + '\u001f' + key.term) { timeBase(key.account, key.term) }
            }, permission, System.currentTimeMillis(), alarms)
        } catch (_: SecurityException) {
            scheduledPlans().values.forEach { alarms.cancel(it.reminder.key) }
        }
        // 顺序不能反：先把计划表排完写盘，才挑得出"最近的那一条"来占用闹钟槽位；
        // 自愈闹钟放在最后，保证它每次重排都会重新挂上（挂不上就每天丢一次）。
        promoteNearestAlarm()
        scheduleSelfHeal()
        reconcileAutoMode(settings)
        revision++
    }

    @Synchronized
    fun receive(id: String, expectedRevision: Long, expectedTrigger: Long) {
        // 每一个"这条广播用不上"的分支都要先把闹钟链重排一遍再退出。
        // 以前这些分支直接 return：这一次既没响，后续几周也不会再排，
        // 直到用户恰好打开一次 App 才恢复 —— 表现就是「提醒有时响、有时不响」。
        val plan = scheduledPlans()[id]
        val record = records().firstOrNull { it.key.storageId == id }
        if (plan == null || record == null) {
            reconcile(); return
        }
        if (record.revision != expectedRevision || plan.triggerAt != expectedTrigger) {
            // 排闹钟之后记录或计划被改过：这条广播对应的是旧计划，作废并重排。
            reconcile(); return
        }
        // 用**计划自己的账号**校验，而不是当前登录账号：闹钟可能是开机后进程刚启动时
        // 送达的，那时登录态还没恢复；也可能用户是 demo 模式。用 live 账号校验会把这条
        // 已经到点的提醒判成"不是当前账号的"，于是静默丢弃 —— 正是"有时响有时不响"。
        if (!isCurrentReminderOccurrence(plan, record, timeBase(record.key.account, record.key.term), permissions(), record.key.account)) {
            reconcile(); return
        }
        val now = System.currentTimeMillis()
        if (now < plan.triggerAt) {
            // 系统提前送达（时间被往回拨等）：这条计划还没到点，保留它并重排闹钟。
            reconcile(); return
        }
        // An old broadcast must never replace or advance a newer pending occurrence.
        savePlans(scheduledPlans() - id)
        // 迟到也发，但要有下限：课已经上完、或迟到超过 LATE_GRACE_MS 就不再打扰
        // （判断与宽限窗口都在 ReminderTiming.kt，与通知标题用的是同一套时间口径）。
        if (reminderDelivery(now, plan.startsAt, endOfOccurrence(record, plan.startsAt)) == ReminderDelivery.Stale) {
            reconcile(); return
        }
        run {
            val manager = context.getSystemService(NotificationManager::class.java)
            // 频道在 reconcile 里已经建好（见 ensureChannel），这里只兜底。
            if (Build.VERSION.SDK_INT >= 26) ensureChannel()
            val open = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                data = Uri.Builder().scheme("course-reminder").authority("open").appendPath(id).build()
                putExtra(EXTRA_REMINDER_ID, id)
            }
            val content = PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val notification = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_course_reminder)
                // 标题按真实时间说话：提前量被系统延迟吃掉时，写的是「已经开始 N 分钟」，
                // 而不是一律「即将上课」—— 后者在 08:20 送达时会变成一句假话。
                .setContentTitle("${record.course.name} · " + reminderTitleSuffix(now, plan.startsAt))
                .setContentText(listOf(record.course.location, "第 ${record.course.startPeriod}-${record.course.endPeriod} 节").filter { it.isNotBlank() }.joinToString(" · "))
                .setContentIntent(content).setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_REMINDER).build()
            // 这里**刻意**保持空 catch，与其它几处不同 —— 原因：
            // 上面已经把这条计划从 pending 里消费掉了，此刻抛出去既不能
            // 让它重新排队，也没人接（广播接收器里没有能提示用户的界面）。
            // 能发生的只有 SecurityException（个别 ROM 在通知权限刚被撤销时会抛），
            // 而对应的处置是"这条提醒不显示"，不是崩溃 —— 记一行日志就够。
            try {
                // 先把同一门课上一次（上周）还没被划掉的通知清掉，再发新的。
                // 以前这里带 `setOnlyAlertOnce(true)`：只要上周那条通知还躺在通知栏里，
                // 本周的更新就是**静默替换**——不响、不亮屏、也没有横幅，用户只会觉得
                // "这次提醒没来"。同一个 tag+id 直接覆盖发，才会正常提示音。
                NotificationManagerCompat.from(context).cancel(id, 1)
                NotificationManagerCompat.from(context).notify(id, 1, notification)
            } catch (e: SecurityException) {
                android.util.Log.w("ScheduleReminder", "课程提醒通知未能发出（权限被撤销？）: " + e.message)
            }
        }
        reconcile()
    }

    /**
     * 这次课的下课时刻（用于判断「课是否已经上完」）。
     *
     * 只借用本次课次的日期，时分取自该课「结束节」的结束时间；节次时间缺失时返回 null，
     * 那样就只按迟到窗口判断，不会凭空造一个下课时间。
     */
    private fun endOfOccurrence(record: CourseReminder, startsAt: Long): Long? {
        val end = parseClock(timeBase(record.key.account, record.key.term)?.periodEnds?.get(record.course.endPeriod))
            ?: return null
        return Calendar.getInstance().apply {
            timeInMillis = startsAt
            set(Calendar.HOUR_OF_DAY, end.first)
            set(Calendar.MINUTE, end.second)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun findById(id: String): CourseReminder? = records().firstOrNull { it.key.storageId == id && it.key.account == activeAccount() }
    override fun onActivityResumed(activity: Activity) { reconcile() }
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
