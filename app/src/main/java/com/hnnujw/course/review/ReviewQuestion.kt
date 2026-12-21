package com.hnnujw.course.review

import org.json.JSONArray
import org.json.JSONObject

/**
 * 题目模型。字段与 D:\zhiyu（知隅题库）的 [Question] 一一对应，
 * 便于直接复用那边的 questions.json 格式。
 *
 * 隐私红线：题干/选项里可能带用户自己的隐私内容，**禁止**写进日志。
 */
data class ReviewQuestion(
    val id: String,
    /** "single"=单选，"multi"=多选，"fill"=填空。 */
    val type: String,
    val stem: String,
    val options: List<String>,
    /** 大写字母，如 "A" 或 "ABD"。 */
    val answer: String,
    val chapter: String,
    val explanation: String = "",
    val source: String = "",
    val tags: List<String> = emptyList(),
    /** 所属题库 id（导入时生成；同 id 不同库要靠它区分）。 */
    val bankId: String = "",
    val createdAt: Long = 0L
) {
    val isMulti: Boolean get() = type == TYPE_MULTI
    val isSingle: Boolean get() = type == TYPE_SINGLE
    val isFill: Boolean get() = type == TYPE_FILL

    /**
     * 全模块统一的复合键 `bankId::qid`。
     *
     * 同一道题可能存在于多个题库（`qid` 只在库内唯一），所以一切"按题索引"的地方
     * —— 作答表、判分集合、落库去重、乱序排序 —— 都必须用这个键。
     *
     * 以前是每个调用点自己拼 `"${q.bankId}::${q.id}"`：拼法一旦不一致（少一个 `::`、
     * 中间多个空格），两边就永远匹配不上，而且**不会报错**，只表现为"判分状态丢了"。
     * 收敛到一处之后这类失配在结构上就不可能发生。
     */
    val compositeKey: String by lazy { "$bankId::$id" }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("type", type)
        put("stem", stem)
        put("options", JSONArray(options))
        put("answer", answer)
        put("chapter", chapter)
        put("explanation", explanation)
        put("source", source)
        put("tags", JSONArray(tags))
    }

    companion object {
        const val TYPE_SINGLE = "single"
        const val TYPE_MULTI = "multi"
        const val TYPE_FILL = "fill"

        fun fromJson(json: JSONObject): ReviewQuestion {
            val type = normalizeType(json.optStringAny("type", "题型")) ?: TYPE_SINGLE
            val rawAnswer = json.optStringAny("answer", "答案")
            return ReviewQuestion(
                id = json.optStringAny("id", "ID", "题号"),
                type = type,
                stem = json.optStringAny("stem", "题干").trim(),
                options = json.optStringListAny("options", "选项", "选项列表"),
                // 填空题的答案是文字；normalizeAnswer 只保留 A-H，会把「1995」「类」洗成空串。
                answer = if (type == TYPE_FILL) rawAnswer.trim() else normalizeAnswer(rawAnswer),
                chapter = json.optStringAny("chapter", "章节").ifBlank { "未分类" },
                explanation = json.optStringAny("explanation", "解析"),
                source = json.optStringAny("source", "来源"),
                tags = json.optStringListAny("tags", "标签")
            )
        }
    }
}

/**
 * 归一化答案：只保留 A..H 并大写，例如 "a、c" -> "AC"。
 *
 * 刻意只收 A..H：选项最多 8 个（见 [ReviewQuestion.validate]），多写的字母一律丢掉，
 * 避免题库里混入 "正确答案：ABC（多选）" 这类整句时把脏数据当答案存进去。
 */
fun normalizeAnswer(raw: String): String {
    val sb = StringBuilder()
    for (ch in raw.uppercase()) {
        if (ch in 'A'..'H') sb.append(ch)
    }
    return sb.toString()
}

/** 归一化题型：兼容 single/multi/fill、单选/多选/填空/单项/多项/1/2/3。 */
fun normalizeType(raw: String): String? {
    val t = raw.trim().lowercase()
    if (t == ReviewQuestion.TYPE_SINGLE || t.contains("单选") || t.contains("单项") || t == "1") {
        return ReviewQuestion.TYPE_SINGLE
    }
    if (t == ReviewQuestion.TYPE_MULTI || t.contains("多选") || t.contains("多项") || t == "2") {
        return ReviewQuestion.TYPE_MULTI
    }
    if (t == ReviewQuestion.TYPE_FILL || t.contains("填空") || t == "3") {
        return ReviewQuestion.TYPE_FILL
    }
    return null
}

