package com.xpmihail.cnwidgetbridge.xposed

import com.xpmihail.cnwidgetbridge.prefs.BridgePrefs
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.util.Locale

object UmsHooks {

    private val IN_AIBRIEF_QUERY = ThreadLocal<Boolean>()

    fun hook(lpparam: XC_LoadPackage.LoadPackageParam, prefs: XSharedPreferences) {
        val fixAiBrief = prefs.getBoolean(
            BridgePrefs.KEY_FIX_AI_BRIEF_LOCALE,
            BridgePrefs.DEFAULT_FIX_AI_BRIEF_LOCALE,
        )
        if (!fixAiBrief) return

        runCatching {
            val providerClass = XposedHelpers.findClassIfExists(
                "com.pantanal.aiflow.provider.AiBriefContentProvider",
                lpparam.classLoader,
            ) ?: return

            XposedBridge.hookAllMethods(
                providerClass,
                "querySubscribeCardData",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        IN_AIBRIEF_QUERY.set(true)
                    }

                    override fun afterHookedMethod(param: MethodHookParam) {
                        IN_AIBRIEF_QUERY.remove()
                    }
                },
            )

            XposedBridge.hookAllMethods(Locale::class.java, "getDefault", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    if (IN_AIBRIEF_QUERY.get() == true) {
                        param.result = Locale.SIMPLIFIED_CHINESE
                    }
                }
            })

            XposedEntry.log("Hooked UMS AiBriefContentProvider.querySubscribeCardData locale")
        }.onFailure { XposedBridge.log(it) }
    }
}
