package com.xpmihail.cnwidgetbridge.xposed

import com.xpmihail.cnwidgetbridge.prefs.BridgePrefs
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

object WellbeingHooks {

    fun hook(lpparam: XC_LoadPackage.LoadPackageParam, prefs: XSharedPreferences) {
        val fixScreenTime = prefs.getBoolean(
            BridgePrefs.KEY_FIX_SCREEN_TIME,
            BridgePrefs.DEFAULT_FIX_SCREEN_TIME,
        )
        if (!fixScreenTime) return

        // Try direct known path first (fast path on ColorOS 16/17).
        val directHooked = runCatching {
            val cls = XposedHelpers.findClassIfExists(
                "com.coloros.digitalwellbeing.module.main.refact.overview.model.b",
                lpparam.classLoader,
            ) ?: return@runCatching false
            XposedHelpers.findAndHookMethod(
                cls,
                "e",
                XC_MethodReplacement.returnConstant(true),
            )
            XposedEntry.log("Hooked Digital Wellbeing overview.model.b.e() -> true")
            true
        }.getOrDefault(false)

        if (directHooked) return

        // Fallback: DexKit scan for the static boolean latch method under overview.model.
        runCatching {
            val resolved = DexKitResolver.resolveOrCache(lpparam.appInfo, "wellbeing_screentime") { bridge ->
                val map = mutableMapOf<String, String>()
                val method = bridge.findMethod {
                    searchPackages("com.coloros.digitalwellbeing.module.main")
                    matcher {
                        returnType = "boolean"
                        paramCount = 0
                        usingStrings("screen_time", "is_open")
                    }
                }.firstOrNull()
                if (method != null) {
                    map["cls"] = method.className
                    map["mtd"] = method.name
                }
                map
            }
            val clsName = resolved["cls"] ?: return
            val mtdName = resolved["mtd"] ?: return
            XposedHelpers.findAndHookMethod(
                clsName,
                lpparam.classLoader,
                mtdName,
                XC_MethodReplacement.returnConstant(true),
            )
            XposedEntry.log("DexKit hooked Digital Wellbeing $clsName.$mtdName() -> true")
        }.onFailure { XposedBridge.log(it) }
    }
}
