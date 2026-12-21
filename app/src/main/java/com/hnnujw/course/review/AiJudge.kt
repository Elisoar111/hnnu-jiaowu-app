package com.hnnujw.course.review

import org.json.JSONObject

/**
 * AI 判题的结果模型与解析。
 *
 * 主要服务填空题（含多空填空）：精确字符串比对判错时，让模型判断学生的作答
 * 与参考答案是否**语义等价**。模型被要求只输出一个 JSON 对象：
 *
 * ```json
 * {"correct": true, "score": 100, "reason": "概述",
 *  "blanks": [{"correct": true, "reason": "逐空说明"}]}
 * ```
 *
 * 解析刻意做得宽松：模型偶尔会包 ```json 代码块、或在 JSON 前后带一两句说明，
 * 这里先剥代码块再截取第一个 `{` 到最后一个 `}`；仍解析不了时退回正则读取
 * `"correct"` 字段。绝不在解析失败时编造结论 —— 返回 null 交给界面重试。
 */
data class AiBlankVerdict(
    val correct: Boolean?,
    val reason: String = ""
)

data class AiVerdict(
    val correct: Boolean,
    val score: Int? = null,
    val reason: String = "",
    val blanks: List<AiBlankVerdict> = emptyList()
)

object AiJudgeParser {

    fun parse(raw: String): AiVerdict? {
        val text = stripFence(raw).trim()
        if (text.isEmpty()) return null
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start >= 0 && end > start) {
            val candidate = text.substring(start, end + 1)
            runCatching { JSONObject(candidate) }.getOrNull()?.let { json ->
                fromJson(json)?.let { return it }
            }
        }
        // 兜底：模型没按 JSON 输出，但明确写了 "correct": true/false。
        val flag = Regex("""["']?correct["']?\s*[:：]\s*(true|false|1|0)""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.getOrNull(1) ?: return null
        val correct = flag.equals("true", true) || flag == "1"
        val reason = text
            .replace(Regex("""["']?correct["']?\s*[:：]\s*(true|false|1|0)""", RegexOption.IGNORE_CASE), "")
            .trim(' ', ',', '，', '{', '}', '\n', '\r')
            .take(300)
        return AiVerdict(correct = correct, reason = reason)
    }

    private fun fromJson(json: JSONObject): AiVerdict? {
        val blanks = parseBlanks(json)
        val rawCorrect = when {
            json.has("correct") -> parseBool(json.opt("correct"))
            json.has("isCorrect") -> parseBool(json.opt("isCorrect"))
            json.has("正确") -> parseBool(json.opt("正确"))
            else -> null
        }
        // 没给总判定但给了逐空判定时，全部正确才算正确。
        val correct = rawCorrect
            ?: blanks.takeIf { it.isNotEmpty() && it.all { b -> b.correct != null } }
                ?.let { list -> list.all { it.correct == true } }
            ?: return null
        val score = when (val value = json.opt("score") ?: json.opt("得分")) {
            is Number -> value.toInt()
            is String -> value.trim().toIntOrNull()
            else -> null
        }?.coerceIn(0, 100)
        val reason = firstString(json, "reason", "explanation", "analysis", "comment", "feedback", "说明", "理由")
        return AiVerdict(correct = correct, score = score, reason = reason, blanks = blanks)
    }

    private fun parseBlanks(json: JSONObject): List<AiBlankVerdict> {
        val array = json.optJSONArray("blanks") ?: json.optJSONArray("blankResults") ?: return emptyList()
        val out = ArrayList<AiBlankVerdict>(array.length())
        for (i in 0 until array.length()) {
            when (val item = array.opt(i)) {
                is JSONObject -> out.add(
                    AiBlankVerdict(
                        correct = parseBool(item.opt("correct") ?: item.opt("isCorrect") ?: item.opt("正确")),
                        reason = firstString(item, "reason", "explanation", "comment", "说明", "理由")
                    )
                )
                is Boolean -> out.add(AiBlankVerdict(item))
                is String -> out.add(AiBlankVerdict(parseBool(item), item))
            }
        }
        return out
    }

    private fun parseBool(value: Any?): Boolean? = when (value) {
        is Boolean -> value
        is Number -> value.toInt() != 0
        is String -> when (value.trim().lowercase()) {
            "true", "1", "yes", "correct", "right", "正确", "对", "是", "√" -> true
            "false", "0", "no", "incorrect", "wrong", "错误", "错", "否", "×" -> false
            else -> null
        }
        else -> null
    }

    private fun firstString(json: JSONObject, vararg keys: String): String {
        for (key in keys) {
            if (!json.has(key) || json.isNull(key)) continue
            val value = json.opt(key)?.toString()?.trim().orEmpty()
            if (value.isNotEmpty() && value != "null") return value
        }
        return ""
    }

    private fun stripFence(raw: String): String {
        val fence = Regex("""```(?:json)?\s*([\s\S]*?)```""", RegexOption.IGNORE_CASE).find(raw)
        return fence?.groupValues?.getOrNull(1) ?: raw
    }
}
