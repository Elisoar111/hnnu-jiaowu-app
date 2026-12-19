package com.hnnujw.course.review

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.util.Log
import org.json.JSONArray
import java.util.UUID

/**
 * 复习模块的本地库。用 Android 原生 SQLite（项目未引入 Room，不为一个模块加 KSP）。
 *
 * 表结构照 D:\zhiyu 的 database.dart 迁移而来（表名与列名保持一致，方便对照迁移）：
 *  - banks        导入的题库（新增：那边是单库文件，这里做成多库共存）
 *  - questions    题目，bank_id + qid 为联合主键（不同题库可以有同 id 的题）
 *  - records      每题的对错次数
 *  - wrong_book   错题本（含掌握标记与连对次数）
 *  - favorites    收藏
 *  - meta         杂项键值
 *
 * 🔴 `daily_stats`（每日答题量）已随统计页一起下线（2026-10 用户要求删除统计）。
 * 表**不再创建、不再写入**：它当时只有统计页一个读方，留着就是"只写不读"的黑洞。
 * 老安装里那张表会作为空壳残留（里面还有历史数据），不影响任何功能；
 * 想彻底清掉可以卸载重装，或等一次数据库重建。
 *
 * 🔴 `slashed`（斩题本）已随斩题功能一起删除（2026-10 用户决定彻底清理）：
 * 斩题的 UI 入口此前已经移除，留着表和过滤只会让"以前斩过的题永远抽不出来"
 * 且无入口找回。v5 迁移直接 DROP 这张表 —— 历史被斩的题全部放回练习。
 *
 * 隐私：题干内容不进日志，只记 id 和条数。
 */
class ReviewDatabase private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, DB_NAME, null, DB_VERSION) {

