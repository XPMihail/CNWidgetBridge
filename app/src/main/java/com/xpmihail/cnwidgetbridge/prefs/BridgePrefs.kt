package com.xpmihail.cnwidgetbridge.prefs

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences

object ModuleStatus {
    /**
     * Hooked by XposedEntry when the module is active in LSPosed.
     */
    @JvmStatic
    fun isLspActive(): Boolean = false
}

object BridgePrefs {
    const val MODULE_PACKAGE = "com.xpmihail.cnwidgetbridge"
    const val PREFS_NAME = "cnwidgetbridge_prefs"

    const val KEY_QUICK_GLANCE_MODE = "quick_glance_mode"
    const val KEY_CN_CARD_FALLBACK = "cn_card_fallback"
    const val KEY_FIX_SCREEN_TIME = "fix_screen_time"
    const val KEY_FIX_AI_BRIEF_LOCALE = "fix_ai_brief_locale"
    const val KEY_FIX_CALCULATOR_CURRENCY = "fix_calculator_currency"
    const val KEY_AUTO_CHECK_UPDATES = "auto_check_updates"
    const val KEY_IGNORED_MISMATCH_PREFIX = "ignored_mismatch_"

    // Persisted Widget Setup Assistant state (survives app kill)
    const val KEY_ASSISTANT_ACTIVE = "assistant_active"
    const val KEY_ASSISTANT_STEP = "assistant_step"
    const val KEY_ASSISTANT_BACKUP_PATH = "assistant_backup_path"
    const val KEY_ASSISTANT_GLOBAL_APK = "assistant_global_apk"
    const val KEY_ASSISTANT_CN_APK = "assistant_cn_apk"
    const val KEY_ASSISTANT_CAPTURED_CN_COUNT = "assistant_captured_cn_count"
    const val KEY_CAPTURED_CN_UMS_VERSION = "captured_cn_ums_version"
    const val KEY_THEME_MODE = "theme_mode" // 0 = Auto, 1 = Light, 2 = Dark

    const val DEFAULT_QUICK_GLANCE_MODE = true
    const val DEFAULT_CN_CARD_FALLBACK = true
    const val DEFAULT_FIX_SCREEN_TIME = true
    const val DEFAULT_FIX_AI_BRIEF_LOCALE = true
    const val DEFAULT_FIX_CALCULATOR_CURRENCY = true
    const val DEFAULT_AUTO_CHECK_UPDATES = true

    /**
     * Opens world-readable SharedPreferences when LSPosed's New XSharedPreferences
     * is active, otherwise falls back to MODE_PRIVATE so the app never crashes
     * when launched without LSPosed enabled.
     */
    @Suppress("DEPRECATION")
    @SuppressLint("WorldReadableFiles")
    fun openUiPrefs(context: Context): SharedPreferences {
        return try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_WORLD_READABLE)
        } catch (_: SecurityException) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
    }
}
