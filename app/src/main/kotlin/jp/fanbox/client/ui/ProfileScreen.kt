package jp.fanbox.client.ui

import androidx.compose.material.icons.rounded.Book
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.rounded.Person
import jp.fanbox.api.fanboxImage
import jp.fanbox.client.Accounts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.setting.components.SettingGroup
import com.mrl.pixiv.setting.components.settingSegmentColors
import com.mrl.pixiv.setting.components.settingSegmentShapes
import androidx.compose.material3.SegmentedListItem
import jp.fanbox.client.UpdateState
import jp.fanbox.client.AccountState
import jp.fanbox.client.AccountStatus
import jp.fanbox.client.LocalData

@Composable
internal fun ProfileScreen(
    data: LocalData,
    account: AccountState,
    accounts: Accounts,
    login: () -> Unit,
    manage: () -> Unit,
    recheck: () -> Unit,
    openSupport: () -> Unit,
    openFollowing: () -> Unit,
    openLibrary: (String) -> Unit,
    settings: () -> Unit,
    update: UpdateState,
    licenses: () -> Unit,
    about: () -> Unit,
    openOfficial: (String, String) -> Unit,
    setTheme: (String) -> Unit,
) {
    val wide = LocalConfiguration.current.screenWidthDp >= 700
    val themes = mapOf("system" to "端末設定", "light" to "ライト", "dark" to "ダーク", "black" to "黒")
    Screen("マイページ", action = {
        ChoiceIcon(Icons.Rounded.Palette, "テーマ", themes, data.preferences.theme, setTheme)
    }) { modifier ->
        ScreenList(modifier, root = true, scrollbar = data.preferences.scrollbar) {
            item {
                val identity: @Composable () -> Unit = {
                    ProfileIdentity(data, account, accounts, login, manage, recheck)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilledTonalButton(onClick = openFollowing, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.People, null, Modifier.size(18.dp))
                            ControlLabel("フォロー中", Modifier.padding(start = 6.dp))
                        }
                        FilledTonalButton(onClick = openSupport, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Star, null, Modifier.size(18.dp))
                            ControlLabel("支援中", Modifier.padding(start = 6.dp))
                        }
                    }
                }
                val menus: @Composable () -> Unit = {
                    val updateHint = when (update) {
                        is UpdateState.Available -> "v${update.release.version} に更新できます"
                        is UpdateState.Downloading -> "アップデートをダウンロード中"
                        is UpdateState.Ready -> "アップデートをインストールできます"
                        else -> null
                    }
                    SettingGroup {
                        item {
                            SegmentedListItem(
                                onClick = settings,
                                modifier = Modifier.fillMaxWidth(),
                                shapes = settingSegmentShapes(),
                                colors = settingSegmentColors(),
                                leadingContent = {
                                    Icon(Icons.Rounded.Settings, null, tint = MaterialTheme.colorScheme.primary)
                                },
                                supportingContent = updateHint?.let { hint ->
                                    { Text(hint, color = MaterialTheme.colorScheme.primary) }
                                },
                                trailingContent = { ProfileChevron() },
                            ) { Text("設定", style = MaterialTheme.typography.titleMedium) }
                        }
                    }
                    SettingGroup {
                        item { SettingsAction("あとで読む", icon = Icons.Rounded.Bookmark, trailing = { ProfileChevron() }) { openLibrary("あとで読む") } }
                        item { SettingsAction("コレクション", icon = Icons.Rounded.Folder, trailing = { ProfileChevron() }) { openLibrary("コレクション") } }
                        item { SettingsAction("閲覧履歴", icon = Icons.Rounded.History, trailing = { ProfileChevron() }) { openLibrary("閲覧履歴") } }
                    }
                    SettingGroup {
                        item { SettingsAction("おたより", icon = Icons.Rounded.Inbox, trailing = { ProfileChevron() }) { openOfficial("https://www.fanbox.cc/messages/newsletters", "おたより") } }
                        item { SettingsAction("ヘルプ", icon = Icons.Rounded.Info, trailing = { ProfileChevron() }) { openOfficial("https://fanbox.pixiv.help/hc/ja", "ヘルプ") } }
                        item { SettingsAction("ライセンス", icon = Icons.Rounded.Book, trailing = { ProfileChevron() }, click = licenses) }
                        item {
                            SettingsAction("PipiBoxについて", leading = { PipiBoxIcon(Modifier.size(24.dp)) },
                                trailing = { ProfileChevron() }, click = about)
                        }
                    }
                }
                if (wide) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally)) {
                        val pane = Modifier.weight(1f, fill = false).widthIn(max = 420.dp)
                        Column(pane, verticalArrangement = Arrangement.spacedBy(12.dp)) { identity() }
                        Column(pane, verticalArrangement = Arrangement.spacedBy(20.dp)) { menus() }
                    }
                } else {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        identity()
                        menus()
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileIdentity(data: LocalData, account: AccountState, accounts: Accounts, login: () -> Unit, manage: () -> Unit, recheck: () -> Unit) {
    val current = account.current?.takeIf { it.id == data.accountId }
    val signedIn = account.status == AccountStatus.SignedIn
    val cardModifier = if (account.busy) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().pressableCard {
        if (signedIn) manage() else login()
    }
    Card(cardModifier, shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                val icon = current?.icon?.let { fanboxImage(it, adult = false) }
                val avatarSize = Modifier.size(60.dp)
                when {
                    icon == null -> Avatar(null, avatarSize)
                    icon.isPublic -> Avatar(icon.url, avatarSize)
                    signedIn -> AccountArtwork(
                        AccountArtworkSource(accounts, current.id), icon, avatarSize.clip(CircleShape), fallbackAvatar = true,
                    )
                    else -> Avatar(null, avatarSize)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(current?.name ?: if (account.busy) "確認中" else "ゲスト", style = MaterialTheme.typography.titleLarge,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    when {
                        signedIn && current != null -> Text("ID ${current.id}", style = MaterialTheme.typography.labelMedium)
                        account.status == AccountStatus.Expired -> Text("再ログイン", color = MaterialTheme.colorScheme.primary)
                        account.status == AccountStatus.Unverified -> Text("ログイン状態を確認できません", style = MaterialTheme.typography.labelMedium)
                        !account.busy -> Text("FANBOXにログイン", color = MaterialTheme.colorScheme.primary)
                    }
                }
                if (account.status == AccountStatus.Unverified) {
                    ActionIcon(Icons.Rounded.Refresh, "ログイン状態を再確認", recheck, enabled = !account.busy)
                }
                if (account.saved.isNotEmpty()) {
                    ActionIcon(Icons.Rounded.AccountCircle, "アカウント管理", manage, enabled = !account.busy)
                } else if (!account.busy) ProfileChevron()
            }
            account.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
private fun ProfileChevron() {
    Icon(Icons.AutoMirrored.Rounded.ArrowForwardIos, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

