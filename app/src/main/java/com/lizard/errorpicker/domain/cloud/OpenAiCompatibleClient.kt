package com.lizard.errorpicker.domain.cloud

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

interface OpenAiCompatibleClient {
    suspend fun chatVision(imageBase64Jpeg: String, prompt: String, jsonMode: Boolean = true): Result<String>
}

object CloudJsonUtil {
    /** 去除 ```json ... ``` 代码围栏，返回纯 JSON 文本 */
    fun stripCodeFence(s: String): String {
        val t = s.trim()
        if (t.startsWith("```")) {
            var body = t.removePrefix("```")
            // 去掉语言标记行
            val nl = body.indexOf('\n')
            if (nl >= 0 && !body.substring(0, nl).trim().contains("{")) body = body.substring(nl + 1)
            val end = body.lastIndexOf("```")
            if (end >= 0) body = body.substring(0, end)
            return body.trim()
        }
        return t
    }

    /** 从响应体解析 choices[0].message.content */
    fun extractContent(responseBody: String): String {
        val o = JSONObject(responseBody)
        val choices = o.getJSONArray("choices")
        if (choices.length() == 0) throw IOException("no choices")
        return choices.getJSONObject(0).getJSONObject("message").optString("content", "")
    }

    /** 从可能带围栏的 content 中提取 JSON 对象文本 */
    fun extractJsonObject(content: String): String {
        val s = stripCodeFence(content)
        val start = s.indexOf('{'); val end = s.lastIndexOf('}')
        if (start >= 0 && end > start) return s.substring(start, end + 1)
        return s
    }
}

/**
 * 基于 HttpURLConnection 的 OpenAI Chat Completions 兼容客户端（不引入 okhttp）。
 * 兼容 response_format 不支持时的 400 一次重试；日志绝不打印 API Key。
 */
class HttpOpenAiCompatibleClient(
    private val config: CloudEnhancementConfig,
    private val connectTimeoutMs: Int = (config.timeoutSec.coerceIn(1, 120)) * 1000,
    private val readTimeoutMs: Int = (config.timeoutSec.coerceIn(1, 120)) * 1000
) : OpenAiCompatibleClient {

    override suspend fun chatVision(imageBase64Jpeg: String, prompt: String, jsonMode: Boolean): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching { request(imageBase64Jpeg, prompt, jsonMode) }
        }

    private fun request(imageBase64Jpeg: String, prompt: String, jsonMode: Boolean): String {
        var useJsonMode = jsonMode
        var attempt = 0
        while (true) {
            val (code, body) = post(buildBody(imageBase64Jpeg, prompt, useJsonMode))
            if (code == 200) {
                val content = CloudJsonUtil.extractContent(body)
                if (content.isBlank()) throw IOException("empty content")
                return CloudJsonUtil.stripCodeFence(content)
            }
            if (code == 400 && useJsonMode && attempt == 0) {
                // 服务不支持 response_format → 去掉该字段重试一次
                useJsonMode = false; attempt++; continue
            }
            throw IOException("http $code")
        }
    }

    private fun buildBody(imageBase64Jpeg: String, prompt: String, jsonMode: Boolean): String {
        val contentArr = JSONArray()
            .put(JSONObject().put("type", "text").put("text", prompt))
            .put(
                JSONObject().put("type", "image_url")
                    .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$imageBase64Jpeg"))
            )
        val messages = JSONArray().put(
            JSONObject().put("role", "user").put("content", contentArr)
        )
        val body = JSONObject()
            .put("model", config.model)
            .put("messages", messages)
            .put("temperature", 0)
            .put("max_tokens", config.maxTokens)
        if (jsonMode) body.put("response_format", JSONObject().put("type", "json_object"))
        return body.toString()
    }

    private fun post(body: String): Pair<Int, String> {
        val url = URL(CloudEnhancementConfig.resolveChatCompletionsUrl(config.baseUrl))
        val conn = url.openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = connectTimeoutMs
            conn.readTimeout = readTimeoutMs
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Authorization", "Bearer ${config.apiKey}")
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            return code to text
        } finally {
            conn.disconnect()
        }
    }
}
