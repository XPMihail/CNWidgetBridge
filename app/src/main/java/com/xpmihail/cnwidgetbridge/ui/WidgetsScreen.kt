package com.xpmihail.cnwidgetbridge.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xpmihail.cnwidgetbridge.root.UmsWidgetEntry
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.ButtonDefaults
import io.github.suqi8.coui.kmp.basic.COUIScrollBehavior
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.CardListGroup
import io.github.suqi8.coui.kmp.basic.Chip
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.basic.Switch
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextField
import io.github.suqi8.coui.kmp.basic.TopAppBar
import io.github.suqi8.coui.kmp.overlay.OverlayDialog
import io.github.suqi8.coui.kmp.preference.ArrowPreference
import io.github.suqi8.coui.kmp.preference.PreferenceCategory
import io.github.suqi8.coui.kmp.theme.COUITheme

@Composable
fun WidgetsScreen(
    state: BridgeUiState,
    bottomBarPadding: Dp,
    onExportPack: () -> Unit,
    onImportPack: () -> Unit,
) {
    val scrollBehavior = COUIScrollBehavior()
    var query by remember { mutableStateOf("") }
    // 0 = All, 1 = Visible, 2 = Hidden
    var filterMode by remember { mutableIntStateOf(0) }
    var editingWidget by remember { mutableStateOf<UmsWidgetEntry?>(null) }
    var renameText by remember { mutableStateOf("") }

    val filteredWidgets = remember(state.widgets, query, filterMode) {
        state.widgets.filter { entry ->
            val matchesFilter = when (filterMode) {
                1 -> entry.isVisible
                2 -> !entry.isVisible
                else -> true
            }
            val matchesQuery = query.isBlank() ||
                entry.name.contains(query, ignoreCase = true) ||
                entry.packageName.contains(query, ignoreCase = true) ||
                entry.type.toString().contains(query)
            matchesFilter && matchesQuery
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = "Widget Manager",
                subtitle = "${state.catalogStatus.visibleWidgets} visible / ${state.catalogStatus.totalWidgets} total",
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
            // Presets & Pack Export/Import
            item(key = "cat_presets") {
                PreferenceCategory(title = "Presets & Packs")
            }
            item(key = "card_presets") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    CardListGroup {
                        item {
                            ArrowPreference(
                                title = "Hide Broken CN Widgets",
                                summary = "Hides China-only services (Baidu, Mini Games, CNR Radio, ErnieBot, etc.)",
                                enabled = state.rootGranted && !state.isBusy,
                                onClick = { state.applyCleanupPreset() },
                            )
                        }
                        item {
                            ArrowPreference(
                                title = "Translate CN Widget Names",
                                summary = "Renames common Chinese widget titles to English (Battery, Phone Troubles, Pictorial, etc.)",
                                enabled = state.rootGranted && !state.isBusy,
                                onClick = { state.applyTranslationPreset() },
                            )
                        }
                        item {
                            ArrowPreference(
                                title = "Export Widget Pack (JSON)",
                                summary = "Saves directly to Downloads/CNWidgetBridge/ so you can share or restore later",
                                enabled = state.rootGranted && !state.isBusy,
                                onClick = onExportPack,
                            )
                        }
                        item {
                            ArrowPreference(
                                title = "Import Widget Pack (JSON)",
                                summary = "Apply a shared widget visibility & naming pack",
                                enabled = state.rootGranted && !state.isBusy,
                                onClick = onImportPack,
                            )
                        }
                    }
                }
            }

            // Search & Filter
            item(key = "cat_list") {
                PreferenceCategory(title = "All UMS Widgets (Tap to Rename)")
            }
            item(key = "search_bar") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextField(
                        value = query,
                        onValueChange = { query = it },
                        label = "Search by name, package, or type ID...",
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip(
                            label = "All (${state.widgets.size})",
                            selected = filterMode == 0,
                            onClick = { filterMode = 0 },
                        )
                        Chip(
                            label = "Visible (${state.widgets.count { it.isVisible }})",
                            selected = filterMode == 1,
                            onClick = { filterMode = 1 },
                        )
                        Chip(
                            label = "Hidden (${state.widgets.count { !it.isVisible }})",
                            selected = filterMode == 2,
                            onClick = { filterMode = 2 },
                        )
                    }
                }
            }

            if (!state.rootGranted) {
                item(key = "no_root") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    ) {
                        Text(
                            text = "Grant root access to inspect and customize your UMS widget catalog.",
                            modifier = Modifier.padding(16.dp),
                            color = COUITheme.colorScheme.labelSecondary,
                        )
                    }
                }
            } else if (filteredWidgets.isEmpty()) {
                item(key = "empty") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    ) {
                        Text(
                            text = "No matching widgets found.",
                            modifier = Modifier.padding(16.dp),
                            color = COUITheme.colorScheme.labelSecondary,
                        )
                    }
                }
            } else {
                items(
                    items = filteredWidgets,
                    key = { it.type },
                ) { entry ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    editingWidget = entry
                                    renameText = entry.name
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = entry.name,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = COUITheme.colorScheme.labelPrimary,
                                )
                                Text(
                                    text = "${entry.packageName.ifBlank { "UMS" }} • #${entry.type}",
                                    fontSize = 12.sp,
                                    color = COUITheme.colorScheme.labelSecondary,
                                )
                            }
                            Switch(
                                checked = entry.isVisible,
                                onCheckedChange = { checked ->
                                    state.toggleWidgetVisibility(entry, checked)
                                },
                            )
                        }
                    }
                }
            }

            item(key = "widgets_bottom_spacer") {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }

    // Rename Dialog
    val target = editingWidget
    OverlayDialog(
        show = target != null,
        title = "Rename Widget",
        summary = target?.let { "${it.packageName} (#${it.type})" },
        onDismissRequest = { editingWidget = null },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextField(
                value = renameText,
                onValueChange = { renameText = it },
                label = "Widget display name",
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = { editingWidget = null },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(text = "Cancel")
                }
                Button(
                    onClick = {
                        if (target != null && renameText.isNotBlank()) {
                            state.renameWidget(target, renameText)
                        }
                        editingWidget = null
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColorsPrimary(),
                ) {
                    Text(
                        text = "Save",
                        color = COUITheme.colorScheme.onPrimary,
                    )
                }
            }
        }
    }
}
