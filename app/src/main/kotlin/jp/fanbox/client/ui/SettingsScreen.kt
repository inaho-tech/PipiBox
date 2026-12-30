package jp.fanbox.client.ui

import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mrl.pixiv.setting.components.SettingGroup
import com.mrl.pixiv.setting.components.settingSegmentColors
import com.mrl.pixiv.setting.components.settingSegmentShapes
import jp.fanbox.client.ClientStore
import jp.fanbox.client.LocalData
import kotlinx.coroutines.launch

private enum class SettingsPage(val label: String) {
    Root("設定"), Privacy("プライバシー"), Display("外観"), Reading("読書と履歴"), Storage("データ"),
    Updates("アップデート"), Developer("開発者向け"), About("PipiBoxについて")
}

@Composable
internal fun SettingsScreen(store: ClientStore, data: LocalData, back: () -> Unit) {
    val p = data.preferences
    val scope = rememberCoroutineScope()
    var page by rememberSaveable { mutableStateOf(SettingsPage.Root) }
    var lockAction by rememberSaveable { mutableStateOf<String?>(null) }
    var cacheCleared by rememberSaveable { mutableStateOf(false) }
    val protected by store.appLock.enabled.collectAsStateWithLifecycle()
    val update by store.updates.state.collectAsStateWithLifecycle()
    val goBack = { if (page == SettingsPage.Root) back() else page = SettingsPage.Root }
    BackHandler(page != SettingsPage.Root, goBack)
    Screen(page.label, goBack) { modifier ->
        AnimatedContent(page, modifier, transitionSpec = {
            val direction = if (targetState == SettingsPage.Root) -1 else 1
            (fadeIn() + slideInHorizontally { direction * it / 8 }) togetherWith
                (fadeOut() + slideOutHorizontally { -direction * it / 8 })
        }, label = "設定の画面切り替え") { current ->
            ScreenList(Modifier, scrollbar = p.scrollbar) {
                when (current) {
                    SettingsPage.Root -> item {
                        SettingGroup(title = "アプリ設定") {
                            item { SettingsCategory("プライバシー", "R18表示・起動時PIN", Icons.Rounded.Lock) { page = SettingsPage.Privacy } }
                            item { SettingsCategory("外観", "テーマ・ナビゲーション・投稿カード", Icons.Rounded.Palette) { page = SettingsPage.Display } }
                            item { SettingsCategory("読書と履歴", "文字サイズ・行間・閲覧履歴", Icons.AutoMirrored.Rounded.MenuBook) { page = SettingsPage.Reading } }
                            item { SettingsCategory("データ", "キャッシュ", Icons.Rounded.Delete) { page = SettingsPage.Storage } }
                            item { SettingsCategory("アップデート", update.settingsSummary(store.updates.installedVersion),
                                Icons.Rounded.Download) { page = SettingsPage.Updates } }
                            item { SettingsCategory("開発者向け", "モックデータと動作検証", Icons.Rounded.Settings) { page = SettingsPage.Developer } }
                            item { SettingsCategory(SettingsPage.About.label, "リポジトリ・開発者情報", Icons.Rounded.Info) { page = SettingsPage.About } }
                        }
                    }
                    SettingsPage.Privacy -> {
                        item {
                            SettingGroup(title = "コンテンツ") {
                                item { SettingsToggle("R18を表示", p.adultContent, "FANBOX側で閲覧が許可されている投稿を表示します。") {
                                    value -> store.preferences { it.copy(adultContent = value) }
                                } }
                            }
                        }
                        item {
                            SettingGroup(title = "起動時ロック") {
                                item { SettingsAction(if (protected) "PINを変更" else "PINを設定", icon = Icons.Rounded.Lock) {
                                    lockAction = "password"
                                } }
                                if (protected) item {
                                    SettingsToggle("アプリに戻るときもPINを求める", p.lockOnBackground,
                                        "ホーム画面や他のアプリから戻るときにロックします。") { value ->
                                        store.preferences { it.copy(lockOnBackground = value) }
                                    }
                                }
                                if (protected) item { SettingsAction("起動時ロックを解除") { lockAction = "remove" } }
                            }
                        }
                    }
                    SettingsPage.Display -> {
                        item {
                            SettingGroup(title = "テーマと配色") {
                                item { AppearanceThemeOptions(p) { value -> store.preferences { it.copy(theme = value) } } }
                                if (wallpaperColorsAvailable) {
                                    item { SettingsToggle("壁紙に合わせた配色", p.dynamicColor) { value ->
                                        store.preferences { it.copy(dynamicColor = value) }
                                    } }
                                }
                                item { AppearanceAccentOptions(p) { value -> store.preferences { it.copy(accentColor = value) } } }
                            }
                        }
                        item {
                            SettingGroup(title = "投稿カード") {
                                item { AppearanceCardOptions(p.cardStyle) { value -> store.preferences { it.copy(cardStyle = value) } } }
                            }
                        }
                        item {
                            SettingGroup(title = "ナビゲーション") {
                                item {
                                    SettingsToggle("フォーカスモード", p.focusMode,
                                        "Androidのステータスバーとナビゲーションバーを隠します。画面端からスワイプすると一時的に表示できます。") { value ->
                                        store.preferences { it.copy(focusMode = value) }
                                    }
                                }
                                if (android.os.Build.VERSION.SDK_INT >= 33) {
                                    item { SettingsToggle("ガラス風ナビゲーション", p.glass) { value -> store.preferences { it.copy(glass = value) } } }
                                }
                                item { SettingsToggle("スクロール中にナビゲーションを隠す", p.hideNavigation) { value -> store.preferences { it.copy(hideNavigation = value) } } }
                                item { SettingsToggle("スクロールバー", p.scrollbar) { value -> store.preferences { it.copy(scrollbar = value) } } }
                            }
                        }
                    }
                    SettingsPage.Reading -> {
                        item {
                            SettingGroup(title = "読書モード") {
                                item { SettingSlider("文字サイズ", p.readingSize, 14..30) { value ->
                                    store.preferences { it.copy(readingSize = value, readingLine = maxOf(it.readingLine, value + 3)) }
                                } }
                                item { SettingSlider("行間", p.readingLine, (p.readingSize + 3)..52) { value -> store.preferences { it.copy(readingLine = value) } } }
                                item { SettingSlider("余白", p.readingMargin, 16..48) { value -> store.preferences { it.copy(readingMargin = value) } } }
                            }
                        }
                        item {
                            SettingGroup(title = "履歴") {
                                item { SettingsToggle("閲覧・検索履歴を記録", p.history) { value -> store.preferences { it.copy(history = value) } } }
                                item { SettingsToggle("最近の閲覧を「探す」に表示", p.recommendations) { value -> store.preferences { it.copy(recommendations = value) } } }
                            }
                        }
                    }
                    SettingsPage.Developer -> {
                        item {
                            Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
                                color = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer) {
                                Row(
                                    Modifier.padding(16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Icon(Icons.Rounded.Warning, null)
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text("変更する前にご確認ください", style = MaterialTheme.typography.titleSmall)
                                        Text("検証用の設定です。変更すると、使われるデータや起動時の動作が変わります。検証が必要なときだけ変更してください。",
                                            style = MaterialTheme.typography.bodyMedium)
                                    }
                                }
                            }
                        }
                        item {
                            SettingGroup(title = "検証オプション") {
                                item {
                                    SettingsToggle("モックユーザーとして起動", p.mockUser,
                                        "次回の新規起動から、サンプルのアカウントと投稿で画面を確認できます。") { value ->
                                        store.preferences { it.copy(mockUser = value) }
                                    }
                                }
                                item { SettingsToggle("常にようこそを表示", p.alwaysWelcome, "アプリを新しく起動するたびに初回案内を表示します。") {
                                    value -> store.preferences { it.copy(alwaysWelcome = value) }
                                } }
                            }
                        }
                    }
                    SettingsPage.Updates -> item { UpdatePanel(store.updates, update) }
                    SettingsPage.About -> item { AboutPanel(store.updates.installedVersion) }
                    SettingsPage.Storage -> item {
                        SettingGroup(title = "キャッシュ") {
                            item { SettingsAction(if (cacheCleared) "消去しました" else "APIキャッシュを消去", icon = Icons.Rounded.Delete) {
                                scope.launch { store.repository.clearCache(); cacheCleared = true }
                            } }
                        }
                    }
                }
            }
        }
    }
    lockAction?.let { PinSettings(store.appLock, protected, it == "remove") { lockAction = null } }
}

