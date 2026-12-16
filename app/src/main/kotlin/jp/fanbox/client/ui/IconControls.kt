package jp.fanbox.client.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBackIos
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.theme.tabularNumbers

@Composable
internal fun IconHint(label: String, content: @Composable () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(positioning = TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
        content = content,
    )
}

@Composable
internal fun ActionIcon(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    IconHint(label) {
        IconButton(onClick = onClick, modifier = modifier, enabled = enabled) {
            Icon(icon, contentDescription = label)
        }
    }
}

@Composable
internal fun SelectIcon(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit, enabled: Boolean = true, likeColors: Boolean = false) {
    IconHint(label) {
        IconToggleButton(
            checked = selected,
            enabled = enabled,
            onCheckedChange = { onClick() },
            colors = IconButtonDefaults.iconToggleButtonColors(
                checkedContainerColor = if (likeColors) Color.Transparent else MaterialTheme.colorScheme.secondaryContainer,
                checkedContentColor = if (likeColors) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSecondaryContainer,
                disabledContentColor = if (likeColors && selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        ) {
            ReactionIcon(icon, label, selected)
        }
    }
}

@Composable
internal fun ReactionIcon(icon: ImageVector, label: String?, selected: Boolean) {
    val scale = remember { Animatable(1f) }
    var previous by remember { mutableStateOf(selected) }
    LaunchedEffect(selected) {
        if (previous == selected) return@LaunchedEffect
        previous = selected
        scale.animateTo(if (selected) 1.28f else 0.83f, tween(95))
        scale.animateTo(1f, spring(dampingRatio = 0.43f, stiffness = 490f))
    }
    Icon(icon, contentDescription = label, modifier = Modifier.graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    })
}

@Composable
internal fun <T> ChoiceIcon(
    icon: ImageVector,
    label: String,
    options: Map<T, String>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        val current = options[selected]
        ActionIcon(icon, if (current == null) label else "$label（$current）", { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (item, text) ->
                DropdownMenuItem(
                    text = { ControlLabel(text) },
                    trailingIcon = if (item == selected) ({ Icon(Icons.Rounded.Check, contentDescription = "選択中") }) else null,
                    onClick = { open = false; onSelect(item) },
                )
            }
        }
    }
}

@Composable
internal fun IconValue(icon: ImageVector, label: String, value: String? = null) {
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier.clearAndSetSemantics {
            contentDescription = if (value == null) label else "$label $value"
        },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = tint)
        value?.let { Text(it, style = MaterialTheme.typography.labelMedium.tabularNumbers, color = tint) }
    }
}

@Composable
internal fun PageControls(
    previous: () -> Unit,
    next: () -> Unit,
    canGoPrevious: Boolean,
    canGoNext: Boolean,
    indicator: String? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ActionIcon(Icons.AutoMirrored.Rounded.ArrowBackIos, "前のページ", previous, enabled = canGoPrevious)
        indicator?.let { Text(it, style = MaterialTheme.typography.labelLarge.tabularNumbers) }
        ActionIcon(Icons.AutoMirrored.Rounded.ArrowForwardIos, "次のページ", next, enabled = canGoNext)
    }
}

