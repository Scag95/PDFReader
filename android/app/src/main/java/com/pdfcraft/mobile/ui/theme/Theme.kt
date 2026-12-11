package com.pdfcraft.mobile.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import com.pdfcraft.mobile.settings.AppPalette

/**
 * App theme.
 *
 * The user choice (Sistema / Claro / Oscuro, settings/SettingsLogic.kt) is resolved by the caller into [darkTheme];
 * [palette] (settings/PaletteLogic.kt) picks the colours. Both apply instantly: only state changes, nothing is recreated.
 */
@Composable
fun PdfCraftTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    palette: AppPalette = AppPalette.DEFAULT,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val scheme = appColorScheme(context, palette, darkTheme)
    MaterialTheme(colorScheme = scheme) {
        // Screens that paint their own background (tool flow) have no Surface above them, so
        // un-coloured Text would fall back to black and vanish in dark mode.
        CompositionLocalProvider(LocalContentColor provides scheme.onBackground, content = content)
    }
}

/** Resolves [palette] to a scheme: Material You on Android 12+ for Color dinámico, Arena below it. */
fun appColorScheme(context: Context, palette: AppPalette, dark: Boolean): ColorScheme {
    val effective = palette.effective(Build.VERSION.SDK_INT)
    return if (effective == AppPalette.DINAMICO && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else Palettes.scheme(effective, dark) ?: ArenaLight
}
