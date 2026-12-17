package jp.fanbox.client.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WatchLater
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.setting.components.SettingGroup
import com.mrl.pixiv.setting.components.settingSegmentColors
import com.mrl.pixiv.setting.components.settingSegmentShapes
import jp.fanbox.client.AccountState
import jp.fanbox.client.AccountStatus
import jp.fanbox.client.ClientStore
import jp.fanbox.client.LocalData
import jp.fanbox.client.R

@Composable
internal fun LibraryScreen(
    store: ClientStore,
    data: LocalData,
    open: (String, String?) -> Unit,
    onScroll: (Boolean) -> Unit,
    openHome: () -> Unit,
    initialTab: String = "あとで読む",
    back: (() -> Unit)? = null,
) {
    var selectedTab by rememberSaveable { mutableStateOf(initialTab) }
    val tab = selectedTab.takeUnless { it == "お気に入り" } ?: "あとで読む"
    var chosenCollection by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = chosenCollection?.takeIf { it in data.collections } ?: data.collections.firstOrNull()
    var name by rememberSaveable { mutableStateOf<String?>(null) }
    var removing by rememberSaveable { mutableStateOf(false) }
    val posts = data.posts.values.filter {
        when (tab) {
            "閲覧履歴" -> it.opened > 0
            "読みかけ" -> it.position?.let { position -> position.index > 0 || position.offset > 0 } == true
            "コレクション" -> selected in it.collections
            else -> it.later
        }
    }.sortedByDescending { it.opened }
    Screen("ライブラリ", back, action = {
        if (tab == "コレクション") {
            ActionIcon(Icons.Rounded.Add, "コレクションを作成", { name = "" })
            if (selected != null) ActionIcon(Icons.Rounded.Delete, "選択中のコレクションを削除", { removing = true })
        }
    }) { modifier ->
        ScreenList(modifier, root = back == null, scrollbar = data.preferences.scrollbar, onScroll = onScroll) {
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    mapOf(
                        "あとで読む" to Icons.Rounded.Bookmark,
                        "閲覧履歴" to Icons.Rounded.History,
                        "読みかけ" to Icons.Rounded.WatchLater,
                        "コレクション" to Icons.Rounded.Folder,
                    ).forEach { (label, icon) -> FilterChip(tab == label, { selectedTab = label }, { ControlLabel(label) }, leadingIcon = { Icon(icon, null) }) }
                }
            }
            if (tab == "コレクション" && data.collections.isNotEmpty()) {
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        data.collections.forEach { collection ->
                            FilterChip(selected == collection, { chosenCollection = collection }, label = { ControlLabel(collection) })
                        }

                    }
                }
            }
            if (posts.isEmpty()) item {
                when (tab) {
                    "コレクション" -> if (selected == null) {
                        EmptyState(Icons.Rounded.Folder, "コレクションはまだありません", "投稿をまとめるコレクションを作れます。") {
                            EmptyStateAction("コレクションを作成") { name = "" }
                        }
                    } else {
                        EmptyState(Icons.Rounded.Folder, "コレクションに投稿がありません", "投稿メニューの「コレクションに分類」から追加できます。") {
                            EmptyStateAction("ホームへ", openHome)
                        }
                    }
                    "閲覧履歴" -> EmptyState(Icons.Rounded.History, "閲覧履歴はまだありません", "開いた投稿がここに表示されます。") {
                        EmptyStateAction("ホームへ", openHome)
                    }
                    "読みかけ" -> EmptyState(Icons.Rounded.WatchLater, "読みかけの投稿はありません", "途中まで読んだ投稿をここから再開できます。") {
                        EmptyStateAction("ホームへ", openHome)
                    }
                    else -> EmptyState(Icons.Rounded.Bookmark, "保存した投稿はまだありません", "投稿のしおりアイコンを押すと、あとでここから読めます。") {
                        EmptyStateAction("ホームへ", openHome)
                    }
                }
            }
            items(posts, key = { it.post.id }) { saved ->
                val post = saved.post
                PostCard(post, saved, data.preferences.cardStyle, { open(post.id, post.creatorId) },
                    { store.toggleLater(post, data.accountId) }, modifier = Modifier.animateItem())
            }
        }
    }
    name?.let { draft ->
        AlertDialog(
            onDismissRequest = { name = null },
            title = { Text("新しいコレクション") },
            text = { OutlinedTextField(draft, { name = it.take(45) }, label = { Text("名前") }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = draft.isNotBlank(), onClick = {
                    store.addCollection(draft, data.accountId)
                    chosenCollection = draft.trim()
                    name = null
                }) { Text("作成") }
            },
            dismissButton = { TextButton(onClick = { name = null }) { Text("キャンセル") } },
        )
    }
    val collectionToRemove = selected
    if (removing && collectionToRemove != null) {
        ConfirmWarning(
            title = "「$collectionToRemove」を削除しますか？",
            message = "コレクションと、そこに追加した投稿の分類を削除します。",
            confirmLabel = "削除",
            dismiss = { removing = false },
            confirm = {
                store.removeCollection(collectionToRemove, data.accountId)
                chosenCollection = null
                removing = false
            },
        )
    }
}

@Composable
internal fun SettingsAction(
    title: String,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    click: () -> Unit,
) {
    SegmentedListItem(
        onClick = click, enabled = enabled, shapes = settingSegmentShapes(), colors = settingSegmentColors(),
        leadingContent = leading ?: if (icon != null) ({ Icon(icon, contentDescription = null) }) else null,
        trailingContent = trailing,
        content = { Text(title) },
    )
}

@Composable
internal fun LicensesScreen(back: () -> Unit) {
    val context = LocalContext.current
    var asset by rememberSaveable { mutableStateOf("NOTICE.txt") }
    val license by loadData(asset) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            context.assets.open("licenses/$asset").bufferedReader().use { it.readText() }
        }
    }
    Screen("ライセンス情報", back) { modifier ->
        ScreenList(modifier) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    PipiBoxIcon(Modifier.size(44.dp))
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
                }
            }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    mapOf(
                        "NOTICE.txt" to "著作権表示",
                        "Apache-2.0.txt" to "Apache-2.0",
                        "Material-Symbols.txt" to "アイコン",
                        "jsoup-MIT.txt" to "jsoup (MIT)",
                        "SLF4J-MIT.txt" to "SLF4J (MIT)",
                        "MPL-2.0.txt" to "MPL-2.0",
                    ).forEach { (key, label) -> FilterChip(asset == key, { asset = key }, label = { ControlLabel(label) }) }
                }
            }
            if (license.loading) item { Loading() }
            license.data?.let { item { LinkedText(it) } }
            license.error?.let { item { Text(it) } }
        }
    }
}
