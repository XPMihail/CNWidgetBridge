package com.xpmihail.cnwidgetbridge.xposed

import android.content.pm.ApplicationInfo
import android.text.TextUtils
import com.xpmihail.cnwidgetbridge.prefs.BridgePrefs
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XSharedPreferences
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import org.json.JSONObject
import java.util.Collections

object CardServiceHooks {

    private val USE_CN_HOST = ThreadLocal<Boolean>()
    private val HOOKED_LOADERS: MutableSet<ClassLoader> =
        Collections.synchronizedSet(HashSet())

    fun hookDynamicLoaders(lpparam: XC_LoadPackage.LoadPackageParam, prefs: XSharedPreferences) {
        val hostPkg = lpparam.packageName
        runCatching {
            val baseDex = XposedHelpers.findClass(
                "dalvik.system.BaseDexClassLoader",
                lpparam.classLoader,
            )
            val dexHook = object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val loader = param.thisObject as? ClassLoader ?: return
                    hookClassLoader(loader, hostPkg, null, prefs)
                }
            }
            XposedBridge.hookAllConstructors(baseDex, dexHook)
            XposedBridge.hookAllMethods(baseDex, "addDexPath", dexHook)

            val loadedApk = XposedHelpers.findClass("android.app.LoadedApk", lpparam.classLoader)
            XposedBridge.hookAllMethods(loadedApk, "getClassLoader", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val pkg = runCatching {
                        XposedHelpers.callMethod(param.thisObject, "getPackageName") as? String
                    }.getOrNull()
                    if (pkg == "com.nearme.instant.card") {
                        val loader = param.result as? ClassLoader ?: return
                        hookClassLoader(loader, hostPkg, null, prefs)
                    }
                }
            })
        }.onFailure { XposedBridge.log(it) }

        hookClassLoader(lpparam.classLoader, hostPkg, lpparam.appInfo, prefs)
    }

    fun hookClassLoader(
        classLoader: ClassLoader?,
        hostPkg: String,
        appInfo: ApplicationInfo?,
        prefs: XSharedPreferences,
    ) {
        if (classLoader == null) return
        val fixScreenTime = prefs.getBoolean(
            BridgePrefs.KEY_FIX_SCREEN_TIME,
            BridgePrefs.DEFAULT_FIX_SCREEN_TIME,
        )
        val fixAiBrief = prefs.getBoolean(
            BridgePrefs.KEY_FIX_AI_BRIEF_LOCALE,
            BridgePrefs.DEFAULT_FIX_AI_BRIEF_LOCALE,
        )
        val cnFallback = prefs.getBoolean(
            BridgePrefs.KEY_CN_CARD_FALLBACK,
            BridgePrefs.DEFAULT_CN_CARD_FALLBACK,
        )
        if (!fixScreenTime && !fixAiBrief && !cnFallback) return

        runCatching {
            // Quick presence check for CardService classes in this ClassLoader.
            val configModuleClass = XposedHelpers.findClassIfExists(
                "org.hapjs.render.jsruntime.module.ConfigurationModule",
                classLoader,
            )
            val qo0Class = XposedHelpers.findClassIfExists("a.a.a.v110110.qo0", classLoader)
            if (configModuleClass == null && qo0Class == null) return

            if (!HOOKED_LOADERS.add(classLoader)) return

            if (cnFallback && qo0Class != null) {
                hookCnFallback(classLoader, fixScreenTime)
            } else if (fixScreenTime && qo0Class != null) {
                hookPreserveWhitelistOnly(classLoader)
            }

            if (fixAiBrief && configModuleClass != null) {
                hookAiBriefLocale(configModuleClass)
            }

            XposedEntry.log("CardService hooked in $hostPkg (cnFallback=$cnFallback, screenTime=$fixScreenTime, aiBrief=$fixAiBrief)")
        }.onFailure { XposedBridge.log(it) }
    }

    private fun hookPreserveWhitelistOnly(classLoader: ClassLoader) {
        val l3Class = XposedHelpers.findClassIfExists("a.a.a.v110110.L3", classLoader) ?: return
        XposedBridge.hookAllMethods(l3Class, "a", createConfigPreserveHook())
    }

    private fun hookCnFallback(classLoader: ClassLoader, preserveWhitelist: Boolean) {
        // 1. Host override when USE_CN_HOST ThreadLocal is active.
        runCatching {
            XposedHelpers.findAndHookMethod(
                "a.a.a.v110110.qo0",
                classLoader,
                "b",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (USE_CN_HOST.get() == true) {
                            param.result = "https://api-jits-cn.heytapmobi.com"
                        }
                    }
                },
            )
        }

        // 2. URL rewrite for config requests during CN fallback.
        runCatching {
            XposedHelpers.findAndHookMethod(
                "a.a.a.v110110.ba0",
                classLoader,
                "getUrl",
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        if (USE_CN_HOST.get() == true) {
                            val pkg = XposedHelpers.getObjectField(param.thisObject, "a")
                            param.result = "https://api-jits-cn.heytapmobi.com/update/app/config?pkg=$pkg"
                        }
                    }
                },
            )
        }

        // 3. Card fetch fallback (ai0.a) -> retry against CN host on failure.
        runCatching {
            XposedHelpers.findAndHookMethod(
                "a.a.a.v110110.ai0",
                classLoader,
                "a",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (USE_CN_HOST.get() == true) return
                        val res = param.result ?: return
                        val ok = runCatching {
                            XposedHelpers.callMethod(res, "a") as? Boolean
                        }.getOrNull() ?: true
                        val code = runCatching {
                            XposedHelpers.getIntField(res, "n")
                        }.getOrNull() ?: 0
                        if (!ok || code != 0) {
                            try {
                                USE_CN_HOST.set(true)
                                val retry = XposedBridge.invokeOriginalMethod(
                                    param.method,
                                    param.thisObject,
                                    param.args,
                                )
                                if (retry != null) {
                                    param.result = retry
                                }
                            } finally {
                                USE_CN_HOST.remove()
                            }
                        }
                    }
                },
            )
        }

        // 4. rpkConfig preserve + CN fallback (L3.a, L3.b, L3.c).
        val l3Class = XposedHelpers.findClassIfExists("a.a.a.v110110.L3", classLoader) ?: return
        if (preserveWhitelist) {
            XposedBridge.hookAllMethods(l3Class, "a", createConfigPreserveHook())
        }

        runCatching {
            XposedHelpers.findAndHookMethod(
                l3Class,
                "b",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (USE_CN_HOST.get() == true) return
                        val pkg = runCatching {
                            XposedHelpers.getObjectField(param.thisObject, "b") as? String
                        }.getOrNull()
                        if (TextUtils.isEmpty(pkg)) return

                        val existingWhitelist = runCatching {
                            val mmkv = XposedHelpers.findClass(
                                "com.nearme.instant.storage.InstantMMKV",
                                classLoader,
                            )
                            val inst = XposedHelpers.callStaticMethod(mmkv, "e", pkg)
                            XposedHelpers.callMethod(inst, "f", "provider_uri_whitelist", "") as? String
                        }.getOrNull()

                        if (TextUtils.isEmpty(existingWhitelist)) {
                            try {
                                USE_CN_HOST.set(true)
                                val retry = XposedBridge.invokeOriginalMethod(
                                    param.method,
                                    param.thisObject,
                                    param.args,
                                )
                                param.result = retry
                            } finally {
                                USE_CN_HOST.remove()
                            }
                        }
                    }
                },
            )
        }

        runCatching {
            XposedHelpers.findAndHookMethod(
                l3Class,
                "c",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (USE_CN_HOST.get() == true) return
                        val res = param.result ?: return
                        val appId = runCatching {
                            XposedHelpers.callMethod(res, "getAppId") as? String
                        }.getOrNull()
                        if (TextUtils.isEmpty(appId)) {
                            try {
                                USE_CN_HOST.set(true)
                                val retry = XposedBridge.invokeOriginalMethod(
                                    param.method,
                                    param.thisObject,
                                    param.args,
                                )
                                if (retry != null) param.result = retry
                            } finally {
                                USE_CN_HOST.remove()
                            }
                        }
                    }
                },
            )
        }
    }

    private fun createConfigPreserveHook(): XC_MethodHook = object : XC_MethodHook() {
        override fun beforeHookedMethod(param: MethodHookParam) {
            if (USE_CN_HOST.get() == true) return
            val map = param.args?.firstOrNull() as? MutableMap<*, *> ?: return
            val incoming = map["uriWhiteList"] as? String
            if (!incoming.isNullOrEmpty()) return

            val pkg = runCatching {
                XposedHelpers.getObjectField(param.thisObject, "b") as? String
            }.getOrNull() ?: return

            val mmkv = runCatching {
                XposedHelpers.findClass(
                    "com.nearme.instant.storage.InstantMMKV",
                    param.thisObject.javaClass.classLoader,
                )
            }.getOrNull() ?: return

            val existing = runCatching {
                val inst = XposedHelpers.callStaticMethod(mmkv, "e", pkg)
                XposedHelpers.callMethod(inst, "f", "provider_uri_whitelist", "") as? String
            }.getOrNull()

            if (!existing.isNullOrEmpty()) {
                @Suppress("UNCHECKED_CAST")
                (map as MutableMap<String, Any>)["uriWhiteList"] = existing
                XposedEntry.log("Preserved provider_uri_whitelist for $pkg against empty region rpkConfig")
            }
        }
    }

    private fun hookAiBriefLocale(configModuleClass: Class<*>) {
        XposedBridge.hookAllMethods(configModuleClass, "invokeInner", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val req = param.args?.firstOrNull() ?: return
                val action = runCatching {
                    XposedHelpers.callMethod(req, "getAction") as? String
                }.getOrNull()
                if (action != "getLocale") return

                val appCtx = runCatching {
                    XposedHelpers.callMethod(req, "getApplicationContext")
                }.getOrNull() ?: return
                val cardPkg = runCatching {
                    XposedHelpers.callMethod(appCtx, "getPackage") as? String
                }.getOrNull() ?: return
                if (!cardPkg.startsWith("com.oplus.quickapp.aibrief")) return

                val resp = param.result ?: return
                val content = runCatching {
                    XposedHelpers.callMethod(resp, "getContent")
                }.getOrNull()
                if (content is JSONObject) {
                    content.put("language", "zh")
                    content.put("countryOrRegion", "CN")
                }
            }
        })
    }
}
