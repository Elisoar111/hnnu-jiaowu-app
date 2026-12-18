package com.hnnujw.course.review

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 题库解析与校验的单元测试。
 *
 * 参照 D:\zhiyu 的 question.dart 行为对齐：同样的输入必须得到同样的题目与同样的
 * 错误描述，否则"从知隅导出的题库在这边导入失败"这种问题会很难查。
 */
class ReviewQuestionTest {

    private fun bankJson(vararg questions: JSONObject) = JSONObject().apply {
        put("version", 2)
        put("name", "测试题库")
        put("questions", JSONArray().apply { questions.forEach { put(it) } })
    }.toString()

    private fun q(
        id: String = "1",
        type: String = "single",
        stem: String = "题干",
        options: List<String> = listOf("甲", "乙", "丙", "丁"),
        answer: String = "A",
        chapter: String = "第一章"
    ) = JSONObject().apply {
        put("id", id)
        put("type", type)
        put("stem", stem)
        put("options", JSONArray(options))
        put("answer", answer)
        put("chapter", chapter)
    }

    // —— 归一化

    @Test
    fun `答案归一化只保留大写字母`() {
        assertEquals("AC", normalizeAnswer("a、c"))
        assertEquals("ABD", normalizeAnswer("ABD"))
        // 题库里混入整句答案时只取字母，不把脏数据当答案
        assertEquals("AB", normalizeAnswer("正确答案：AB（多选）"))
        assertEquals("", normalizeAnswer("无"))
    }

    @Test
    fun `题型归一化兼容多种写法`() {
        assertEquals(ReviewQuestion.TYPE_SINGLE, normalizeType("single"))
        assertEquals(ReviewQuestion.TYPE_SINGLE, normalizeType("单选题"))
        assertEquals(ReviewQuestion.TYPE_SINGLE, normalizeType("单项选择"))
        assertEquals(ReviewQuestion.TYPE_SINGLE, normalizeType("1"))
        assertEquals(ReviewQuestion.TYPE_MULTI, normalizeType("multi"))
        assertEquals(ReviewQuestion.TYPE_MULTI, normalizeType("多选题"))
        assertEquals(ReviewQuestion.TYPE_MULTI, normalizeType("多项选择"))
        assertEquals(ReviewQuestion.TYPE_MULTI, normalizeType("2"))
        assertNull(normalizeType("判断题"))
    }

    // —— 解析

    @Test
    fun `解析标准结构并读取库名`() {
        val bank = parseJsonBank(bankJson(q(), q(id = "2", answer = "C")))
        assertTrue(bank.isValid)
        assertEquals("测试题库", bank.name)
        assertEquals(2, bank.questions.size)
        assertEquals("C", bank.questions[1].answer)
    }

    @Test
    fun `解析兼容纯中文顶层键`() {
        val content = """
            {"题目库":"中文键名","题目":[{"id":"1","题型":"单选","题干":"题干",
            "选项":["甲","乙"],"答案":"B","章节":"章"}]}
        """.trimIndent()
        val bank = parseJsonBank(content)
        assertTrue(bank.isValid)
        assertEquals("中文键名", bank.name)
        assertEquals(1, bank.questions.size)
        assertEquals("B", bank.questions.single().answer)
    }

    @Test
    fun `解析顶层为数组时用兜底名`() {
        val content = JSONArray().apply { put(q()) }.toString()
        val bank = parseJsonBank(content, fallbackName = "我的题库")
        assertEquals("我的题库", bank.name)
        assertEquals(1, bank.questions.size)
    }

    @Test
    fun `解析兼容中文键名`() {
        val content = """
            {"题目库":"中文键","题目":[{"id":"9","题型":"多选","题干":"中文题干",
            "选项":["一","二","三"],"答案":"AC","章节":"第二章","解析":"中文解析","来源":"教材"}]}
        """.trimIndent()
        val bank = parseJsonBank(content)
        assertTrue(bank.isValid)
        val question = bank.questions.single()
        assertEquals("中文题干", question.stem)
        assertEquals("AC", question.answer)
        assertEquals("第二章", question.chapter)
        assertEquals("中文解析", question.explanation)
        assertEquals("教材", question.source)
        assertTrue(question.isMulti)
    }

    @Test
    fun `解析兼容管道符分隔的选项`() {
        val content = """
            {"questions":[{"id":"1","stem":"s","options":"甲|乙|丙|丁","answer":"B"}]}
        """.trimIndent()
        val bank = parseJsonBank(content)
        assertTrue(bank.isValid)
        assertEquals(listOf("甲", "乙", "丙", "丁"), bank.questions.single().options)
    }

