package com.xpmihail.cnwidgetbridge.xposed

import android.content.pm.ApplicationInfo
import de.robv.android.xposed.XposedBridge
import org.luckypray.dexkit.DexKitBridge
import java.io.File
import java.util.Properties

/**
 * Lightweight DexKit wrapper that caches resolved obfuscated class/method names
 * per APK timestamp/size in the target app's cache directory, so scanning only
 * runs once after an app update.
 */
object DexKitResolver {
    private const val TAG = "CNWidgetBridge/DexKit"

    @Volatile
    private var nativeLoaded: Boolean? = null

    private fun ensureNativeLoaded(): Boolean {
        nativeLoaded?.let { return it }
        return synchronized(this) {
            nativeLoaded?.let { return it }
            val ok = runCatching {
                System.loadLibrary("dexkit")
                true
            }.getOrElse { t ->
                XposedBridge.log("$TAG: failed to load libdexkit.so: ${t.message}")
                false
            }
            nativeLoaded = ok
            ok
        }
    }

    private fun cacheFile(appInfo: ApplicationInfo, key: String): File? {
        val dataDir = appInfo.dataDir ?: return null
        val apkFile = File(appInfo.sourceDir)
        val fingerprint = "${apkFile.length()}_${apkFile.lastModified()}"
        val dir = File(dataDir, "cache/cnwidgetbridge")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "${key}_${fingerprint}.props")
    }

    /**
     * Loads cached resolution properties for [appInfo], or runs [resolver] with a
     * live [DexKitBridge] and persists the result.
     */
    fun resolveOrCache(
        appInfo: ApplicationInfo?,
        cacheKey: String,
        resolver: (DexKitBridge) -> Map<String, String>,
    ): Map<String, String> {
        if (appInfo?.sourceDir.isNullOrEmpty()) return emptyMap()
        val file = cacheFile(appInfo, cacheKey)
        if (file != null && file.isFile) {
            runCatching {
                val props = Properties()
                file.inputStream().use { props.load(it) }
                if (props.isNotEmpty()) {
                    return props.stringPropertyNames().associateWith { props.getProperty(it) }
                }
            }
        }

        if (!ensureNativeLoaded()) return emptyMap()

        val result = runCatching {
            DexKitBridge.create(appInfo.sourceDir).use { bridge ->
                resolver(bridge)
            }
        }.getOrElse { t ->
            XposedBridge.log("$TAG: scan failed for $cacheKey: ${t.message}")
            emptyMap()
        }

        if (result.isNotEmpty() && file != null) {
            runCatching {
                val props = Properties()
                result.forEach { (k, v) -> props.setProperty(k, v) }
                file.outputStream().use { props.store(it, "CNWidgetBridge DexKit cache") }
            }
        }
        return result
    }
}
