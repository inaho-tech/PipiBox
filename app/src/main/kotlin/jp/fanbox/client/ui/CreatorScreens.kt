package jp.fanbox.client.ui

import jp.fanbox.api.creatorPlanUrl
import jp.fanbox.api.creatorPlansUrl
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.Person
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.runtime.remember
import androidx.compose.runtime.retain.retain
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.compose.material.icons.rounded.Refresh
import jp.fanbox.api.AccountFeed
import jp.fanbox.api.FanboxAccount
import jp.fanbox.api.FanboxProblem
import jp.fanbox.api.FANBOX_SUPPORTING_URL
import jp.fanbox.client.AccountState
import jp.fanbox.client.AccountStatus
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.EditCalendar
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import jp.fanbox.api.creatorUrl
import jp.fanbox.client.ClientStore
import jp.fanbox.client.LocalData

@Composable
internal fun CreatorsScreen(
    store: ClientStore,
    data: LocalData,
    account: AccountState,
    open: (String) -> Unit,
    login: () -> Unit,
    onScroll: (Boolean) -> Unit,
    initialFilter: String = "お気に入り",
    back: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var filter by rememberSaveable { mutableStateOf(initialFilter) }
    var sort by rememberSaveable { mutableStateOf("名前順") }
    var query by rememberSaveable { mutableStateOf("") }
    val supporting = filter == "支援中"
    val following = filter == "フォロー中"
    val revision by store.accounts.followRevision.collectAsStateWithLifecycle()
    val profile = account.current?.takeIf { it.id == data.accountId && account.status == AccountStatus.SignedIn }
    var supportRefresh by rememberSaveable { mutableIntStateOf(0) }
    val supportResult by loadData(supporting, profile?.id, profile?.showAdultContent, supportRefresh, retainOnBack = true) {
        if (supporting) profile?.let { store.accounts.supportedCreators(it.id) } else null
    }
    val followed by loadData(following, profile, revision, supportRefresh, retainOnBack = true) {
        if (following && profile != null) store.accounts.following(profile.id) else emptyList()
    }
    val support = supportResult
    val supportedCreators = support.data?.creators.orEmpty().filter {
        it.name?.contains(query, ignoreCase = true) == true || it.creatorId?.contains(query, ignoreCase = true) == true || query.isBlank()
    }
    val candidates = data.creators.values.filter {
        val matchesFilter = when (filter) {
            "お気に入り" -> it.favorite && !it.muted
            "最近閲覧" -> it.opened > 0 && !it.muted
            else -> it.muted
        }
        matchesFilter && (it.creator.name.contains(query, true) || it.creator.id.contains(query, true))
    }.sortedWith(compareByDescending<jp.fanbox.client.SavedCreator> { it.pinned }.thenComparator { a, b ->
        when (sort) {
            "追加順" -> b.added.compareTo(a.added)
            "閲覧順" -> b.opened.compareTo(a.opened)
            else -> a.creator.name.compareTo(b.creator.name, ignoreCase = true)
        }
    })
    Screen("クリエイター", back, action = {
        if (supporting || following) {
            if (profile != null) ActionIcon(Icons.Rounded.Refresh, "一覧を更新", { supportRefresh++ }, enabled = if (following) !followed.loading else !support.loading)
            ActionIcon(Icons.Rounded.OpenInNew, "公式の一覧", { context.openWeb(if (following) "https://www.fanbox.cc/creators/following" else FANBOX_SUPPORTING_URL) })
        } else ChoiceIcon(Icons.AutoMirrored.Rounded.Sort, "並べ替え",
            listOf("名前順", "追加順", "閲覧順").associateWith { it }, sort, { sort = it })

    }) { modifier ->
        ScreenList(modifier, root = back == null, scrollbar = data.preferences.scrollbar, onScroll = onScroll) {
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    mapOf("お気に入り" to Icons.Rounded.Favorite, "支援中" to Icons.Rounded.Star, "フォロー中" to Icons.Rounded.People,
                        "最近閲覧" to Icons.Rounded.History, "ミュート" to Icons.Rounded.Block)
                        .forEach { (label, icon) -> FilterChip(filter == label, { filter = label }, { ControlLabel(label) }, leadingIcon = { Icon(icon, null) }) }

                }
            }
            item {
                OutlinedTextField(
                    query, { query = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                    shape = MaterialTheme.shapes.extraLarge, label = { Text("一覧内検索") },
                )
            }

            if (following) {
                when {
                    account.busy -> item { Loading() }
                    profile == null -> item { Notice("フォロー中の一覧を見るにはログインしてください。") {
                        Button(onClick = login) { Text("FANBOXにログイン") }
                    } }
                    followed.loading -> item { Loading() }
                    followed.error != null -> item { Failure(followed.error ?: "") { supportRefresh++ } }
                    else -> {
                        val matches = followed.data.orEmpty().filter {
                            it.name.contains(query, ignoreCase = true) || it.id.contains(query, ignoreCase = true)
                        }
                        if (matches.isEmpty()) item {
                            CreatorListEmpty(Icons.Rounded.People, "フォロー中のクリエイターはいません", query) { query = "" }
                        }
                        items(matches, key = { it.id }) { entry ->
                            CreatorCard(entry, modifier = Modifier.animateItem()) { open(entry.id) }
                        }
                    }
                }
            } else if (supporting) {
                when {
                    account.busy -> item { Loading() }
                    account.status == AccountStatus.Unverified -> item {
                        Failure(account.error ?: "ログイン状態を確認できませんでした。") { store.accounts.recheck(force = true) }
                    }
                    profile == null -> item {
                        Notice("支援しているアカウントでログインしてください。") {
                            Button(onClick = login) { Text("FANBOX にログイン") }
                        }
                    }
                    support.loading -> item { Loading() }
                    support.error != null -> item { Failure(support.error) { supportRefresh++ } }
                    else -> {
                        if (supportedCreators.isEmpty() && (query.isNotBlank() || support.data?.unavailablePlans == 0)) item {
                            CreatorListEmpty(Icons.Rounded.Star, "支援中のクリエイターはいません", query) { query = "" }
                        }
                        items(supportedCreators, key = { it.key }) { creator ->
                            SupportingCreatorCard(creator, AccountArtworkSource(store.accounts, profile.id), Modifier.animateItem()) {
                                val id = creator.creatorId
                                if (id != null && creator.canOpenInApp) open(id)
                                else context.openWeb(creator.officialUrl)
                            }
                        }
                        support.data?.unavailablePlans?.takeIf { it > 0 }?.let { count ->
                            item { Notice("表示できないプランが $count 件あります。") }
                        }
                    }
                }
            } else {
                if (candidates.isEmpty()) item {
                    val (icon, title) = when (filter) {
                        "お気に入り" -> Icons.Rounded.Favorite to "お気に入りのクリエイターはいません"
                        "最近閲覧" -> Icons.Rounded.History to "最近見たクリエイターはいません"
                        else -> Icons.Rounded.Block to "ミュート中のクリエイターはいません"
                    }
                    CreatorListEmpty(icon, title, query) { query = "" }
                }
                items(candidates, key = { it.creator.id }) { entry ->
                    val caption = listOfNotNull("ピン留め".takeIf { entry.pinned }, entry.note.takeIf(String::isNotBlank)).joinToString(" · ")
                    if (filter == "最近閲覧") {
                        val artworkSource = profile?.let { AccountArtworkSource(store.accounts, it.id) }
                        RecentCreatorCard(entry.creator, artworkSource, caption, Modifier.animateItem()) { open(entry.creator.id) }
                    } else {
                        CreatorCard(entry.creator, caption, Modifier.animateItem()) { open(entry.creator.id) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CreatorListEmpty(icon: ImageVector, title: String, query: String, clear: () -> Unit) {
    if (query.isBlank()) EmptyState(icon, title)
    else EmptyState(Icons.Rounded.Search, "条件に合うクリエイターはいません") {
        EmptyStateAction("検索条件をクリア", clear)
    }
}

@Composable
internal fun CreatorScreen(
    id: String,
    store: ClientStore,
    data: LocalData,
    account: AccountState,
    back: () -> Unit,
    openPost: (String, String?) -> Unit,
    openOfficial: (String, String) -> Unit,
    showPlans: Boolean = false,
) {
    val context = LocalContext.current
    var retry by rememberSaveable { mutableIntStateOf(0) }
    var tab by rememberSaveable { mutableStateOf(if (showPlans) "プラン" else "投稿") }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var filter by rememberSaveable { mutableStateOf("すべて") }
    var oldest by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var month by rememberSaveable { mutableStateOf("") }
    var note: String? by rememberSaveable { mutableStateOf(null) }
    var confirmMute by rememberSaveable(id) { mutableStateOf(false) }
    val profile = account.current?.takeIf { it.id == data.accountId && account.status == AccountStatus.SignedIn }
    val creator by loadData(id, retry, profile, retainOnBack = true) {
        creatorRequest(profile, { store.repository.creator(id) }) { store.accounts.creator(it, id) }
    }
    var followedModel by retain(creator.data, profile) { mutableStateOf<jp.fanbox.api.Creator?>(null) }
    var followBusy by remember(id, profile) { mutableStateOf(false) }
    var followError by remember(id, profile) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val model = followedModel ?: creator.data
    val pages by loadData(id, retry, tab == "投稿", model?.id, profile, retainOnBack = true) {
        if (tab == "投稿" && model != null) {
            creatorRequest(profile, { store.repository.creatorPages(id, refresh = retry > 0) }) {
                store.accounts.creatorPages(it, id)
            }
        } else emptyList()
    }
    val available = pages.data.orEmpty().let { list -> if (oldest) list.reversed() else list }
    val requestedPage = available.getOrNull(index)
    val page by loadData(requestedPage, retry, profile, retainOnBack = true) {
        requestedPage?.let { requested ->
            creatorRequest(profile, {
                AccountFeed(store.repository.posts(requested, refresh = retry > 0), 0, emptyMap())
            }) { store.accounts.creatorPosts(it, requested) }
        }
    }
    val plans by loadData(id, retry, tab == "プラン", model?.id, profile, retainOnBack = true) {
        if (tab == "プラン" && model != null) {
            creatorRequest(profile, { store.repository.plans(id) }) { store.accounts.plans(it, id) }
        } else emptyList()
    }
    val saved = data.creators[id]
    val artwork = page.data?.images.orEmpty()
    val posts = page.data?.posts.orEmpty().let { if (oldest) it.reversed() else it }.filter {
        (month.isBlank() || it.published?.startsWith(month.trim()) == true) &&
            (it.title.contains(query, true) || it.excerpt?.contains(query, true) == true) &&
            when (filter) {
                "公開・閲覧可" -> it.canRead || (profile != null && !it.restricted)
                "未読" -> data.posts[it.id]?.read != true
                else -> true
            }
    }
    LaunchedEffect(model?.id) { model?.let { store.visit(it, data.accountId) } }

    Screen(model?.name ?: "@$id", back, action = {

        ActionIcon(Icons.Rounded.OpenInNew, "公式サイトで開く", { context.openWeb(creatorUrl(id)) })
    }) { modifier ->
        ScreenList(modifier, scrollbar = data.preferences.scrollbar) {
            if (creator.loading) item { Loading() }
            creator.error?.let { item { Failure(it) { retry++ } } }
            if (model != null) {
                item {
                    model.cover?.let {
                        AsyncImage(
                            model = it, contentDescription = "プロフィールのカバー画像",
                            modifier = Modifier.fillMaxWidth().aspectRatio(2.6f).clip(MaterialTheme.shapes.extraLarge),
                            contentScale = ContentScale.Crop,
                        )
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        val avatar = model.accountIcon
                        val avatarSize = Modifier.size(60.dp)
                        when {
                            avatar?.isPublic == true -> Avatar(avatar.url, avatarSize)
                            avatar != null && profile != null -> AccountArtwork(
                                AccountArtworkSource(store.accounts, profile.id), avatar,
                                avatarSize.clip(CircleShape), fallbackAvatar = true,
                            )
                            else -> Avatar(model.icon, avatarSize)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(model.name, style = MaterialTheme.typography.titleLarge)
                            Text("@$id", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (profile != null && model.userId != null && model.userId != profile.id && model.followed != null) {
                            val followed = model.followed == true
                            FilledTonalButton(enabled = !followBusy, onClick = {
                                followBusy = true
                                followError = null
                                scope.launch {
                                    try {
                                        followedModel = store.accounts.follow(profile.id, model, !followed)
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (error: Exception) {
                                        followError = error.userMessage()
                                    } finally {
                                        followBusy = false
                                    }
                                }
                            }) {
                                ReactionIcon(if (followed) Icons.Rounded.Check else Icons.Rounded.PersonAdd, null, followed)
                                Text(if (followed) "フォロー中" else "フォロー", Modifier.padding(start = 6.dp))
                            }
                        }
                    }
                }
                followError?.let { error -> item { Text(error, color = MaterialTheme.colorScheme.error) } }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SelectIcon(Icons.Rounded.Favorite, "アプリのお気に入り", saved?.favorite == true,
                            { store.creator(model, data.accountId) { it.copy(favorite = !it.favorite) } })
                        ActionIcon(Icons.Rounded.Star, "支援する", { openOfficial(creatorPlansUrl(id), "支援プラン") })
                        SelectIcon(Icons.Rounded.Block, "ミュート", saved?.muted == true,
                            {
                                if (saved?.muted == true) store.creator(model, data.accountId) { it.copy(muted = false) }
                                else confirmMute = true
                            })
                        ActionIcon(Icons.Rounded.EditCalendar, "個人メモ", { note = saved?.note.orEmpty() })
                    }
                }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        mapOf("投稿" to Icons.AutoMirrored.Rounded.List, "プラン" to Icons.Rounded.Bookmark, "プロフィール" to Icons.Rounded.Info)
                            .forEach { (label, icon) -> FilterChip(tab == label, { tab = label }, { ControlLabel(label) }, leadingIcon = { Icon(icon, null) }) }
                    }
                }
                when (tab) {
                    "プロフィール" -> {
                        model.description?.takeIf(String::isNotBlank)?.let { item { LinkedText(it) } }
                        items(model.links.distinct(), key = { it }) { link -> LinkedText(link) }
                    }
                    "プラン" -> {
                        if (plans.loading) item { Loading() }
                        plans.error?.let { item { Failure(it) { retry++ } } }
                        if (plans.data?.isEmpty() == true) item { EmptyState(Icons.Rounded.Star, "表示できるプランはありません") }
                        items(plans.data.orEmpty()) { plan ->
                            Notice(plan.title, "月額 ¥${plan.fee}") {
                                val cover = Modifier.fillMaxWidth().aspectRatio(2.6f).clip(MaterialTheme.shapes.large)
                                val accountCover = plan.accountCover
                                if (accountCover != null && profile != null) {
                                    AccountArtwork(AccountArtworkSource(store.accounts, profile.id), accountCover, cover, "プラン画像")
                                } else plan.cover?.let {
                                    AsyncImage(model = it, contentDescription = "プラン画像", modifier = cover, contentScale = ContentScale.Crop)
                                }
                                plan.description?.let { LinkedText(it) }
                                plan.id?.let { creatorPlanUrl(id, it) }?.let { destination ->
                                    FilledTonalButton(onClick = { openOfficial(destination, "支援のお支払い") }) {
                                        Icon(Icons.Rounded.Star, null)
                                        Text("支援する", Modifier.padding(start = 8.dp))
                                    }
                                }
                            }
                        }
                        item { Button(onClick = { openOfficial(creatorPlansUrl(id), "支援プラン") }) { Text("公式FANBOXでプランを管理") } }
                    }
                    else -> {
                        item(key = "post-filters") {
                            val changes = listOf(filter != "すべて", oldest, query.isNotBlank(), month.isNotBlank()).count { it }
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(onClick = { showFilters = !showFilters }) {
                                    Icon(Icons.Rounded.Tune, null)
                                    Text(
                                        if (showFilters) "フィルターを閉じる" else if (changes > 0) "フィルター（$changes）" else "フィルター・並べ替え",
                                        Modifier.padding(start = 8.dp),
                                    )
                                }
                                AnimatedVisibility(showFilters, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            listOf("すべて", "公開・閲覧可", "未読").forEach { option ->
                                                FilterChip(filter == option, { filter = option }, { ControlLabel(option) })
                                            }
                                            FilterChip(oldest, { oldest = !oldest; index = 0 }, { ControlLabel(if (oldest) "古い順" else "新着順") },
                                                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Sort, null) })
                                        }
                                        OutlinedTextField(query, { query = it }, label = { Text("ページ内検索") },
                                            singleLine = true, modifier = Modifier.fillMaxWidth())
                                        ChoiceIcon(Icons.Rounded.CalendarMonth, "投稿月", mapOf("" to "すべての月") +
                                            available.mapNotNull { it.month }.distinct().associateWith { it }, month) { selection ->
                                            month = selection
                                            index = available.indexOfFirst { it.month == selection }.coerceAtLeast(0)
                                        }
                                        if (changes > 0) TextButton(onClick = {
                                            filter = "すべて"; oldest = false; query = ""; month = ""; index = 0
                                        }) { Text("フィルターをリセット") }
                                    }
                                }
                            }
                        }
                        if (pages.loading || page.loading) item { Loading() }
                        (pages.error ?: page.error)?.let { item { Failure(it) { retry++ } } }
                        if (!pages.loading && !page.loading && pages.error == null && page.error == null && posts.isEmpty()) {
                            item {
                                if (filter == "すべて" && query.isBlank()) EmptyState(Icons.Rounded.Inbox, "このページに投稿はありません")
                                else EmptyState(Icons.Rounded.Tune, "条件に合う投稿はありません") {
                                    EmptyStateAction("絞り込みを解除") {
                                        filter = "すべて"
                                        query = ""
                                    }
                                }
                            }
                        }
                        items(posts.distinctBy { it.id }, key = { it.id }) { post ->
                            PostCard(post, data.posts[post.id], data.preferences.cardStyle,
                                open = { openPost(post.id, id) },
                                toggleLater = { store.toggleLater(post, data.accountId) },
                                artworkSource = profile?.let { AccountArtworkSource(store.accounts, it.id) },
                                artwork = artwork[post.id],
                                modifier = Modifier.animateItem(),
                                linkCreator = false,
                            )
                        }
                        if (available.size > 1) item {
                            PageControls(
                                previous = { index-- }, next = { index++ },
                                canGoPrevious = index > 0, canGoNext = index < available.lastIndex,
                                indicator = "${index + 1} / ${available.size}",
                            )
                        }
                    }
                }
            }
        }
    }
    if (confirmMute && model != null) {
        ConfirmWarning(
            title = "「${model.name}」をミュートしますか？",
            message = "検索結果、おすすめ、クリエイターのお気に入り一覧から非表示にします。",
            confirmLabel = "ミュート",
            dismiss = { confirmMute = false },
            confirm = {
                store.creator(model, data.accountId) { it.copy(muted = true) }
                confirmMute = false
            },
        )
    }
    note?.let { draft ->
        AlertDialog(onDismissRequest = { note = null }, title = { Text("個人メモ") },
            text = { OutlinedTextField(draft, { note = it.take(1_000) }, label = { Text("メモ") }) },
            confirmButton = { TextButton(onClick = {
                if (model != null) store.creator(model, data.accountId) { it.copy(note = draft.trim()) }
                note = null
            }) { Text("保存") } },
            dismissButton = { TextButton(onClick = { note = null }) { Text("キャンセル") } })
    }
}


private suspend fun <T> creatorRequest(profile: FanboxAccount?, public: suspend () -> T, authenticated: suspend (String) -> T): T {
    if (profile == null) return public()
    return try {
        authenticated(profile.id)
    } catch (failure: FanboxProblem) {
        try {
            public()
        } catch (_: FanboxProblem) {
            throw failure
        }
    }
}