    @Test
    fun `非法 JSON 返回错误而不是抛异常`() {
        val bank = parseJsonBank("{ 这不是 json")
        assertFalse(bank.isValid)
        assertTrue(bank.questions.isEmpty())
    }

    @Test
    fun `空文件给出明确原因`() {
        val bank = parseJsonBank("   ")
        assertFalse(bank.isValid)
        assertEquals("文件内容为空", bank.errors.single())
    }

    @Test
    fun `缺 questions 键视为空题库`() {
        val bank = parseJsonBank("""{"name":"空的"}""")
        assertFalse(bank.isValid)
        assertEquals("题库里没有可用的题目", bank.errors.single())
    }

    // —— 校验

    @Test
    fun `坏题被丢弃并报告序号`() {
        val content = bankJson(q(id = "1"), q(id = "2", answer = "Z"))
        val bank = parseJsonBank(content)
        assertEquals(1, bank.questions.size)
        assertEquals(1, bank.errors.size)
        assertTrue(bank.errors.single().contains("第 2 条"))
        assertTrue(bank.errors.single().contains("id=2"))
    }

    @Test
    fun `校验拦截各类坏题`() {
        assertTrue(q(stem = " ").let { ReviewQuestion.fromJson(it).validate() }.isNotEmpty())
        assertTrue(
            q(options = listOf("只有一个")).let { ReviewQuestion.fromJson(it).validate() }
                .any { it.contains("选项少于 2") }
        )
        assertTrue(
            q(answer = "A").let { ReviewQuestion("x", "unknown", "s", listOf("甲", "乙"), "A", "c").validate() }
                .any { it.contains("题型不合法") }
        )
        // 单选给了多个答案
        assertTrue(
            ReviewQuestion("x", ReviewQuestion.TYPE_SINGLE, "s", listOf("甲", "乙", "丙"), "AB", "c")
                .validate().any { it.contains("单选题答案包含多个选项") }
        )
        // 多选只给一个答案
        assertTrue(
            ReviewQuestion("x", ReviewQuestion.TYPE_MULTI, "s", listOf("甲", "乙", "丙"), "A", "c")
                .validate().any { it.contains("至少包含 2") }
        )
        // 答案超出选项范围
        assertTrue(
            ReviewQuestion("x", ReviewQuestion.TYPE_SINGLE, "s", listOf("甲", "乙"), "C", "c")
                .validate().any { it.contains("超出选项范围") }
        )
    }

    @Test
    fun `正常题目校验通过`() {
        assertTrue(
            ReviewQuestion("x", ReviewQuestion.TYPE_MULTI, "s", listOf("甲", "乙", "丙", "丁"), "ABD", "c")
                .validate().isEmpty()
        )
    }

    // —— 往返

    @Test
    fun `题目序列化后可原样解析回来`() {
        val original = ReviewQuestion(
            id = "12", type = ReviewQuestion.TYPE_MULTI, stem = "题干", options = listOf("a", "b", "c"),
            answer = "AB", chapter = "章", explanation = "解析", source = "出处", tags = listOf("t1", "t2")
        )
        val again = ReviewQuestion.fromJson(original.toJson())
        assertEquals(original, again)
    }

    // —— AI 提示词

    @Test
    fun `提示词包含题干选项与正确答案`() {
        val question = ReviewQuestion(
            id = "1", type = ReviewQuestion.TYPE_SINGLE, stem = "中国的首都是？",
            options = listOf("北京", "上海"), answer = "A", chapter = "地理"
        )
        val prompt = AiPrompts.buildQuestionPrompt(question)
        assertTrue(prompt.contains("中国的首都是？"))
        assertTrue(prompt.contains("A. 北京"))
        assertTrue(prompt.contains("B. 上海"))
        assertTrue(prompt.contains("正确答案：A"))
        assertTrue(prompt.contains("地理"))
        // 没作答时问的是讲解思路
        assertTrue(prompt.contains("解题思路"))
    }

    @Test
    fun `答错时提示词点明要分析错因`() {
        val question = ReviewQuestion(
            id = "1", type = ReviewQuestion.TYPE_SINGLE, stem = "题干",
            options = listOf("甲", "乙"), answer = "A", chapter = ""
        )
        val prompt = AiPrompts.buildQuestionPrompt(question, userAnswer = "B")
        assertTrue(prompt.contains("我的作答：B"))
        assertTrue(prompt.contains("回答错误"))
        assertTrue(prompt.contains("为什么会选错"))
    }