    // 表结构与迁移已拆到 ReviewSchema.kt（见那里的说明）。这两个 override 只做转发，
    // 让 SQLiteOpenHelper 的生命周期仍挂在本类上。
    override fun onCreate(db: SQLiteDatabase) = createSchema(db)

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) =
        upgradeSchema(db, oldVersion, newVersion)

    // —— 题库

    /**
     * 导入一个题库，返回 bankId。已存在同名同数量的题库时直接复用，避免重复导入堆库。
     *
     * @param selected 是否**同时从题库仓库取出来**（即出现在首页「我的题库」里）。
     *   默认 true —— 用户主动导入/创建一个库，意图就是要用它，导完什么都不显示
     *   反而像失败。内置题库的自动导入走 `selected = false`（见 [BundledBanks]）。
     */
    fun importBank(
        name: String,
        questions: List<ReviewQuestion>,
        selected: Boolean = true
    ): String {
        val db = writableDatabase
        val now = System.currentTimeMillis()
        val existing = db.query(
            "banks", arrayOf("id"), "name = ?", arrayOf(name), null, null, null
        ).use { if (it.moveToFirst()) it.getString(0) else null }
        val bankId = existing ?: UUID.randomUUID().toString().replace("-", "").take(16)
        db.beginTransaction()
        try {
            if (existing == null) {
                db.insertWithOnConflict(
                    "banks", null,
                    ContentValues().apply {
                        put("id", bankId)
                        put("name", name)
                        put("question_count", questions.size)
                        put("created_at", now)
                        put("selected", if (selected) 1 else 0)
                        // 新取出的库排到末尾（sort_order 取当前最大值 + 1）。
                        put("sort_order", if (selected) nextSortOrder(db) else 0)
                    },
                    SQLiteDatabase.CONFLICT_REPLACE
                )
            }
            // 同名库重导：先清掉旧题（records/wrong_book/favorites 里的旧行一并清，
            // 留着就变成指向不存在题目的孤儿行）。
            if (existing != null) {
                listOf("questions", "records", "wrong_book", "favorites").forEach { t ->
                    db.delete(t, "bank_id = ?", arrayOf(bankId))
                }
                db.update(
                    "banks", ContentValues().apply { put("question_count", questions.size) },
                    "id = ?", arrayOf(bankId)
                )
            }
            questions.forEach { q -> insertQuestion(db, bankId, q, now) }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        Log.i(TAG, "importBank: name=$name bankId=$bankId count=${questions.size}")
        return bankId
    }

    private fun insertQuestion(db: SQLiteDatabase, bankId: String, q: ReviewQuestion, now: Long) {
        db.insertWithOnConflict(
            "questions", null,
            ContentValues().apply {
                put("bank_id", bankId)
                put("qid", q.id)
                put("type", q.type)
                put("stem", q.stem)
                put("options", JSONArray(q.options).toString())
                put("answer", q.answer)
                put("chapter", q.chapter)
                put("explanation", q.explanation)
                put("source", q.source)
                put("tags", JSONArray(q.tags).toString())
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    /**
     * 是否已存在同名题库。
     *
     * 给「内置题库自动导入」做前置检查用：[importBank] 对同名库是**覆盖语义**
     * （会连带 records / wrong_book / favorites 一起删），所以自动导入前必须先问一句，
     * 否则用户答题途中的一次自动补库就能把记录清空。
     */
    fun bankExists(name: String): Boolean =
        readableDatabase.rawQuery(
            "SELECT 1 FROM banks WHERE name = ? LIMIT 1", arrayOf(name)
        ).use { it.moveToFirst() }

    /**
     * 原地修补已导入题库的题目内容：只补齐空解析，并按 [answerFixes]（qid → 原答案 to 新答案）
     * 订正已知错误答案。答案订正额外比对题干，避免误改用户自己编辑过的题。
     *
     * 不删除任何题，不改 records / wrong_book / favorites。
     */
    fun patchImportedQuestionContent(
        bankName: String,
        questions: List<ReviewQuestion>,
        answerFixes: Map<String, Pair<String, String>> = emptyMap()
    ) {
        val db = writableDatabase
        val bankId = db.query(
            "banks", arrayOf("id"), "name = ?", arrayOf(bankName), null, null, null
        ).use { if (it.moveToFirst()) it.getString(0) else null } ?: return
        db.beginTransaction()
        try {
            questions.forEach { q ->
                if (q.explanation.isNotBlank()) {
                    db.update(
                        "questions",
                        ContentValues().apply { put("explanation", q.explanation) },
                        "bank_id = ? AND qid = ? AND (explanation IS NULL OR TRIM(explanation) = '')",
                        arrayOf(bankId, q.id)
                    )
                }
                val fix = answerFixes[q.id]
                if (fix != null) {
                    db.update(
                        "questions",
                        ContentValues().apply { put("answer", fix.second) },
                        "bank_id = ? AND qid = ? AND answer = ? AND stem = ?",
                        arrayOf(bankId, q.id, fix.first, q.stem)
                    )
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * 内置题库改名的存量迁移（2026-10 两个内置库启用正式课名，对照表在 [BundledBanks.RENAMED_BANKS]）。
     *
     * 老设备已按旧名导入的库不会因改名被重复导入（自动导入门槛是「一个库都没有」），
     * 但库名会一直停留在旧名 —— 首次取库时在这里一次性改过来。幂等：
     *  - 旧名不存在 → 跳过；
     *  - 新名已被用户自建的库占用 → [renameBank] 的排己查重挡下，跳过，不硬改。
     */
    fun migrateBundledBankNames() {
        BundledBanks.RENAMED_BANKS.forEach { (oldName, newName) ->
            val bankId = readableDatabase.rawQuery(
                "SELECT id FROM banks WHERE name = ? LIMIT 1", arrayOf(oldName)
            ).use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: return@forEach
            renameBank(bankId, newName)
        }
    }

    data class BankSummary(
        val id: String,
        val name: String,
        val questionCount: Int,
        val createdAt: Long,
        /** 错题本里还没掌握的题数。 */
        val pendingWrong: Int,
        /** 是否已从题库仓库取出（= 出现在首页「我的题库」里）。 */
        val selected: Boolean = false,
        /** 取出后的排序权重，越小越靠前。未取出时为 0（无意义）。 */
        val sortOrder: Int = 0
    )

    /**
     * 列出**全部**题库（含未取出的），已取出的排在前面且按 [BankSummary.sortOrder] 升序。
     *
     * 首页用它一次拿全，再在内存里切成「我的题库 / 仓库」两段 —— 题库数量是十几的量级，
     * 多查一次不如一次拿全。ORDER BY 里带上 `created_at DESC` 作兜底：
     * sort_order 全为 0（未取出的行）时仍有稳定顺序。
     */
    fun listBanks(): List<BankSummary> = readableDatabase.rawQuery(
        "SELECT b.id, b.name, b.question_count, b.created_at, " +
            "(SELECT COUNT(*) FROM wrong_book w WHERE w.bank_id = b.id AND w.mastered = 0) AS pending, " +
            "b.selected, b.sort_order " +
            "FROM banks b ORDER BY b.selected DESC, b.sort_order ASC, b.created_at DESC", null
    ).use { c ->
        val out = ArrayList<BankSummary>()
        while (c.moveToNext()) {
            out.add(
                BankSummary(
                    id = c.getString(0),
                    name = c.getString(1),
                    questionCount = c.getInt(2),
                    createdAt = c.getLong(3),
                    pendingWrong = c.getInt(4),
                    selected = c.getInt(5) != 0,
                    sortOrder = c.getInt(6)
                )
            )
        }
        out
    }

    /** 只取一个题库的名字（不存在时返回空串）。详情页/编辑页只需要个标题，犯不着跑 [listBanks] 全表。 */
    fun bankName(bankId: String): String =
        readableDatabase.rawQuery("SELECT name FROM banks WHERE id = ?", arrayOf(bankId)).use { c ->
            if (c.moveToFirst()) c.getString(0) else ""
        }

    // —— 题库仓库：取出 / 移出 / 排序 ——

    /** 下一个可用的排序权重（当前最大值 + 1）。 */
    private fun nextSortOrder(db: SQLiteDatabase): Int =
        db.rawQuery("SELECT COALESCE(MAX(sort_order), 0) + 1 FROM banks WHERE selected = 1", null)
            .use { c -> if (c.moveToFirst()) c.getInt(0) else 1 }

    /**
     * 从仓库取出一个题库（[selected] = true）或移出回仓库（false）。
     *
     * **只改显示状态，绝不删数据** —— 题目、答题记录、错题本、收藏全都原样留着，
     * 所以"移出"是可逆的。取出时排到末尾，符合"刚拿出来的东西放在最后"的直觉。
     */
    fun setBankSelected(bankId: String, selected: Boolean) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("selected", if (selected) 1 else 0)
            // 取出时排到末尾，符合"刚拿出来的东西放在最后"的直觉。
            if (selected) put("sort_order", nextSortOrder(db))
        }
        db.update("banks", values, "id = ?", arrayOf(bankId))
    }

    /**
     * 在「我的题库」里把某个题库上移/下移一位（[delta] = -1 / +1）。
     *
     * 用**相邻两条互换 sort_order** 而不是重排整张表：重排要写 N 行，互换只写 2 行，
     * 且不会因为并发改动而整体错位。
     */
    fun moveBank(bankId: String, delta: Int) {
        if (delta == 0) return
        val ordered = listBanks().filter { it.selected }
        val from = ordered.indexOfFirst { it.id == bankId }
        if (from < 0) return
        val to = (from + delta).coerceIn(0, ordered.lastIndex)
        if (to == from) return
        swapSortOrder(ordered[from].id, ordered[to].id)
    }

    /**
     * 按给定顺序重写「我的题库」的排序（拖拽结束后调用）。
     *
     * 传进来的 id 里不含的题库不动；不在「我的题库」里的 id 会被 `selected = 1` 条件挡掉。
     */
    fun reorderSelectedBanks(orderedIds: List<String>) {
        if (orderedIds.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            orderedIds.forEachIndexed { index, id ->
                db.update(
                    "banks", ContentValues().apply { put("sort_order", index) },
                    "id = ? AND selected = 1", arrayOf(id)
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * 互换两条题库的 sort_order。
     *
     * 两者的 sort_order 相同（迁移前的老数据、或都还是 0）时互换等于没动，
     * 此时退化成「按当前顺序重排一遍」，至少让这次点击有可见效果。
     */
    private fun swapSortOrder(firstId: String, secondId: String) {
        val db = writableDatabase
        val all = listBanks()
        val first = all.firstOrNull { it.id == firstId } ?: return
        val second = all.firstOrNull { it.id == secondId } ?: return
        if (first.sortOrder == second.sortOrder) {
            val ordered = all.filter { it.selected }.map { it.id }.toMutableList()
            val i = ordered.indexOf(firstId)
            val j = ordered.indexOf(secondId)
            if (i >= 0 && j >= 0) {
                ordered[i] = secondId
                ordered[j] = firstId
                reorderSelectedBanks(ordered)
            }
            return
        }
        db.beginTransaction()
        try {
            db.update(
                "banks", ContentValues().apply { put("sort_order", second.sortOrder) },
                "id = ?", arrayOf(firstId)
            )
            db.update(
                "banks", ContentValues().apply { put("sort_order", first.sortOrder) },
                "id = ?", arrayOf(secondId)
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** 删除题库连带它的题目与全部答题记录。 */
    fun deleteBank(bankId: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            listOf("questions", "records", "wrong_book", "favorites").forEach { t ->
                db.delete(t, "bank_id = ?", arrayOf(bankId))
            }
            db.delete("banks", "id = ?", arrayOf(bankId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // —— 题库管理：重命名 / 逐题编辑 / 批量删题 ——

    /**
     * 重命名题库。重名或不存在返回 false，成功返回 true。
     *
     * **只动 banks.name**：题目靠 `bank_id` 关联，records/wrong_book/favorites 同理，
     * 改名不涉及任何一张表的关联字段，所以题与记录一题都不会丢。
     */
    fun renameBank(bankId: String, newName: String): Boolean {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return false
        val db = writableDatabase
        // 排掉自己再判重名，否则「不改名直接保存」会被自己挡下
        val clash = db.rawQuery(
            "SELECT 1 FROM banks WHERE name = ? AND id <> ? LIMIT 1",
            arrayOf(trimmed, bankId)
        ).use { it.moveToFirst() }
        if (clash) return false
        val rows = db.update(
            "banks", ContentValues().apply { put("name", trimmed) },
            "id = ?", arrayOf(bankId)
        )
        if (rows > 0) Log.i(TAG, "renameBank: bankId=$bankId")
        return rows > 0
    }

    /**
     * 逐题编辑。只改该 `(bankId, qid)` 一行的内容，不动答题记录 ——
     * 改的是题干/选项/答案，不是「这道题用户答得怎么样」。
     *
     * `options` / `tags` 用 JSON 数组存（与 [insertQuestion] 同一口径）。
     */
    fun updateQuestion(
        bankId: String,
        qid: String,
        stem: String,
        options: List<String>,
        answer: String,
        analysis: String
    ): Boolean {
        val rows = writableDatabase.update(
            "questions",
            ContentValues().apply {
                put("stem", stem)
                put("options", JSONArray(options).toString())
                put("answer", answer)
                put("explanation", analysis)
            },
            "bank_id = ? AND qid = ?", arrayOf(bankId, qid)
        )
        return rows > 0
    }

    /**
     * 按 qid 读取某库的题目，供编辑页预填。
     *
     * 列顺序必须与 [readQuestion] 一致（`bank_id` 在第 0 列），否则字段会整体错位。
     */
    fun questionById(bankId: String, qid: String): ReviewQuestion? =
        readableDatabase.rawQuery(
            "SELECT bank_id, qid, type, stem, options, answer, chapter, explanation, source, tags " +
                "FROM questions WHERE bank_id = ? AND qid = ? LIMIT 1",
            arrayOf(bankId, qid)
        ).use { c -> if (c.moveToFirst()) readQuestionRow(c) else null }

    /**
     * 列出某库的全部题目，供逐题编辑页展示。按 qid 稳定排序。
     *
     * 同样保持 [readQuestion] 的列顺序（`bank_id` 在第 0 列）。
     */
    fun listQuestions(bankId: String): List<ReviewQuestion> =
        readableDatabase.rawQuery(
            "SELECT bank_id, qid, type, stem, options, answer, chapter, explanation, source, tags " +
                "FROM questions WHERE bank_id = ? ORDER BY qid",
            arrayOf(bankId)
        ).use { c ->
            val out = ArrayList<ReviewQuestion>()
            while (c.moveToNext()) out.add(readQuestionRow(c))
            out
        }

    /**
     * 批量删题（按 qid 列表），**同时清掉这些题的 records / wrong_book / favorites**。
     *
     * 不清就是「指向不存在题目的孤儿行」：错题本会显示一道打不开的题、
     * 首页错题计数会永远减不下去。整批放在一个事务里，中途失败不会只删一半。
     */
    fun deleteQuestions(bankId: String, qids: List<String>): Int {
        if (qids.isEmpty()) return 0
        val db = writableDatabase
        var deleted = 0
        db.beginTransaction()
        try {
            for (qid in qids) {
                // whereArgs 签名是 Array<out String>?，不是 execSQL 的 Array<out Any> ——
                // 这里必须让 Kotlin 推断成 Array<String>，写 arrayOf<Any> 编译不过。
                db.delete("questions", "bank_id = ? AND qid = ?", arrayOf(bankId, qid))
                db.delete("records", "bank_id = ? AND question_id = ?", arrayOf(bankId, qid))
                db.delete("wrong_book", "bank_id = ? AND question_id = ?", arrayOf(bankId, qid))
                db.delete("favorites", "bank_id = ? AND question_id = ?", arrayOf(bankId, qid))
                deleted++
            }
            refreshQuestionCount(db, bankId)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        Log.i(TAG, "deleteQuestions: bankId=$bankId count=$deleted")
        return deleted
    }

    /** 按 banks 里实际剩余的题目行数刷新 question_count，避免计数与内容漂移。 */
    private fun refreshQuestionCount(db: SQLiteDatabase, bankId: String) {
        val count = db.rawQuery(
            "SELECT COUNT(*) FROM questions WHERE bank_id = ?", arrayOf(bankId)
        ).use { if (it.moveToFirst()) it.getInt(0) else 0 }
        db.update(
            "banks", ContentValues().apply { put("question_count", count) },
            "id = ?", arrayOf(bankId)
        )
    }

    // —— 取题

    /**
     * 「章节 → 题数」，按**章节自然序**排列。
     *
     * 🔴 排序刻意**不在 SQL 里做**（原先的 `ORDER BY chapter` 已删除）：SQLite 是逐字节
     * 比较，而章节名里的编号是中文数字，排出来是「第一章、第七章、第三章…」这种错乱顺序
     * （2026-10 用户报「章节顺序问题」）。改由 [sortChaptersWithCount] 在 Kotlin 层按
     * 解析出的编号排序 —— 见 `ChapterOrder.kt` 的说明。
     */
    fun chaptersWithCount(bankId: String? = null): List<Pair<String, Int>> {
        val sql = StringBuilder(
            "SELECT chapter, COUNT(*) FROM questions"
        )
        val args: Array<String>? = if (bankId == null) null else {
            sql.append(" WHERE bank_id = ?")
            arrayOf(bankId)
        }
        sql.append(" GROUP BY chapter")
        val raw = readableDatabase.rawQuery(sql.toString(), args).use { c ->
            val out = ArrayList<Pair<String, Int>>()
            while (c.moveToNext()) out.add(c.getString(0) to c.getInt(1))
            out
        }
        return sortChaptersWithCount(raw)
    }

    /**
     * 按**插入顺序（rowid）**返回全库的「章节 → qid」列表，给「题型 → 每 50 题一组」分组用。
     *
     * 不能用 [listQuestions] 的 qid 排序：qid 是字符串，"10" 会排在 "2" 前面，分组就乱了。
     * rowid 是导入时的原始顺序，稳定。
     */
    fun questionIdsInOrder(bankId: String): List<Pair<String, String>> =
        readableDatabase.rawQuery(
            "SELECT chapter, qid FROM questions WHERE bank_id = ? ORDER BY rowid",
            arrayOf(bankId)
        ).use { c ->
            val out = ArrayList<Pair<String, String>>()
            while (c.moveToNext()) out.add(c.getString(0) to c.getString(1))
            out
        }

    /**
     * 按条件抽题。
     *
     * @param mode 练习模式，见 [ReviewMode]。
     * @param chapters 只抽这些章节的题；**空列表 = 全部章节**（2026-10 起支持多选）。
     * @param limit 抽题上限；0 = 不限（错题本/收藏全量）。
     */
    fun pickQuestions(
        bankId: String? = null,
        chapters: List<String> = emptyList(),
        /** 只抽这些 qid（「题型 → 每 50 题一组」的分组选择）；空列表 = 不按 qid 过滤。 */
        qids: List<String> = emptyList(),
        mode: ReviewMode = ReviewMode.SEQUENTIAL,
        onlyWrong: Boolean = false,
        onlyFavorite: Boolean = false,
        limit: Int = 0,
        /** 只练**今日到期**的错题（间隔复习的「今日待复习」入口）。 */
        dueOnly: Boolean = false,
        /**
         * 到期判定的「现在」。显式传参而不是每次都读 `System.currentTimeMillis()`，
         * 否则"恰好到期 / 还差一秒"这类边界没法钉死（测试要能控制时钟）。
         */
        now: Long = System.currentTimeMillis()
    ): List<ReviewQuestion> {
        val where = ArrayList<String>()
        val args = ArrayList<String>()
        if (bankId != null) { where.add("bank_id = ?"); args.add(bankId) }
        // 多选章节：逐项参数化，不把章节名拼进 SQL（里面有引号）。
        // 错题本把空章节显示成 [UNCHAPTERED_LABEL]；它只是展示名，真正查库时
        // 要匹配 `chapter` 为空的数据，不能拿字面量去查同名章节。
        val picked = chapters.filter { it.isNotBlank() }
        if (picked.isNotEmpty()) {
            val clauses = ArrayList<String>()
            for (name in picked) {
                if (name == UNCHAPTERED_LABEL) {
                    clauses.add("(chapter IS NULL OR TRIM(chapter) = '')")
                } else {
                    clauses.add("chapter = ?")
                    args.add(name)
                }
            }
            where.add("(" + clauses.joinToString(" OR ") + ")")
        }
        // 分组选择：按 qid 白名单过滤（与 chapters 同时给时是 AND）。
        val pickedQids = qids.filter { it.isNotBlank() }
        if (pickedQids.isNotEmpty()) {
            where.add("qid IN (" + pickedQids.joinToString(", ") { "?" } + ")")
            args.addAll(pickedQids)
        }
        if (dueOnly) {
            // 到期口径与 ReviewScheduling.isDue 一致：due_at=0（未排期）也算到期。
            // ⚠️ 这里与 Kotlin 侧的 [isDue] 是同一条规则的两份实现 —— 改一处必须同步改另一处。
            where.add(
                "qid IN (SELECT question_id FROM wrong_book WHERE bank_id = questions.bank_id " +
                    "AND mastered = 0 AND (due_at = 0 OR due_at <= $now))"
            )
        } else if (onlyWrong) {
            where.add("qid IN (SELECT question_id FROM wrong_book WHERE bank_id = questions.bank_id AND mastered = 0)")
        }
        if (onlyFavorite) where.add("qid IN (SELECT question_id FROM favorites WHERE bank_id = questions.bank_id)")
        val sql = buildString {
            // 顺序模式一次取全行（还要把 LIMIT 下推进 SQL）；
            // 乱序 / 错题优先的排序只需要标识符，见下面的轻量分支。
            append("SELECT bank_id, qid, type, stem, options, answer, chapter, explanation, source, tags FROM questions")
            if (where.isNotEmpty()) append(" WHERE ").append(where.joinToString(" AND "))
            // 排序只保底 rowid —— 乱序/错题优先的真正排序在 Kotlin 层做
            // （见 QuestionOrder.kt 的历史事故注释：SQL 里任何哈希表达式都依赖
            // TEXT CAST 成数字，qid 非数字开头就全体退化成 0，「乱序」悄悄失效）。
            append(" ORDER BY rowid")
            // LIMIT 只对顺序模式下推：乱序/错题优先必须读全量重排后再截断，
            // 在 SQL 里截了序就错了。
            if (mode == ReviewMode.SEQUENTIAL && limit > 0) append(" LIMIT ").append(limit)
        }
        val arr = args.toTypedArray()
        if (mode == ReviewMode.SEQUENTIAL) {
            return readableDatabase.rawQuery(sql, arr).use { c ->
                val out = ArrayList<ReviewQuestion>()
                while (c.moveToNext()) out.add(readQuestionRow(c))
                out
            }
        }

        // 乱序 / 错题优先：**先只取标识符排序，再回读选中的题**。
        //
        // 这两条路径原本把整库的题干、选项 JSON、解析全文一起读进内存再排序，
        // 只为拿一个顺序。内置库 320 题时只是几十 MB 的瞬时峰值，用户导入 3,000 题
        // 的库就很明显了；而排序键只有 `bankId::qid`。
        val keySql = buildString {
            append("SELECT bank_id, qid FROM questions")
            if (where.isNotEmpty()) append(" WHERE ").append(where.joinToString(" AND "))
            append(" ORDER BY rowid")
        }
        val keys = readableDatabase.rawQuery(keySql, arr).use { c ->
            val out = ArrayList<Pair<String, String>>()
            while (c.moveToNext()) out.add(c.getString(0) to c.getString(1))
            out
        }
        val stubs = keys.map { (bankId, qid) -> sortingStubQuestion(bankId, qid) }
        val ordered = when (mode) {
            ReviewMode.RANDOM -> stubs.sortedWith(randomOrderComparator())
            ReviewMode.WRONG_FIRST -> stubs.sortedWith(wrongFirstOrderComparator(unmasteredWrongKeys()))
            else -> stubs
        }
        val chosen = if (limit > 0) ordered.take(limit) else ordered
        return loadQuestionsInOrder(readableDatabase, chosen.map { it.bankId to it.id })
    }

    /** 错题本里未掌握题目的复合键（`bankId::qid`），给 [wrongFirstOrderComparator] 用。 */
    private fun unmasteredWrongKeys(): Set<String> =
        readableDatabase.rawQuery(
            "SELECT bank_id, question_id FROM wrong_book WHERE mastered = 0", null
        ).use { c ->
            val out = HashSet<String>()
            while (c.moveToNext()) out.add(c.getString(0) + "::" + c.getString(1))
            out
        }

    fun question(bankId: String, qid: String): ReviewQuestion? =
        readableDatabase.rawQuery(
            "SELECT bank_id, qid, type, stem, options, answer, chapter, explanation, source, tags " +
                "FROM questions WHERE bank_id = ? AND qid = ?",
            arrayOf(bankId, qid)
        ).use { c -> if (c.moveToFirst()) readQuestionRow(c) else null }


    fun totalCount(bankId: String? = null): Int {
        val sql = if (bankId == null) "SELECT COUNT(*) FROM questions" else "SELECT COUNT(*) FROM questions WHERE bank_id = ?"
        return readableDatabase.rawQuery(sql, bankId?.let { arrayOf(it) }).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    // —— 作答记录

    data class QuestionStat(val correctCount: Int, val wrongCount: Int, val lastResult: Boolean?)

    fun stat(bankId: String, qid: String): QuestionStat =
        readableDatabase.rawQuery(
            "SELECT correct_count, wrong_count, last_result FROM records WHERE bank_id = ? AND question_id = ?",
            arrayOf(bankId, qid)
        ).use { c ->
            if (!c.moveToFirst()) return@use QuestionStat(0, 0, null)
            QuestionStat(
                c.getInt(0),
                c.getInt(1),
                if (c.isNull(2)) null else c.getInt(2) == 1
            )
        }

    /**
     * 记一次作答：更新对错次数、错题本连对、每日统计。
     *
     * 错题本的「掌握」判定照 zhiyu 的口径：答错入册并把连对清零；之后连续答对
     * [MASTER_STREAK] 次标记为已掌握。掌握后答错要重新入册（mastered=0）。
     */
    fun recordAnswer(bankId: String, qid: String, correct: Boolean) {
        recordAnswers(listOf(AnswerRecord(bankId, qid, correct)))
    }

    /** 一条待落库的作答。 */
    data class AnswerRecord(val bankId: String, val qid: String, val correct: Boolean)

    /**
     * 批量记作答，**整批一个事务**。
     *
     * 交卷补判（[com.hnnujw.course.review.PracticeSession.judgePending] 返回的一批）
     * 曾经是每题一个协程、一个独立事务 —— 一次补判 N 题就是 N 个事务。这里合并成
     * 一个：整批要么全记上、要么全没记上，失败由调用方提示兜底。
     *
     * 🔴 **既有状态一次读回**，不再每题先 `stat()` 再 `wrongEntry()`（那是 2N 次查询）。
     * 交卷补判几十题时，往返次数从 2N+2N 降到「每个题库 2 条 SELECT + N 条写入」。
     * 同一批里出现重复的 `(bankId, qid)` 时按顺序累加（下面的 map 会被逐条更新）。
     */
    fun recordAnswers(items: List<AnswerRecord>) {
        if (items.isEmpty()) return
        val db = writableDatabase
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            // 本批涉及的记录/错题本状态，按 (bankId, qid) 索引。
            val stats = loadStats(db, items)
            val wrong = loadWrongEntries(db, items)
            for (item in items) {
                val key = item.bankId to item.qid
                val cur = stats[key] ?: QuestionStat(0, 0, null)
                val nextCorrect = cur.correctCount + if (item.correct) 1 else 0
                val nextWrong = cur.wrongCount + if (item.correct) 0 else 1
                stats[key] = QuestionStat(nextCorrect, nextWrong, item.correct)
                db.insertWithOnConflict(
                    "records", null,
                    ContentValues().apply {
                        put("bank_id", item.bankId)
                        put("question_id", item.qid)
                        put("correct_count", nextCorrect)
                        put("wrong_count", nextWrong)
                        put("last_result", if (item.correct) 1 else 0)
                        put("last_time", now)
                    },
                    SQLiteDatabase.CONFLICT_REPLACE
                )
                if (item.correct) {
                    // 只有还在错题本里（未掌握）的题才累加连对；已掌握或从未答错的题不受影响。
                    val entry = wrong[key]
                    if (entry != null && !entry.mastered) {
                        val streak = entry.streak + 1
                        val level = masteryLevelOf(streak, entry.wrongCount)
                        // 答对即"复习过一次"：按新等级排下次到期时间（间隔重复的核心）。
                        val nextDue = dueAt(level, now)
                        wrong[key] = entry.copy(streak = streak, mastered = streak >= MASTER_STREAK)
                        db.execSQL(
                            "UPDATE wrong_book SET streak = ?, mastered = ?, due_at = ? " +
                                "WHERE bank_id = ? AND question_id = ?",
                            arrayOf<Any>(streak, if (streak >= MASTER_STREAK) 1 else 0, nextDue, item.bankId, item.qid)
                        )
                    }
                } else {
                    // 答错：回炉。错误次数 +1，连对清零，到期时间置 0（立即到期）。
                    val wrongCount = nextWrong
                    wrong[key] = WrongEntry(wrongCount, 0, false)
                    // 🔴 答错即「立即到期」（due_at = 0），**不排到明天**。
                    //
                    // 这里原先是 `dueAt(masteryLevelOf(0, wrongCount), now)`；而
                    // `masteryLevelOf` 对"刚入册"返回的是 Learning（间隔 1 天）——
                    // 于是刚做完错题的人打开错题本，看到的是「今日待复习 0 题」，
                    // 要等到第二天才有一道题冒出来。这与 `ReviewScheduling` 里
                    // "New → 立即进入复习队列"的设计意图正好相反。
                    // 刚答错的题就是最该马上复习的题，所以直接把到期时间置 0。
                    db.execSQL(
                        "INSERT OR REPLACE INTO wrong_book " +
                            "(bank_id, question_id, wrong_count, last_wrong_at, mastered, streak, due_at) " +
                            "VALUES (?, ?, ?, ?, 0, 0, ?)",
                        arrayOf<Any>(item.bankId, item.qid, wrongCount, now, 0L)
                    )
                }
            }
            // 🔴 这里原本还有一条 `INSERT OR REPLACE INTO daily_stats (day, answered, correct)
            // VALUES (?, 1, ?)`。它随统计页一起删掉了，顺带说明它当时**本来就是坏的**：
            // OR REPLACE 撞主键是整行替换，所以每天的 answered 永远被写成 1 ——
            // 「近 7 天每日答题量」显示的从来不是答题量，而是一排 1。
            // 一个没人能正确解读的指标，比没有指标更糟。
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private data class WrongEntry(val wrongCount: Int, val streak: Int, val mastered: Boolean)

    /**
     * 批量预读 `records` 里本批涉及的既有计数。
     *
     * 按 `bank_id` 分组，一个题库一条 `SELECT ... IN (...)`。交卷补判几十题时，
     * 这是把「每题一次查询」压成「每库一次」的关键。
     */
    private fun loadStats(
        db: SQLiteDatabase,
        items: List<AnswerRecord>
    ): MutableMap<Pair<String, String>, QuestionStat> {
        val out = HashMap<Pair<String, String>, QuestionStat>()
        items.groupBy { it.bankId }.forEach { (bankId, group) ->
            val ids = group.map { it.qid }.distinct()
            if (ids.isEmpty()) return@forEach
            val placeholders = ids.joinToString(", ") { "?" }
            db.rawQuery(
                "SELECT question_id, correct_count, wrong_count, last_result FROM records " +
                    "WHERE bank_id = ? AND question_id IN ($placeholders)",
                arrayOf(bankId) + ids.toTypedArray()
            ).use { c ->
                while (c.moveToNext()) {
                    out[bankId to c.getString(0)] = QuestionStat(
                        correctCount = c.getInt(1),
                        wrongCount = c.getInt(2),
                        lastResult = if (c.isNull(3)) null else c.getInt(3) == 1
                    )
                }
            }
        }
        return out
    }

    /** 批量预读 `wrong_book` 里本批涉及的既有掌握状态（与 [loadStats] 同一套路）。 */
    private fun loadWrongEntries(
        db: SQLiteDatabase,
        items: List<AnswerRecord>
    ): MutableMap<Pair<String, String>, WrongEntry> {
        val out = HashMap<Pair<String, String>, WrongEntry>()
        items.groupBy { it.bankId }.forEach { (bankId, group) ->
            val ids = group.map { it.qid }.distinct()
            if (ids.isEmpty()) return@forEach
            val placeholders = ids.joinToString(", ") { "?" }
            db.rawQuery(
                "SELECT question_id, wrong_count, streak, mastered FROM wrong_book " +
                    "WHERE bank_id = ? AND question_id IN ($placeholders)",
                arrayOf(bankId) + ids.toTypedArray()
            ).use { c ->
                while (c.moveToNext()) {
                    out[bankId to c.getString(0)] = WrongEntry(
                        wrongCount = c.getInt(1),
                        streak = c.getInt(2),
                        mastered = c.getInt(3) == 1
                    )
                }
            }
        }
        return out
    }

    private fun wrongEntry(bankId: String, qid: String): WrongEntry? =
        readableDatabase.rawQuery(
            "SELECT wrong_count, streak, mastered FROM wrong_book WHERE bank_id = ? AND question_id = ?",
            arrayOf(bankId, qid)
        ).use { c ->
            if (!c.moveToFirst()) null
            else WrongEntry(c.getInt(0), c.getInt(1), c.getInt(2) == 1)
        }

    fun toggleFavorite(bankId: String, qid: String): Boolean {
        val db = writableDatabase
        val exists = readableDatabase.rawQuery(
            "SELECT 1 FROM favorites WHERE bank_id = ? AND question_id = ?",
            arrayOf(bankId, qid)
        ).use { c -> c.moveToFirst() }
        return if (exists) {
            db.delete("favorites", "bank_id = ? AND question_id = ?", arrayOf(bankId, qid))
            false
        } else {
            db.insertWithOnConflict(
                "favorites", null,
                ContentValues().apply {
                    put("bank_id", bankId)
                    put("question_id", qid)
                    put("created_at", System.currentTimeMillis())
                },
                SQLiteDatabase.CONFLICT_REPLACE
            )
            true
        }
    }

    fun isFavorite(bankId: String, qid: String): Boolean =
        readableDatabase.rawQuery(
            "SELECT 1 FROM favorites WHERE bank_id = ? AND question_id = ?",
            arrayOf(bankId, qid)
        ).use { c -> c.moveToFirst() }

    /**
     * 收藏的题（最近收藏在前）。
     *
     * [bankId] 为 null 时跨题库取 —— 与 [listWrongBook] 同一口径。
     * 2026-10 用户要求「收藏的题…可以练习」，[pickQuestions] 的 `onlyFavorite` 早已支持
     * 抽题，缺的只是一个能看清"我收藏了哪些"的入口。
     */
    fun listFavorites(bankId: String? = null): List<ReviewQuestion> {
        val where = if (bankId == null) "" else " WHERE q.bank_id = ?"
        val args = if (bankId == null) emptyArray() else arrayOf(bankId)
        return readableDatabase.rawQuery(
            "SELECT q.bank_id, q.qid, q.type, q.stem, q.options, q.answer, q.chapter, " +
                "q.explanation, q.source, q.tags FROM questions q " +
                "JOIN favorites f ON f.bank_id = q.bank_id AND f.question_id = q.qid$where " +
                "ORDER BY f.created_at DESC",
            args
        ).use { c ->
            val out = ArrayList<ReviewQuestion>()
            while (c.moveToNext()) out.add(readQuestionRow(c))
            out
        }
    }

    // —— 间隔复习（今日到期）

    /**
     * 今日到期的错题（未掌握 且 `due_at` 已到）。
     *
     * 到期判据与 [ReviewScheduling.isDue] 一致，但 SQL 里用条件表达：
     *  - `due_at = 0`（从未排期 / 老数据）视为**立即到期**；
     *  - 否则 `now >= due_at` 即到期。
     *
     * 只取**未掌握**的题（已掌握的不该再进复习队列）；[bankId] 为 null 时跨库取。
     */
    fun dueWrongQuestions(bankId: String? = null, now: Long = System.currentTimeMillis()): List<ReviewQuestion> {
        val where = ArrayList<String>()
        val args = ArrayList<String>()
        if (bankId != null) {
            where.add("q.bank_id = ?")
            args.add(bankId)
        }
        where.add("w.mastered = 0")
        where.add("(w.due_at = 0 OR w.due_at <= ?)")
        args.add(now.toString())
        return readableDatabase.rawQuery(
            "SELECT q.bank_id, q.qid, q.type, q.stem, q.options, q.answer, q.chapter, " +
                "q.explanation, q.source, q.tags FROM questions q " +
                "JOIN wrong_book w ON w.bank_id = q.bank_id AND w.question_id = q.qid " +
                "WHERE ${where.joinToString(" AND ")} " +
                "ORDER BY w.last_wrong_at ASC",
            args.toTypedArray()
        ).use { c ->
            val out = ArrayList<ReviewQuestion>()
            while (c.moveToNext()) out.add(readQuestionRow(c))
            out
        }
    }

    /** 今日到期的错题数（只数不取题，给入口角标用）。 */
    fun dueWrongCount(bankId: String? = null, now: Long = System.currentTimeMillis()): Int {
        val where = ArrayList<String>()
        val args = ArrayList<String>()
        if (bankId != null) {
            where.add("bank_id = ?")
            args.add(bankId)
        }
        where.add("mastered = 0")
        where.add("(due_at = 0 OR due_at <= ?)")
        args.add(now.toString())
        return readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM wrong_book WHERE ${where.joinToString(" AND ")}",
            args.toTypedArray()
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
    }

    // —— 错题本列表

    /**
     * 错题本条目：题目本身 + 它在 `wrong_book` 里的掌握数据。
     *
     * [status] / [level] 都是**由库里已有的列现算**的展示层派生值（见 [WrongStatus]
     * 与 [masteryLevelOf]），不落库、不需要迁移 —— 老数据一行都不用动。
     */
    data class WrongBookEntry(
        val question: ReviewQuestion,
        val wrongCount: Int,
        val mastered: Boolean,
        val streak: Int,
        /** 下次到期时刻（毫秒）。`0` = 从未排期，视为立即到期。 */
        val dueAt: Long,
        val lastWrongAt: Long
    ) {
        /** 三态：复习中 / 未掌握 / 已掌握。 */
        val status: WrongStatus get() = wrongStatus(mastered, wrongCount)

        /** 间隔复习等级：新题 / 学习中 / 较熟 / 已掌握。 */
        val level: MasteryLevel get() = masteryLevelOf(streak, wrongCount)
    }

    /**
     * 某题库（[bankId] 为 null 时跨库）的错题本列表，**含已掌握的题**。
     *
     * 刻意**不在 SQL 里过滤掌握状态**：筛选是展示层的事（[WrongStatusFilter]），
     * 在 SQL 里过滤就得为 5 个筛选项各写一条 SQL，三态判据也会被拆到两处；
     * 而错题本的量级是几百行，全量取回再筛没有性能问题。
     */
    fun listWrongBook(bankId: String? = null): List<WrongBookEntry> {
        val where = if (bankId == null) "" else " WHERE q.bank_id = ?"
        val args = if (bankId == null) emptyArray() else arrayOf(bankId)
        return readableDatabase.rawQuery(
            "SELECT q.bank_id, q.qid, q.type, q.stem, q.options, q.answer, q.chapter, " +
                "q.explanation, q.source, q.tags, " +
                "w.wrong_count, w.mastered, w.streak, w.due_at, w.last_wrong_at " +
                "FROM questions q " +
                "JOIN wrong_book w ON w.bank_id = q.bank_id AND w.question_id = q.qid$where " +
                "ORDER BY w.last_wrong_at DESC",
            args
        ).use { c ->
            val out = ArrayList<WrongBookEntry>()
            while (c.moveToNext()) {
                out.add(
                    WrongBookEntry(
                        // readQuestion 只读 0..9 列，所以必须先于下面的 10..14 列取值调用。
                        question = readQuestionRow(c),
                        wrongCount = c.getInt(10),
                        mastered = c.getInt(11) == 1,
                        streak = c.getInt(12),
                        dueAt = c.getLong(13),
                        lastWrongAt = c.getLong(14)
                    )
                )
            }
            out
        }
    }

    /**
     * 把题从错题本移出（只删 `wrong_book` 行）。
     *
     * 只删错题本记录：题目本身、答题记录与收藏都保留；以后再次答错时，
     * [recordAnswers] 会照常把它重新收录为一道新错题。
     */
    fun removeWrongEntries(entries: List<WrongBookEntry>) {
        if (entries.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (entry in entries) {
                db.delete(
                    "wrong_book",
                    "bank_id = ? AND question_id = ?",
                    arrayOf(entry.question.bankId, entry.question.id)
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * 撤销移出：按移出前的掌握数据写回 `wrong_book`。
     *
     * 题库或题目已被删除时直接跳过（不能凭空造回一条没有题目的错题）。
     */
    fun restoreWrongEntries(entries: List<WrongBookEntry>) {
        if (entries.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (entry in entries) {
                val q = entry.question
                val exists = db.rawQuery(
                    "SELECT 1 FROM questions WHERE bank_id = ? AND qid = ?",
                    arrayOf(q.bankId, q.id)
                ).use { it.moveToFirst() }
                if (!exists) continue
                db.execSQL(
                    "INSERT OR REPLACE INTO wrong_book " +
                        "(bank_id, question_id, wrong_count, last_wrong_at, mastered, streak, due_at) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?)",
                    arrayOf<Any>(
                        q.bankId,
                        q.id,
                        entry.wrongCount,
                        entry.lastWrongAt,
                        if (entry.mastered) 1 else 0,
                        entry.streak,
                        entry.dueAt
                    )
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    data class Overview(
        val total: Int,
        val answered: Int,
        val correct: Int,
        val wrongPending: Int,
        val favorites: Int,
        val bankCount: Int
    )

    /**
     * 首页概览统计。
     *
     * 六条查询的 sql 与 args 由 [ReviewSql.overview] 成对生成 —— 以前这里是
     * 手写 `"...$where"` 拼接 + 一个 `args` 复用到所有查询上，两个坑：
     *  1. `bankId == null` 时 where 是空串，`wrong_book` 那条拼出
     *     `SELECT COUNT(*) FROM wrong_book AND mastered = 0`（AND 前无 WHERE）→ SQLiteException；
     *  2. `SELECT COUNT(*) FROM banks` 没有占位符却收到 1 个参数 →
     *     IllegalArgumentException: Cannot bind argument at index。
     * 两条都在「一进复习页」时必现，因为首页 LaunchedEffect 首个就读这里。
     */
    /**
     * 首页 / 题库详情页的概览统计。
     *
     * 六条 SQL 合并成一条（见 [ReviewSql.overviewSingle]）：它们读同一批表、同一个
     * `bankId` 条件，分开跑只是把一次 cursor 往返变成六次。
     *
     * 历史事故（务必保留这条注释）：这里曾经是手写 `"...$where"` 拼接 + 一个 `args`
     * 复用到所有查询上 —— `bankId == null` 时错题本那条拼出
     * `SELECT COUNT(*) FROM wrong_book AND mastered = 0`（AND 前没有 WHERE）直接
     * 抛 `SQLiteException`，而 overview() 是复习首页的首读，异常没人接 → 一进页就闪退。
     */
    fun overview(bankId: String? = null): Overview {
        val query = ReviewSql.overviewSingle(bankId)
        return readableDatabase.rawQuery(query.sql, query.argsArray()).use { c ->
            if (!c.moveToFirst()) {
                Overview(0, 0, 0, 0, 0, 0)
            } else {
                Overview(
                    total = c.getInt(0),
                    answered = c.getInt(1),
                    correct = c.getInt(2),
                    wrongPending = c.getInt(3),
                    favorites = c.getInt(4),
                    bankCount = c.getInt(5)
                )
            }
        }
    }

    // 🔴 `dailyStats(limitDays)` 已随统计页一起删除（2026-10 用户要求「将查看的统计删除」）。
    // 它的唯一调用点就是那个页面，留着就成了一段永远不执行的查询。
    // 每日答题量这个指标目前**没有任何界面消费**，所以连写入也一并去掉了。

    companion object {
        private const val TAG = "ReviewDatabase"
        private const val DB_NAME = "review.db"
        /** v4：banks 增加 selected / sort_order（题库仓库的「取出」与排序）。
         *  v5：斩题功能下线，DROP slashed 表（历史被斩的题全部放回练习）。
         *  v6：清掉统计页下线后遗留的 daily_stats 空壳表。 */
        private const val DB_VERSION = 6

        /** 错题连续答对多少次算「已掌握」。 */
        const val MASTER_STREAK = 3

        @Volatile
        private var instance: ReviewDatabase? = null

        /** 内置库改名迁移是否已执行过（每进程一次，见 [ReviewDatabase.migrateBundledBankNames]）。 */
        @Volatile
        private var bundledNamesMigrated = false

        fun get(context: Context): ReviewDatabase {
            val db = instance ?: synchronized(this) {
                instance ?: ReviewDatabase(context).also { instance = it }
            }
            // 内置库改名的存量迁移：首次取库时顺手跑一次。幂等、两次 SELECT 量级，
            // runCatching 兜住 —— 迁移失败绝不能影响取库本身。
            if (!bundledNamesMigrated) {
                synchronized(this) {
                    if (!bundledNamesMigrated) {
                        bundledNamesMigrated = true
                        runCatching { db.migrateBundledBankNames() }
                    }
                }
            }
            return db
        }

        /**
         * **仅供测试**：关闭并丢弃单例。
         *
         * 生产代码不会调它。Robolectric 用例之间必须拿到一个干净的库，
         * 否则前一条用例插进去的题会污染后一条的断言。
         */
        internal fun resetInstanceForTest() {
            synchronized(this) {
                runCatching { instance?.close() }
                instance = null
                bundledNamesMigrated = false
            }
        }

        /**
         * 从备份恢复前关闭数据库连接。
         *
         * 与 [resetInstanceForTest] 是同一次动作，但**语义不同**：恢复要替换磁盘上的
         * 库文件，必须先让 SQLite 释放句柄，否则新文件会被旧连接继续占用、
         * 或者 WAL 里的旧数据被回放到新库上。给它一个正经名字，
         * 免得有人以为生产代码误调了测试方法。
         */
        internal fun closeForRestore() {
            synchronized(this) {
                runCatching { instance?.close() }
                instance = null
                // 恢复后库里是别的设备的题库，内置改名迁移的"已跑过"标记必须复位，
                // 否则新库里的内置题库不会被改名。
                bundledNamesMigrated = false
            }
        }
    }
}

/**
 * 抽题模式（**不是**界面上的"练习模式"）。
 *
 * 2026-10 按用户要求把 [RANDOM] 的显示名从「随机练习」改成「**乱序练习**」——
 * 用户界面上只出现"乱序练习"这个说法，内部枚举名保持 `RANDOM` 不动
 * （它同时是落库值，改名会让历史记录里的模式串对不上）。
 *
 * 注意与 `ReviewPrefs` 的「选项乱序」区分：本枚举管的是**题目顺序**，
 * 选项乱序管的是**同一道题里 A/B/C/D 的排列**，两者互不相干。
 */
enum class ReviewMode(val label: String) {
    SEQUENTIAL("顺序练习"),
    RANDOM("乱序练习"),
    WRONG_FIRST("错题优先");

    companion object {
        fun fromName(name: String?): ReviewMode =
            entries.firstOrNull { it.name == name } ?: SEQUENTIAL
    }
}
