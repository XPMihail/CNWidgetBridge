package com.xpmihail.cnwidgetbridge

import android.app.Activity
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.xpmihail.cnwidgetbridge.root.UmsAssistantEngine
import com.xpmihail.cnwidgetbridge.ui.AboutScreen
import com.xpmihail.cnwidgetbridge.ui.BridgeUiState
import com.xpmihail.cnwidgetbridge.ui.TweaksScreen
import com.xpmihail.cnwidgetbridge.ui.WidgetAssistantScreen
import com.xpmihail.cnwidgetbridge.ui.WidgetsScreen
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBar
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarItem
import io.github.suqi8.coui.kmp.basic.Scaffold
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.extended.GridView
import io.github.suqi8.coui.kmp.icon.extended.GridViewFill
import io.github.suqi8.coui.kmp.icon.extended.Info
import io.github.suqi8.coui.kmp.icon.extended.Settings
import io.github.suqi8.coui.kmp.icon.extended.SettingsFill
import io.github.suqi8.coui.kmp.theme.COUITheme
import io.github.suqi8.coui.kmp.theme.COUIThemeColors
import io.github.suqi8.coui.kmp.theme.ColorSchemeMode
import io.github.suqi8.coui.kmp.theme.DarkStyle
import io.github.suqi8.coui.kmp.theme.ThemeController
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            val state = remember { BridgeUiState(context, scope) }
            val systemDark = isSystemInDarkTheme()
            val isDarkNow = when (state.themeMode) {
                1 -> false
                2 -> true
                else -> systemDark
            }

            LaunchedEffect(isDarkNow) {
                val barStyle = if (isDarkNow) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle,
                )
            }

            val schemeMode = when (state.themeMode) {
                1 -> ColorSchemeMode.Light
                2 -> ColorSchemeMode.Dark
                else -> ColorSchemeMode.System
            }
            val controller = remember(schemeMode) {
                ThemeController(
                    colorSchemeMode = schemeMode,
                    themeColor = COUIThemeColors.Blue,
                    darkStyle = DarkStyle.Enhanced,
                )
            }
            COUITheme(controller = controller) {
                CNWidgetBridgeRoot(state = state)
            }
        }
    }
}

@Composable
private fun CNWidgetBridgeRoot(state: BridgeUiState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(pageCount = { 3 })

    LaunchedEffect(Unit) {
        state.refreshAll()
    }

    LaunchedEffect(state.toastMessage) {
        val msg = state.toastMessage ?: return@LaunchedEffect
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        state.consumeToast()
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            val uri = data?.data ?: data?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            val pathExtra = data?.getStringExtra("file_path")
                ?: data?.getStringArrayListExtra("select_list")?.firstOrNull()
            when {
                uri != null -> state.importPackFromUri(uri)
                !pathExtra.isNullOrBlank() -> state.importPackFromLocalPath(pathExtra)
                else -> Toast.makeText(context, "No file selected", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val pickGlobalApkLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            val uri = data?.data ?: data?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            val pathExtra = data?.getStringExtra("file_path")
                ?: data?.getStringArrayListExtra("select_list")?.firstOrNull()
            when {
                uri != null -> state.handlePickedAssistantApk(uri, expectCn = false)
                !pathExtra.isNullOrBlank() -> state.handleLocalAssistantApk(pathExtra, expectCn = false)
                else -> state.setAssistantErrorMsg("File picker returned no file. Try the quick-pick list or another file manager.")
            }
        }
    }

    val pickCnApkLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            val uri = data?.data ?: data?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            val pathExtra = data?.getStringExtra("file_path")
                ?: data?.getStringArrayListExtra("select_list")?.firstOrNull()
            when {
                uri != null -> state.handlePickedAssistantApk(uri, expectCn = true)
                !pathExtra.isNullOrBlank() -> state.handleLocalAssistantApk(pathExtra, expectCn = true)
                else -> state.setAssistantErrorMsg("File picker returned no file. Try the quick-pick list or another file manager.")
            }
        }
    }

    if (state.showAssistant) {
        WidgetAssistantScreen(
            state = state,
            onPickGlobalApk = {
                pickGlobalApkLauncher.launch(UmsAssistantEngine.createMyFilesPickerIntent(context))
            },
            onPickCnApk = {
                pickCnApkLauncher.launch(UmsAssistantEngine.createMyFilesPickerIntent(context))
            },
            onFinishToWidgets = {
                state.closeAndResetAssistant()
                scope.launch { pagerState.animateScrollToPage(1) }
            },
            onClose = { state.closeAndResetAssistant() },
        )
        return
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            FloatingNavigationBar(
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(bottom = 8.dp),
            ) {
                FloatingNavigationBarItem(
                    selected = pagerState.currentPage == 0,
                    onClick = { scope.launch { pagerState.animateScrollToPage(0) } },
                    icon = COUIIcons.Settings,
                    selectedIcon = COUIIcons.SettingsFill,
                    label = "Tweaks",
                )
                FloatingNavigationBarItem(
                    selected = pagerState.currentPage == 1,
                    onClick = { scope.launch { pagerState.animateScrollToPage(1) } },
                    icon = COUIIcons.GridView,
                    selectedIcon = COUIIcons.GridViewFill,
                    label = "Widgets",
                )
                FloatingNavigationBarItem(
                    selected = pagerState.currentPage == 2,
                    onClick = { scope.launch { pagerState.animateScrollToPage(2) } },
                    icon = COUIIcons.Info,
                    selectedIcon = COUIIcons.Info,
                    label = "About",
                )
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                when (page) {
                    0 -> TweaksScreen(
                        state = state,
                        bottomBarPadding = innerPadding.calculateBottomPadding(),
                        onOpenAssistant = { state.openAssistant() },
                    )
                    1 -> WidgetsScreen(
                        state = state,
                        bottomBarPadding = innerPadding.calculateBottomPadding(),
                        onExportPack = { state.exportPackToDownloads() },
                        onImportPack = {
                            runCatching {
                                importLauncher.launch(UmsAssistantEngine.createMyFilesPickerIntent(context))
                            }.onFailure {
                                Toast.makeText(context, "No file picker available", Toast.LENGTH_SHORT).show()
                            }
                        },
                    )
                    2 -> AboutScreen(
                        state = state,
                        bottomBarPadding = innerPadding.calculateBottomPadding(),
                    )
                }
            }
        }
    }
}
