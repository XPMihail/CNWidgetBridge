package com.xpmihail.cnwidgetbridge.root

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import com.xpmihail.cnwidgetbridge.prefs.BridgePrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile

data class DetectedUmsInfo(
    val installedVersion: String?,
    val isCurrentlyCn: Boolean,
    val extractedApkPath: String?,
    val isUpdatedSystemApp: Boolean,
)

data class FoundLocalUmsApk(
    val path: String,
    val fileName: String,
    val versionName: String,
    val isCn: Boolean,
)

sealed interface CnVerifyResult {
    data class Captured(val cnWidgetCount: Int) : CnVerifyResult
    data object NotActivatedYet : CnVerifyResult
    data class Error(val message: String) : CnVerifyResult
}

object UmsAssistantEngine {

    private const val UMS_PKG = "com.oplus.pantanal.ums"
    private const val LOCAL_BACKUP_DIR = "/sdcard/Download/CNWidgetBridge/stock_backup"
    const val MIN_FREE_STORAGE_BYTES = 150L * 1024L * 1024L // 150 MB

    private val GLOBAL_UMS_ASSET_MARKERS = listOf(
        "assets/preset/card_config_local_config_india.json",
        "assets/default/com.application.zomato.png",
        "assets/default/in.swiggy.android.png",
        "assets/default/com.grabtaxi.passenger.png",
    )

    private fun workspaceDir(context: Context): File =
        File(context.cacheDir, "assistant_apks").apply { if (!exists()) mkdirs() }

    fun getFreeStorageBytes(): Long = runCatching {
        StatFs(Environment.getDataDirectory().path).availableBytes
    }.getOrDefault(0L)

