package com.lizard.errorpicker.domain.cloud

/** 云端增强配置（默认全关） */
data class CloudEnhancementConfig(
    val enabled: Boolean = false,
    val baseUrl: String = "",
    val apiKey: String = "",
    val model: String = "",
    val enhanceRedCircle: Boolean = true,
    val enhanceOcr: Boolean = true,
    val timeoutSec: Int = 25,
    val maxTokens: Int = 1024
) {
    val usable: Boolean get() = enabled && baseUrl.isNotBlank() && apiKey.isNotBlank() && model.isNotBlank()

    companion object {
        /** endpoint 规范化：/v1 或 /v1/ → 拼 /chat/completions；也允许直接完整路径（去重） */
        fun resolveChatCompletionsUrl(baseUrl: String): String {
            var u = baseUrl.trim()
            if (u.isEmpty()) return ""
            u = u.trimEnd('/')
            if (u.endsWith("/chat/completions")) return u
            return "$u/chat/completions"
        }
    }
}