    @Test
    fun `答对时提示词不含错因分析`() {
        val question = ReviewQuestion(
            id = "1", type = ReviewQuestion.TYPE_SINGLE, stem = "题干",
            options = listOf("甲", "乙"), answer = "A", chapter = ""
        )
        val prompt = AiPrompts.buildQuestionPrompt(question, userAnswer = "A")
        assertTrue(prompt.contains("回答正确"))
        assertFalse(prompt.contains("为什么会选错"))
        assertTrue(prompt.contains("关键点或易错点"))
    }

    @Test
    fun `系统提示词要求以题库答案为准且不擅自改答案`() {
        // 官方没有“题库权威性”约束，模型可能凭常识推翻有争议的题库答案；
        // 这里钉住教学口径：有疑点可以指出，但不能擅自改答案或编造信息。
        assertTrue(AiPrompts.SYSTEM_PROMPT.contains("以题目给出的正确答案为准"))
        assertTrue(AiPrompts.SYSTEM_PROMPT.contains("不要擅自改动答案"))
        assertTrue(AiPrompts.SYSTEM_PROMPT.contains("不要编造"))
    }

    // —— AI 输入框预填（用户「看到哪题就把题目作为提示词，等我补充」）

    private fun sampleQuestion(stem: String = "中国近现代史，是指（　）年以来的历史。") = ReviewQuestion(
        id = "1", type = ReviewQuestion.TYPE_SINGLE, stem = stem,
        options = listOf("1840", "1919", "1937", "1949"), answer = "A", chapter = "绪论"
    )

    @Test
    fun `预填文本带题干与作答但不含正确答案`() {
        val text = AiPrompts.buildPrefillText(sampleQuestion(), userAnswer = "C")
        assertTrue(text.contains("中国近现代史"))
        assertTrue(text.contains("我选了 C"))
        // 🔴 答案不能提前剧透 —— 它由 buildQuestionPrompt 在发请求时才给模型。
        assertFalse(text.contains("正确答案"))
        assertFalse(text.contains("1840"))
    }

    @Test
    fun `未作答时预填文本不含我选了`() {
        val text = AiPrompts.buildPrefillText(sampleQuestion())
        assertFalse(text.contains("我选了"))
    }

    @Test
    fun `预填以我想问结尾作为光标停靠点`() {
        val text = AiPrompts.buildPrefillText(sampleQuestion())
        assertTrue(text.trimEnd().endsWith("我想问："))
    }

    @Test
    fun `剥离预填后只剩用户补充`() {
        val q = sampleQuestion()
        val input = AiPrompts.buildPrefillText(q, "C") + "为什么 1937 年也算开端？"
        val extra = AiPrompts.stripPrefill(input, q, "C")
        // 剥干净后不能还留着题干（否则模型会把题干当用户提问重复收一遍）
        assertFalse(extra.contains("中国近现代史"))
        assertEquals("为什么 1937 年也算开端？", extra)
    }

    @Test
    fun `用户未改动预填时剥离结果为空`() {
        val q = sampleQuestion()
        // 原样发送（用户只想让 AI 讲题）⇒ 补充内容为空，走默认讲解分支
        assertEquals("", AiPrompts.stripPrefill(AiPrompts.buildPrefillText(q, "C"), q, "C"))
    }

    @Test
    fun `剥离不因正文含我想问而误伤`() {
        val q = sampleQuestion()
        val extra = "我想问：是不是1919年"
        val input = AiPrompts.buildPrefillText(q, "C") + extra
        // 用「前缀整体 removePrefix」而非「找最后一个『我想问：』」，
        // 用户正文里再写一次『我想问：』必须原样保留
        assertEquals(extra, AiPrompts.stripPrefill(input, q, "C"))
    }

    @Test
    fun `超长题干预填要截断`() {
        val long = "题".repeat(200)
        val text = AiPrompts.buildPrefillText(sampleQuestion(long))
        // 截断到 60 字 + 省略号，后面再跟「\n\n我想问：」
        assertTrue(text.contains("…"))
        assertTrue(
            "题干应被截断，实际长度 ${text.length}",
            text.length <= 60 + 1 + "\n\n我想问：".length
        )
        // 短题干不截断
        assertFalse(AiPrompts.buildPrefillText(sampleQuestion("短题干")).contains("…"))
    }

    @Test
    fun `对话历史长度受上限约束`() {
        // 8 轮足够覆盖单题追问，又不会把请求撑爆
        assertEquals(8, AiPrompts.HISTORY_LIMIT)
        val history = (1..20).map { AiChatClient.Turn.user("第${it}轮") }
        assertEquals(8, history.takeLast(AiPrompts.HISTORY_LIMIT).size)
        // 保留的是最近 8 轮，不是最早 8 轮
        assertEquals("第20轮", history.takeLast(AiPrompts.HISTORY_LIMIT).last().content)
    }
}
