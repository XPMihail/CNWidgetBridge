package com.xpmihail.cnwidgetbridge.ui

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.xpmihail.cnwidgetbridge.prefs.BridgePrefs
import com.xpmihail.cnwidgetbridge.prefs.ModuleStatus
import com.xpmihail.cnwidgetbridge.root.CatalogStatus
import com.xpmihail.cnwidgetbridge.root.RootShell
import com.xpmihail.cnwidgetbridge.root.UmsAssistantEngine
import com.xpmihail.cnwidgetbridge.root.UmsWidgetEngine
import com.xpmihail.cnwidgetbridge.root.UmsWidgetEntry
import com.xpmihail.cnwidgetbridge.root.WalletQuickAppPatcher
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BridgeUiState(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    private val prefs = BridgePrefs.openUiPrefs(context)

    var lspActive by mutableStateOf(ModuleStatus.isLspActive())
        private set
    var rootGranted by mutableStateOf(false)
        private set
    var isBusy by mutableStateOf(false)
        private set

    // Hook toggles
    var quickGlanceMode by mutableStateOf(
        prefs.getBoolean(BridgePrefs.KEY_QUICK_GLANCE_MODE, BridgePrefs.DEFAULT_QUICK_GLANCE_MODE),
    )
        private set
    var cnCardFallback by mutableStateOf(
        prefs.getBoolean(BridgePrefs.KEY_CN_CARD_FALLBACK, BridgePrefs.DEFAULT_CN_CARD_FALLBACK),
    )
        private set
    var fixScreenTime by mutableStateOf(
        prefs.getBoolean(BridgePrefs.KEY_FIX_SCREEN_TIME, BridgePrefs.DEFAULT_FIX_SCREEN_TIME),
    )
        private set
    var fixAiBriefLocale by mutableStateOf(
        prefs.getBoolean(BridgePrefs.KEY_FIX_AI_BRIEF_LOCALE, BridgePrefs.DEFAULT_FIX_AI_BRIEF_LOCALE),
    )
        private set
    var fixCalculatorCurrency by mutableStateOf(
        prefs.getBoolean(
            BridgePrefs.KEY_FIX_CALCULATOR_CURRENCY,
            BridgePrefs.DEFAULT_FIX_CALCULATOR_CURRENCY,
        ),
    )
        private set
    var autoCheckUpdates by mutableStateOf(
        prefs.getBoolean(
            BridgePrefs.KEY_AUTO_CHECK_UPDATES,
            BridgePrefs.DEFAULT_AUTO_CHECK_UPDATES,
        ),
    )
        private set

    // About tab state (dependencies + update checker)
    var updateState by mutableStateOf<UpdateCheckState>(UpdateCheckState.Idle)
        private set
    var dependencies by mutableStateOf<List<DependencyCheckResult>>(emptyList())
        private set

    // Persisted Setup Assistant state (survives process kill / force-stop)
    var showAssistant by mutableStateOf(prefs.getBoolean(BridgePrefs.KEY_ASSISTANT_ACTIVE, false))
        private set
    var assistantStep by mutableStateOf(prefs.getInt(BridgePrefs.KEY_ASSISTANT_STEP, 0))
        private set
    var assistantBackupPath by mutableStateOf(
        prefs.getString(BridgePrefs.KEY_ASSISTANT_BACKUP_PATH, null)?.takeIf { it.isNotBlank() },
    )
        private set
    var assistantGlobalApk by mutableStateOf(
        prefs.getString(BridgePrefs.KEY_ASSISTANT_GLOBAL_APK, null)?.takeIf { File(it).isFile },
    )
        private set
    var assistantCnApk by mutableStateOf(
        prefs.getString(BridgePrefs.KEY_ASSISTANT_CN_APK, null)?.takeIf { File(it).isFile },
    )
        private set
    var assistantCapturedCnCount by mutableStateOf(
        prefs.getInt(BridgePrefs.KEY_ASSISTANT_CAPTURED_CN_COUNT, 0),
    )
        private set
    var assistantError by mutableStateOf<String?>(null)
        private set
    var freeStorageBytes by mutableStateOf(UmsAssistantEngine.getFreeStorageBytes())
        private set
    // 0 = Auto (System), 1 = Light, 2 = Dark (AMOLED)
    var themeMode by mutableStateOf(prefs.getInt(BridgePrefs.KEY_THEME_MODE, 0))
        private set

    // Pending apps needing restart
    var pendingRestartApps by mutableStateOf(setOf<String>())
        private set

    // UMS Catalog state
    var catalogStatus by mutableStateOf(
        CatalogStatus(
            hasStockBackup = false,
            hasCnSnapshot = false,
            totalWidgets = 0,
            visibleWidgets = 0,
        ),
    )
        private set
    var widgets by mutableStateOf<List<UmsWidgetEntry>>(emptyList())
        private set
    var toastMessage by mutableStateOf<String?>(null)
        private set

    fun consumeToast() {
        toastMessage = null
    }

    private fun showToast(msg: String) {
        toastMessage = msg
    }

    fun refreshAll() {
        scope.launch {
            isBusy = true
            lspActive = ModuleStatus.isLspActive()
            rootGranted = RootShell.isRootGranted()
            freeStorageBytes = UmsAssistantEngine.getFreeStorageBytes()
            if (rootGranted) {
                refreshCatalogInternal()
            }
            refreshDependenciesInternal()
            if (autoCheckUpdates && updateState is UpdateCheckState.Idle) {
                checkForUpdates()
            }
            isBusy = false
        }
    }

    private fun loadIgnoredIds(): Set<String> =
        prefs.all.keys
            .filter { it.startsWith(BridgePrefs.KEY_IGNORED_MISMATCH_PREFIX) && prefs.getBoolean(it, false) }
            .map { it.removePrefix(BridgePrefs.KEY_IGNORED_MISMATCH_PREFIX) }
            .toSet()

    private fun refreshDependenciesInternal() {
        dependencies = DependencyChecker.inspectAll(context, catalogStatus, loadIgnoredIds())
    }

    fun refreshDependencies() {
        refreshDependenciesInternal()
        showToast("Dependencies refreshed")
    }

    fun ignoreDependencyWarning(depId: String) {
        prefs.edit().putBoolean("${BridgePrefs.KEY_IGNORED_MISMATCH_PREFIX}$depId", true).apply()
        refreshDependenciesInternal()
    }

    fun setAutoCheckUpdatesEnabled(enabled: Boolean) {
        autoCheckUpdates = enabled
        prefs.edit().putBoolean(BridgePrefs.KEY_AUTO_CHECK_UPDATES, enabled).apply()
    }

    fun updateThemeMode(mode: Int) {
        val clamped = mode.coerceIn(0, 2)
        themeMode = clamped
        prefs.edit().putInt(BridgePrefs.KEY_THEME_MODE, clamped).apply()
    }

    fun checkForUpdates() {
        scope.launch {
            updateState = UpdateCheckState.Checking
            val matrixUpdated = DependencyChecker.syncRemoteCompatMatrix(context)
            if (matrixUpdated) {
                refreshDependenciesInternal()
            }
            updateState = DependencyChecker.checkForUpdates()
        }
    }

    // --- Setup Assistant State Persistence ---

    fun openAssistant() {
        freeStorageBytes = UmsAssistantEngine.getFreeStorageBytes()
        assistantError = null
        showAssistant = true
        prefs.edit().putBoolean(BridgePrefs.KEY_ASSISTANT_ACTIVE, true).apply()
    }

    fun setAssistantStepPersisted(step: Int) {
        assistantStep = step
        assistantError = null
        prefs.edit()
            .putBoolean(BridgePrefs.KEY_ASSISTANT_ACTIVE, true)
            .putInt(BridgePrefs.KEY_ASSISTANT_STEP, step)
            .apply()
    }

    fun setAssistantBackupPathPersisted(path: String?) {
        assistantBackupPath = path
        prefs.edit().putString(BridgePrefs.KEY_ASSISTANT_BACKUP_PATH, path ?: "").apply()
    }

    fun setAssistantGlobalApkPersisted(path: String?) {
        assistantGlobalApk = path
        prefs.edit().putString(BridgePrefs.KEY_ASSISTANT_GLOBAL_APK, path ?: "").apply()
    }

    fun setAssistantCnApkPersisted(path: String?) {
        assistantCnApk = path
        prefs.edit().putString(BridgePrefs.KEY_ASSISTANT_CN_APK, path ?: "").apply()
    }

    fun setAssistantCapturedCnCountPersisted(count: Int) {
        assistantCapturedCnCount = count
        prefs.edit().putInt(BridgePrefs.KEY_ASSISTANT_CAPTURED_CN_COUNT, count).apply()
    }

    fun setAssistantErrorMsg(msg: String?) {
        assistantError = msg
    }

    fun handlePickedAssistantApk(uri: Uri, expectCn: Boolean) {
        scope.launch {
            isBusy = true
            assistantError = null
            UmsAssistantEngine.copyAndValidatePickedApk(context, uri, expectCn = expectCn)
                .onSuccess { validPath ->
                    if (expectCn) {
                        setAssistantCnApkPersisted(validPath)
                        showToast("Validated CN UMS APK")
                    } else {
                        setAssistantGlobalApkPersisted(validPath)
                        showToast("Validated Global UMS APK")
                    }
                }
                .onFailure { err ->
                    assistantError = err.message ?: "Invalid UMS APK"
                }
            isBusy = false
        }
    }

    fun handleLocalAssistantApk(path: String, expectCn: Boolean) {
        scope.launch {
            isBusy = true
            assistantError = null
            UmsAssistantEngine.copyAndValidateLocalApk(context, path, expectCn = expectCn)
                .onSuccess { validPath ->
                    if (expectCn) {
                        setAssistantCnApkPersisted(validPath)
                        showToast("Validated CN UMS APK")
                    } else {
                        setAssistantGlobalApkPersisted(validPath)
                        showToast("Validated Global UMS APK")
                    }
                }
                .onFailure { err ->
                    assistantError = err.message ?: "Invalid UMS APK"
                }
            isBusy = false
        }
    }

    fun closeAndResetAssistant() {
        showAssistant = false
        assistantStep = 0
        assistantError = null
        assistantBackupPath = null
        assistantGlobalApk = null
        assistantCnApk = null
        assistantCapturedCnCount = 0
        prefs.edit()
            .putBoolean(BridgePrefs.KEY_ASSISTANT_ACTIVE, false)
            .putInt(BridgePrefs.KEY_ASSISTANT_STEP, 0)
            .remove(BridgePrefs.KEY_ASSISTANT_BACKUP_PATH)
            .remove(BridgePrefs.KEY_ASSISTANT_GLOBAL_APK)
            .remove(BridgePrefs.KEY_ASSISTANT_CN_APK)
            .remove(BridgePrefs.KEY_ASSISTANT_CAPTURED_CN_COUNT)
            .apply()
    }

    private suspend fun refreshCatalogInternal() {
        val loaded = UmsWidgetEngine.loadWidgets(context)
        widgets = loaded
        catalogStatus = UmsWidgetEngine.getStatus(context)
    }

    private fun markPending(vararg pkgs: String) {
        pendingRestartApps = pendingRestartApps + pkgs
    }

    fun setQuickGlanceEnabled(enabled: Boolean) {
        quickGlanceMode = enabled
        prefs.edit().putBoolean(BridgePrefs.KEY_QUICK_GLANCE_MODE, enabled).apply()
        markPending("com.android.launcher", "com.coloros.assistantscreen")
    }

    fun setCnCardFallbackEnabled(enabled: Boolean) {
        cnCardFallback = enabled
        prefs.edit().putBoolean(BridgePrefs.KEY_CN_CARD_FALLBACK, enabled).apply()
        markPending("com.android.launcher", "com.coloros.assistantscreen", "com.nearme.instant.card")
    }

    fun setFixScreenTimeEnabled(enabled: Boolean) {
        fixScreenTime = enabled
        prefs.edit().putBoolean(BridgePrefs.KEY_FIX_SCREEN_TIME, enabled).apply()
        markPending("com.nearme.instant.card", "com.coloros.digitalwellbeing")
    }

    fun setFixAiBriefLocaleEnabled(enabled: Boolean) {
        fixAiBriefLocale = enabled
        prefs.edit().putBoolean(BridgePrefs.KEY_FIX_AI_BRIEF_LOCALE, enabled).apply()
        markPending("com.nearme.instant.card", "com.oplus.pantanal.ums")
    }

    fun setFixCalculatorCurrencyEnabled(enabled: Boolean) {
        fixCalculatorCurrency = enabled
        prefs.edit().putBoolean(BridgePrefs.KEY_FIX_CALCULATOR_CURRENCY, enabled).apply()
        markPending("com.coloros.calculator", "com.oneplus.calculator")
    }

    fun applyPendingRestarts() {
        val targets = pendingRestartApps.ifEmpty { RootShell.SAFE_WIDGET_APPS.toSet() }
        scope.launch {
            isBusy = true
            val ok = RootShell.restartSafeApps(targets)
            if (ok) {
                pendingRestartApps = emptySet()
                showToast("Restarted ${targets.size} widget apps")
            } else {
                showToast("Root shell failed to restart apps")
            }
            isBusy = false
        }
    }

    fun backupStockCatalog() {
        runRootAction("Stock UMS catalog backed up") {
            val ok = UmsWidgetEngine.ensureStockBackup(context, overwrite = true)
            if (!ok) error("Could not copy UMS database")
            refreshCatalogInternal()
        }
    }

    fun captureCnCatalog() {
        runRootAction("Captured current CN UMS catalog") {
            UmsWidgetEngine.ensureStockBackup(context, overwrite = false)
            val ok = UmsWidgetEngine.captureCnSnapshot(context)
            if (!ok) error("Could not capture UMS database")
            refreshCatalogInternal()
        }
    }

    fun mergeCnAndGlobal() {
        scope.launch {
            isBusy = true
            UmsWidgetEngine.mergeCnAndGlobal(context)
                .onSuccess { added ->
                    refreshCatalogInternal()
                    markPending("com.oplus.pantanal.ums", "com.android.launcher", "com.coloros.assistantscreen")
                    showToast("Merged CN + Global (+$added CN widgets)")
                }
                .onFailure { showToast(it.message ?: "Merge failed") }
            isBusy = false
        }
    }

    fun revertToStockCatalog() {
        scope.launch {
            isBusy = true
            UmsWidgetEngine.revertToStock(context)
                .onSuccess {
                    refreshCatalogInternal()
                    markPending("com.oplus.pantanal.ums", "com.android.launcher", "com.coloros.assistantscreen")
                    showToast("Reverted UMS catalog to stock backup")
                }
                .onFailure { showToast(it.message ?: "Revert failed") }
            isBusy = false
        }
    }

    fun applyWeatherClockEditFix() {
        scope.launch {
            isBusy = true
            UmsWidgetEngine.applyWeatherClockEditFix(context)
                .onSuccess { count ->
                    markPending("com.oplus.pantanal.ums", "com.android.launcher")
                    showToast("Patched Weather Clock 2x2/2x4 Edit ($count entries)")
                }
                .onFailure { showToast(it.message ?: "Clock fix failed") }
            isBusy = false
        }
    }

    fun restoreAiDailyBrief2x1() {
        scope.launch {
            isBusy = true
            UmsWidgetEngine.restoreAiDailyBrief2x1(context)
                .onSuccess { count ->
                    refreshCatalogInternal()
                    markPending("com.oplus.pantanal.ums", "com.android.launcher")
                    showToast(
                        if (count > 0) "Restored AI Daily Brief 2x1 widget"
                        else "AI Daily Brief 2x1 not present in current UMS DB",
                    )
                }
                .onFailure { showToast(it.message ?: "Restore failed") }
            isBusy = false
        }
    }

    fun patchWalletDataUsage() {
        scope.launch {
            isBusy = true
            WalletQuickAppPatcher.patchDataUsageCard()
                .onSuccess { count ->
                    showToast("Patched $count Wallet CN index.js file(s). Lock/unlock or restart SystemUI to refresh.")
                }
                .onFailure { showToast(it.message ?: "Wallet CTA patch failed") }
            isBusy = false
        }
    }

    fun toggleWidgetVisibility(entry: UmsWidgetEntry, visible: Boolean) {
        scope.launch {
            UmsWidgetEngine.setWidgetVisibility(context, entry.type, visible)
                .onSuccess {
                    widgets = widgets.map {
                        if (it.type == entry.type) {
                            it.copy(displayArea = if (visible) 3 else 0, reservedFlag = if (visible) 0 else 1)
                        } else {
                            it
                        }
                    }
                    markPending("com.oplus.pantanal.ums", "com.android.launcher", "com.coloros.assistantscreen")
                }
                .onFailure { showToast(it.message ?: "Update failed") }
        }
    }

    fun renameWidget(entry: UmsWidgetEntry, newName: String) {
        if (newName.isBlank()) return
        scope.launch {
            UmsWidgetEngine.renameWidget(context, entry.type, newName)
                .onSuccess {
                    widgets = widgets.map {
                        if (it.type == entry.type) it.copy(name = newName.trim()) else it
                    }
                    markPending("com.oplus.pantanal.ums", "com.android.launcher", "com.coloros.assistantscreen")
                    showToast("Renamed widget to ${newName.trim()}")
                }
                .onFailure { showToast(it.message ?: "Rename failed") }
        }
    }

    fun applyCleanupPreset() {
        scope.launch {
            isBusy = true
            UmsWidgetEngine.applyCleanupPreset(context)
                .onSuccess { count ->
                    refreshCatalogInternal()
                    markPending("com.oplus.pantanal.ums", "com.android.launcher", "com.coloros.assistantscreen")
                    showToast("Hidden $count broken/China-only widgets")
                }
                .onFailure { showToast(it.message ?: "Cleanup failed") }
            isBusy = false
        }
    }

    fun applyTranslationPreset() {
        scope.launch {
            isBusy = true
            UmsWidgetEngine.applyTranslationPreset(context)
                .onSuccess { count ->
                    refreshCatalogInternal()
                    markPending("com.oplus.pantanal.ums", "com.android.launcher", "com.coloros.assistantscreen")
                    showToast("Translated $count Chinese widget labels")
                }
                .onFailure { showToast(it.message ?: "Translation failed") }
            isBusy = false
        }
    }

    fun exportPackToDownloads() {
        scope.launch {
            isBusy = true
            UmsWidgetEngine.exportWidgetPackJson(context)
                .onSuccess { jsonStr ->
                    runCatching {
                        val tmp = File(context.cacheDir, "cnwb_export_pack.json")
                        tmp.writeText(jsonStr, Charsets.UTF_8)
                        val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US)
                            .format(java.util.Date())
                        val outDir = "/sdcard/Download/CNWidgetBridge"
                        val outPath = "$outDir/widget_pack_$stamp.json"
                        val res = RootShell.exec(
                            "mkdir -p \"$outDir\"",
                            "cp -f \"${tmp.absolutePath}\" \"$outPath\"",
                            "chmod 644 \"$outPath\"",
                        )
                        tmp.delete()
                        if (!res.isSuccess) error("Root copy to Downloads failed")
                        outPath
                    }.onSuccess { path ->
                        showToast("Saved to $path")
                    }.onFailure {
                        showToast(it.message ?: "Export write failed")
                    }
                }
                .onFailure { showToast(it.message ?: "Export failed") }
            isBusy = false
        }
    }

    fun importPackFromLocalPath(path: String) {
        scope.launch {
            isBusy = true
            val raw = runCatching {
                val tmp = File(context.cacheDir, "cnwb_import_pack.json")
                val res = RootShell.exec(
                    "cp -f \"$path\" \"${tmp.absolutePath}\"",
                    "chmod 644 \"${tmp.absolutePath}\"",
                )
                if (!res.isSuccess || !tmp.isFile) error("Cannot read $path")
                val text = tmp.readText(Charsets.UTF_8)
                tmp.delete()
                text
            }.getOrElse {
                showToast(it.message ?: "Read failed")
                isBusy = false
                return@launch
            }
            UmsWidgetEngine.importWidgetPackJson(context, raw)
                .onSuccess { count ->
                    refreshCatalogInternal()
                    markPending("com.oplus.pantanal.ums", "com.android.launcher", "com.coloros.assistantscreen")
                    showToast("Imported widget pack ($count entries updated)")
                }
                .onFailure { showToast(it.message ?: "Import failed") }
            isBusy = false
        }
    }

    fun importPackFromUri(uri: Uri) {
        scope.launch {
            isBusy = true
            val raw = runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Cannot read file")
                }
            }.getOrElse {
                showToast(it.message ?: "Read failed")
                isBusy = false
                return@launch
            }
            UmsWidgetEngine.importWidgetPackJson(context, raw)
                .onSuccess { count ->
                    refreshCatalogInternal()
                    markPending("com.oplus.pantanal.ums", "com.android.launcher", "com.coloros.assistantscreen")
                    showToast("Imported widget pack ($count entries updated)")
                }
                .onFailure { showToast(it.message ?: "Import failed") }
            isBusy = false
        }
    }

    private fun runRootAction(successMsg: String, block: suspend () -> Unit) {
        scope.launch {
            isBusy = true
            runCatching { block() }
                .onSuccess { showToast(successMsg) }
                .onFailure { showToast(it.message ?: "Action failed") }
            isBusy = false
        }
    }
}
