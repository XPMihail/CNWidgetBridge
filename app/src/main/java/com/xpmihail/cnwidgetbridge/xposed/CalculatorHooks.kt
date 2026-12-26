package com.xpmihail.cnwidgetbridge.xposed

import com.xpmihail.cnwidgetbridge.prefs.BridgePrefs
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

/**
 * Fixes OPPO Calculator's Currency Converter widget on Global/non-CN regions:
 *  1. Disables the `isOversea()` gate that causes `CurrencyConvertProvider` to return error code "4".
 *  2. Allows callers in `CurrencyConvertProvider.g(boolean)` / caller check.
 *  3. Replaces unsupported SIM MCC values (which cause NPE on null currency name) with `""`
 *     so Calculator falls back cleanly to its default currency pair.
 */
object CalculatorHooks {

    fun hook(lpparam: XC_LoadPackage.LoadPackageParam, prefs: XSharedPreferences) {
        val fixCalc = prefs.getBoolean(
            BridgePrefs.KEY_FIX_CALCULATOR_CURRENCY,
            BridgePrefs.DEFAULT_FIX_CALCULATOR_CURRENCY,
        )
        if (!fixCalc) return

        // 1. Always hook CurrencyConvertProvider caller check if present.
        runCatching {
            val providerCls = XposedHelpers.findClassIfExists(
                "com.android.calculator2.data.provider.CurrencyConvertProvider",
                lpparam.classLoader,
            )
            if (providerCls != null) {
                XposedBridge.hookAllMethods(
                    providerCls,
                    "g",
                    XC_MethodReplacement.returnConstant(true),
                )
            }
        }

        // 2. Resolve obfuscated isOversea & SIM MCC methods via DexKit (cached per APK version).
        val resolved = DexKitResolver.resolveOrCache(lpparam.appInfo, "calc_currency") { bridge ->
            val out = mutableMapOf<String, String>()

            // Find SIM MCC helper (calls TelephonyManager / returns String MCC near currency_infomulti).
            val mccMethod = bridge.findMethod {
                matcher {
                    returnType = "java.lang.String"
                    paramCount = 0
                    usingStrings("gsm.sim.operator.numeric")
                }
            }.firstOrNull()
            if (mccMethod != null) {
                out["mcc_cls"] = mccMethod.className
                out["mcc_mtd"] = mccMethod.name
            }

            // Find isOversea() helper (returns boolean, references ro.vendor.oplus.regionmark / exp_region).
            val overseaMethod = bridge.findMethod {
                matcher {
                    returnType = "boolean"
                    paramCount = 0
                    usingStrings("ro.vendor.oplus.regionmark")
                }
            }.firstOrNull()
            if (overseaMethod != null) {
                out["oversea_cls"] = overseaMethod.className
                out["oversea_mtd"] = overseaMethod.name
            }

            out
        }

        // Apply resolved or fallback ColorOS 17 Calculator hooks.
        val overseaCls = resolved["oversea_cls"] ?: "u20"
        val overseaMtd = resolved["oversea_mtd"] ?: "b"
        runCatching {
            val cls = XposedHelpers.findClassIfExists(overseaCls, lpparam.classLoader)
            if (cls != null) {
                XposedBridge.hookAllMethods(cls, overseaMtd, XC_MethodReplacement.returnConstant(false))
            }
        }

        // Known lambda wrapper on ColorOS 17 Calculator (`t20.invoke()`).
        runCatching {
            val t20 = XposedHelpers.findClassIfExists("t20", lpparam.classLoader)
            if (t20 != null) {
                XposedBridge.hookAllMethods(t20, "invoke", object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val fieldA = runCatching {
                            XposedHelpers.getIntField(param.thisObject, "a")
                        }.getOrNull()
                        if (fieldA == 12) {
                            param.result = java.lang.Boolean.FALSE
                        }
                    }
                })
            }
        }

        val mccCls = resolved["mcc_cls"] ?: "le1"
        val mccMtd = resolved["mcc_mtd"] ?: "r"
        runCatching {
            val cls = XposedHelpers.findClassIfExists(mccCls, lpparam.classLoader)
            if (cls != null) {
                XposedBridge.hookAllMethods(cls, mccMtd, XC_MethodReplacement.returnConstant(""))
            }
        }

        XposedEntry.log("Hooked Calculator (${lpparam.packageName}): oversea=$overseaCls.$overseaMtd, mcc=$mccCls.$mccMtd")
    }
}