/** 题库级校验，返回错误描述（空列表代表合法）。 */
fun ReviewQuestion.validate(): List<String> {
    val errors = ArrayList<String>()
    if (id.isBlank()) errors.add("id 为空")
    if (stem.isBlank()) errors.add("题干为空")
    if (type != ReviewQuestion.TYPE_SINGLE && type != ReviewQuestion.TYPE_MULTI && type != ReviewQuestion.TYPE_FILL) {
        errors.add("题型不合法: $type")
    }
    if (isFill) {
        // 填空题没有选项：题干里的 ____ 就是空，答案是一段文字（不是选项字母）。
        if (answer.isBlank()) errors.add("答案为空")
    } else {
        if (options.size < 2) errors.add("选项少于 2 个")
        if (options.any { it.isBlank() }) errors.add("存在空选项")
        if (options.size > 8) errors.add("选项超过 8 个")
        if (answer.isEmpty()) {
            errors.add("答案为空")
        } else {
            answer.forEach { ch ->
                val idx = ch - 'A'
                if (idx < 0 || idx >= options.size) {
                    val last = 'A' + options.size - 1
                    errors.add("答案 $ch 超出选项范围(A-$last)")
                }
            }
            if (isSingle && answer.length > 1) errors.add("单选题答案包含多个选项: $answer")
            if (isMulti && answer.length < 2) errors.add("多选题答案应至少包含 2 个选项: $answer")
        }
    }
    return errors
}

/** 一份题库的解析结果。[errors] 非空表示有条目被丢弃。 */
data class ParsedBank(
    val name: String,
    val questions: List<ReviewQuestion>,
    val errors: List<String>
) {
    val isValid: Boolean get() = errors.isEmpty()
}

/**
 * 解析 JSON 题库文本。兼容两种结构：
 *  1. `{"version":2,"name":"...","questions":[...]}`
 *  2. 直接的题目数组 `[...]`
 */
fun parseJsonBank(content: String, fallbackName: String = "导入题库"): ParsedBank {
    val trimmed = content.trim()
    if (trimmed.isEmpty()) return ParsedBank(fallbackName, emptyList(), listOf("文件内容为空"))
    val root = try {
        org.json.JSONTokener(trimmed).nextValue()
    } catch (e: Exception) {
        return ParsedBank(fallbackName, emptyList(), listOf("JSON 解析失败: ${e.message ?: e.javaClass.simpleName}"))
    }
    val list: JSONArray
    var name = fallbackName
    when (root) {
        is JSONObject -> {
            name = root.optStringAny("name", "title", "题库名", "题目库")
                .ifBlank { fallbackName }
            list = root.optJSONArray("questions")
                ?: root.optJSONArray("list")
                ?: root.optJSONArray("题目")
                ?: root.optJSONArray("试题")
                ?: JSONArray()
        }
        is JSONArray -> list = root
        else -> return ParsedBank(name, emptyList(), listOf("JSON 结构不合法：顶层既不是对象也不是数组"))
    }
    val questions = ArrayList<ReviewQuestion>()
    val errors = ArrayList<String>()
    for (i in 0 until list.length()) {
        val obj = list.optJSONObject(i)
        if (obj == null) {
            errors.add("第 ${i + 1} 条不是 JSON 对象")
            continue
        }
        val q = ReviewQuestion.fromJson(obj)
        val errs = q.validate()
        if (errs.isEmpty()) {
            questions.add(q)
        } else {
            errors.add("第 ${i + 1} 条(id=${q.id}): ${errs.joinToString("; ")}")
        }
    }
    if (questions.isEmpty() && errors.isEmpty()) {
        errors.add("题库里没有可用的题目")
    }
    return ParsedBank(name, questions, errors)
}

/**
 * 取第一个存在的键对应的字符串。
 *
 * 键名要**平铺**写进 vararg（`optStringAny("answer", "答案")`），不要写成
 * `optStringAny("answer", optStringAny("答案"))` —— Kotlin 会先求值内层参数，
 * 内层找不到时返回 `""`，而 `""` 不是 null，循环会拿它去 `get("")`，
 * 于是中文键那条路被一个空键名顶掉（2026-10-03 踩过：所有中文键题库全被判"答案为空"）。
 * 下面的 `isBlank()` 判断是给这种写法留的最后一道保险。
 */
private fun JSONObject.optStringAny(vararg keys: String): String {
    for (k in keys) {
        if (k.isBlank() || !has(k) || isNull(k)) continue
        when (val v = get(k)) {
            is String -> return v
            else -> return v.toString()
        }
    }
    return ""
}

private fun JSONObject.optStringListAny(vararg keys: String): List<String> {
    for (k in keys) {
        if (k.isBlank() || !has(k) || isNull(k)) continue
        return when (val v = get(k)) {
            is JSONArray -> (0 until v.length()).map { v.optString(it) }
            // 兼容 CSV 风格："A选项|B选项" 或 ["A. xxx"] 都收
            is String -> v.split('|', '\n').map { it.trim() }.filter { it.isNotEmpty() }
            else -> emptyList()
        }
    }
    return emptyList()
}

