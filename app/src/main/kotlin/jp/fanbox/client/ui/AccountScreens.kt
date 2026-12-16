package jp.fanbox.client.ui

import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.key
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import com.mrl.pixiv.common.compose.ui.ContentPullToRefreshBox
import androidx.compose.material.icons.rounded.People
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import jp.fanbox.api.AccountTimeline
import jp.fanbox.client.AccountState
import jp.fanbox.client.AccountStatus
import jp.fanbox.client.ClientStore
import jp.fanbox.client.LocalData
import com.mrl.pixiv.setting.components.SettingGroup
import androidx.compose.ui.unit.dp

@Composable
internal fun AccountsScreen(state: AccountState, store: ClientStore, login: () -> Unit, back: () -> Unit) {
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    Screen("アカウント", back) { modifier ->
        ScreenList(modifier) {
            item {
                SettingGroup(title = "この端末のアカウント") {
                    item { SettingsAction("アカウントを追加", enabled = !state.busy, icon = Icons.Rounded.PersonAdd, click = login) }
                    item { SettingsAction("ゲスト", enabled = !state.busy && state.current != null, icon = Icons.Rounded.Person) { store.accounts.select(null) } }
                    state.saved.forEach { account ->
                        item {
                            val selected = account.id == state.current?.id
                            SettingsAction(
                                title = account.name,
                                enabled = !state.busy,
                                leading = { StoredAccountAvatar(store.accounts, account) },
                                trailing = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (selected) Icon(Icons.Rounded.Check, "使用中のアカウント", tint = MaterialTheme.colorScheme.primary)
                                        ActionIcon(Icons.AutoMirrored.Rounded.Logout, "${account.name}をログアウト", {
                                            removing = account.id
                                        }, enabled = !state.busy)
                                    }
                                },
                            ) { store.accounts.select(account.id) }
                        }
                    }
                }
            }
            state.error?.let { item { Notice(it) } }
        }
    }
    removing?.let { id ->
        val name = state.saved.firstOrNull { it.id == id }?.name.orEmpty()
        ConfirmWarning(
            title = "「$name」からログアウトしますか？",
            message = "この端末に保存したセッションを削除します。再び使うときはログインが必要です。",
            confirmLabel = "ログアウト",
            dismiss = { removing = null },
            confirm = { removing = null; store.accounts.logout(id) },
        )
    }
}

@Composable
internal fun AccountFeedScreen(
    state: AccountState,
    store: ClientStore,
    data: LocalData,
    openPost: (String, String?) -> Unit,
    openSupport: () -> Unit,
    login: () -> Unit,
    discover: () -> Unit,
    back: () -> Unit,
) {
    val context = LocalContext.current
    var source by rememberSaveable { mutableStateOf(AccountTimeline.Home) }
    var retry by rememberSaveable { mutableIntStateOf(0) }
    val refresh: () -> Unit = {
        store.accounts.recheck(force = true)
        retry++
    }
    Screen("FANBOX", back, action = {
        ActionIcon(Icons.Rounded.People, "支援中のクリエイター", openSupport)
        ActionIcon(Icons.Rounded.OpenInNew, "公式のFANBOXホーム", { context.openWeb("https://www.fanbox.cc/") })
        if (state.status == AccountStatus.SignedIn) ActionIcon(Icons.Rounded.Refresh, "タイムラインを更新", refresh, enabled = !state.busy)
    }) { modifier ->
        AccountFeedContent(modifier, state, store, data, source, retry, refresh, openPost, openSupport, login, discover,
            root = false, selectSource = { source = it })
    }
}

@Composable
internal fun AccountFeedContent(
    modifier: Modifier,
    state: AccountState,
    store: ClientStore,
    data: LocalData,
    source: AccountTimeline,
    retry: Int,
    refresh: () -> Unit,
    openPost: (String, String?) -> Unit,
    openSupport: () -> Unit,
    login: () -> Unit,
    discover: () -> Unit,
    root: Boolean,
    selectSource: ((AccountTimeline) -> Unit)? = null,
    onScroll: (Boolean) -> Unit = {},
    active: Boolean = true,
    loadFeed: Boolean = true,
) {
    val account = state.current?.takeIf { it.id == data.accountId && state.status == AccountStatus.SignedIn }
    val result by loadData(account?.id, account?.showAdultContent, source, retry, loadFeed, retainOnBack = true) {
        account?.takeIf { loadFeed }?.let { store.accounts.timeline(it.id, source) }
    }
    val loaded = result
    val paging = rememberHomePaging(loaded.data?.homePage()) { cursor ->
        store.accounts.timeline(requireNotNull(account).id, source, cursor).homePage()
    }
    val feed = paging.page
    val list = key("home-post-list") { rememberLazyListState() }
    AutoAppendHome(list, paging, feed?.posts?.size ?: 0, active)
    ContentPullToRefreshBox(
        isRefreshing = loadFeed && (state.busy || (account != null && loaded.loading)),
        hasContent = !feed?.posts.isNullOrEmpty(),
        onRefresh = { if (account != null) refresh() },
        modifier = modifier,
    ) {
        ScreenList(Modifier, root = root, state = list, scrollbar = data.preferences.scrollbar, onScroll = onScroll) {
            if (selectSource != null) item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectIcon(Icons.Rounded.Inbox, "新着", source == AccountTimeline.Home, { selectSource(AccountTimeline.Home) })
                    SelectIcon(Icons.Rounded.Favorite, "支援中", source == AccountTimeline.Supporting, { selectSource(AccountTimeline.Supporting) })
                }
            }
            when {
                !loadFeed || state.busy || (account != null && loaded.loading) -> item { Loading() }
                state.status == AccountStatus.Unverified -> item {
                    Failure(state.error ?: "ログイン状態を確認できませんでした。") { store.accounts.recheck(force = true) }
                }
                account == null -> item {
                    EmptyState(Icons.Rounded.AccountCircle, "FANBOX にログイン", "ログインすると新着や支援中の投稿が表示されます。") {
                        EmptyStateAction("ログイン", login)
                    }
                }
                loaded.error != null -> item { Failure(loaded.error, refresh) }
                feed != null -> {
                    if (feed.posts.isEmpty() && feed.next == null) item {
                        if (source == AccountTimeline.Supporting) {
                            EmptyState(Icons.Rounded.Inbox, "支援中の投稿はまだありません") {
                                EmptyStateAction("支援中のクリエイター", openSupport)
                            }
                        } else {
                            EmptyState(Icons.Rounded.Inbox, "表示できる新着投稿はありません") {
                                EmptyStateAction("クリエイターを探す", discover)
                            }
                        }
                    }
                    if (feed.hasHiddenAdult) item {
                        Text(
                            "FANBOX の閲覧設定・権限により一部の R18 投稿を非表示",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val artworkSource = AccountArtworkSource(store.accounts, account.id)
                    items(feed.posts, key = { it.id }) { post ->
                        PostCard(post, data.posts[post.id], data.preferences.cardStyle,
                            open = { openPost(post.id, post.creatorId) },
                            toggleLater = { store.toggleLater(post, data.accountId) },
                            artworkSource = artworkSource,
                            artwork = feed.artwork[post.id],
                            modifier = Modifier.animateItem(),
                        )
                    }
                    item { HomePagingFooter(paging, feed.posts.size) }
                }
            }
        }
    }
}
