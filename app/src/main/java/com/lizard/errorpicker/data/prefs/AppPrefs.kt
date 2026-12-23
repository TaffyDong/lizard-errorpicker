package com.lizard.errorpicker.data.prefs

import android.content.Context

/** 轻量本地偏好存储：当前孩子、引导状态、套索提示、云端增强开关等 */
class AppPrefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("lizard_prefs", Context.MODE_PRIVATE)

    var currentChildId: String?
        get() = sp.getString(KEY_CURRENT_CHILD, null)
        set(v) = sp.edit().putString(KEY_CURRENT_CHILD, v).apply()

    var onboardingDone: Boolean
        get() = sp.getBoolean(KEY_ONBOARDING, false)
        set(v) = sp.edit().putBoolean(KEY_ONBOARDING, v).apply()

    var lassoHintShown: Boolean
        get() = sp.getBoolean(KEY_LASSO_HINT, false)
        set(v) = sp.edit().putBoolean(KEY_LASSO_HINT, v).apply()

    /** 云端 OCR/LLM 仅预留，默认关闭 */
    var cloudEnhanceEnabled: Boolean
        get() = sp.getBoolean(KEY_CLOUD, false)
        set(v) = sp.edit().putBoolean(KEY_CLOUD, v).apply()

    var pinEnabled: Boolean
        get() = sp.getBoolean(KEY_PIN_ENABLED, false)
        set(v) = sp.edit().putBoolean(KEY_PIN_ENABLED, v).apply()

    private companion object {
        const val KEY_CURRENT_CHILD = "current_child_id"
        const val KEY_ONBOARDING = "onboarding_done"
        const val KEY_LASSO_HINT = "lasso_hint_shown"
        const val KEY_CLOUD = "cloud_enhance_enabled"
        const val KEY_PIN_ENABLED = "pin_enabled"
    }
}
