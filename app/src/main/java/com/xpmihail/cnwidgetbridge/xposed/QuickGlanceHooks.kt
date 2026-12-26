package com.xpmihail.cnwidgetbridge.xposed

import android.content.pm.ApplicationInfo
import android.os.Bundle
import com.xpmihail.cnwidgetbridge.prefs.BridgePrefs
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

object QuickGlanceHooks {

    private val CN_TO_GLOBAL_PKG = mapOf(
        "com.coloros.alarmclock" to "com.oneplus.deskclock",
        "com.coloros.gallery3d" to "com.oneplus.gallery",
        "com.coloros.filemanager" to "com.oneplus.filemanager",
    )

    fun hook(lpparam: XC_LoadPackage.LoadPackageParam, prefs: XSharedPreferences) {
        val cnFallback = prefs.getBoolean(
            BridgePrefs.KEY_CN_CARD_FALLBACK,
            BridgePrefs.DEFAULT_CN_CARD_FALLBACK,
        )

        if (cnFallback) {
            runCatching {
                val apm = XposedHelpers.findClass(
                    "android.app.ApplicationPackageManager",
                    lpparam.classLoader,
                )
                val remapHook = object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val args = param.args ?: return
                        if (args.isNotEmpty() && args[0] is String) {
                            val remapped = CN_TO_GLOBAL_PKG[args[0] as String]
                            if (remapped != null) {
                                args[0] = remapped
                            }
                        }
                    }

                    override fun afterHookedMethod(param: MethodHookParam) {
                        val pkg = param.args?.firstOrNull() as? String ?: return
                        if (pkg != "com.oneplus.deskclock") return
                        val info = param.result as? ApplicationInfo ?: return
                        val meta = info.metaData?.let { Bundle(it) } ?: Bundle()
                        meta.putBoolean("launcher_plug_store_enable", true)
                        info.metaData = meta
                    }
                }
                XposedBridge.hookAllMethods(apm, "getApplicationInfo", remapHook)
                XposedBridge.hookAllMethods(apm, "getPackageInfo", remapHook)
                XposedEntry.log("Package remap + plug_store_enable hooked in com.coloros.assistantscreen")
            }.onFailure { XposedBridge.log(it) }
        }

        // Intercept dynamic CardService plugin ClassLoaders hosted inside Quick Glance.
        CardServiceHooks.hookDynamicLoaders(lpparam, prefs)
    }
}
