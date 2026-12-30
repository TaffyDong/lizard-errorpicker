package com.lizard.errorpicker

import com.lizard.errorpicker.data.model.NormRect
import com.lizard.errorpicker.data.model.RedCircleCandidate
import com.lizard.errorpicker.domain.cloud.CloudEnhancementConfig
import com.lizard.errorpicker.domain.cloud.CloudJsonUtil
import com.lizard.errorpicker.domain.cloud.CloudRedCircleFusion
import com.lizard.errorpicker.domain.cloud.HttpOpenAiCompatibleClient
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.util.Collections

/** 轻量 HTTP Mock（基于 ServerSocket，避免依赖 com.sun.*），responder(body, count) -> (code, body) */
private class MockHttpServer(private val responder: (String, Int) -> Pair<Int, String>) : Closeable {
    private val serverSocket = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
    val port: Int = serverSocket.localPort
    @Volatile private var closed = false
    @Volatile var count = 0
    private val thread = Thread {
        while (!closed) {
            val s = try { serverSocket.accept() } catch (e: Throwable) { break }
            try {
                count++
                val body = readRequest(s)
                val (code, resp) = responder(body, count)
                val rb = resp.toByteArray(Charsets.UTF_8)
                val head = "HTTP/1.1 $code ${if (code == 200) "OK" else "ERR"}\r\n" +
                    "Content-Type: application/json\r\nContent-Length: ${rb.size}\r\nConnection: close\r\n\r\n"
                s.getOutputStream().use { out -> out.write(head.toByteArray()); out.write(rb); out.flush() }
            } catch (_: Throwable) {
            } finally { runCatching { s.close() } }
        }
    }.apply { isDaemon = true; start() }

    private fun readRequest(s: java.net.Socket): String {
        val input = s.getInputStream()
        val buf = ByteArrayOutputStream()
        while (true) {
            val b = input.read(); if (b < 0) break; buf.write(b)
            if (buf.toString("ISO-8859-1").endsWith("\r\n\r\n")) break
        }
        val header = buf.toString("ISO-8859-1")
        val cl = Regex("(?i)content-length:\\s*(\\d+)").find(header)?.groupValues?.get(1)?.toInt() ?: 0
        val body = ByteArray(cl); var read = 0
        while (read < cl) { val n = input.read(body, read, cl - read); if (n < 0) break; read += n }
        return String(body, 0, read, Charsets.UTF_8)
    }

    override fun close() { closed = true; runCatching { serverSocket.close() } }
}

class CloudEnhancementTest {

    private fun cfg(port: Int, timeoutSec: Int = 3) = CloudEnhancementConfig(
        enabled = true, baseUrl = "http://127.0.0.1:$port/v1", apiKey = "sk-test", model = "m", timeoutSec = timeoutSec
    )

    private fun okJson(content: String) =
        "{\"choices\":[{\"message\":{\"content\":${org.json.JSONObject.quote(content)}}}]}"

    @Test
    fun endpointNormalization() {
        assertEquals("https://a/v1/chat/completions", CloudEnhancementConfig.resolveChatCompletionsUrl("https://a/v1"))
        assertEquals("https://a/v1/chat/completions", CloudEnhancementConfig.resolveChatCompletionsUrl("https://a/v1/"))
        assertEquals("https://a/v1/chat/completions", CloudEnhancementConfig.resolveChatCompletionsUrl("https://a/v1/chat/completions"))
        assertEquals("https://a/v1/chat/completions", CloudEnhancementConfig.resolveChatCompletionsUrl("https://a/v1/chat/completions/"))
    }

    @Test
    fun client_normalResponse() {
        MockHttpServer { _, _ -> 200 to okJson("{\"text\":\"hello\"}") }.use { srv ->
            val r = runBlocking { HttpOpenAiCompatibleClient(cfg(srv.port)).chatVision("x", "p", true) }
            assertTrue(r.isSuccess)
            assertTrue(r.getOrThrow().contains("hello"))
        }
    }

    @Test
    fun client_401_fails() {
        MockHttpServer { _, _ -> 401 to "unauthorized" }.use { srv ->
            val r = runBlocking { HttpOpenAiCompatibleClient(cfg(srv.port)).chatVision("x", "p", true) }
            assertTrue(r.isFailure)
        }
    }

    @Test
    fun client_nonJson_fails() {
        MockHttpServer { _, _ -> 200 to "not a json at all" }.use { srv ->
            val r = runBlocking { HttpOpenAiCompatibleClient(cfg(srv.port)).chatVision("x", "p", true) }
            assertTrue(r.isFailure)
        }
    }

    @Test
    fun client_emptyContent_fails() {
        MockHttpServer { _, _ -> 200 to okJson("") }.use { srv ->
            val r = runBlocking { HttpOpenAiCompatibleClient(cfg(srv.port)).chatVision("x", "p", true) }
            assertTrue(r.isFailure)
        }
    }

