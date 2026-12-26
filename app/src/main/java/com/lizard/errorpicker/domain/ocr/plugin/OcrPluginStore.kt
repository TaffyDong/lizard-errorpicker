package com.lizard.errorpicker.domain.ocr.plugin

import android.content.Context
import java.io.File

/** 插件安装状态 */
enum class OcrPluginState { NOT_INSTALLED, INSTALLED_ENABLED, INSTALLED_DISABLED, CORRUPT }

/** 高精度 OCR 插件状态持久化（SharedPreferences `ocr_plugin`）。 */
class OcrPluginStore(context: Context) {

    private val app = context.applicationContext
    private val sp = app.getSharedPreferences("ocr_plugin", Context.MODE_PRIVATE)
    private val homeSp = app.getSharedPreferences("ocr_plugin_home", Context.MODE_PRIVATE)

    fun pluginDir(): File = File(app.filesDir, "ocr_plugin")
    fun modelFile(): File = File(pluginDir(), "model.litertlm")

    fun state(): OcrPluginState {
        val raw = sp.getString(KEY_STATE, OcrPluginState.NOT_INSTALLED.name) ?: OcrPluginState.NOT_INSTALLED.name
        val st = runCatching { OcrPluginState.valueOf(raw) }.getOrDefault(OcrPluginState.NOT_INSTALLED)
        if (st == OcrPluginState.INSTALLED_ENABLED || st == OcrPluginState.INSTALLED_DISABLED) {
            val f = modelFile()
            val expected = sp.getLong(KEY_MODEL_SIZE, -1L)
            if (!f.exists() || (expected > 0 && f.length() != expected)) {
                sp.edit().putString(KEY_STATE, OcrPluginState.CORRUPT.name).apply()
                return OcrPluginState.CORRUPT
            }
        }
        return st
    }

    fun isEnabled(): Boolean = state() == OcrPluginState.INSTALLED_ENABLED

    fun pluginName(): String = sp.getString(KEY_NAME, "") ?: ""
    fun pluginVersion(): String = sp.getString(KEY_VERSION, "") ?: ""
    fun modelSize(): Long = sp.getLong(KEY_MODEL_SIZE, 0L)
    fun modelSha256(): String = sp.getString(KEY_SHA, "") ?: ""
    fun license(): String = sp.getString(KEY_LICENSE, "") ?: ""
    fun installedAt(): Long = sp.getLong(KEY_INSTALLED_AT, 0L)

    fun saveInstalled(m: OcrPluginManifest) {
        sp.edit()
            .putString(KEY_STATE, OcrPluginState.INSTALLED_ENABLED.name)
            .putString(KEY_NAME, m.pluginName)
            .putString(KEY_VERSION, m.pluginVersion)
            .putLong(KEY_MODEL_SIZE, m.modelSize)
            .putString(KEY_SHA, m.modelSha256)
            .putString(KEY_LICENSE, m.license)
            .putLong(KEY_INSTALLED_AT, System.currentTimeMillis())
            .apply()
    }

    fun setEnabled(enabled: Boolean) {
        val cur = state()
        if (cur == OcrPluginState.INSTALLED_ENABLED || cur == OcrPluginState.INSTALLED_DISABLED) {
            sp.edit().putString(KEY_STATE, if (enabled) OcrPluginState.INSTALLED_ENABLED.name else OcrPluginState.INSTALLED_DISABLED.name).apply()
        }
    }

    fun delete() {
        runCatching { pluginDir().deleteRecursively() }
        sp.edit().clear().putString(KEY_STATE, OcrPluginState.NOT_INSTALLED.name).apply()
    }

    // 首页一次性轻量提示
    fun isHomeHintShown(): Boolean = homeSp.getBoolean(KEY_HOME_HINT, false)
    fun setHomeHintShown() = homeSp.edit().putBoolean(KEY_HOME_HINT, true).apply()

    private companion object {
        const val KEY_STATE = "state"
        const val KEY_NAME = "pluginName"
        const val KEY_VERSION = "pluginVersion"
        const val KEY_MODEL_SIZE = "modelSize"
        const val KEY_SHA = "modelSha256"
        const val KEY_LICENSE = "license"
        const val KEY_INSTALLED_AT = "installedAt"
        const val KEY_HOME_HINT = "home_hint_shown"
    }
}
