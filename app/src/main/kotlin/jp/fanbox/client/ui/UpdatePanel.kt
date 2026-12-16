package jp.fanbox.client.ui

import android.content.ActivityNotFoundException
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import jp.fanbox.client.AppUpdates
import jp.fanbox.client.PixBoxReleases
import jp.fanbox.client.UpdateState

internal fun UpdateState.settingsSummary(version: String): String = when (this) {
    is UpdateState.Available -> "v${release.version} を利用できます"
    is UpdateState.Downloading -> "ダウンロード中"
    is UpdateState.Ready -> "インストールできます"
    else -> "現在のバージョン v$version"
}

@Composable
internal fun UpdatePanel(updates: AppUpdates, state: UpdateState) {
    val context = LocalContext.current
    val release = when (state) {
        is UpdateState.Available -> state.release
        is UpdateState.Downloading -> state.release
        is UpdateState.Ready -> state.release
        is UpdateState.Error -> state.release
        else -> null
    }
    var installMessage by remember(state) { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    PixBoxIcon(Modifier.size(52.dp))
                    Column {
                        Text(release?.let { "PixBox v${it.version}" } ?: "PixBox", style = MaterialTheme.typography.titleLarge)
                        Text("現在のバージョン v${updates.installedVersion}", style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                when (state) {
                    UpdateState.Idle -> Unit
                    UpdateState.Checking -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    UpdateState.UpToDate -> Text("最新版です")
                    UpdateState.NoRelease -> Text("公開されているリリースはありません")
                    is UpdateState.Available -> Text(Formatter.formatShortFileSize(context, state.release.size), style = MaterialTheme.typography.labelLarge)
                    is UpdateState.Downloading -> {
                        LinearProgressIndicator(progress = { (state.bytes.toFloat() / state.release.size).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                        Text("${Formatter.formatShortFileSize(context, state.bytes)} / ${Formatter.formatShortFileSize(context, state.release.size)}",
                            style = MaterialTheme.typography.labelLarge)
                    }
                    is UpdateState.Ready -> Text("署名を確認済みです。Androidの画面でインストールを完了してください。",
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    is UpdateState.Error -> Text(state.message, color = MaterialTheme.colorScheme.error)
                }
                installMessage?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (state) {
                        UpdateState.Checking -> Unit
                        is UpdateState.Downloading -> TextButton(onClick = updates::cancelDownload) { ControlLabel("キャンセル") }
                        is UpdateState.Available -> Button(onClick = { updates.download(state.release) }) {
                            Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                            ControlLabel("ダウンロード", Modifier.padding(start = 8.dp))
                        }
                        is UpdateState.Ready -> Button(onClick = {
                            try {
                                val intent = updates.installIntent(state)
                                if (intent == null) updates.downloadMissing(state)
                                else {
                                    context.startActivity(intent)
                                    if (intent.action == android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES) {
                                        installMessage = "PixBoxからのインストールを許可したら、この画面でもう一度インストールを押してください。"
                                    }
                                }
                            } catch (_: ActivityNotFoundException) {
                                installMessage = "Androidのインストール画面を開けませんでした。"
                            } catch (_: SecurityException) {
                                installMessage = "この端末でインストールが許可されていません。"
                            }
                        }) { ControlLabel("インストール") }
                        is UpdateState.Error -> FilledTonalButton(onClick = {
                            if (state.release != null) updates.download(state.release) else updates.check(force = true)
                        }) { ControlLabel("再試行") }
                        else -> FilledTonalButton(onClick = { updates.check(force = true) }) { ControlLabel("更新を確認") }
                    }
                    TextButton(onClick = { context.openWeb(release?.let { "$PixBoxReleases/tag/${it.tag}" } ?: PixBoxReleases) }) {
                        ControlLabel("GitHub Releases")
                    }
                }
            }
        }
        release?.notes?.takeIf(String::isNotBlank)?.let { notes ->
            Text("変更内容", style = MaterialTheme.typography.titleMedium)
            LinkedText(notes)
        }
    }
}