    @Test
    fun client_responseFormat400_retriesWithoutField() {
        val bodies = Collections.synchronizedList(ArrayList<String>())
        MockHttpServer { body, _ ->
            bodies.add(body)
            if (body.contains("response_format")) 400 to "unsupported response_format"
            else 200 to okJson("{\"ok\":true}")
        }.use { srv ->
            val r = runBlocking { HttpOpenAiCompatibleClient(cfg(srv.port)).chatVision("x", "p", true) }
            assertTrue(r.isSuccess)
            assertEquals(2, bodies.size)
            assertTrue(bodies[0].contains("response_format"))
            assertTrue(!bodies[1].contains("response_format"))
        }
    }

    @Test
    fun client_timeout_fails() {
        MockHttpServer { _, _ -> Thread.sleep(2500); 200 to okJson("late") }.use { srv ->
            val r = runBlocking { HttpOpenAiCompatibleClient(cfg(srv.port, timeoutSec = 1)).chatVision("x", "p", true) }
            assertTrue(r.isFailure)
        }
    }

    @Test
    fun fusion_keepsStrongLocal_addsCloudExtra_replacesWeak() {
        val strong = RedCircleCandidate(0.2f, 0.2f, 0.05f, 0.05f, 0.95f, 0f, false)
        val weak = RedCircleCandidate(0.6f, 0.6f, 0.05f, 0.05f, 0.4f, 0f, false)
        val cloud = listOf(
            CloudRedCircleFusion.CloudBox(CloudRedCircleFusion.rectOf(strong), isCross = true, confidence = 0.99f),
            CloudRedCircleFusion.CloudBox(CloudRedCircleFusion.rectOf(weak), isCross = true, confidence = 0.9f),
            CloudRedCircleFusion.CloudBox(NormRect(0.85f, 0.85f, 0.95f, 0.95f), isCross = false, confidence = 0.8f)
        )
        val out = CloudRedCircleFusion.fuse(listOf(strong, weak), cloud)
        assertEquals(3, out.size)
        assertTrue(out.any { it.confidence >= 0.95f && !it.isCross })
        assertTrue(out.any { it.isCross && it.confidence >= 0.9f })
    }

    @Test
    fun resolveModelsUrl_normalizesBaseUrl() {
        assertEquals("https://a/v1/models", CloudEnhancementConfig.resolveModelsUrl("https://a/v1"))
        assertEquals("https://a/v1/models", CloudEnhancementConfig.resolveModelsUrl("https://a/v1/"))
        assertEquals("https://a/v1/models", CloudEnhancementConfig.resolveModelsUrl("https://a/v1/models"))
        assertEquals("https://a/v1/models", CloudEnhancementConfig.resolveModelsUrl("https://a/v1/models/"))
        // 传入完整 chat/completions 路径时先剥离再拼 /models
        assertEquals("https://a/v1/models", CloudEnhancementConfig.resolveModelsUrl("https://a/v1/chat/completions"))
        assertEquals("", CloudEnhancementConfig.resolveModelsUrl(""))
    }

    @Test
    fun parseModelIds_dedupes_sorts_skipsBlank() {
        val body = "{\"object\":\"list\",\"data\":[" +
            "{\"id\":\"b-model\"},{\"id\":\"a-model\"},{\"id\":\"b-model\"},{\"id\":\"\"},{\"object\":\"model\"}]}"
        assertEquals(listOf("a-model", "b-model"), CloudJsonUtil.parseModelIds(body))
    }

    @Test
    fun parseModelIds_missingData_throws() {
        var failed = false
        try { CloudJsonUtil.parseModelIds("{\"object\":\"list\"}") } catch (e: Exception) { failed = true }
        assertTrue(failed)
    }

    @Test
    fun parseModelIds_emptyData_returnsEmpty() {
        assertTrue(CloudJsonUtil.parseModelIds("{\"object\":\"list\",\"data\":[]}").isEmpty())
    }

    @Test
    fun client_listModels_normalResponse() {
        val body = "{\"object\":\"list\",\"data\":[{\"id\":\"gpt-4o\"},{\"id\":\"gpt-4o-mini\"}]}"
        MockHttpServer { _, _ -> 200 to body }.use { srv ->
            val r = runBlocking { HttpOpenAiCompatibleClient(cfg(srv.port)).listModels() }
            assertTrue(r.isSuccess)
            assertEquals(listOf("gpt-4o", "gpt-4o-mini"), r.getOrThrow())
        }
    }

    @Test
    fun client_listModels_401_fails() {
        MockHttpServer { _, _ -> 401 to "unauthorized" }.use { srv ->
            val r = runBlocking { HttpOpenAiCompatibleClient(cfg(srv.port)).listModels() }
            assertTrue(r.isFailure)
        }
    }
}