/**
 * 填空题作答的归一化：全角转半角 → 转小写 → 去掉所有空白。
 *
 * 判分只在这个归一化后的字符串上比对，所以「 Java 」「ｊａｖａ」「JAVA」都算同一个答案。
 */
fun normalizeFillAnswer(raw: String): String {
    val sb = StringBuilder()
    for (c in raw.trim()) {
        val n = when {
            c == '\u3000' -> ' '
            c in '\uFF01'..'\uFF5E' -> (c.code - 0xFEE0).toChar()
            else -> c
        }
        if (!n.isWhitespace()) sb.append(n.lowercaseChar())
    }
    return sb.toString()
}

private val FILL_PAREN_CONTENT = Regex("[（(]([^（）()]+)[）)]")
private val FILL_QUOTED = Regex("[\"“]([^\"”]+)[\"”]")

/**
 * 一道填空题所有可接受的答案写法（原样，未归一化）。
 *
 * 除了标准答案本身，还接受题库里常见的几种写法：
 *  - 括号里的备选：OAK（Oak）→ Oak；%（百分号／取模运算符）→ 百分号、取模运算符
 *  - 去掉括号备注的主答案：OAK（Oak）→ OAK；main()（main）→ main()
 *  - 引号里的符号：大括号"{}" → {}；点"." → .
 *  - 顿号分隔的并列答案逐段：static、abstract、final
 */
fun acceptedFillAnswers(expected: String): List<String> {
    val out = LinkedHashSet<String>()
    val e = expected.trim()
    if (e.isNotEmpty()) out.add(e)
    val noParen = FILL_PAREN_CONTENT.replace(e, "").trim()
    if (noParen.isNotEmpty()) out.add(noParen)
    FILL_PAREN_CONTENT.findAll(e).forEach { m ->
        val inner = m.groupValues[1].trim().removePrefix("即").trim()
        out.add(inner)
        inner.split('／', '/', '、', ',', '，', ';', '；', '|').forEach { part ->
            if (part.isNotBlank()) out.add(part.trim())
        }
    }
    FILL_QUOTED.findAll(e).forEach { m -> out.add(m.groupValues[1].trim()) }
    e.split('、', '，', ',', '；', ';').forEach { part -> if (part.isNotBlank()) out.add(part.trim()) }
    return out.toList()
}

/**
 * 填空题判分：两边归一化后比对；也接受 [acceptedFillAnswers] 里的备选写法。
 * 空作答一律判错（与选择题 normalizeAnswer(userAnswer).isEmpty() 的口径一致）。
 */
fun fillAnswerMatches(expected: String, userAnswer: String): Boolean {
    val user = normalizeFillAnswer(userAnswer)
    if (user.isEmpty()) return false
    return acceptedFillAnswers(expected).any { normalizeFillAnswer(it) == user }
}

/** 题干里的「空」：连续两个及以上的下划线（兼容全角）。 */
private val FILL_BLANK_MARK = Regex("[_＿]{2,}")

/** 题干里空的原始数量（没有下划线时为 0）。 */
fun countFillBlanks(stem: String): Int = FILL_BLANK_MARK.findAll(stem).count()

/**
 * 这道填空题应该出现几个输入框：题干有 2 个及以上下划线时按空数来，
 * 否则按 1 个处理（没有下划线的老题也照常只有一个输入框）。
 */
fun ReviewQuestion.blankCount(): Int =
    if (isFill) countFillBlanks(stem).coerceAtLeast(1) else 0

/** 多空填空：题干里至少有两个空。 */
fun ReviewQuestion.isMultiBlank(): Boolean = isFill && countFillBlanks(stem) >= 2

/** 多空作答在会话里的存储分隔符（Unit Separator，正常文本不会出现）。 */
private const val FILL_BLANK_STORAGE_SEP = '\u001F'

fun encodeFillBlanks(parts: List<String>): String = parts.joinToString(FILL_BLANK_STORAGE_SEP.toString())

fun decodeFillBlanks(raw: String): List<String> =
    if (raw.isEmpty()) emptyList() else raw.split(FILL_BLANK_STORAGE_SEP)

/** 按顶层（不进入括号、不进入引号）的分隔符切段。 */
private fun splitTopLevel(text: String, separators: Set<Char>): List<String> {
    val out = ArrayList<String>()
    val current = StringBuilder()
    var depth = 0
    var quote: Char? = null
    for (ch in text) {
        when {
            quote != null -> {
                current.append(ch)
                if (ch == quote) quote = null
            }
            ch == '"' || ch == '“' -> {
                quote = if (ch == '“') '”' else ch
                current.append(ch)
            }
            ch == '(' || ch == '（' || ch == '[' || ch == '【' -> {
                depth++
                current.append(ch)
            }
            ch == ')' || ch == '）' || ch == ']' || ch == '】' -> {
                depth = (depth - 1).coerceAtLeast(0)
                current.append(ch)
            }
            depth == 0 && ch in separators -> {
                out.add(current.toString().trim())
                current.clear()
            }
            else -> current.append(ch)
        }
    }
    out.add(current.toString().trim())
    return out
}

