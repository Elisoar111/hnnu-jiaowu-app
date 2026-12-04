package com.hnnujw.course.manager

import android.content.Context
import com.hnnujw.course.ui.screen.ExamItemUi
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * 考试列表里的一条展示项。
 *
 * 教务返回的考试没有主键（[ExamItemUi] 只有六个纯文本字段），所以这里另加一层身份：
 * - [baseKey] 非空：这条记录的「来源」是教务考试里字段指纹相同的那一条，用它来认领/覆盖；
 * - [baseKey] 为空：[manual] 为 true，表示用户自己新增的考试（教务里没有这条）。
 *
 * [id] 只用于本地持久化与删除定位，和教务无关。
 */
data class ExamEntry(
    val id: String,
    val baseKey: String,
    val exam: ExamItemUi,
    val manual: Boolean
)

/**
 * 用户手动添加 / 修改过的考试。
 *
 * 为什么要单独存：教务的考试安排是只读的整表覆盖（每次刷新拿到的都是全新列表），
 * 如果直接把改动混进缓存，下次同步就全被冲掉。这里按「账号 + 字段指纹」记一份
 * 覆盖表，展示时再和教务数据合并，于是：
 * - 教务刷新不会丢用户手改的信息；
 * - 用户新增的考试永远出现在列表里，离线也在；
 * - 教务那边改了某场考试的时间，这条覆盖就因为指纹对不上而自动失效（不会串台）。
 */
object ManualExamStore {

    private const val PREF_NAME = "manual_exams"
    private const val KEY_PREFIX = "exams_"

    /** 当前登录账号的存储键；演示模式或未登录时退化为 "local"。 */
    fun currentAccountKey(): String = runCatching {
        UserManager.getInstance().let { user ->
            if (user.isLoggedIn) user.currentAccountStorageKey.orEmpty() else ""
        }
    }.getOrDefault("").ifBlank { "local" }

    /**
     * 教务考试的字段指纹。
     *
     * 编辑时必须拿「教务返回的原始那一份」算指纹并一直沿用，不能用用户改过的值重算：
     * 一旦重算，下一次合并就找不到它原本要覆盖的那条教务考试了。
     */
    fun fingerprint(exam: ExamItemUi): String = listOf(
        exam.courseName, exam.examTime, exam.location,
        exam.seatNumber, exam.examName, exam.teacher
    ).joinToString("\u001f") { it.trim() }

    /** 新建一条空的本地考试（用于「添加考试」弹窗的初值）。 */
    fun newEntry(): ExamEntry = ExamEntry(
        id = UUID.randomUUID().toString(),
        baseKey = "",
        exam = ExamItemUi(
            courseName = "",
            examTime = "",
            location = "",
            seatNumber = "",
            examName = "",
            teacher = ""
        ),
        manual = true
    )

    fun load(context: Context, accountKey: String): List<ExamEntry> {
        val raw = prefs(context).getString(KEY_PREFIX + accountKey.ifBlank { "local" }, null) ?: return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val result = ArrayList<ExamEntry>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val exam = ExamItemUi(
                courseName = item.optString("courseName"),
                examTime = item.optString("examTime"),
                location = item.optString("location"),
                seatNumber = item.optString("seatNumber"),
                examName = item.optString("examName"),
                teacher = item.optString("teacher")
            )
            val baseKey = item.optString("baseKey")
            result += ExamEntry(
                id = item.optString("id").ifBlank { UUID.randomUUID().toString() },
                baseKey = baseKey,
                exam = exam,
                manual = baseKey.isBlank()
            )
        }
        return result
    }

    fun save(context: Context, accountKey: String, entries: List<ExamEntry>) {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("baseKey", entry.baseKey)
                    put("courseName", entry.exam.courseName)
                    put("examTime", entry.exam.examTime)
                    put("location", entry.exam.location)
                    put("seatNumber", entry.exam.seatNumber)
                    put("examName", entry.exam.examName)
                    put("teacher", entry.exam.teacher)
                }
            )
        }
        prefs(context).edit().putString(KEY_PREFIX + accountKey.ifBlank { "local" }, array.toString()).apply()
    }

    /** 写入（同 id 覆盖，否则追加），返回新的完整列表。 */
    fun upsert(context: Context, accountKey: String, entry: ExamEntry): List<ExamEntry> {
        val current = load(context, accountKey)
        val next = if (current.any { it.id == entry.id }) {
            current.map { if (it.id == entry.id) entry else it }
        } else {
            current + entry
        }
        save(context, accountKey, next)
        return next
    }

    fun remove(context: Context, accountKey: String, id: String): List<ExamEntry> {
        val next = load(context, accountKey).filterNot { it.id == id }
        save(context, accountKey, next)
        return next
    }

    /**
     * 把本地改动合并进教务列表：
     * 指纹相同的用本地覆盖（别的仍按教务顺序），本地新增的接在最后。
     */
    fun merge(remote: List<ExamItemUi>, stored: List<ExamEntry>): List<ExamEntry> {
        val overrides = stored.filter { it.baseKey.isNotBlank() }.associateBy { it.baseKey }
        val merged = remote.map { exam ->
            val key = fingerprint(exam)
            val override = overrides[key]
            if (override != null) {
                // baseKey 仍是「教务原始指纹」，编辑弹窗再点开还能继续覆盖同一条。
                ExamEntry(id = override.id, baseKey = key, exam = override.exam, manual = false)
            } else {
                ExamEntry(id = "remote:" + key, baseKey = key, exam = exam, manual = false)
            }
        }
        val added = stored.filter { it.baseKey.isBlank() }
        return merged + added
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
}
