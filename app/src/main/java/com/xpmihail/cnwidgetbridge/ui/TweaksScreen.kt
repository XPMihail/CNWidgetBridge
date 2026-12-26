package com.xpmihail.cnwidgetbridge.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.COUIScrollBehavior
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TopAppBar
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import io.github.suqi8.coui.kmp.preference.SwitchPreference
import io.github.suqi8.coui.kmp.theme.COUITheme

@Composable
fun TweaksScreen(
    state: BridgeUiState,
    bottomBarPadding: Dp,
    onOpenAssistant: () -> Unit,
) {
    val scrollBehavior = COUIScrollBehavior()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = "CNWidgetBridge",
                subtitle = "OxygenOS / ColorOS Widget Bridge",
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = bottomBarPadding + 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Live Status Banner
            item(key = "status") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StatusPill(
                        label = "LSPosed",
                        value = if (state.lspActive) "Active" else "Inactive",
                        ok = state.lspActive,
                        modifier = Modifier.weight(1f),
                    )
                    StatusPill(
                        label = "Root",
                        value = if (state.rootGranted) "Granted" else "Denied",
                        ok = state.rootGranted,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // 2. Quick-Access Restart Widget Apps Bar (always at the top!)
            item(key = "quick_restart") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = if (state.pendingRestartApps.isNotEmpty()) {
                                    "Pending changes (${state.pendingRestartApps.size} app(s))"
                                } else {
                                    "Restart Widget Apps"
                                },
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = COUITheme.colorScheme.labelPrimary,
                            )
                            Text(
                                text = "Force-stops Launcher, Quick Glance, UMS & CardService (never SystemUI)",
                                fontSize = 12.sp,
                                color = COUITheme.colorScheme.labelSecondary,
                            )
                        }
                        Button(
                            onClick = { state.applyPendingRestarts() },
                            enabled = state.rootGranted && !state.isBusy,
                            colors = ButtonDefaults.buttonColorsPrimary(),
                        ) {
                            Text(
                                text = if (state.pendingRestartApps.isNotEmpty()) "Apply" else "Restart",
                                color = COUITheme.colorScheme.onPrimary,
                            )
                        }
                    }
                }
            }

            // 3. Minus-One / Quick Glance Mode
            item(key = "cat_minus_one") {
                PreferenceCategory(title = "Quick Glance & Shelf")
            }
            item(key = "card_minus_one") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    CardListGroup {
                        item {
                            SwitchPreference(
                                title = "Enable Quick Glance (CN)",
                                summary = "Expose ColorOS Quick Glance to System Launcher instead of stock OnePlus Shelf",
                                checked = state.quickGlanceMode,
                                onCheckedChange = { state.setQuickGlanceEnabled(it) },
                            )
                        }
                        item {
                            SwitchPreference(
                                title = "CN Card Host & Package Remap",
                                summary = "Fallback failed global card fetches to CN host and remap com.coloros.* to com.oneplus.*",
                                checked = state.cnCardFallback,
                                onCheckedChange = { state.setCnCardFallbackEnabled(it) },
                            )
                        }
                    }
                }
            }

            // 4. Widget Catalog Mode (CN + Global Merge / Revert)
            item(key = "cat_catalog") {
                PreferenceCategory(title = "Widget Catalog (UMS)")
            }
            item(key = "card_catalog") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    CardListGroup {
                        item {
                            ArrowPreference(
                                title = "Launch Widget Setup Assistant",
                                summary = "Step-by-step wizard: backup stock, swap CN UMS, trigger AIPCC, and merge CN + Global",
                                enabled = state.rootGranted && !state.isBusy,
                                onClick = onOpenAssistant,
                            )
                        }
                        item {
                            ArrowPreference(
                                title = "1. Backup Stock Global Catalog",
                                summary = if (state.catalogStatus.hasStockBackup) {
                                    "Stock backup saved (${state.catalogStatus.visibleWidgets}/${state.catalogStatus.totalWidgets} visible now)"
                                } else {
                                    "Snapshot your stock Global UMS database before switching"
                                },
                                enabled = state.rootGranted && !state.isBusy,
                                onClick = { state.backupStockCatalog() },
                            )
                        }
                        item {
                            ArrowPreference(
                                title = "2. Capture CN Catalog Snapshot",
                                summary = if (state.catalogStatus.hasCnSnapshot) {
                                    "CN snapshot ready — tap to recapture after triggering CN UMS"
                                } else {
                                    "After triggering CN UMS (via AIPCC), tap here to capture CN widgets"
                                },
                                enabled = state.rootGranted && !state.isBusy,
                                onClick = { state.captureCnCatalog() },
                            )
                        }
                        item {
                            ArrowPreference(
                                title = "3. Merge CN + Global Widgets",
                                summary = "Combine your Stock Global catalog with all CN-exclusive widgets",
                                enabled = state.rootGranted && !state.isBusy &&
                                    state.catalogStatus.hasStockBackup && state.catalogStatus.hasCnSnapshot,
                                onClick = { state.mergeCnAndGlobal() },
                            )
                        }
                        item {
                            ArrowPreference(
                                title = "Revert to Stock Global Catalog",
                                summary = "Restore your exact backed-up stock UMS database & prefs",
                                enabled = state.rootGranted && !state.isBusy && state.catalogStatus.hasStockBackup,
                                onClick = { state.revertToStockCatalog() },
                            )
                        }
                    }
                }
            }

            // 5. Runtime LSPosed Hook Fixes
            item(key = "cat_hooks") {
                PreferenceCategory(title = "Runtime Widget Fixes (LSPosed)")
            }
            item(key = "card_hooks") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    CardListGroup {
                        item {
                            SwitchPreference(
                                title = "Screen Time Widget Fix",
                                summary = "Preserves provider_uri_whitelist against empty region rpkConfig & bypasses Digital Wellbeing latch",
                                checked = state.fixScreenTime,
                                onCheckedChange = { state.setFixScreenTimeEnabled(it) },
                            )
                        }
                        item {
                            SwitchPreference(
                                title = "AI Daily Brief English Bypass",
                                summary = "Spoofs zh-CN inside CardService & UMS AiBriefContentProvider so it works in English",
                                checked = state.fixAiBriefLocale,
                                onCheckedChange = { state.setFixAiBriefLocaleEnabled(it) },
                            )
                        }
                        item {
                            SwitchPreference(
                                title = "Calculator Currency Converter Fix",
                                summary = "Bypasses isOversea gate & unsupported SIM MCC crash (DexKit-resolved)",
                                checked = state.fixCalculatorCurrency,
                                onCheckedChange = { state.setFixCalculatorCurrencyEnabled(it) },
                            )
                        }
                    }
                }
            }

            // 6. One-Tap Root Patches
            item(key = "cat_root_patches") {
                PreferenceCategory(title = "One-Tap Root Patches")
            }
            item(key = "card_root_patches") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    CardListGroup {
                        item {
                            ArrowPreference(
                                title = "Fix Weather Clock 2x2 & 2x4 Edit",
                                summary = "Restores 'Edit widget' light-effect background settings on blue Weather Clock widgets",
                                enabled = state.rootGranted && !state.isBusy,
                                onClick = { state.applyWeatherClockEditFix() },
                            )
                        }
                        item {
                            ArrowPreference(
                                title = "Restore AI Daily Brief 2x1",
                                summary = "Re-enables the hidden 2x1 AI Daily Brief home screen widget in UMS",
                                enabled = state.rootGranted && !state.isBusy,
                                onClick = { state.restoreAiDailyBrief2x1() },
                            )
                        }
                        item {
                            ArrowPreference(
                                title = "Fix Wallet CN Lock Screen Data Usage",
                                summary = "Patches hasCTAPermission in com.recharge.quickapp index.js & clears QuickJS cache",
                                enabled = state.rootGranted && !state.isBusy,
                                onClick = { state.patchWalletDataUsage() },
                            )
                        }
                        item {
                            ArrowPreference(
                                title = "Restart Widget Apps Now",
                                summary = "Force-stop Launcher, Quick Glance, UMS, CardService, Wellbeing & Calculator (never SystemUI)",
                                enabled = state.rootGranted && !state.isBusy,
                                onClick = { state.applyPendingRestarts() },
                            )
                        }
                    }
                }
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun StatusPill(
    label: String,
    value: String,
    ok: Boolean,
    modifier: Modifier = Modifier,
) {
    val bg = if (ok) {
        COUITheme.colorScheme.primary.copy(alpha = 0.14f)
    } else {
        COUITheme.colorScheme.error.copy(alpha = 0.14f)
    }
    val fg = if (ok) COUITheme.colorScheme.primary else COUITheme.colorScheme.error

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = COUITheme.colorScheme.labelSecondary,
        )
        Text(
            text = value,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg,
        )
    }
}