/**
 * 把一个多空填空的整条标准答案拆成每空一段。
 *
 * 题库里多空答案的常见写法是「属性、行为」「声明对象、实例化对象」，也有用
 * `|`、`；`、`，` 等分隔的导入题库。只有在能拆出恰好 [count] 段时才采用拆分，
 * 否则返回空列表由判分逻辑走整体比对兜底 —— 宁可不拆，也不能把
 * `main()（main）` 这类本来带括号的单个答案误拆成两段。
 */
fun splitFillAnswers(answer: String, count: Int): List<String> {
    if (count < 2) return emptyList()
    val raw = answer.trim()
    if (raw.isEmpty()) return emptyList()
    val byPipe = splitTopLevel(raw, setOf('|', '｜'))
    if (byPipe.size == count) return byPipe
    val byCommon = splitTopLevel(raw, setOf('、', '；', ';', '，', ','))
    if (byCommon.size == count) return byCommon
    return emptyList()
}

/** 每空的标准答案（长度 = 空数）；拆不出恰好空数时退回整条答案。 */
fun ReviewQuestion.expectedFillBlanks(): List<String> {
    val count = blankCount()
    if (count < 2) return listOf(answer)
    return splitFillAnswers(answer, count).ifEmpty { listOf(answer) }
}

/** 用户每空的作答（补齐到空数，方便界面逐空渲染）。 */
fun ReviewQuestion.decodeUserFillBlanks(raw: String): List<String> {
    val count = blankCount()
    val parts = decodeFillBlanks(raw)
    return if (count >= 2) List(count) { parts.getOrElse(it) { "" } } else listOf(raw)
}

/** 作答是否已填完整：选择题要有选项字母；多空填空要每一空都有内容。 */
fun ReviewQuestion.isAnswerComplete(raw: String): Boolean {
    if (!isFill) return normalizeAnswer(raw).isNotEmpty()
    val count = blankCount()
    if (count < 2) return raw.isNotBlank()
    return decodeUserFillBlanks(raw).all { it.isNotBlank() }
}

/**
 * 填空题判分：单空沿用整条答案比对；多空要求每一空都与对应标准答案匹配
 * （同样接受括号备选写法）；标准答案拆不出恰好空数时，把用户各空用常见
 * 分隔符拼回去与整条答案比对兜底。
 */
fun judgeFillBlanks(question: ReviewQuestion, userAnswer: String): Boolean {
    val count = question.blankCount()
    if (count < 2) return fillAnswerMatches(question.answer, userAnswer)
    val userParts = question.decodeUserFillBlanks(userAnswer)
    if (userParts.any { it.isBlank() }) return false
    val expected = question.expectedFillBlanks()
    if (expected.size == count) {
        return expected.indices.all { fillAnswerMatches(expected[it], userParts[it]) }
    }
    val joiners = listOf("", "、", "，", ",", "；", ";", "|", " ")
    return joiners.any { fillAnswerMatches(question.answer, userParts.joinToString(it)) }
}

/** 把用户作答拼成适合展示/AI 提示词的文案（多空带「第 N 空」）。 */
fun displayFillAnswer(question: ReviewQuestion, raw: String): String {
    val count = question.blankCount()
    if (count < 2) return raw
    return question.decodeUserFillBlanks(raw)
        .mapIndexed { index, text -> "第${index + 1}空：${text.ifBlank { "（未填写）" }}" }
        .joinToString("；")
}

/** 标准答案的展示文案：多空且能拆开时逐空展示，否则用题库原文。 */
fun displayExpectedFillAnswer(question: ReviewQuestion): String {
    val count = question.blankCount()
    if (count < 2) return question.answer
    val expected = question.expectedFillBlanks()
    if (expected.size != count) return question.answer
    return expected.mapIndexed { index, text -> "第${index + 1}空：$text" }.joinToString("；")
}

/** 题型的中文全称，供界面展示。 */
fun ReviewQuestion.typeLabel(): String = when (type) {
    ReviewQuestion.TYPE_MULTI -> "多选题"
    ReviewQuestion.TYPE_FILL -> "填空题"
    else -> "单选题"
}

/** 题型的短标签（用于「多选 · 正确答案 AB」这类一行文案）。 */
fun ReviewQuestion.typeShortLabel(): String = when (type) {
    ReviewQuestion.TYPE_MULTI -> "多选"
    ReviewQuestion.TYPE_FILL -> "填空"
    else -> "单选"
}
