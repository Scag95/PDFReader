package com.pdfcraft.mobile.ui.settings

import android.content.Context
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.luminance
import com.pdfcraft.mobile.R
import com.pdfcraft.mobile.settings.AppPalette
import com.pdfcraft.mobile.ui.theme.appColorScheme

/** Bottom sheet listing every palette as a preview card drawn with that palette's own scheme (S23). Tapping applies and closes. */
@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun PaletteSheet(selected: AppPalette, onSelect: (AppPalette) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
                .padding(horizontal = 20.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(stringResource(R.string.settings_palette_sheet_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            AppPalette.entries.forEach { pal ->
                val scheme = remember(pal, dark) { appColorScheme(context, pal, dark) }
                PalettePreviewCard(pal, scheme, pal == selected) { onSelect(pal) }
            }
            if (!AppPalette.isDynamicSupported(Build.VERSION.SDK_INT)) {
                Text(
                    stringResource(R.string.settings_palette_dynamic_note), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun PalettePreviewCard(pal: AppPalette, scheme: ColorScheme, selected: Boolean, onClick: () -> Unit) {
    val outer = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape)
            .background(outer.surfaceContainer)
            .border(if (selected) 2.dp else 1.dp, if (selected) outer.primary else outer.outlineVariant, shape)
            .semantics { this.selected = selected; role = Role.RadioButton }
            .clickable(onClick = onClick).padding(12.dp)
    ) {
        PaletteMock(scheme)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(pal.labelRes), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                color = outer.onSurface, modifier = Modifier.weight(1f)
            )
            if (selected) Icon(Icons.Default.CheckCircle, contentDescription = stringResource(R.string.settings_palette_selected), tint = outer.primary)
        }
    }
}

/** Tiny mock of the app (top bar, primary-container card, primary button, tool tiles) in [s]. */
@Composable
private fun PaletteMock(s: ColorScheme) {
    val round = RoundedCornerShape(12.dp)
    Column(
        Modifier.fillMaxWidth().clip(round).background(s.background).border(1.dp, s.outlineVariant, round)
    ) {
        Row(Modifier.fillMaxWidth().background(s.surfaceContainer).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.app_brand), color = s.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Box(Modifier.size(14.dp).clip(CircleShape).background(s.primary))
        }
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(s.primaryContainer).padding(12.dp)) {
                Box(Modifier.width(90.dp).height(8.dp).clip(CircleShape).background(s.onPrimaryContainer))
                Spacer(Modifier.height(6.dp))
                Box(Modifier.width(140.dp).height(6.dp).clip(CircleShape).background(s.onPrimaryContainer.copy(alpha = 0.55f)))
                Spacer(Modifier.height(10.dp))
                Box(Modifier.clip(CircleShape).background(s.primary).padding(horizontal = 16.dp, vertical = 6.dp)) {
                    Box(Modifier.width(36.dp).height(6.dp).clip(CircleShape).background(s.onPrimary))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(s.surfaceContainerHigh to s.primary, s.tertiaryContainer to s.onTertiaryContainer, s.secondaryContainer to s.onSecondaryContainer)
                    .forEach { (bg, fg) ->
                        Box(
                            Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(12.dp)).background(bg),
                            contentAlignment = Alignment.Center
                        ) { Box(Modifier.size(14.dp).clip(CircleShape).background(fg)) }
                    }
            }
        }
    }
}
