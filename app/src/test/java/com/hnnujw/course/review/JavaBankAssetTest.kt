package com.hnnujw.course.review

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Java 程序设计教程综合练习题库：随包资产对账 + 填空题规则。 */
class JavaBankAssetTest {

    private fun spec() = BundledBanks.SPECS.first { it.bankName == "Java程序设计教程" }

    @Test
    fun `Java 题库资产存在且能被解析`() {
        val s = spec()
        val bank = parseJsonBank(loadAsset(s.assetPath))
        assertTrue("不应有被跳过的题：${bank.errors}", bank.errors.isEmpty())
        assertEquals(434, s.expectedCount)
        assertEquals(s.expectedCount, bank.questions.size)
        assertEquals(s.bankName, bank.name)
        assertEquals("id 必须唯一", bank.questions.size, bank.questions.map { it.id }.distinct().size)
        assertEquals(226, bank.questions.count { it.chapter == "单项选择题" })
        assertEquals(68, bank.questions.count { it.chapter == "判断题" })
        assertEquals(140, bank.questions.count { it.chapter == "填空题" })
        assertEquals(140, bank.questions.count { it.isFill })
        assertEquals(68, bank.questions.count { it.stem.endsWith("（  ）") && !it.isFill })
    }

    @Test
    fun `填空题没有选项且答案是非空文本`() {
        val fills = parseJsonBank(loadAsset(spec().assetPath)).questions.filter { it.isFill }
        fills.forEach { q ->
            assertTrue("填空题不应有选项：${q.id}", q.options.isEmpty())
            assertTrue("填空题答案为空：${q.id}", q.answer.isNotBlank())
        }
        assertEquals("1995", fills.first { it.id == "f1" }.answer)
        assertEquals("InputStream", fills.first { it.id == "f140" }.answer)
    }

    @Test
    fun `判断题映射为二选一单选`() {
        val qs = parseJsonBank(loadAsset(spec().assetPath)).questions.filter { it.chapter == "判断题" }
        qs.forEach { q ->
            assertEquals(listOf("正确", "错误"), q.options)
            assertTrue(q.answer == "A" || q.answer == "B")
            assertTrue(q.isSingle)
        }
        assertEquals("A", qs.first { it.id == "j1" }.answer)
        assertEquals("B", qs.first { it.id == "j8" }.answer)
    }

    @Test
    fun `每道题都有解析`() {
        val qs = parseJsonBank(loadAsset(spec().assetPath)).questions
        qs.forEach { q ->
            assertTrue("解析为空：${q.id}", q.explanation.isNotBlank())
        }
    }

    @Test
    fun `第92题答案修正为A`() {
        val qs = parseJsonBank(loadAsset(spec().assetPath)).questions
        val q = qs.first { it.id == "92" }
        assertEquals("A", q.answer)
        assertEquals("return  表达式;", q.options.first())
        assertTrue(q.explanation.contains("return"))
    }

    @Test
    fun `填空题型归一化与校验`() {
        assertEquals(ReviewQuestion.TYPE_FILL, normalizeType("fill"))
        assertEquals(ReviewQuestion.TYPE_FILL, normalizeType("填空题"))
        assertEquals(ReviewQuestion.TYPE_FILL, normalizeType("3"))
        val q = ReviewQuestion("f1", "fill", "Java 诞生于____年。", emptyList(), "1995", "填空题")
        assertTrue(q.isFill)
        assertTrue(q.validate().isEmpty())
        assertTrue(ReviewQuestion("f2", "fill", "x____", emptyList(), "", "c").validate().isNotEmpty())
        val json = JSONObject().put("id", "f1").put("type", "fill").put("stem", "x____")
            .put("options", org.json.JSONArray()).put("answer", "1995").put("chapter", "填空题")
        val parsed = ReviewQuestion.fromJson(json)
        assertTrue(parsed.isFill)
        assertEquals("1995", parsed.answer)
    }

    @Test
    fun `填空题判分忽略大小写全半角与空白`() {
        val q = ReviewQuestion("f1", "fill", "x____", emptyList(), "InputStream", "填空题")
        assertTrue(judgeAnswer(q, "InputStream"))
        assertTrue(judgeAnswer(q, " inputstream "))
        assertTrue(judgeAnswer(q, "ＩｎｐｕｔＳｔｒｅａｍ"))
        assertFalse(judgeAnswer(q, "OutputStream"))
        assertFalse(judgeAnswer(q, "   "))
    }

    @Test
    fun `填空题接受括号备选和分隔写法`() {
        assertTrue(fillAnswerMatches("OAK（Oak）", "Oak"))
        assertTrue(fillAnswerMatches("OAK（Oak）", "OAK"))
        assertTrue(fillAnswerMatches("main()（main）", "main"))
        assertTrue(fillAnswerMatches("%（百分号／取模运算符）", "%"))
        assertTrue(fillAnswerMatches("static、abstract、final", "abstract"))
        assertTrue(fillAnswerMatches("大括号\"{}\"", "{}"))
        assertFalse(fillAnswerMatches("1995", "1996"))
    }

    private fun loadAsset(path: String): String {
        val f = File(moduleDir(), "src/main/assets/$path")
        assertTrue("找不到题库资产：${f.absolutePath}", f.isFile)
        return f.readText(Charsets.UTF_8)
    }

    private fun moduleDir(): File {
        var d: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (d != null) {
            if (File(d, "src/main/assets").isDirectory) return d
            d = d.parentFile
        }
        return File(System.getProperty("user.dir") ?: ".")
    }
}
