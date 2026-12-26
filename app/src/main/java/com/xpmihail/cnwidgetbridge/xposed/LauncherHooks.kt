package com.xpmihail.cnwidgetbridge.xposed

import android.content.pm.ApplicationInfo
import android.os.Bundle
import com.xpmihail.cnwidgetbridge.prefs.BridgePrefs
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

object LauncherHooks {

    fun hook(lpparam: XC_LoadPackage.LoadPackageParam, prefs: XSharedPreferences) {
        val quickGlanceEnabled = prefs.getBoolean(
            BridgePrefs.KEY_QUICK_GLANCE_MODE,
            BridgePrefs.DEFAULT_QUICK_GLANCE_MODE,
        )

        // 1. Expose Quick Glance as a supported Shelf/Minus-One provider in Launcher.
        if (quickGlanceEnabled) {
            runCatching {
                val apm = XposedHelpers.findClass(
                    "android.app.ApplicationPackageManager",
                    lpparam.classLoader,
                )
                XposedBridge.hookAllMethods(apm, "getApplicationInfo", object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val requestedPkg = param.args?.firstOrNull() as? String ?: return
                        if (requestedPkg != "com.coloros.assistantscreen") return
                        val info = param.result as? ApplicationInfo ?: return
                        val meta = info.metaData?.let { Bundle(it) } ?: Bundle()
                        meta.putBoolean("support_shelf_assistant_screen", true)
                        meta.putBoolean("com.oplus.assistantscreen.support.export_shelf", true)
                        info.metaData = meta
                    }
                })
                XposedEntry.log("Quick Glance metadata enabled in com.android.launcher")
            }.onFailure { XposedBridge.log(it) }
        }

        // 2. Intercept dynamic CardService plugin ClassLoaders hosted inside Launcher.
        CardServiceHooks.hookDynamicLoaders(lpparam, prefs)
    }
}