    /**
     * Builds a file-picker Intent that opens OnePlus / ColorOS My Files' SinglePickerActivity
     * (which properly returns the selected URI) or falls back to standard ACTION_GET_CONTENT.
     */
    fun createMyFilesPickerIntent(context: Context): Intent {
        val pm = context.packageManager
        val preferredPkgs = listOf("com.oneplus.filemanager", "com.coloros.filemanager")
        for (pkg in preferredPkgs) {
            val singlePicker = Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "oppo.file.browser/browser.all"
                setPackage(pkg)
            }
            if (singlePicker.resolveActivity(pm) != null) {
                return singlePicker
            }
        }
        return Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
    }

    /**
     * Scans common storage folders via root for `com.oplus.pantanal.ums` APKs
     * so users can pick them in 1 tap without fighting Android's file picker.
     */
    suspend fun scanLocalUmsApks(context: Context): List<FoundLocalUmsApk> =
        withContext(Dispatchers.IO) {
            val out = RootShell.exec(
                "find /sdcard/Download /sdcard/Documents /sdcard/Telegram /sdcard/Android/data/org.telegram.messenger/files -maxdepth 4 -iname '*.apk' 2>/dev/null",
            ).out
            val pm = context.packageManager
            val results = mutableListOf<FoundLocalUmsApk>()
            for (rawPath in out) {
                val path = rawPath.trim()
                if (path.isEmpty()) continue
                val file = File(path)
                val info = runCatching { pm.getPackageArchiveInfo(path, 0) }.getOrNull() ?: continue
                if (info.packageName != UMS_PKG) continue
                val isGlobal = isUmsApkGlobal(path)
                results.add(
                    FoundLocalUmsApk(
                        path = path,
                        fileName = file.name,
                        versionName = info.versionName ?: "unknown",
                        isCn = !isGlobal,
                    ),
                )
            }
            results.distinctBy { it.path }
        }

    suspend fun copyAndValidateLocalApk(
        context: Context,
        localPath: String,
        expectCn: Boolean,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val temp = File(workspaceDir(context), "ums_pick_probe.apk")
            val cp = RootShell.exec(
                "cp -f \"$localPath\" \"${temp.absolutePath}\"",
                "chmod 644 \"${temp.absolutePath}\"",
            )
            require(cp.isSuccess && temp.isFile && temp.length() > 100_000L) {
                "Could not read APK file: $localPath"
            }
            validateAndFinalizeProbe(context, temp, expectCn)
        }
    }

    /**
     * Deterministically checks whether a `com.oplus.pantanal.ums` APK is the Global
     * build (contains overseas preset/partner assets) vs the Chinese (CN) build.
     */
    fun isUmsApkGlobal(apkPath: String): Boolean {
        return runCatching {
            ZipFile(apkPath).use { zip ->
                GLOBAL_UMS_ASSET_MARKERS.any { marker -> zip.getEntry(marker) != null }
            }
        }.getOrDefault(false)
    }

    /**
     * Backs up stock UMS database & prefs to both internal app storage and
     * `/sdcard/Download/CNWidgetBridge/stock_backup/`.
     */
    suspend fun backupStockEverywhere(context: Context): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val ok = UmsWidgetEngine.ensureStockBackup(context, overwrite = true)
            require(ok) { "Failed to back up UMS database (check root access)." }

            val stockDb = File(context.filesDir, "ums_backups/stock/card_configs")
            val stockPrefs = File(context.filesDir, "ums_backups/stock/card_config.xml")
            RootShell.exec(
                "mkdir -p $LOCAL_BACKUP_DIR",
                "cp -f ${stockDb.absolutePath} $LOCAL_BACKUP_DIR/card_configs",
                "cp -f ${stockPrefs.absolutePath} $LOCAL_BACKUP_DIR/card_config.xml 2>/dev/null || true",
            )
            LOCAL_BACKUP_DIR
        }
    }

    /**
     * Detects whether the currently installed UMS is Global or CN, and extracts its APK
     * via root so the user only needs to supply the other APK.
     */
    suspend fun detectAndExtractInstalledUms(context: Context): DetectedUmsInfo =
        withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val pkgInfo = runCatching { pm.getPackageInfo(UMS_PKG, 0) }.getOrNull()
            val version = pkgInfo?.versionName

            val pathOut = RootShell.exec("pm path $UMS_PKG").out
                .firstOrNull { it.startsWith("package:") }
                ?.removePrefix("package:")
                ?.trim()

            val isUpdatedSystem = pathOut?.startsWith("/data/app/") == true

            var extractedPath: String? = null
            var isCn = false
            if (!pathOut.isNullOrEmpty()) {
                val tempDest = File(workspaceDir(context), "ums_extracted_probe.apk")
                val cpRes = RootShell.exec(
                    "cp -f \"$pathOut\" \"${tempDest.absolutePath}\"",
                    "chmod 644 \"${tempDest.absolutePath}\"",
                )
                if (cpRes.isSuccess && tempDest.isFile && tempDest.length() > 0L) {
                    val isGlobal = isUmsApkGlobal(tempDest.absolutePath)
                    isCn = !isGlobal
                    val finalDest = File(
                        workspaceDir(context),
                        if (isCn) "ums_cn_extracted.apk" else "ums_global_extracted.apk",
                    )
                    tempDest.copyTo(finalDest, overwrite = true)
                    tempDest.delete()
                    extractedPath = finalDest.absolutePath
                }
            }

            DetectedUmsInfo(
                installedVersion = version,
                isCurrentlyCn = isCn,
                extractedApkPath = extractedPath,
                isUpdatedSystemApp = isUpdatedSystem,
            )
        }

    /**
     * Copies a user-picked APK and validates BOTH its package name (`com.oplus.pantanal.ums`)
     * AND that its Global/CN variant matches the requested slot (`expectCn`).
     */
    suspend fun copyAndValidatePickedApk(
        context: Context,
        uri: Uri,
        expectCn: Boolean,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val temp = File(workspaceDir(context), "ums_pick_probe.apk")
            context.contentResolver.openInputStream(uri)?.use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
            } ?: error("Unable to open selected file.")

            if (temp.length() < 100_000L) {
                temp.delete()
                error("Selected file is not a valid APK.")
            }

            validateAndFinalizeProbe(context, temp, expectCn)
        }
    }

    private fun validateAndFinalizeProbe(
        context: Context,
        temp: File,
        expectCn: Boolean,
    ): String {
        val archiveInfo = context.packageManager.getPackageArchiveInfo(temp.absolutePath, 0)
        if (archiveInfo == null) {
            temp.delete()
            error("Could not parse APK. Make sure you picked an Android .apk file.")
        }

        if (archiveInfo.packageName != UMS_PKG) {
            val foundPkg = archiveInfo.packageName
            temp.delete()
            error("Wrong app selected ($foundPkg). Please choose a UMS APK ($UMS_PKG).")
        }

        val ver = archiveInfo.versionName ?: "unknown"
        val isGlobal = isUmsApkGlobal(temp.absolutePath)
        if (expectCn && isGlobal) {
            temp.delete()
            error("That's a Global UMS APK (v$ver)! Please pick the Chinese (CN) UMS APK in this slot.")
        }
        if (!expectCn && !isGlobal) {
            temp.delete()
            error("That's a Chinese (CN) UMS APK (v$ver)! Please pick the Global UMS APK in this slot.")
        }

        val dest = File(
            workspaceDir(context),
            if (expectCn) "ums_cn_picked.apk" else "ums_global_picked.apk",
        )
        temp.copyTo(dest, overwrite = true)
        temp.delete()
        return dest.absolutePath
    }

    suspend fun installApkViaRoot(apkPath: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val tmp = "/data/local/tmp/cnwb_ums_install.apk"
            val res = RootShell.exec(
                "cp -f \"$apkPath\" $tmp",
                "chmod 644 $tmp",
                "pm install -r -d $tmp",
                "rm -f $tmp",
            )
            val output = (res.out + res.err).joinToString("\n")
            if (!output.contains("Success", ignoreCase = true)) {
                error("Install failed: ${output.take(200)}")
            }
        }
    }

    fun isCorePatchInstalled(context: Context): Boolean {
        val pm = context.packageManager
        return listOf("org.lsposed.corepatch", "com.coderstory.toolkit").any { pkg ->
            runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess
        }
    }

    suspend fun restoreGlobalUms(
        globalApkPath: String?,
        useCorePatchDowngrade: Boolean,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            if (useCorePatchDowngrade && !globalApkPath.isNullOrEmpty() && File(globalApkPath).isFile) {
                installApkViaRoot(globalApkPath).getOrThrow()
            } else {
                // Without CorePatch, cleanly remove the CN UMS system update back to stock Global UMS.
                // Note: `pm uninstall-system-updates` can return a non-zero exit code on Android even
                // when it prints "Success", so check stdout/stderr instead of only exit code.
                val res = RootShell.exec("pm uninstall-system-updates $UMS_PKG")
                val output = (res.out + res.err).joinToString(" ").trim()
                val reverted = res.isSuccess ||
                    output.contains("Success", ignoreCase = true) ||
                    output.contains("not updated", ignoreCase = true) ||
                    output.contains("No system updates", ignoreCase = true)
                if (!reverted) {
                    error("Could not revert UMS updates: $output")
                }

                // If the user had a newer Global UMS APK saved/picked, optionally re-apply it
                // over factory stock (no CorePatch needed for same-version or upgrade installs).
                if (!globalApkPath.isNullOrEmpty() && File(globalApkPath).isFile) {
                    val tmp = "/data/local/tmp/cnwb_ums_global_restore.apk"
                    RootShell.exec(
                        "cp -f \"$globalApkPath\" $tmp",
                        "chmod 644 $tmp",
                        "pm install -r $tmp",
                        "rm -f $tmp",
                    )
                }
            }
        }
    }

    suspend fun openAipccSettings(): Boolean = withContext(Dispatchers.IO) {
        val primary = RootShell.exec(
            "am start -n $UMS_PKG/com.ums.aisetting.AISettingActivity",
        )
        if (primary.isSuccess && primary.err.none { it.contains("Error", ignoreCase = true) }) {
            return@withContext true
        }
        val fallback = RootShell.exec(
            "am start -n $UMS_PKG/com.oplus.advice.settings.ui.AdviceSettingActivity",
        )
        fallback.isSuccess
    }

    suspend fun verifyAndCaptureCnWidgets(context: Context): CnVerifyResult =
        withContext(Dispatchers.IO) {
            runCatching {
                val liveWidgets = UmsWidgetEngine.loadWidgets(context)
                val cjkCount = liveWidgets.count { w ->
                    w.name.any { ch -> ch.code in 0x4E00..0x9FFF }
                }
                if (cjkCount >= 3) {
                    val ok = UmsWidgetEngine.captureCnSnapshot(context)
                    if (!ok) error("Detected $cjkCount CN widgets, but failed to save snapshot.")
                    val cnVer = runCatching {
                        context.packageManager.getPackageInfo(UMS_PKG, 0).versionName
                    }.getOrNull()
                    if (!cnVer.isNullOrBlank()) {
                        BridgePrefs.openUiPrefs(context).edit()
                            .putString(BridgePrefs.KEY_CAPTURED_CN_UMS_VERSION, cnVer)
                            .apply()
                    }
                    CnVerifyResult.Captured(cjkCount)
                } else {
                    CnVerifyResult.NotActivatedYet
                }
            }.getOrElse { t ->
                CnVerifyResult.Error(t.message ?: "Verification failed")
            }
        }
}
