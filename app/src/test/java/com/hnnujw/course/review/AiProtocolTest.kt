package com.hnnujw.course.review

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * DeepSeek 协议层回归测试（对照官方文档 2026-12-18 版）。
 *
 * 重点钉住四类曾经“不报错但行为错”的问题：
 *  1. 思考模式默认开启 —— 快速模式必须显式发送 `thinking.type = disabled`；
 *  2. 思考模式下 `temperature` 不生效 —— 不应发送；
 *  3. usage 与正文可能在同一 chunk，不能解析到正文就丢掉 usage；
 *  4. `finish_reason = length` 要能传回界面提示“回答不完整”。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AiProtocolTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
        Dispatchers.resetMain()
    }

    private fun config(thinking: Boolean = false) = AiConfig(
        baseUrl = "http://127.0.0.1:${server.port}",
        apiKey = "sk-test",
        thinking = thinking
    )

    @Test
    fun `快速模式显式关闭思考且发送 temperature`() {
        val body = AiChatProtocol.buildChatBody(
            model = "deepseek-flash",
            systemPrompt = "sys",
            userPrompt = "q",
            history = emptyList(),
            stream = true,
            includeUsage = true,
            thinking = false,
            maxTokens = 1200
        )
        assertEquals("disabled", body.getJSONObject("thinking").getString("type"))
        assertFalse(body.has("reasoning_effort"))
        assertTrue(body.has("temperature"))
        assertEquals(1200, body.getInt("max_tokens"))
        assertTrue(body.getJSONObject("stream_options").getBoolean("include_usage"))
    }

    @Test
    fun `深度思考模式启用 effort 且不发送 temperature`() {
        val body = AiChatProtocol.buildChatBody(
            model = "deepseek-flash",
            systemPrompt = "sys",
            userPrompt = "q",
            history = emptyList(),
            stream = true,
            includeUsage = false,
            thinking = true,
            maxTokens = 8192
        )
        assertEquals("enabled", body.getJSONObject("thinking").getString("type"))
        assertEquals("high", body.getString("reasoning_effort"))
        assertFalse("思考模式下 temperature 不生效，不应发送", body.has("temperature"))
        assertEquals(8192, body.getInt("max_tokens"))
        assertFalse(body.has("stream_options"))
    }

    @Test
    fun `历史消息只带 role 与 content 且受上限约束`() {
        val history = (1..12).map { index ->
            if (index % 2 == 1) AiChatClient.Turn.user("问$index") else AiChatClient.Turn.assistant("答$index")
        }
        val body = AiChatProtocol.buildChatBody(
            model = "deepseek-flash",
            systemPrompt = "sys",
            userPrompt = "当前问题",
            history = history,
            stream = false,
            includeUsage = false,
            thinking = false,
            maxTokens = 1200
        )
        val messages = body.getJSONArray("messages")
        // system + 最近 8 条历史 + 当前 user
        assertEquals(1 + AiPrompts.HISTORY_LIMIT + 1, messages.length())
        assertEquals("system", messages.getJSONObject(0).getString("role"))
        assertEquals("当前问题", messages.getJSONObject(messages.length() - 1).getString("content"))
        for (i in 1 until messages.length() - 1) {
            val message = messages.getJSONObject(i)
            assertTrue(message.has("role"))
            assertTrue(message.has("content"))
            assertFalse("无 tools 时不应回传 reasoning_content", message.has("reasoning_content"))
        }
    }

    @Test
    fun `测试连接请求固定关闭思考`() {
        val body = AiChatProtocol.buildProbeBody("deepseek-flash", 32)
        assertEquals("disabled", body.getJSONObject("thinking").getString("type"))
        assertFalse(body.getBoolean("stream"))
        assertEquals(32, body.getInt("max_tokens"))
        val message = body.getJSONArray("messages").getJSONObject(0)
        assertEquals("user", message.getString("role"))
    }

    @Test
    fun `SSE chunk 同时包含正文与 usage 时两者都保留`() {
        val payload = """
            {"choices":[{"delta":{"content":"答案"},"finish_reason":"length"}],
             "usage":{"prompt_tokens":7,"completion_tokens":3,"total_tokens":10}}
        """.trimIndent()
        val chunk = AiChatProtocol.parseSseChunk(payload)
        assertNotNull(chunk)
        assertEquals("答案", chunk!!.content)
        assertEquals("length", chunk.finishReason)
        assertEquals(10, chunk.usage?.totalTokens)

        // 解析器也必须同时回调正文、finish_reason 与 usage。
        val contents = ArrayList<String>()
        val finishes = ArrayList<String>()
        var usage: AiUsage? = null
        val parser = SseParser(
            onContent = { contents.add(it) },
            onFinish = { finishes.add(it) },
            onUsage = { usage = it }
        )
        parser.feed("data: $payload")
        parser.feed("")
        parser.feed("data: [DONE]")
        parser.close()
        assertEquals(listOf("答案"), contents)
        assertEquals(listOf("length"), finishes)
        assertEquals(10, usage?.totalTokens)
    }

    @Test
    fun `端到端发送快速模式请求并带回 finish_reason`() = runBlocking {
        val body = listOf(
            "data: {\"choices\":[{\"delta\":{\"content\":\"结论\"}}]}\n",
            "\n",
            "data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"length\"}],",
            "\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5,\"total_tokens\":15}}\n",
            "\n",
            "data: [DONE]\n",
            "\n"
        ).joinToString("")
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(body)
        )
        val result = AiChatClient.askFreeform(config = config(), prompt = "讲讲这题")
        assertTrue("期望成功，实际 $result", result is AiChatClient.Result.Success)
        val success = result as AiChatClient.Result.Success
        assertEquals("结论", success.text)
        assertEquals("length", success.finishReason)
        assertEquals(15, success.usage?.totalTokens)

        val request = server.takeRequest()
        assertEquals("text/event-stream", request.getHeader("Accept"))
        val sent = JSONObject(request.body.readUtf8())
        assertEquals("disabled", sent.getJSONObject("thinking").getString("type"))
    }

    @Test
    fun `深度思考只吐思考且 length 时给出明确错误`() = runBlocking {
        val body = listOf(
            "data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"先想一想\"},\"finish_reason\":\"length\"}],",
            "\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":5,\"total_tokens\":15}}\n",
            "\n",
            "data: [DONE]\n",
            "\n"
        ).joinToString("")
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(body)
        )
        val result = AiChatClient.askFreeform(config = config(thinking = true), prompt = "讲讲")
        assertTrue(result is AiChatClient.Result.Failure)
        val message = (result as AiChatClient.Result.Failure).message
        assertTrue("应提示长度与关闭深度思考，实际：$message", message.contains("长度") && message.contains("深度思考"))
        val sent = JSONObject(server.takeRequest().body.readUtf8())
        assertEquals("enabled", sent.getJSONObject("thinking").getString("type"))
    }

    @Test
    fun `测试连接请求关闭思考并能识别不可解析的 200 响应`() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"choices":[{"message":{"content":"连接正常"}}]}""")
        )
        val ok = AiChatClient.testConnection(config())
        assertTrue(ok.ok)
        assertEquals("连接正常", ok.reply)
        val sent = JSONObject(server.takeRequest().body.readUtf8())
        assertEquals("disabled", sent.getJSONObject("thinking").getString("type"))
        assertEquals(32, sent.getInt("max_tokens"))

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("<html>gateway</html>")
        )
        val bad = AiChatClient.testConnection(config())
        assertFalse(bad.ok)
        assertTrue(bad.error.contains("无法解析"))
    }

    @Test
    fun `重试策略包含超时 408 与网关超时 504`() {
        assertTrue(AiChatClient.RetryPolicy.shouldRetry(408, ioError = false))
        assertTrue(AiChatClient.RetryPolicy.shouldRetry(504, ioError = false))
        assertFalse(AiChatClient.RetryPolicy.shouldRetry(400, ioError = false))
        assertFalse(AiChatClient.RetryPolicy.shouldRetry(422, ioError = false))
    }

    @Test
    fun `HTTP 错误码优先展示服务端消息 否则给出官方错误码对应文案`() {
        assertEquals(
            "模型不存在",
            AiChatProtocol.httpMessage(422, """{"error":{"message":"模型不存在"}}""")
        )
        assertTrue(AiChatProtocol.httpMessage(422, "").contains("参数错误"))
        assertTrue(AiChatProtocol.httpMessage(408, "").contains("超时"))
        assertTrue(AiChatProtocol.httpMessage(413, "").contains("过大"))
        assertTrue(AiChatProtocol.httpMessage(503, "").contains("暂时不可用"))
    }

    @Test
    fun `AiConfig 默认不开启深度思考`() {
        assertFalse(AiConfig().thinking)
    }

    @Test
    fun `取消协程会主动取消在途 HTTP 请求`() = runBlocking {
        // 服务端迟迟不回头部：如果客户端只取消协程、不取消 OkHttp Call，
        // job.cancelAndJoin() 会一直等到读超时。这里验证它会立刻退出。
        server.enqueue(
            MockResponse()
                .setHeadersDelay(2, TimeUnit.SECONDS)
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody("data: [DONE]\n\n")
        )
        val job = launch(Dispatchers.Default) {
            AiChatClient.askFreeform(config(), "hi")
        }
        assertNotNull("请求应已到达 MockWebServer", server.takeRequest(2, TimeUnit.SECONDS))
        withTimeout(1_500) {
            job.cancelAndJoin()
        }
        assertTrue(job.isCancelled)
    }
}
