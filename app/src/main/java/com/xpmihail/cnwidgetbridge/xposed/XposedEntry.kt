package com.xpmihail.cnwidgetbridge.xposed

import com.xpmihail.cnwidgetbridge.prefs.BridgePrefs
import com.xpmihail.cnwidgetbridge.prefs.ModuleStatus
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

class XposedEntry : IXposedHookLoadPackage {

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        val pkg = lpparam.packageName

        // Self-hook so the UI can verify LSPosed activation immediately.
        if (pkg == BridgePrefs.MODULE_PACKAGE) {
            runCatching {
                XposedHelpers.findAndHookMethod(
                    ModuleStatus::class.java.name,
                    lpparam.classLoader,
                    "isLspActive",
                    XC_MethodReplacement.returnConstant(true),
                )
            }
            return
        }

        val prefs = XSharedPreferences(BridgePrefs.MODULE_PACKAGE, BridgePrefs.PREFS_NAME).apply {
            makeWorldReadable()
            reload()
        }

        when (pkg) {
            "com.android.launcher" -> LauncherHooks.hook(lpparam, prefs)
            "com.coloros.assistantscreen" -> QuickGlanceHooks.hook(lpparam, prefs)
            "com.nearme.instant.card" -> CardServiceHooks.hookClassLoader(
                lpparam.classLoader,
                pkg,
                lpparam.appInfo,
                prefs,
            )
            "com.oplus.pantanal.ums" -> UmsHooks.hook(lpparam, prefs)
            "com.coloros.digitalwellbeing" -> WellbeingHooks.hook(lpparam, prefs)
            "com.coloros.calculator",
            "com.oneplus.calculator",
            -> CalculatorHooks.hook(lpparam, prefs)
        }
    }

    companion object {
        fun log(msg: String) {
            XposedBridge.log("CNWidgetBridge: $msg")
        }
    }
}
