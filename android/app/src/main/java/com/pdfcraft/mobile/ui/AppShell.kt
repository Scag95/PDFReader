package com.pdfcraft.mobile.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.pdfcraft.mobile.R
import com.pdfcraft.mobile.model.RecentPdfEntry
import com.pdfcraft.mobile.settings.AppLanguage
import com.pdfcraft.mobile.util.AppText
import com.pdfcraft.mobile.settings.ThemeMode
import com.pdfcraft.mobile.ui.tools.ToolDef
import com.pdfcraft.mobile.util.OutputEntry
import kotlinx.coroutines.launch

enum class AppTab(@StringRes val labelRes: Int, val icon: ImageVector) {
    HOME(R.string.tab_home, Icons.Filled.Home),
    TOOLS(R.string.tab_tools, Icons.Filled.Build),
    FILES(R.string.tab_files, Icons.Filled.Folder),
    SETTINGS(R.string.tab_settings, Icons.Filled.Settings)
}

/** Bottom-navigation shell hosting Inicio / Herramientas / Archivos / Ajustes. */
@Composable
fun AppShell(
    tab: AppTab,
    onTabChange: (AppTab) -> Unit,
    recents: List<RecentPdfEntry>,
    onPickPdf: () -> Unit,
    onOpenRecent: (RecentPdfEntry) -> Unit,
    onOpenOutput: (OutputEntry) -> Unit,
    onToolClick: (ToolDef) -> Boolean,
    onRecentsChanged: () -> Unit,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    onThemeModeChange: (ThemeMode) -> Unit = {},
    language: AppLanguage = AppLanguage.SYSTEM,
    onLanguageChange: (AppLanguage) -> Unit = {},
    palette: com.pdfcraft.mobile.settings.AppPalette = com.pdfcraft.mobile.settings.AppPalette.DEFAULT,
    onPaletteChange: (com.pdfcraft.mobile.settings.AppPalette) -> Unit = {}
) {
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val handleTool: (ToolDef) -> Unit = { tool ->
        if (!onToolClick(tool)) {
            scope.launch {
                snackbar.currentSnackbarData?.dismiss()
                snackbar.showSnackbar(AppText.get(R.string.coming_soon_named, AppText.get(tool.nameRes)))
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            if (tab == AppTab.HOME) {
                ExtendedFloatingActionButton(
                    onClick = onPickPdf,
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.open_pdf), fontWeight = FontWeight.SemiBold) },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(16.dp)
                )
            }
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                AppTab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = t == tab,
                        onClick = { onTabChange(t) },
                        icon = { Icon(t.icon, contentDescription = null) },
                        label = { Text(stringResource(t.labelRes)) }
                    )
                }
            }
        }
    ) { inner ->
        Box(Modifier.padding(inner)) {
            when (tab) {
                AppTab.HOME -> HomeScreen(recents, onOpenRecent, handleTool, onSeeAllTools = { onTabChange(AppTab.TOOLS) })
                AppTab.TOOLS -> ToolsScreen(handleTool)
                AppTab.FILES -> FilesScreen(recents, onOpenRecent, onOpenOutput, onRecentsChanged)
                AppTab.SETTINGS -> SettingsScreen(themeMode, onThemeModeChange, language, onLanguageChange, palette, onPaletteChange)
            }
        }
    }
}

/** Tab to show when System Back is pressed on [tab]; null means "exit the app" (only from Inicio). */
fun tabAfterBack(tab: AppTab): AppTab? = if (tab == AppTab.HOME) null else AppTab.HOME
