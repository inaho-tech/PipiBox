package jp.fanbox.client.ui

import androidx.compose.runtime.retain.retain
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clipToBounds
import kotlinx.coroutines.launch
import androidx.compose.runtime.key
import jp.fanbox.client.AccountStatus
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.rememberLazyListState
import jp.fanbox.api.PageRef
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Star
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import jp.fanbox.api.AccountTimeline
import jp.fanbox.client.AccountState
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.ui.ContentPullToRefreshBox
import jp.fanbox.api.Creator
import jp.fanbox.api.FanboxTarget
import jp.fanbox.client.ClientStore
import jp.fanbox.client.LocalData
import jp.fanbox.client.SavedCreator

private enum class HomeSource(val label: String, val icon: ImageVector) {
    New("新着", Icons.Rounded.Inbox),
    Supporting("支援中", Icons.Rounded.Star),
    Favorites("お気に入り", Icons.Rounded.Favorite),
}

@Composable
internal fun HomeScreen(
    store: ClientStore,
    data: LocalData,
    account: AccountState,
    openPost: (String, String?) -> Unit,
    discover: () -> Unit,
    openSupport: () -> Unit,
    login: () -> Unit,
    onScroll: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val signedAccount = account.current?.takeIf { it.id == data.accountId }
    val sources = rememberSaveableStateHolder()
    var lastSource by rememberSaveable { mutableStateOf(HomeSource.New) }
    val pager = rememberPagerState(initialPage = lastSource.ordinal) { HomeSource.entries.size }
    val scope = rememberCoroutineScope()
    val selected = if (signedAccount == null) HomeSource.Favorites else HomeSource.entries[pager.currentPage]
    LaunchedEffect(pager.settledPage, signedAccount?.id) {
        if (signedAccount != null) {
            lastSource = HomeSource.entries[pager.settledPage]
            onScroll(false)
        }
    }

    val tracked = data.creators.values.filter { it.favorite && !it.muted }
    var filter by rememberSaveable { mutableStateOf("すべて") }
    var favoriteRefresh by rememberSaveable { mutableIntStateOf(0) }
    var newRefresh by rememberSaveable { mutableIntStateOf(0) }
    var supportRefresh by rememberSaveable { mutableIntStateOf(0) }

    Screen("ホーム", action = {
        if (selected == HomeSource.Favorites) {
            if (tracked.isNotEmpty()) {
                ChoiceIcon(Icons.Rounded.FilterList, "投稿を絞り込み",
                    listOf("すべて", "未読", "公開").associateWith { it }, filter, { filter = it })
                ActionIcon(Icons.Rounded.Refresh, "最新の投稿に更新", { favoriteRefresh++ })
            }
        } else {
            ActionIcon(Icons.Rounded.People, "支援中のクリエイター", openSupport)
            ActionIcon(Icons.Rounded.Refresh, "タイムラインを更新", {
                store.accounts.recheck(force = true)
                if (selected == HomeSource.Supporting) supportRefresh++ else newRefresh++
            }, enabled = account.status == AccountStatus.SignedIn && !account.busy)
        }
        if (signedAccount == null) ActionIcon(Icons.Rounded.Person, "FANBOX にログイン", login)
        ActionIcon(Icons.Rounded.OpenInNew, "公式FANBOXを開く", { context.openWeb("https://www.fanbox.cc/") })
    }, belowBar = {
        if (signedAccount != null) HomeTabs(selected) { scope.launch { pager.animateScrollToPage(it.ordinal) } }
    }) { modifier ->
        if (signedAccount == null) {
            sources.SaveableStateProvider(HomeSource.Favorites.name) {
                FavoriteHomeContent(modifier, store, data, tracked, filter, { filter = "すべて" }, favoriteRefresh,
                    { favoriteRefresh++ }, openPost, discover, onScroll, active = true)
            }
        } else {
            HorizontalPager(
                state = pager,
                modifier = modifier.clipToBounds(),
                key = { HomeSource.entries[it].name },
                beyondViewportPageCount = HomeSource.entries.lastIndex,
            ) { index ->
                val source = HomeSource.entries[index]
                val active = pager.currentPage == index
                var visited by retain(signedAccount.id, source) { mutableStateOf(false) }
                LaunchedEffect(active, signedAccount.id) { if (active) visited = true }
                sources.SaveableStateProvider(source.name) {
                    val scroll: (Boolean) -> Unit = { down -> if (pager.currentPage == index) onScroll(down) }
                    if (source == HomeSource.Favorites) {
                        FavoriteHomeContent(Modifier.fillMaxSize(), store, data, tracked, filter, { filter = "すべて" }, favoriteRefresh,
                            { favoriteRefresh++ }, openPost, discover, scroll, active, loadFeed = visited || active)
                    } else {
                        val supporting = source == HomeSource.Supporting
                        val refresh: () -> Unit = {
                            store.accounts.recheck(force = true)
                            if (supporting) supportRefresh++ else newRefresh++
                        }
                        AccountFeedContent(
                            modifier = Modifier.fillMaxSize(), state = account, store = store, data = data,
                            source = if (supporting) AccountTimeline.Supporting else AccountTimeline.Home,
                            retry = if (supporting) supportRefresh else newRefresh, refresh = refresh,
                            openPost = openPost, openSupport = openSupport, login = login, discover = discover,
                            root = true, onScroll = scroll, active = active, loadFeed = visited || active,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeTabs(selected: HomeSource, select: (HomeSource) -> Unit) {
    val tabs: @Composable () -> Unit = {
        HomeSource.entries.forEach { entry ->
            Tab(selected = selected == entry, onClick = { select(entry) }, modifier = Modifier.heightIn(min = 48.dp)) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(entry.icon, contentDescription = null, modifier = Modifier.size(18.dp))
                    ControlLabel(entry.label, style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
    val readableWidth = LocalConfiguration.current.screenWidthDp / LocalDensity.current.fontScale
    if (readableWidth < 320) {
        PrimaryScrollableTabRow(selectedTabIndex = selected.ordinal, edgePadding = 8.dp, tabs = tabs)
    } else {
        PrimaryTabRow(selectedTabIndex = selected.ordinal, tabs = tabs)
    }
}

private data class FavoritePage(val available: List<PageRef>, val index: Int)

@Composable
private fun FavoriteHomeContent(
    modifier: Modifier,
    store: ClientStore,
    data: LocalData,
    tracked: List<SavedCreator>,
    filter: String,
    clearFilter: () -> Unit,
    retry: Int,
    refresh: () -> Unit,
    openPost: (String, String?) -> Unit,
    discover: () -> Unit,
    onScroll: (Boolean) -> Unit,
    active: Boolean,
    loadFeed: Boolean = true,
) {
    var chosen by rememberSaveable { mutableStateOf("") }
    val source = tracked.firstOrNull { it.creator.id == chosen } ?: tracked.firstOrNull()
    val loaded by loadData(source?.creator?.id, retry, loadFeed, retainOnBack = true) {
        source?.takeIf { loadFeed }?.let {
            val pages = store.repository.creatorPages(it.creator.id, refresh = retry > 0)
            if (pages.isEmpty()) HomePage<FavoritePage>(emptyList(), next = null)
            else fetchFavoritePage(store, FavoritePage(pages, 0), retry > 0)
        }
    }
    var visible by retain(source?.creator?.id) { mutableStateOf<HomePage<FavoritePage>?>(null) }
    var incoming by retain(source?.creator?.id) { mutableStateOf<HomePage<FavoritePage>?>(null) }
    LaunchedEffect(loaded.data) {
        loaded.data?.let { latest ->
            val current = visible
            if (current == null || latest.posts.none { fresh -> current.posts.any { it.id == fresh.id } }) {
                visible = latest
                incoming = null
            } else if (latest.posts.any { fresh -> current.posts.none { it.id == fresh.id } }) {
                incoming = latest
            }
        }
    }
    val paging = rememberHomePaging(visible) { cursor -> fetchFavoritePage(store, cursor) }
    val fetched = paging.page?.posts.orEmpty()
    val added = incoming?.posts.orEmpty().count { fresh -> fetched.none { it.id == fresh.id } }
    val posts = fetched.filter {
        when (filter) {
            "未読" -> data.posts[it.id]?.read != true
            "公開" -> it.fee == 0
            else -> true
        }
    }
    val list = key("home-post-list") { rememberLazyListState() }
    AutoAppendHome(list, paging, posts.size, active)

    ContentPullToRefreshBox(
        isRefreshing = loadFeed && loaded.loading, hasContent = fetched.isNotEmpty(),
        onRefresh = { if (source != null) refresh() }, modifier = modifier,
    ) {
        ScreenList(Modifier, root = true, state = list, scrollbar = data.preferences.scrollbar, onScroll = onScroll) {
            if (source == null) item {
                EmptyState(Icons.Rounded.Favorite, "お気に入りのクリエイターはいません",
                    "クリエイターページでお気に入りに追加すると、投稿がここに表示されます。") {
                    EmptyStateAction("クリエイターを探す", discover)
                }
            } else {
                item {
                    val openTarget = LocalOpenFanboxTarget.current
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CreatorDestination(source.creator.name, Modifier.weight(1f), onClick = {
                            openTarget(FanboxTarget.Creator(source.creator.id))
                        }) { Avatar(source.creator.icon) }
                        if (tracked.size > 1) {
                            ChoiceIcon(Icons.Rounded.People, "クリエイターを切り替え",
                                tracked.associate { it.creator.id to it.creator.name }, source.creator.id, { chosen = it })
                        }
                    }
                }
                if (loadFeed && loaded.loading && fetched.isEmpty()) item { Loading() }
                loaded.error?.let { item { Failure(it, refresh) } }
                if (loaded.data != null && posts.isEmpty() && paging.page?.next == null) item {
                    if (filter == "すべて") EmptyState(Icons.Rounded.Inbox, "表示できる投稿はまだありません")
                    else EmptyState(Icons.Rounded.FilterList, "条件に合う投稿はありません") {
                        EmptyStateAction("絞り込みを解除", clearFilter)
                    }
                }
                if (added > 0) item { Button(onClick = { visible = incoming; incoming = null }) { Text("新着 $added 件を表示") } }
                items(posts, key = { it.id }) { post ->
                    PostCard(post, data.posts[post.id], data.preferences.cardStyle,
                        open = { openPost(post.id, post.creatorId) },
                        toggleLater = { store.toggleLater(post, data.accountId) }, modifier = Modifier.animateItem())
                }
                item { HomePagingFooter(paging, posts.size) }
            }

        }
    }
}

private suspend fun fetchFavoritePage(
    store: ClientStore,
    cursor: FavoritePage,
    refresh: Boolean = false,
): HomePage<FavoritePage> = HomePage(
    posts = store.repository.posts(cursor.available[cursor.index], refresh),
    next = (cursor.index + 1).takeIf { it < cursor.available.size }?.let { cursor.copy(index = it) },
)

@Composable
internal fun DiscoverScreen(
    store: ClientStore,
    data: LocalData,
    account: AccountState,
    openCreator: (String) -> Unit,
    openPost: (String, String?) -> Unit,
    onScroll: (Boolean) -> Unit,
) {
    var input by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var retry by rememberSaveable { mutableIntStateOf(0) }
    var method by rememberSaveable { mutableStateOf("名前") }
    var invalidLink by rememberSaveable { mutableStateOf(false) }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    fun submit(value: String) {
        val candidate = value.trim()
        if (candidate.isEmpty()) return
        focus.clearFocus()
        invalidLink = false
        when (val target = FanboxTarget.parse(candidate)) {
            is FanboxTarget.Creator -> { store.search(candidate, data.accountId); openCreator(target.id) }
            is FanboxTarget.Post -> { store.search(candidate, data.accountId); openPost(target.id, null) }
            null -> if (candidate.contains("://")) {
                invalidLink = true
            } else if (method == "ID" || candidate.startsWith("@")) {
                val id = candidate.removePrefix("@")
                if (id.matches(Regex("[a-zA-Z0-9_-]{1,64}"))) {
                    store.search("@$id", data.accountId)
                    openCreator(id)
                } else invalidLink = true
            } else {
                store.search(candidate, data.accountId)
                query = candidate
                page = 0
                retry++
            }
        }
    }
    val profile = account.current?.takeIf { it.id == data.accountId && account.status == AccountStatus.SignedIn }
    val result by loadData(query, page, retry, profile?.id, profile?.showAdultContent, retainOnBack = true) {
        when {
            query.isBlank() -> null
            profile?.showAdultContent == true -> store.accounts.searchCreators(profile.id, query, page)
            else -> store.repository.search(query, page)
        }
    }
    val artworkSource = profile?.let { AccountArtworkSource(store.accounts, it.id) }
    val recommended by loadData(query.isBlank(), retry, profile?.id, profile?.showAdultContent, retainOnBack = true) {
        when {
            query.isNotBlank() -> emptyList()
            profile?.showAdultContent == true -> store.accounts.recommendedCreators(profile.id)
            else -> store.repository.recommended()
        }
    }
    val recent = data.creators.values.filter { !it.muted && it.opened > 0 }.sortedByDescending { it.opened }
    val muted = data.creators.values.filter { it.muted }.map { it.creator.id }.toSet()
    Screen("探す", action = {
        if (query.isNotBlank()) {
            ActionIcon(Icons.Rounded.Close, "検索結果を閉じる", { input = ""; query = ""; page = 0 })
        } else if (data.searches.isNotEmpty()) {
            SelectIcon(Icons.Rounded.History, "検索履歴", showHistory, { showHistory = !showHistory })
        }
    }) { modifier ->
        ScreenList(modifier, root = true, scrollbar = data.preferences.scrollbar, onScroll = onScroll) {
            item {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it; invalidLink = false },
                    label = { Text(if (method == "ID") "ID / URL" else "名前 / URL") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.extraLarge,
                    singleLine = true,
                    isError = invalidLink,
                    supportingText = if (invalidLink) ({ Text("FANBOX の URL または ID を確認してください。") }) else null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submit(input) }),
                    leadingIcon = {
                        ChoiceIcon(
                            Icons.Rounded.Tag, "検索方法",
                            mapOf("名前" to "名前", "ID" to "クリエイター ID"), method, { method = it },
                        )
                    },
                    trailingIcon = { ActionIcon(Icons.Rounded.Search, "検索", { submit(input) }) },
                )
            }
            if (query.isNotBlank()) {
                if (result.loading) item { Loading() }
                result.error?.let { item { Failure(it) { retry++ } } }
                val results = result.data?.items.orEmpty().filter { it.id !in muted }
                if (result.data != null && results.isEmpty()) item {
                    EmptyState(Icons.Rounded.Search, "クリエイターが見つかりませんでした", "別の名前やクリエイターIDで探せます。")
                }
                items(results, key = { "result-${it.id}" }) { result ->
                    CreatorCard(result, caption = "R18".takeIf { result.adult }, artworkSource = artworkSource,
                        modifier = Modifier.animateItem()) { openCreator(result.id) }
                }
                if (page > 0 || result.data?.nextPage != null) item {
                    PageControls(
                        previous = { page-- }, next = { result.data?.nextPage?.let { page = it } },
                        canGoPrevious = page > 0, canGoNext = result.data?.nextPage != null,
                        indicator = (page + 1).toString(),
                    )
                }
            } else {
                if (showHistory && data.searches.isNotEmpty()) {
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("検索履歴", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                            ActionIcon(Icons.Rounded.Delete, "検索履歴をすべて削除", { store.deleteSearch(data.accountId) })
                        }
                    }
                    items(data.searches, key = { "query-$it" }) { previous ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { input = previous; if (!previous.startsWith("@") && !previous.contains("://")) method = "名前"; submit(previous) }, modifier = Modifier.weight(1f)) {
                                Text(previous, modifier = Modifier.fillMaxWidth(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            ActionIcon(Icons.Rounded.Close, "「$previous」を検索履歴から削除", { store.deleteSearch(data.accountId, previous) })
                        }
                    }
                }
                if (data.preferences.recommendations && recent.isNotEmpty()) {
                    item { Text("最近見たクリエイター", style = MaterialTheme.typography.titleMedium) }
                    items(recent.take(4), key = { "recent-${it.creator.id}" }) { saved ->
                        RecentCreatorCard(saved.creator, artworkSource, modifier = Modifier.animateItem()) { openCreator(saved.creator.id) }
                    }
                }
                item { Text("おすすめ", style = MaterialTheme.typography.titleMedium) }
                if (recommended.loading) item { Loading() }
                recommended.error?.let { item { Failure(it) { retry++ } } }
                items(recommended.data.orEmpty().filter { it.id !in muted }, key = { "recommended-${it.id}" }) { recommendation ->
                    CreatorCard(recommendation, artworkSource = artworkSource,
                        modifier = Modifier.animateItem()) { openCreator(recommendation.id) }
                }
            }
        }
    }
}

@Composable
internal fun RecentCreatorCard(
    creator: Creator,
    artworkSource: AccountArtworkSource?,
    caption: String? = null,
    modifier: Modifier = Modifier,
    open: () -> Unit,
) {
    // Authenticated avatar references are transient, so saved histories may need to reload them.
    val display = if (creator.adult && creator.accountIcon == null && artworkSource != null) {
        val profile by loadData(artworkSource, creator.id) {
            artworkSource.accounts.creator(artworkSource.id, creator.id)
        }
        creator.copy(accountIcon = profile.data?.accountIcon)
    } else creator
    CreatorCard(display, caption, modifier, artworkSource, open)
}

@Composable
internal fun CreatorCard(creator: Creator, caption: String? = null, modifier: Modifier = Modifier, artworkSource: AccountArtworkSource? = null, open: () -> Unit) {
    Card(modifier = modifier.fillMaxWidth().pressableCard("クリエイターを開く", open), shape = MaterialTheme.shapes.extraLarge) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val icon = creator.accountIcon
            if (artworkSource != null && icon != null) {
                AccountArtwork(artworkSource, icon, Modifier.size(38.dp).clip(CircleShape), fallbackAvatar = true)
            } else Avatar(creator.icon)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(creator.name, style = MaterialTheme.typography.titleMedium)
                Text("@${creator.id}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!caption.isNullOrBlank()) Text(caption, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            DestinationChevron()
        }
    }
}
