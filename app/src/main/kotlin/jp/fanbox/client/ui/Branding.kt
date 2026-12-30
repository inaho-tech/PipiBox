package jp.fanbox.client.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.setting.components.SettingGroup
import com.mrl.pixiv.setting.components.settingSegmentColors
import com.mrl.pixiv.setting.components.settingSegmentShapes
import jp.fanbox.client.R

@Composable
private fun DeveloperLogo(modifier: Modifier) {
    Image(painterResource(R.drawable.inaho_tech), contentDescription = null, modifier = modifier.clip(CircleShape))
}

@Composable
internal fun AnimatedVisibilityScope.BrandSplash() {
    val lift = with(LocalDensity.current) { 10.dp.roundToPx() }
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().padding(horizontal = 16.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState())
                    .animateEnterExit(
                        exit = scaleOut(tween(320), targetScale = 0.94f) +
                            slideOutVertically(tween(320)) { -lift } +
                            fadeOut(tween(240)),
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
            ) {
                PipiBoxIcon(Modifier.size(88.dp))
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.Bold)
            }
            Row(
                modifier = Modifier.animateEnterExit(exit = fadeOut(tween(160))),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                DeveloperLogo(Modifier.size(28.dp))
                Text(stringResource(R.string.developer_name), style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun AboutPanel(version: String) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            PipiBoxIcon(Modifier.size(64.dp))
            Column {
                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
                Text("v$version", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        SettingGroup {
            item { AboutLink("リポジトリ", "inaho-tech/PipiBox", "https://github.com/inaho-tech/PipiBox") }
        }
        SettingGroup(title = "開発者") {
            item {
                AboutLink(stringResource(R.string.developer_name), "GitHub · inaho-tech", "https://github.com/inaho-tech") {
                    DeveloperLogo(Modifier.size(42.dp))
                }
            }
            item { AboutLink("X", "@inaho_tech", "https://x.com/inaho_tech") }
        }
    }
}

@Composable
private fun AboutLink(title: String, detail: String, url: String, leading: (@Composable () -> Unit)? = null) {
    val context = LocalContext.current
    SegmentedListItem(
        onClick = { context.openWeb(url) },
        shapes = settingSegmentShapes(),
        colors = settingSegmentColors(),
        leadingContent = leading,
        supportingContent = { Text(detail) },
        trailingContent = { Icon(Icons.Rounded.OpenInNew, "外部で開く") },
        content = { Text(title) },
    )
}
