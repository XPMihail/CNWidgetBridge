package com.xpmihail.cnwidgetbridge.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xpmihail.cnwidgetbridge.BuildConfig
import com.xpmihail.cnwidgetbridge.R
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.COUIScrollBehavior
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.SegmentButton
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TopAppBar
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import io.github.suqi8.coui.kmp.preference.SwitchPreference
import io.github.suqi8.coui.kmp.theme.COUITheme

private val TIER_GREEN = Color(0xFF22C55E)
private val TIER_YELLOW = Color(0xFFEAB308)
private val TIER_ORANGE = Color(0xFFF97316)
private val TIER_RED = Color(0xFFEF4444)
private val TIER_GRAY = Color(0xFF9CA3AF)

private fun tierColor(tier: CompatTier, ignored: Boolean): Color {
    if (ignored) return TIER_GRAY
    return when (tier) {
        CompatTier.TESTED_WORKING -> TIER_GREEN
        CompatTier.UNTESTED_HIGH -> TIER_YELLOW
        CompatTier.UNTESTED_LOW -> TIER_ORANGE
        CompatTier.TESTED_NOT_WORKING, CompatTier.WRONG_VARIANT -> TIER_RED
        CompatTier.UNTESTED_UNKNOWN, CompatTier.MISSING -> TIER_GRAY
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AboutScreen(
    state: BridgeUiState,
    bottomBarPadding: Dp,
) {
    val context = LocalContext.current
    val scrollBehavior = COUIScrollBehavior()
    var inspectedDep by remember { mutableStateOf<DependencyCheckResult?>(null) }

    val requiredDeps = remember(state.dependencies) { state.dependencies.filter { it.required } }
    val optionalDeps = remember(state.dependencies) { state.dependencies.filter { !it.required } }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = "About",
                subtitle = "CNWidgetBridge",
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
            // 1. App Header Card
            item(key = "header") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Image(
                            painter = painterResource(id = R.mipmap.ic_launcher),
                            contentDescription = "CNWidgetBridge Icon",
                            modifier = Modifier
                                .size(76.dp)
                                .clip(RoundedCornerShape(20.dp)),
                        )
                        Text(
                            text = "CNWidgetBridge",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = COUITheme.colorScheme.labelPrimary,
                        )
                        Text(
                            text = "Version ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                            fontSize = 13.sp,
                            color = COUITheme.colorScheme.labelSecondary,
                        )
                        Text(
                            text = "Enable CN widgets on OnePlus phones.",
                            fontSize = 14.sp,
                            color = COUITheme.colorScheme.labelSecondary,
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        val updateState = state.updateState
                        val buttonText = when (updateState) {
                            UpdateCheckState.Idle -> "Check for updates"
                            UpdateCheckState.Checking -> "Checking..."
                            UpdateCheckState.UpToDate -> "Up to date"
                            is UpdateCheckState.UpdateAvailable -> "Update available (${updateState.latestVersion})"
                            is UpdateCheckState.Error -> "Check failed — tap to retry"
                        }

                        Button(
                            onClick = {
                                if (updateState is UpdateCheckState.UpdateAvailable) {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(updateState.releaseUrl)),
                                        )
                                    }
                                } else {
                                    state.checkForUpdates()
                                }
                            },
                            enabled = updateState !is UpdateCheckState.Checking,
                            colors = ButtonDefaults.buttonColorsPrimary(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = buttonText,
                                color = COUITheme.colorScheme.onPrimary,
                            )
                        }
                    }
                }
            }

            // 2. Other
            item(key = "cat_other") {
                PreferenceCategory(title = "Other")
            }
            item(key = "card_other") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    CardListGroup {
                        item(key = "theme_selector") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "App Theme",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = COUITheme.colorScheme.labelPrimary,
                                )
                                SegmentButton(
                                    items = listOf("Auto", "Light", "Dark"),
                                    selectedIndex = state.themeMode,
                                    onSelectedIndexChange = { state.updateThemeMode(it) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        item {
                            SwitchPreference(
                                title = "Auto-check updates on launch",
                                summary = "Automatically check GitHub releases & compatibility matrix on launch",
                                checked = state.autoCheckUpdates,
                                onCheckedChange = { state.setAutoCheckUpdatesEnabled(it) },
                            )
                        }
                        item {
                            ArrowPreference(
                                title = "Re-check dependencies",
                                summary = "Refresh installed APK versions & compatibility tiers",
                                onClick = { state.refreshDependencies() },
                            )
                        }
                    }
                }
            }

            // 3. Compact 5-Color Compatibility Legend
            item(key = "cat_legend") {
                PreferenceCategory(title = "Compatibility Legend")
            }
            item(key = "card_legend") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LegendDot("Tested, Working", TIER_GREEN)
                        LegendDot("High Prob.", TIER_YELLOW)
                        LegendDot("Low Prob.", TIER_ORANGE)
                        LegendDot("Not Working", TIER_RED)
                        LegendDot("Unknown (incl. 18.x)", TIER_GRAY)
                    }
                }
            }

            // 4. Required Dependencies
            item(key = "cat_req_deps") {
                PreferenceCategory(title = "Required Dependencies")
            }
            item(key = "card_req_deps") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    CardListGroup {
                        requiredDeps.forEach { dep ->
                            item(key = dep.id) {
                                DependencyRow(
                                    dep = dep,
                                    onClick = { inspectedDep = dep },
                                )
                            }
                        }
                    }
                }
            }

            // 5. Optional Dependencies
            item(key = "cat_opt_deps") {
                PreferenceCategory(title = "Optional Dependencies")
            }
            item(key = "card_opt_deps") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    CardListGroup {
                        optionalDeps.forEach { dep ->
                            item(key = dep.id) {
                                DependencyRow(
                                    dep = dep,
                                    onClick = { inspectedDep = dep },
                                )
                            }
                        }
                    }
                }
            }

            // 6. Open-Source Libraries & Licenses
            item(key = "cat_libs") {
                PreferenceCategory(title = "Open-Source Libraries & Licenses")
            }
            item(key = "card_libs") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    CardListGroup {
                        item(key = "self_license") {
                            ArrowPreference(
                                title = "CNWidgetBridge",
                                summary = "GPL-3.0 License • com.xpmihail.cnwidgetbridge",
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/xpmihail/CNWidgetBridge")),
                                        )
                                    }
                                },
                            )
                        }
                        DependencyChecker.LIBRARIES.forEach { lib ->
                            item(key = lib.artifact) {
                                ArrowPreference(
                                    title = lib.name,
                                    summary = "${lib.license} • ${lib.artifact}",
                                    onClick = {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse(lib.url)),
                                            )
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }

            item(key = "about_bottom_spacer") {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }

    // Tap-to-inspect Dependency Detail Dialog
    val dep = inspectedDep
    OverlayDialog(
        show = dep != null,
        title = dep?.title,
        summary = dep?.let { d ->
            val testedLine = if (d.testedVersions.isNotEmpty()) {
                "\n\nTested working: ${d.testedVersions.joinToString(", ")}"
            } else {
                ""
            }
            val installedLine = d.installedVersion?.let { "Installed: $it\n" } ?: "Installed: Not found\n"
            "${installedLine}Status: ${d.tier.label}\n\n${d.tier.description}$testedLine"
        },
        onDismissRequest = { inspectedDep = null },
    ) {
        val canIgnore = dep != null &&
            dep.tier != CompatTier.TESTED_WORKING &&
            dep.tier != CompatTier.MISSING &&
            !dep.isIgnored

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = { inspectedDep = null },
                colors = ButtonDefaults.buttonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "OK",
                    color = COUITheme.colorScheme.onPrimary,
                )
            }
            if (canIgnore) {
                Button(
                    onClick = {
                        state.ignoreDependencyWarning(dep!!.id)
                        inspectedDep = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(text = "Ignore Warning")
                }
            }
        }
    }
}

@Composable
private fun LegendDot(
    label: String,
    color: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = label,
            fontSize = 12.sp,
            color = COUITheme.colorScheme.labelPrimary,
        )
    }
}

@Composable
private fun DependencyRow(
    dep: DependencyCheckResult,
    onClick: () -> Unit,
) {
    val badgeColor = tierColor(dep.tier, dep.isIgnored)
    val badgeText = if (dep.isIgnored) "Ignored" else dep.tier.badge

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = dep.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = COUITheme.colorScheme.labelPrimary,
            )
            Text(
                text = dep.packageName,
                fontSize = 11.sp,
                color = COUITheme.colorScheme.labelSecondary,
            )
            Text(
                text = dep.statusNote,
                fontSize = 12.sp,
                color = if (dep.tier != CompatTier.TESTED_WORKING && !dep.isIgnored) {
                    badgeColor
                } else {
                    COUITheme.colorScheme.labelSecondary
                },
            )
        }
        Text(
            text = badgeText,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = badgeColor,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(badgeColor.copy(alpha = 0.14f))
                .padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}
