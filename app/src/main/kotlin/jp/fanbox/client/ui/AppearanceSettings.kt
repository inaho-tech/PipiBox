package jp.fanbox.client.ui

import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import jp.fanbox.client.Preferences

private val themeOptions = listOf("system" to "端末設定", "light" to "ライト", "dark" to "ダーク", "black" to "ブラック")

@Composable
internal fun AppearanceThemeOptions(preferences: Preferences, select: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        themeOptions.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { (theme, label) ->
                    AppearanceOption(Modifier.weight(1f), label, preferences.theme == theme, { select(theme) }) {
                        ClientTheme(preferences.copy(theme = theme)) {
                            val colors = MaterialTheme.colorScheme
                            AppearanceColorPreview(colors, listOf(colors.primary, colors.secondaryContainer, colors.tertiary))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun AppearanceAccentOptions(preferences: Preferences, select: (String) -> Unit) {
    val enabled = !wallpaperColorsAvailable || !preferences.dynamicColor
    val selected = AccentColor.fromId(preferences.accentColor)
    val colors = MaterialTheme.colorScheme
    val readableWidth = LocalConfiguration.current.screenWidthDp / LocalDensity.current.fontScale
    val columns = when {
        readableWidth < 220 -> 1
        readableWidth < 340 -> 2
        else -> 3
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("アクセントカラー", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (!enabled) Icon(Icons.Rounded.Lock, null, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
        }
        if (!enabled) {
            Text("壁紙に合わせた配色をオフにすると選べます。", style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant)
        }
        Column(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AccentColor.entries.chunked(columns).forEach { accents ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    accents.forEach { accent ->
                        AppearanceOption(Modifier.weight(1f), accent.label, accent == selected, { select(accent.id) }, enabled) {
                            ClientTheme(preferences.copy(dynamicColor = false, accentColor = accent.id)) {
                                val preview = MaterialTheme.colorScheme
                                AppearanceColorPreview(preview, listOf(preview.primary, preview.primaryContainer, preview.secondaryContainer))
                            }
                        }
                    }
                    repeat(columns - accents.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun AppearanceColorPreview(colors: ColorScheme, swatches: List<Color>) {
    Surface(color = colors.surface, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.height(43.dp).padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            swatches.forEach { color -> Box(Modifier.size(14.dp).background(color, CircleShape)) }
        }
    }
}

@Composable
internal fun AppearanceCardOptions(selected: String, select: (String) -> Unit) {
    val readableWidth = LocalConfiguration.current.screenWidthDp / LocalDensity.current.fontScale
    FlowRow(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        maxItemsInEachRow = if (readableWidth < 320) 1 else 3,
    ) {
        listOf("compact" to "コンパクト", "standard" to "標準", "large" to "画像大").forEach { (style, label) ->
            AppearanceOption(Modifier.weight(1f), label, selected == style, { select(style) }) {
                val scheme = MaterialTheme.colorScheme
                val preview = Modifier.fillMaxWidth().height(48.dp)
                if (style == "compact") {
                    Row(preview, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(19.dp).background(scheme.primaryContainer, MaterialTheme.shapes.extraSmall))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(Modifier.fillMaxWidth().height(4.dp).background(scheme.onSurfaceVariant, CircleShape))
                            Box(Modifier.fillMaxWidth(0.65f).height(4.dp).background(scheme.outlineVariant, CircleShape))
                        }
                    }
                } else {
                    Column(preview, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(Modifier.fillMaxWidth().height(if (style == "large") 32.dp else 22.dp)
                            .background(scheme.primaryContainer, MaterialTheme.shapes.extraSmall))
                        Box(Modifier.fillMaxWidth(0.75f).height(4.dp).background(scheme.onSurfaceVariant, CircleShape))
                    }
                }
            }
        }
    }
}

@Composable
private fun AppearanceOption(
    modifier: Modifier,
    label: String,
    selected: Boolean,
    select: () -> Unit,
    enabled: Boolean = true,
    preview: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = select),
        shape = MaterialTheme.shapes.large,
        color = if (selected && enabled) colors.secondaryContainer else colors.surfaceContainer,
        contentColor = if (enabled) colors.onSurface else colors.onSurfaceVariant,
        border = BorderStroke(if (selected && enabled) 2.dp else 1.dp, if (selected && enabled) colors.primary else colors.outlineVariant),
    ) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(Modifier.fillMaxWidth().alpha(if (enabled) 1f else 0.45f).clearAndSetSemantics {}) { preview() }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                ControlLabel(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                if (selected) Icon(Icons.Rounded.Check, null, Modifier.size(14.dp), tint = if (enabled) colors.primary else colors.onSurfaceVariant)
            }
        }
    }
}

