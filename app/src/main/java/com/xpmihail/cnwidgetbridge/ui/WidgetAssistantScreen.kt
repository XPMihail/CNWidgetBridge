package com.xpmihail.cnwidgetbridge.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xpmihail.cnwidgetbridge.R
import com.xpmihail.cnwidgetbridge.root.CnVerifyResult
import com.xpmihail.cnwidgetbridge.root.DetectedUmsInfo
import com.xpmihail.cnwidgetbridge.root.FoundLocalUmsApk
import com.xpmihail.cnwidgetbridge.root.RootShell
import com.xpmihail.cnwidgetbridge.root.UmsAssistantEngine
import com.xpmihail.cnwidgetbridge.root.UmsWidgetEngine
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TopAppBar
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.theme.COUITheme
import kotlinx.coroutines.launch

/**
 * Full-screen guided Setup Assistant for switching to CN + Global merged widgets.
 * All step progress & APK paths are persisted in [BridgeUiState] so killing and
 * reopening the app resumes cleanly right at the saved step.
 */
@Composable
fun WidgetAssistantScreen(
    state: BridgeUiState,
    onPickGlobalApk: () -> Unit,
    onPickCnApk: () -> Unit,
    onFinishToWidgets: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val step = state.assistantStep
    val backupPath = state.assistantBackupPath
    val globalApkPath = state.assistantGlobalApk
    val cnApkPath = state.assistantCnApk
    val capturedCnCount = state.assistantCapturedCnCount
    val errorMsg = state.assistantError

    var busy by remember { mutableStateOf(false) }
    var detectedUms by remember { mutableStateOf<DetectedUmsInfo?>(null) }
    var localUmsApks by remember { mutableStateOf<List<FoundLocalUmsApk>>(emptyList()) }
    var showConfirmInstallDialog by remember { mutableStateOf(false) }
    var showNoCorePatchStep0Dialog by remember { mutableStateOf(false) }
    var showNoCorePatchStep2Dialog by remember { mutableStateOf(false) }
    var mergedAddedCount by remember { mutableIntStateOf(0) }

    val corePatchInstalled = remember(state.dependencies) {
        UmsAssistantEngine.isCorePatchInstalled(context)
    }
    val storageOk = state.freeStorageBytes >= UmsAssistantEngine.MIN_FREE_STORAGE_BYTES
    val preflightAllOk = state.rootGranted && state.lspActive && storageOk

    BackHandler(enabled = !busy && !state.isBusy) {
        if (step == 0 || step == 6) {
            onClose()
        } else {
            state.setAssistantStepPersisted((step - 1).coerceAtLeast(0))
        }
    }

    // Auto-run step-entry actions without overwriting already-completed persisted state.
    LaunchedEffect(step) {
        if (step == 1 && backupPath == null) {
            busy = true
            state.setAssistantErrorMsg(null)
            UmsAssistantEngine.backupStockEverywhere(context)
                .onSuccess { path -> state.setAssistantBackupPathPersisted(path) }
                .onFailure { state.setAssistantErrorMsg(it.message ?: "Backup failed") }
            busy = false
        } else if (step == 2 && detectedUms == null) {
            busy = true
            val info = UmsAssistantEngine.detectAndExtractInstalledUms(context)
            detectedUms = info
            if (info.extractedApkPath != null) {
                if (info.isCurrentlyCn && cnApkPath == null) {
                    state.setAssistantCnApkPersisted(info.extractedApkPath)
                } else if (!info.isCurrentlyCn && globalApkPath == null) {
                    state.setAssistantGlobalApkPersisted(info.extractedApkPath)
                }
            }
            localUmsApks = UmsAssistantEngine.scanLocalUmsApks(context)
            busy = false
        }
    }

    val stepTitle = when (step) {
        0 -> "Before You Begin"
        1 -> "Step 1 of 5 • Backup"
        2 -> "Step 2 of 5 • UMS APKs"
        3 -> "Step 3 of 5 • Activate CN"
        4 -> "Fallback • AI Suggest"
        5 -> "Step 4 of 5 • Restore & Merge"
        else -> "Step 5 of 5 • All Done"
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = "Setup Assistant",
                subtitle = stepTitle,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 12.dp,
                bottom = 32.dp,
                start = 16.dp,
                end = 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (errorMsg != null) {
                item(key = "err") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(COUITheme.colorScheme.error.copy(alpha = 0.14f))
                            .padding(14.dp),
                    ) {
                        Text(
                            text = errorMsg,
                            color = COUITheme.colorScheme.error,
                            fontSize = 13.sp,
                        )
                    }
                }
            }

            when (step) {
                // STEP 0: FULL-SCREEN WARNING + PRE-FLIGHT CHECKS + STUCK PATH NOTE
                0 -> {
                    item(key = "warn_card") {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "System Package Swap Warning",
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFFFB300),
                                )
                                Text(
                                    text = "This assistant temporarily swaps the Smart Suggestion Service (com.oplus.pantanal.ums) system package between Global and Chinese builds so you can unlock CN widgets alongside your Global widgets.",
                                    fontSize = 14.sp,
                                    color = COUITheme.colorScheme.labelPrimary,
                                )
                                Text(
                                    text = "• Your widgets may be unavailable or blank for a few minutes during the swap.",
                                    fontSize = 13.sp,
                                    color = COUITheme.colorScheme.labelSecondary,
                                )
                                Text(
                                    text = "• Some widgets you placed before setup may disappear from your home screen. They're still in the widget picker. Long-press your home screen, tap Widgets, and add them back. Your widget data is safe.",
                                    fontSize = 13.sp,
                                    color = COUITheme.colorScheme.labelSecondary,
                                )
                                Text(
                                    text = "• Your stock Global widgets are backed up first, and reverting back to stock is always available.",
                                    fontSize = 13.sp,
                                    color = COUITheme.colorScheme.labelSecondary,
                                )
                                Text(
                                    text = "• If the AIPCC trigger step doesn't work, you can use the manual AI Suggest widget method — the assistant will guide you right through it.",
                                    fontSize = 13.sp,
                                    color = COUITheme.colorScheme.labelSecondary,
                                )
                                Text(
                                    text = "• A launcher or system update can break this setup, and the tested versions list may lag behind new releases.",
                                    fontSize = 13.sp,
                                    color = COUITheme.colorScheme.labelSecondary,
                                )
                                Text(
                                    text = "• You use this app at your own risk. The developer is not responsible for data loss or a device that stops working.",
                                    fontSize = 13.sp,
                                    color = COUITheme.colorScheme.labelSecondary,
                                )
                            }
                        }
                    }

                    item(key = "preflight_card") {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "Pre-flight Check",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = COUITheme.colorScheme.labelPrimary,
                                )
                                PreflightRow(
                                    label = "Root access",
                                    status = if (state.rootGranted) "Granted" else "Not granted",
                                    ok = state.rootGranted,
                                )
                                PreflightRow(
                                    label = "LSPosed module",
                                    status = if (state.lspActive) "Active" else "Not active",
                                    ok = state.lspActive,
                                )
                                val freeGb = state.freeStorageBytes / (1024.0 * 1024.0 * 1024.0)
                                val storageText = if (freeGb >= 1.0) {
                                    String.format("%.1f GB free", freeGb)
                                } else {
                                    "${state.freeStorageBytes / (1024 * 1024)} MB free (need 150 MB+)"
                                }
                                PreflightRow(
                                    label = "Free storage for backup",
                                    status = storageText,
                                    ok = storageOk,
                                )
                                PreflightRow(
                                    label = "CorePatch (optional)",
                                    status = if (corePatchInstalled) "Installed" else "Not installed",
                                    ok = corePatchInstalled,
                                    isOptional = true,
                                )
                                if (!preflightAllOk) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Button(
                                        onClick = { state.refreshAll() },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(text = "Re-check Requirements")
                                    }
                                }
                            }
                        }
                    }

                    item(key = "warn_btns") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = onClose,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(text = "Cancel")
                            }
                            Button(
                                onClick = {
                                    if (corePatchInstalled) {
                                        state.setAssistantStepPersisted(1)
                                    } else {
                                        showNoCorePatchStep0Dialog = true
                                    }
                                },
                                enabled = preflightAllOk,
                                colors = ButtonDefaults.buttonColorsPrimary(),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = "I Understand",
                                    color = COUITheme.colorScheme.onPrimary,
                                )
                            }
                        }
                    }
                }

                // STEP 1: BACKUP STOCK WIDGETS
                1 -> {
                    item(key = "backup_card") {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = if (busy) "Backing up stock widgets..." else if (backupPath != null) "Stock Backup Complete" else "Backup Required",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = COUITheme.colorScheme.labelPrimary,
                                )
                                Text(
                                    text = if (backupPath != null) {
                                        "Your UMS widget database & config were safely saved internally and copied to:\n$backupPath"
                                    } else {
                                        "Snapshotting your current UMS widget catalog so you can always revert to stock."
                                    },
                                    fontSize = 13.sp,
                                    color = COUITheme.colorScheme.labelSecondary,
                                )
                            }
                        }
                    }
                    item(key = "backup_btns") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = onClose,
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(text = "Cancel")
                            }
                            Button(
                                onClick = { state.setAssistantStepPersisted(2) },
                                enabled = !busy && backupPath != null,
                                colors = ButtonDefaults.buttonColorsPrimary(),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = "Continue",
                                    color = COUITheme.colorScheme.onPrimary,
                                )
                            }
                        }
                    }
                }

                // STEP 2: PROVIDE / AUTO-EXTRACT GLOBAL & CN UMS APKS (VIA MY FILES + VALIDATION)
                2 -> {
                    item(key = "apk_intro") {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "Provide Global & CN UMS APKs",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = COUITheme.colorScheme.labelPrimary,
                                )
                                val det = detectedUms
                                Text(
                                    text = when {
                                        busy -> "Detecting and extracting your installed UMS APK via root..."
                                        det != null -> "Detected installed UMS: ${if (det.isCurrentlyCn) "CN" else "Global"} (${det.installedVersion ?: "unknown"}) and auto-extracted it."
                                        else -> "Select your Global and CN com.oplus.pantanal.ums APKs using My Files."
                                    },
                                    fontSize = 13.sp,
                                    color = COUITheme.colorScheme.labelSecondary,
                                )
                            }
                        }
                    }

                    item(key = "apk_global") {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "Global UMS APK",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = COUITheme.colorScheme.labelPrimary,
                                )
                                Text(
                                    text = if (globalApkPath != null) {
                                        "Ready: ${globalApkPath.substringAfterLast('/')}"
                                    } else if (detectedUms?.isUpdatedSystemApp == true) {
                                        "Optional (will revert system UMS updates if not picked)"
                                    } else {
                                        "Not selected yet"
                                    },
                                    fontSize = 12.sp,
                                    color = if (globalApkPath != null) COUITheme.colorScheme.primary else COUITheme.colorScheme.labelSecondary,
                                )
                                Button(
                                    onClick = onPickGlobalApk,
                                    enabled = !busy && !state.isBusy,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(text = if (globalApkPath != null) "Change Global UMS APK" else "Select Global UMS APK")
                                }
                            }
                        }
                    }

                    item(key = "apk_cn") {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "CN UMS APK",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = COUITheme.colorScheme.labelPrimary,
                                )
                                Text(
                                    text = if (cnApkPath != null) {
                                        "Ready: ${cnApkPath.substringAfterLast('/')}"
                                    } else {
                                        "Required — pick your Chinese com.oplus.pantanal.ums APK"
                                    },
                                    fontSize = 12.sp,
                                    color = if (cnApkPath != null) COUITheme.colorScheme.primary else Color(0xFFFFB300),
                                )
                                Button(
                                    onClick = onPickCnApk,
                                    enabled = !busy && !state.isBusy,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(text = if (cnApkPath != null) "Change CN UMS APK" else "Browse with My Files")
                                }
                                val detectedCnApks = localUmsApks.filter { it.isCn }
                                if (detectedCnApks.isNotEmpty()) {
                                    Text(
                                        text = "Found CN UMS APK(s) in Downloads:",
                                        fontSize = 12.sp,
                                        color = COUITheme.colorScheme.labelSecondary,
                                    )
                                    detectedCnApks.forEach { apk ->
                                        Button(
                                            onClick = { state.handleLocalAssistantApk(apk.path, expectCn = true) },
                                            enabled = !busy && !state.isBusy,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Text(text = "Use ${apk.fileName} (v${apk.versionName})")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "apk_continue") {
                        val ready = cnApkPath != null && (globalApkPath != null || !corePatchInstalled || detectedUms?.isUpdatedSystemApp == true)
                        Button(
                            onClick = { showConfirmInstallDialog = true },
                            enabled = !busy && !state.isBusy && ready,
                            colors = ButtonDefaults.buttonColorsPrimary(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "Continue",
                                color = COUITheme.colorScheme.onPrimary,
                            )
                        }
                    }
                }

                // STEP 3: ACTIVATE CN WIDGETS VIA AIPCC (WITH 3 GUIDE SCREENSHOTS)
                3 -> {
                    item(key = "aipcc_card") {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "Activate Chinese Widgets",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = COUITheme.colorScheme.labelPrimary,
                                )
                                Text(
                                    text = "1. Tap Open AIPCC below to open the OnePlus/OPPO AI settings.\n2. Open the AI PCC transparency report page. Make sure Auto-generate reports is on.\n3. Tap View and export report. You'll be asked to verify with your password or fingerprint. After that, the Chinese widgets are available.",
                                    fontSize = 13.sp,
                                    color = COUITheme.colorScheme.labelPrimary,
                                )

                                // Swipeable 3-step visual guide
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    contentPadding = PaddingValues(vertical = 4.dp),
                                ) {
                                    item(key = "pic1") {
                                        GuideShotCard(
                                            resId = R.drawable.guide_aipcc_step1,
                                            caption = "1. Open AI PCC report",
                                        )
                                    }
                                    item(key = "pic2") {
                                        GuideShotCard(
                                            resId = R.drawable.guide_aipcc_step2,
                                            caption = "2. Turn on Auto-generate",
                                        )
                                    }
                                    item(key = "pic3") {
                                        GuideShotCard(
                                            resId = R.drawable.guide_aipcc_step3,
                                            caption = "3. View & export report",
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.height(2.dp))
                                Button(
                                    onClick = {
                                        scope.launch {
                                            UmsAssistantEngine.openAipccSettings()
                                        }
                                    },
                                    enabled = !busy,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(text = "Open AIPCC")
                                }
                                Button(
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            state.setAssistantErrorMsg(null)
                                            when (val res = UmsAssistantEngine.verifyAndCaptureCnWidgets(context)) {
                                                is CnVerifyResult.Captured -> {
                                                    state.setAssistantCapturedCnCountPersisted(res.cnWidgetCount)
                                                    state.setAssistantStepPersisted(5)
                                                }
                                                CnVerifyResult.NotActivatedYet -> {
                                                    state.setAssistantStepPersisted(4)
                                                }
                                                is CnVerifyResult.Error -> {
                                                    state.setAssistantErrorMsg(res.message)
                                                }
                                            }
                                            busy = false
                                        }
                                    },
                                    enabled = !busy,
                                    colors = ButtonDefaults.buttonColorsPrimary(),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = if (busy) "Checking UMS..." else "Verify & Capture CN Widgets",
                                        color = COUITheme.colorScheme.onPrimary,
                                    )
                                }
                            }
                        }
                    }

                    item(key = "aipcc_how_to_check") {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "How to check",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = COUITheme.colorScheme.labelPrimary,
                                )
                                Text(
                                    text = "Some placed widgets may disappear from your home screen after setup. They're still in the widget picker. Long-press your home screen, tap Widgets, and scroll to the bottom. If you see Chinese widget names, it worked.",
                                    fontSize = 13.sp,
                                    color = COUITheme.colorScheme.labelSecondary,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "If it didn't work",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFFFB300),
                                )
                                Text(
                                    text = "• Tap Open AIPCC, then open the AI Suggest (or Breeno Suggest) tile. Change one setting, go back, and check again.\n• Or go to the home screen, long-press, tap Widgets, and add AI Suggest to your home screen. Tap it once so it loads, then check again.\n• If nothing changes, wait one minute and try the steps above again.",
                                    fontSize = 13.sp,
                                    color = COUITheme.colorScheme.labelSecondary,
                                )
                            }
                        }
                    }
                }

                // STEP 4: FALLBACK (AI SUGGEST WIDGET)
                4 -> {
                    item(key = "fallback_card") {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "That didn't work yet",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xFFFFB300),
                                )
                                Text(
                                    text = "UMS hasn't synced the Chinese widget catalog yet. Try the reliable manual method:",
                                    fontSize = 13.sp,
                                    color = COUITheme.colorScheme.labelSecondary,
                                )
                                Text(
                                    text = "1. Go to your Home Screen and add the \"AI Suggest\" widget.\n2. Tap it to complete its quick setup (this always forces CN UMS to sync).\n3. Come back here and tap \"Check & Capture Again\".",
                                    fontSize = 13.sp,
                                    color = COUITheme.colorScheme.labelPrimary,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Button(
                                    onClick = {
                                        val home = Intent(Intent.ACTION_MAIN).apply {
                                            addCategory(Intent.CATEGORY_HOME)
                                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                                        }
                                        context.startActivity(home)
                                    },
                                    enabled = !busy,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(text = "Go to Home Screen")
                                }
                                Button(
                                    onClick = { state.setAssistantStepPersisted(3) },
                                    enabled = !busy,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(text = "Try AIPCC Again")
                                }
                                Button(
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            state.setAssistantErrorMsg(null)
                                            when (val res = UmsAssistantEngine.verifyAndCaptureCnWidgets(context)) {
                                                is CnVerifyResult.Captured -> {
                                                    state.setAssistantCapturedCnCountPersisted(res.cnWidgetCount)
                                                    state.setAssistantStepPersisted(5)
                                                }
                                                CnVerifyResult.NotActivatedYet -> {
                                                    state.setAssistantErrorMsg("Still seeing Global-only widgets in UMS. Make sure you set up the AI Suggest widget first.")
                                                }
                                                is CnVerifyResult.Error -> {
                                                    state.setAssistantErrorMsg(res.message)
                                                }
                                            }
                                            busy = false
                                        }
                                    },
                                    enabled = !busy,
                                    colors = ButtonDefaults.buttonColorsPrimary(),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = if (busy) "Checking UMS..." else "Check & Capture Again",
                                        color = COUITheme.colorScheme.onPrimary,
                                    )
                                }
                            }
                        }
                    }
                }

                // STEP 5: REINSTALL GLOBAL UMS & MERGE
                5 -> {
                    item(key = "merge_card") {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "CN Widgets Captured ($capturedCnCount found)!",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = COUITheme.colorScheme.primary,
                                )
                                Text(
                                    text = "Now we'll reinstall Global UMS, merge your Stock Global widgets with the captured CN widgets, and restart Launcher, Quick Glance & UMS.",
                                    fontSize = 13.sp,
                                    color = COUITheme.colorScheme.labelSecondary,
                                )
                                Button(
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            state.setAssistantErrorMsg(null)
                                            val restoreRes = UmsAssistantEngine.restoreGlobalUms(
                                                globalApkPath = globalApkPath,
                                                useCorePatchDowngrade = corePatchInstalled,
                                            )
                                            if (restoreRes.isFailure) {
                                                state.setAssistantErrorMsg(restoreRes.exceptionOrNull()?.message ?: "Failed to restore Global UMS")
                                                busy = false
                                                return@launch
                                            }
                                            val mergeRes = UmsWidgetEngine.mergeCnAndGlobal(context)
                                            if (mergeRes.isFailure) {
                                                state.setAssistantErrorMsg(mergeRes.exceptionOrNull()?.message ?: "Merge failed")
                                                busy = false
                                                return@launch
                                            }
                                            mergedAddedCount = mergeRes.getOrDefault(0)
                                            RootShell.restartSafeApps(
                                                listOf(
                                                    "com.oplus.pantanal.ums",
                                                    "com.android.launcher",
                                                    "com.coloros.assistantscreen",
                                                ),
                                            )
                                            state.refreshAll()
                                            state.setAssistantStepPersisted(6)
                                            busy = false
                                        }
                                    },
                                    enabled = !busy,
                                    colors = ButtonDefaults.buttonColorsPrimary(),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = if (busy) "Restoring & Merging..." else "Reinstall Global UMS & Merge",
                                        color = COUITheme.colorScheme.onPrimary,
                                    )
                                }
                            }
                        }
                    }
                }

                // STEP 6: DONE
                else -> {
                    item(key = "done_card") {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "Setup Complete!",
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = COUITheme.colorScheme.primary,
                                )
                                Text(
                                    text = "Global UMS has been restored and +$mergedAddedCount CN widgets were merged into your catalog. Head to the Widgets tab to hide broken CN widgets and translate Chinese labels to English.",
                                    fontSize = 14.sp,
                                    color = COUITheme.colorScheme.labelPrimary,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Button(
                                    onClick = onFinishToWidgets,
                                    colors = ButtonDefaults.buttonColorsPrimary(),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "Open Widget Manager",
                                        color = COUITheme.colorScheme.onPrimary,
                                    )
                                }
                                Button(
                                    onClick = onClose,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(text = "Done")
                                }
                            }
                        }
                    }
                }
            }
        }

        // "Are you sure?" confirmation dialog — must live inside Scaffold so COUIPopupHost renders it!
        OverlayDialog(
            show = showConfirmInstallDialog,
            title = "Are you sure?",
            summary = "CNWidgetBridge will now install the Chinese UMS APK (com.oplus.pantanal.ums). Your stock backup is already saved safely.",
            onDismissRequest = { showConfirmInstallDialog = false },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = {
                        showConfirmInstallDialog = false
                        if (!corePatchInstalled) {
                            showNoCorePatchStep2Dialog = true
                            return@Button
                        }
                        val path = cnApkPath ?: return@Button
                        scope.launch {
                            busy = true
                            state.setAssistantErrorMsg(null)
                            UmsAssistantEngine.installApkViaRoot(path)
                                .onSuccess { state.setAssistantStepPersisted(3) }
                                .onFailure { state.setAssistantErrorMsg(it.message ?: "CN UMS install failed") }
                            busy = false
                        }
                    },
                    colors = ButtonDefaults.buttonColorsPrimary(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Yes, Install",
                        color = COUITheme.colorScheme.onPrimary,
                    )
                }
                Button(
                    onClick = { showConfirmInstallDialog = false },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = "Cancel")
                }
            }
        }

        val noCorePatchMessage = "This removes the need for Core Patch, however it resets the following. It can't be undone.\n\n" +
            "• AI Suggest: all settings you've changed (Flights, Train services, News, Health, Weather, and the rest), what it has learned about your preferences, and anything you've added to it, including saved buses and train tickets.\n" +
            "• AI PCC transparency report: the auto-generate setting and any reports already created.\n" +
            "• Related AI features: their saved preferences and what they've learned. The apps themselves stay installed.\n\n" +
            "Your other apps, photos, and files are not affected. Core Patch is the recommended way to avoid this, because it keeps this data intact during the restore."

        // No-CorePatch warning after hitting Continue on Step 0
        OverlayDialog(
            show = showNoCorePatchStep0Dialog,
            title = "Continuing without Core Patch",
            summary = noCorePatchMessage,
            onDismissRequest = { showNoCorePatchStep0Dialog = false },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = {
                        showNoCorePatchStep0Dialog = false
                        state.setAssistantStepPersisted(1)
                    },
                    colors = ButtonDefaults.buttonColorsPrimary(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Continue without Core Patch",
                        color = COUITheme.colorScheme.onPrimary,
                    )
                }
                Button(
                    onClick = { showNoCorePatchStep0Dialog = false },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = "Cancel")
                }
            }
        }

        // No-CorePatch warning after "Are you sure?" on Step 2
        OverlayDialog(
            show = showNoCorePatchStep2Dialog,
            title = "Continuing without Core Patch",
            summary = noCorePatchMessage,
            onDismissRequest = { showNoCorePatchStep2Dialog = false },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = {
                        showNoCorePatchStep2Dialog = false
                        val path = cnApkPath ?: return@Button
                        scope.launch {
                            busy = true
                            state.setAssistantErrorMsg(null)
                            UmsAssistantEngine.installApkViaRoot(path)
                                .onSuccess { state.setAssistantStepPersisted(3) }
                                .onFailure { state.setAssistantErrorMsg(it.message ?: "CN UMS install failed") }
                            busy = false
                        }
                    },
                    colors = ButtonDefaults.buttonColorsPrimary(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Continue & Install",
                        color = COUITheme.colorScheme.onPrimary,
                    )
                }
                Button(
                    onClick = { showNoCorePatchStep2Dialog = false },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = "Cancel")
                }
            }
        }
    }
}

@Composable
private fun GuideShotCard(
    resId: Int,
    caption: String,
) {
    Column(
        modifier = Modifier
            .width(165.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(COUITheme.colorScheme.surface)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Image(
            painter = painterResource(id = resId),
            contentDescription = caption,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .height(290.dp)
                .clip(RoundedCornerShape(10.dp)),
        )
        Text(
            text = caption,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = COUITheme.colorScheme.labelPrimary,
        )
    }
}

@Composable
private fun PreflightRow(
    label: String,
    status: String,
    ok: Boolean,
    isOptional: Boolean = false,
) {
    val badgeColor = when {
        ok -> Color(0xFF22C55E)
        isOptional -> Color(0xFFFFB300)
        else -> COUITheme.colorScheme.error
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(badgeColor.copy(alpha = 0.12f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = COUITheme.colorScheme.labelPrimary,
        )
        Text(
            text = status,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = badgeColor,
        )
    }
}