@Composable
private fun SettingsCategory(title: String, summary: String, icon: androidx.compose.ui.graphics.vector.ImageVector, open: () -> Unit) {
    SegmentedListItem(
        onClick = open, shapes = settingSegmentShapes(), colors = settingSegmentColors(),
        leadingContent = { Icon(icon, contentDescription = null) },
        supportingContent = { Text(summary) },
        trailingContent = { Icon(Icons.AutoMirrored.Rounded.ArrowForwardIos, contentDescription = null) },
        content = { Text(title) },
    )
}

@Composable
private fun SettingsToggle(title: String, checked: Boolean, summary: String? = null, change: (Boolean) -> Unit) {
    SegmentedListItem(
        onClick = { change(!checked) },
        modifier = Modifier.semantics { role = Role.Switch; toggleableState = ToggleableState(checked) },
        shapes = settingSegmentShapes(), colors = settingSegmentColors(),
        supportingContent = summary?.let { { Text(it) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        content = { Text(title) },
    )
}

@Composable
private fun SettingSlider(title: String, value: Int, range: IntRange, change: (Int) -> Unit) {
    var drag by rememberSaveable(value) { mutableStateOf<Float?>(null) }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Text("$title ${drag?.toInt() ?: value}")
        Slider(value = drag ?: value.toFloat(), onValueChange = { drag = it },
            onValueChangeFinished = { drag?.toInt()?.let(change); drag = null },
            valueRange = range.first.toFloat()..range.last.toFloat())
    }
}

