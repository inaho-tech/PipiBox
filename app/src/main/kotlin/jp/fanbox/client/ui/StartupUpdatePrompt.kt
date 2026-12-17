package jp.fanbox.client.ui

import android.content.ActivityNotFoundException
import android.provider.Settings
import android.text.format.Formatter
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import jp.fanbox.client.AppUpdates
import jp.fanbox.client.UpdateState

@Composable
internal fun StartupUpdatePrompt(updates: AppUpdates) {
    val prompt by updates.prompt.collectAsStateWithLifecycle()
    val release = prompt ?: return
    val state by updates.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    var installRequested by rememberSaveable(release.tag) { mutableStateOf(false) }
    var awaitingPermission by rememberSaveable(release.tag) { mutableStateOf(false) }
    var message by rememberSaveable(release.tag) { mutableStateOf<String?>(null) }
    val ready = state as? UpdateState.Ready
    val transfer = state as? UpdateState.Downloading
    val failure = state as? UpdateState.Error
    val size = Formatter.formatShortFileSize(context, release.size)

    // Only continue a user-initiated update while the unlocked app is in front.
    LaunchedEffect(ready, lifecycle, installRequested) {
        if (ready == null || ready.release != release || lifecycle != Lifecycle.State.RESUMED) return@LaunchedEffect
        if (!installRequested && !(awaitingPermission && context.packageManager.canRequestPackageInstalls())) return@LaunchedEffect
        installRequested = false
        awaitingPermission = false
        message = null
        try {
            val intent = updates.installIntent(ready)
            if (intent == null) {
                updates.downloadMissing(ready)
                installRequested = true
            } else {
                context.startActivity(intent)
                if (intent.action == Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES) {
                    awaitingPermission = true
                    message = "続けるには、PipiBoxからのアプリのインストールを許可してください。"
                }
            }
        } catch (_: ActivityNotFoundException) {
            message = "インストール画面を開けませんでした。"
        } catch (_: SecurityException) {
            message = "この端末ではインストールが許可されていません。"
        }
    }
    val dismiss = {
        if (transfer != null) updates.cancelDownload()
        updates.dismissPrompt()
    }
    AlertDialog(
        onDismissRequest = { if (transfer == null) dismiss() },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                PipiBoxIcon(Modifier.size(48.dp))
                Column {
                    Text("PipiBox の更新", style = MaterialTheme.typography.titleLarge)
                    Text("v${updates.installedVersion}  →  v${release.version}",
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
            }
        },
        text = {
            Column(Modifier.fillMaxWidth().animateContentSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    transfer != null -> {
                        val fraction = (transfer.bytes.toFloat() / release.size).coerceIn(0f, 1f)
                        val progress by animateFloatAsState(fraction, label = "更新の進捗")
                        Text(if (transfer.bytes == release.size) "署名を確認中…" else "ダウンロード中",
                            Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        Text("${Formatter.formatShortFileSize(context, transfer.bytes)} / $size   ·   ${transfer.bytes * 100 / release.size}%",
                            style = MaterialTheme.typography.labelLarge)
                    }
                    failure != null -> Text(failure.message, color = MaterialTheme.colorScheme.error)
                    ready != null -> Text(message ?: "署名を確認しました。Androidの画面でインストールを完了してください。")
                    else -> {
                        Text("新しいバージョンがあります（$size）", style = MaterialTheme.typography.titleSmall)
                        if (release.notes.isNotBlank()) {
                            Column(Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState())) {
                                LinkedText(release.notes)
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = dismiss) { Text(if (transfer != null) "キャンセル" else "あとで") }
        },
        confirmButton = {
            if (transfer == null) {
                Button(onClick = {
                    installRequested = true
                    if (ready == null) updates.download(release)
                }) {
                    if (ready == null) Icon(Icons.Rounded.Download, null, Modifier.padding(end = 8.dp).size(18.dp))
                    Text(when {
                        ready != null -> "インストール"
                        failure != null -> "再試行"
                        else -> "更新する"
                    })
                }
            }
        },
    )
}
