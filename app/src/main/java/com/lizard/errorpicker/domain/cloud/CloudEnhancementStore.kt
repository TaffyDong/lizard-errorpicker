package com.lizard.errorpicker.domain.cloud

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * 云端增强配置存储：优先 EncryptedSharedPreferences，异常回退普通 SharedPreferences。
 * 日志绝不打印 API Key。
 */
class CloudEnhancementStore(context: Context) {

    private val app = context.applicationContext
    private val sp: SharedPreferences = runCatching {
        val key = MasterKey.Builder(app).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(
            app, "cloud_enhance_secure", key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        ) as SharedPreferences
    }.getOrElse {
        Log.w("CloudStore", "EncryptedSharedPreferences 不可用，降级普通存储：${it.javaClass.simpleName}")
        app.getSharedPreferences("cloud_enhance", Context.MODE_PRIVATE)
    }

    fun load(): CloudEnhancementConfig = CloudEnhancementConfig(
        enabled = sp.getBoolean("enabled", false),
        baseUrl = sp.getString("baseUrl", "") ?: "",
        apiKey = sp.getString("apiKey", "") ?: "",
        model = sp.getString("model", "") ?: "",
        enhanceRedCircle = sp.getBoolean("enhanceRedCircle", true),
        enhanceOcr = sp.getBoolean("enhanceOcr", true),
        timeoutSec = sp.getInt("timeoutSec", 25),
        maxTokens = sp.getInt("maxTokens", 1024)
    )

    fun save(c: CloudEnhancementConfig) {
        sp.edit()
            .putBoolean("enabled", c.enabled)
            .putString("baseUrl", c.baseUrl)
            .putString("apiKey", c.apiKey)
            .putString("model", c.model)
            .putBoolean("enhanceRedCircle", c.enhanceRedCircle)
            .putBoolean("enhanceOcr", c.enhanceOcr)
            .putInt("timeoutSec", c.timeoutSec)
            .putInt("maxTokens", c.maxTokens)
            .apply()
    }

    fun clear() { sp.edit().clear().apply() }
}
