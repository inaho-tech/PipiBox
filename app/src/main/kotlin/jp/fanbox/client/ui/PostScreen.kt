package jp.fanbox.client.ui

import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import jp.fanbox.client.applyFocusMode

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.rounded.Download
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material.icons.rounded.FavoriteBorder
import kotlinx.coroutines.CancellationException
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import jp.fanbox.api.FanboxProblem
import jp.fanbox.api.FanboxTarget
import jp.fanbox.api.fanboxImage
import jp.fanbox.client.AccountState
import jp.fanbox.client.AccountStatus
import androidx.compose.material.icons.automirrored.rounded.ArrowBackIos
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.retain.retain
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.panpf.zoomimage.CoilZoomAsyncImage
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import jp.fanbox.api.Block
import jp.fanbox.api.postUrl
import jp.fanbox.client.ClientStore
import jp.fanbox.client.LocalData
import jp.fanbox.client.ReadingPosition
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun PostScreen(
    id: String,
    creatorId: String?,
    store: ClientStore,
    data: LocalData,
    account: AccountState,
    back: () -> Unit,
    openCreator: (String) -> Unit,
    openPost: (String, String?) -> Unit,
    login: () -> Unit,
    openOfficial: (String, String) -> Unit,
    openCreatorPlans: (String) -> Unit,
    viewImages: (List<String>, Int) -> Unit,
) {
    val context = LocalContext.current
    val online = LocalOnline.current
    var retry by rememberSaveable { mutableIntStateOf(0) }
    val profile = account.current?.takeIf { it.id == data.accountId && account.status == AccountStatus.SignedIn }
    val loaded by loadData(id, retry, profile, account.status, retainOnBack = true) {
        if (profile == null) {
            val public = store.repository.post(id)
            if (!public.readable && data.accountId != null) {
                throw FanboxProblem(account.error ?: if (account.status == AccountStatus.Expired) {
                    "FANBOXのセッションを確認できません。再ログインするか、ログイン状態を再確認してください。"
                } else {
                    "支援者向け投稿を読むには、ログイン状態の確認が必要です。"
                })
            }
            public
        } else try {
            store.accounts.post(profile.id, id)
        } catch (accountFailure: FanboxProblem) {
            val public = try { store.repository.post(id) } catch (_: FanboxProblem) { throw accountFailure }
            if (public.readable) public else throw accountFailure
        }
    }
    val detail = loaded.data
    var acceptedLike by retain(id, profile?.id) { mutableStateOf(false) }
    var updatedLikes by retain(id, profile?.id) { mutableStateOf<Int?>(null) }
    var likeBusy by remember(id, profile) { mutableStateOf(false) }
    var likeError by remember(id, profile) { mutableStateOf<String?>(null) }
    var commentsOpen by remember(id, profile) { mutableStateOf(false) }
    val post = detail?.post?.let { if (updatedLikes != null) it.copy(likes = updatedLikes) else it }
    val readable = detail?.readable == true
    val artworkSource = profile?.takeIf { detail?.accountMedia == true }?.let { AccountArtworkSource(store.accounts, it.id) }
    val saved = data.posts[id]
    val official = post?.url ?: creatorId?.let { postUrl(it, id) } ?: "https://www.fanbox.cc/posts/$id"
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var restored by rememberSaveable(id) { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var chooseCollections by rememberSaveable { mutableStateOf(false) }
    var reader by rememberSaveable { mutableStateOf(false) }
    var autoScroll by remember { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf("") }
    val blocks = detail?.content.orEmpty()
    val matches = remember(blocks, search) { findReaderMatches(blocks, search.trim()) }
    var selectedMatch by remember(search, blocks) { mutableIntStateOf(-1) }
    var matchLayout by remember(search, blocks) { mutableStateOf<Pair<Int, TextLayoutResult>?>(null) }
    var readerToolbarHeight by remember { mutableIntStateOf(0) }
    var jumpJob by remember { mutableStateOf<Job?>(null) }
    val highlighted = matches.getOrNull(selectedMatch)

    fun moveToMatch(step: Int) {
        if (matches.isEmpty()) return
        autoScroll = false
        selectedMatch = if (selectedMatch == -1) {
            if (step > 0) 0 else matches.lastIndex
        } else (selectedMatch + step).mod(matches.size)
        val match = matches[selectedMatch]
        jumpJob?.cancel()
        jumpJob = scope.launch {
            val item = match.blockIndex + 2
            if (matchLayout?.first != match.blockIndex) list.animateScrollToItem(item, -readerToolbarHeight)
            val layout = withTimeoutOrNull(500) {
                snapshotFlow { matchLayout?.takeIf { it.first == match.blockIndex }?.second }.filterNotNull().first()
            }
            val line = layout?.getLineForOffset(match.range.first)
            val offset = if (line == null) 0 else layout.getLineTop(line).toInt()
            list.animateScrollToItem(item, offset - readerToolbarHeight)
        }
    }
    val pictures = remember(blocks, artworkSource, post?.adult) {
        blocks.filterIsInstance<Block.Image>().map { block ->
            if (artworkSource == null || fanboxImage(block.original, adult = post?.adult == true, accountOnly = true) != null) {
                block.original
            } else block.thumbnail
        }
    }
    var privatePicture by remember(id, artworkSource) { mutableStateOf<Int?>(null) }
    val export = rememberPostExport(store, detail?.takeIf { readable }, profile?.id)
    val liked = detail?.liked == true || acceptedLike
    val openLink = rememberOpenContentLink()

    fun like() {
        if (profile == null) {
            login()
            return
        }
        if (likeBusy || liked) return
        likeBusy = true
        likeError = null
        scope.launch {
            try {
                updatedLikes = store.accounts.like(profile.id, id)
                acceptedLike = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                likeError = error.userMessage(online)
            } finally {
                likeBusy = false
            }
        }
    }

    LaunchedEffect(post?.id, readable) {
        if (post != null && readable && !restored) {
            store.visit(post, data.accountId, readable)
            saved?.position?.let { list.scrollToItem(it.index.coerceIn(0, blocks.size + 1), it.offset) }
            restored = true
        }
    }
    LaunchedEffect(post?.id, restored, readable, data.preferences.history) {
        if (post == null || !readable || !restored || !data.preferences.history) return@LaunchedEffect
        snapshotFlow { Triple(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, list.isScrollInProgress) }
            .collect { (index, offset, scrolling) ->
                if (!scrolling) store.post(post, data.accountId, readable) { it.copy(position = ReadingPosition(index, offset)) }
            }
    }
    LaunchedEffect(autoScroll, reader) {
        if (!reader) jumpJob?.cancel()
        while (autoScroll && reader && list.canScrollForward) {
            list.scrollBy(1.4f)
            delay(22)
        }
        if (autoScroll) autoScroll = false
    }

    Screen(if (reader) "読書モード" else "", back, action = {
        if (readable) SelectIcon(Icons.AutoMirrored.Rounded.MenuBook, "読書モード", reader, {
            reader = !reader
            autoScroll = false
        })
        if (readable) ActionIcon(Icons.Rounded.Download, "投稿をファイルに保存", export.open, enabled = export.enabled)
        Box {
            ActionIcon(Icons.Rounded.MoreVert, "その他の投稿操作", { more = true })
            DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                DropdownMenuItem(leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) }, text = { ControlLabel("URL をコピー") }, onClick = {
                    more = false
                    context.getSystemService(ClipboardManager::class.java)
                        ?.setPrimaryClip(ClipData.newPlainText("FANBOX URL", official))
                })
                DropdownMenuItem(leadingIcon = { Icon(Icons.Rounded.OpenInNew, null) }, text = { ControlLabel("アプリ内ブラウザで開く") }, onClick = { more = false; openOfficial(official, "FANBOX") })
                DropdownMenuItem(leadingIcon = { Icon(Icons.Rounded.Share, null) }, text = { ControlLabel("投稿を共有") }, onClick = { more = false; context.share(official) })
                if (post != null && readable) {

                    DropdownMenuItem(leadingIcon = { Icon(if (saved?.read == true) Icons.Rounded.Visibility else Icons.Rounded.Check, null) }, text = { ControlLabel(if (saved?.read == true) "未読にする" else "既読にする") },
                        onClick = { more = false; store.post(post, data.accountId, readable) { it.copy(read = !it.read) } })
                    DropdownMenuItem(leadingIcon = { Icon(Icons.Rounded.Folder, null) }, text = { ControlLabel("コレクションに分類") }, onClick = { more = false; chooseCollections = true })
                }
            }
        }
    }) { modifier ->
        ScreenList(modifier, state = list, scrollbar = data.preferences.scrollbar) {
            if (loaded.loading) item { Loading() }
            loaded.error?.let { error ->
                item { Failure(error) { retry++ } }
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (data.accountId != null && profile == null && !account.busy) {
                            TextButton(onClick = { store.accounts.recheck(force = true); retry++ }) { Text("ログイン状態を再確認") }
                        }
                        if (account.status == AccountStatus.Expired) TextButton(onClick = login) { Text("再ログイン") }
                        ActionIcon(Icons.Rounded.OpenInNew, "アプリ内ブラウザで開く", { openOfficial(official, "FANBOX") })
                    }
                }
            }
            if (post != null) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(post.title, style = MaterialTheme.typography.headlineMedium)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CreatorDestination(post.creatorName ?: "@${post.creatorId}", Modifier.weight(1f),
                                onClick = { openCreator(post.creatorId) }) { Avatar(post.creatorIcon) }
                            AnimatedContent(liked, transitionSpec = { (scaleIn(initialScale = 0.86f) + fadeIn()) togetherWith fadeOut() },
                                label = "いいねの状態") { selected ->
                                if (selected) LikedIndicator()
                                else SelectIcon(Icons.Rounded.FavoriteBorder, "FANBOXでいいね", false, ::like,
                                    enabled = !likeBusy, likeColors = true)
                            }
                            if (readable) {
                                val later = saved?.later == true
                                SelectIcon(if (later) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder, "あとで読む", later, {
                                    store.toggleLater(post, data.accountId)
                                })
                                ActionIcon(Icons.AutoMirrored.Rounded.Comment, "コメントを開く", {
                                    if (profile == null) login() else commentsOpen = true
                                })
                            }
                        }
                        likeError?.let { error ->
                            Text(error, color = MaterialTheme.colorScheme.error)
                            TextButton(onClick = { openOfficial(official, "FANBOXでいいね") }) { Text("公式ページでいいね") }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            post.published?.take(10)?.let { IconValue(Icons.Rounded.CalendarMonth, "公開日", it) }
                            post.updated?.take(10)?.takeIf { it != post.published?.take(10) }?.let {
                                IconValue(Icons.Rounded.Refresh, "更新日", it)
                            }
                        }
                        PostSignals(post, read = saved?.read != false)
                        if (!readable) post.excerpt?.takeIf(String::isNotBlank)?.let { LinkedText(it) }
                        if (post.tags.isNotEmpty()) Text(
                            post.tags.joinToString("  ") { "#$it" },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (!readable) item {
                    val preview = detail?.previewArtwork
                    if (preview != null && profile != null) {
                        AccountArtwork(
                            AccountArtworkSource(store.accounts, profile.id), preview,
                            Modifier.fillMaxWidth().aspectRatio(1.9f).clip(MaterialTheme.shapes.large),
                            "支援者限定投稿のプレビュー",
                        )
                    }
                    val supportFee = post.fee?.takeIf { post.restricted && it > 0 }
                    if (supportFee != null) {
                        Notice("支援者限定の投稿", "月額 ¥$supportFee から") {
                            TextButton(onClick = { openCreatorPlans(post.creatorId) }) {
                                Text("支援プランを見る")
                            }
                        }
                    } else Notice("公式FANBOXで閲覧") {
                        TextButton(onClick = { openOfficial(official, "FANBOX") }) { Text("投稿を開く") }
                    }
                }
                stickyHeader(key = "reader-tools") {
                    AnimatedVisibility(reader && readable, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                        Surface(modifier = Modifier.fillMaxWidth().onSizeChanged { readerToolbarHeight = it.height }) {
                            Column(Modifier.padding(vertical = 4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = search, onValueChange = { jumpJob?.cancel(); search = it },
                                        modifier = Modifier.weight(1f), singleLine = true, label = { Text("本文内検索") },
                                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                                    )
                                    SelectIcon(Icons.Rounded.PlayArrow, if (autoScroll) "自動スクロールを停止" else "自動スクロール",
                                        autoScroll, { autoScroll = !autoScroll })
                                }
                                if (search.isNotBlank()) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            when {
                                                matches.isEmpty() -> "一致なし"
                                                selectedMatch < 0 -> "${matches.size} 件"
                                                else -> "${selectedMatch + 1} / ${matches.size} 件"
                                            },
                                            Modifier.weight(1f).padding(start = 8.dp),
                                            style = MaterialTheme.typography.labelLarge.tabularNumbers,
                                        )
                                        ActionIcon(Icons.AutoMirrored.Rounded.ArrowBackIos, "前の一致箇所", { moveToMatch(-1) }, enabled = matches.isNotEmpty())
                                        ActionIcon(Icons.AutoMirrored.Rounded.ArrowForwardIos, "次の一致箇所", { moveToMatch(1) }, enabled = matches.isNotEmpty())
                                    }
                                }
                            }
                        }
                    }
                }
                itemsIndexed(blocks) { index, block ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                        when (block) {
                            is Block.Text -> {
                                val style = if (block.heading) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge
                                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                    LinkedText(
                                        block.value, links = block.links,
                                        selectedMatch = highlighted?.takeIf { reader && it.blockIndex == index }?.range,
                                        onTextLayout = if (highlighted?.blockIndex == index) ({ matchLayout = index to it }) else null,
                                        modifier = Modifier.padding(horizontal = if (reader) (data.preferences.readingMargin - 16).coerceAtLeast(0).dp else 0.dp),
                                        style = if (reader && !block.heading) style.copy(
                                            fontSize = data.preferences.readingSize.sp, lineHeight = data.preferences.readingLine.sp,
                                        ) else style,
                                    )
                                    block.links.mapNotNull { link ->
                                        val target = FanboxTarget.parse(link.url) as? FanboxTarget.Post
                                        target?.takeUnless { it.id == id }?.let { link.url to it }
                                    }.distinctBy { it.second.id }.forEach { (url, target) ->
                                        LinkedPostCard(url, target, embedded = null, profile, store)
                                    }
                                }
                            }
                            is Block.Image -> {
                                val imageModifier = Modifier.fillMaxWidth()
                                    .aspectRatio(block.aspectRatio?.coerceIn(0.35f, 3f) ?: 1.5f)
                                    .clip(MaterialTheme.shapes.large)
                                    .clickable {
                                        val imageIndex = blocks.take(index).count { it is Block.Image }
                                        if (artworkSource == null) viewImages(pictures, imageIndex)
                                        else privatePicture = imageIndex
                                    }
                                if (artworkSource == null) {
                                    AsyncImage(
                                        model = block.thumbnail, contentDescription = "添付画像を全画面で開く",
                                        modifier = imageModifier, contentScale = ContentScale.Fit,
                                    )
                                } else {
                                    val image = fanboxImage(block.thumbnail, adult = post.adult, accountOnly = true)
                                        ?: fanboxImage(block.original, adult = post.adult, accountOnly = true)
                                    if (image != null) AccountArtwork(
                                        artworkSource, image, imageModifier, "添付画像を全画面で開く", ContentScale.Fit,
                                    ) else TextButton(onClick = { context.openWeb(official) }) { Text("公式サイトで画像を開く") }
                                }
                            }
                            is Block.Link -> {
                                val target = FanboxTarget.parse(block.url) as? FanboxTarget.Post
                                if (target != null && target.id != id) LinkedPostCard(block.url, target, block.embeddedPost, profile, store)
                                else ExternalLinkCard(block, store, openLink)
                            }
                            Block.External -> TextButton(onClick = { context.openWeb(official) }) { Text("埋め込み・添付を公式ページで確認") }
                        }
                    }
                }
                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        detail.previous?.let { ActionIcon(Icons.AutoMirrored.Rounded.ArrowBackIos, "前の投稿", { openPost(it, post.creatorId) }) }
                        ActionIcon(Icons.Rounded.OpenInNew, "公式ページを開く", { context.openWeb(official) })
                        if (reader) ActionIcon(Icons.Rounded.ArrowUpward, "読書ツールへ戻る", { scope.launch { list.animateScrollToItem(0) } })
                        detail.next?.let { ActionIcon(Icons.AutoMirrored.Rounded.ArrowForwardIos, "次の投稿", { openPost(it, post.creatorId) }) }
                    }
                }
            }
        }
    }
    if (artworkSource != null && readable && pictures.isNotEmpty()) {
        privatePicture?.let { index ->
            Dialog(
                onDismissRequest = { privatePicture = null },
                properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
            ) {
                val window = (LocalView.current.parent as? DialogWindowProvider)?.window
                LaunchedEffect(window, data.preferences.focusMode) { window?.applyFocusMode(data.preferences.focusMode) }
                ImageViewer(pictures, index, { privatePicture = null }, artworkSource, adult = post?.adult == true)
            }
        }
    }
    if (commentsOpen && profile != null && readable) PostComments(store.accounts, profile.id, id) { commentsOpen = false }
    if (chooseCollections && post != null && readable) {
        AlertDialog(
            onDismissRequest = { chooseCollections = false },
            title = { Text("コレクションに分類") },
            text = {
                Column {
                    if (data.collections.isEmpty()) Text("ライブラリからコレクションを作成してください。")
                    data.collections.forEach { name ->
                        val checked = name in saved?.collections.orEmpty()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked, onCheckedChange = {
                                store.post(post, data.accountId) { row -> row.copy(collections = if (checked) row.collections - name else row.collections + name) }
                            })
                            Text(name)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { chooseCollections = false }) { Text("完了") } },
        )
    }
}

private data class ReaderMatch(val blockIndex: Int, val range: IntRange)

private fun findReaderMatches(blocks: List<Block>, query: String): List<ReaderMatch> = buildList {
    if (query.isEmpty()) return@buildList
    blocks.forEachIndexed { index, block ->
        if (block is Block.Text) {
            var offset = block.value.indexOf(query, ignoreCase = true)
            while (offset >= 0) {
                add(ReaderMatch(index, offset until offset + query.length))
                offset = block.value.indexOf(query, startIndex = offset + query.length, ignoreCase = true)
            }
        }
    }
}

@Composable
private fun LikedIndicator() {
    Box(Modifier.size(48.dp).semantics {
        contentDescription = "いいね済み、取り消し不可"
        disabled()
    }, contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Favorite, null, tint = MaterialTheme.colorScheme.primary)
        Icon(Icons.Rounded.Lock, null, Modifier.align(Alignment.Center).padding(start = 18.dp, top = 14.dp)
            .size(14.dp).background(MaterialTheme.colorScheme.surface, CircleShape),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun ImageViewer(
    images: List<String>,
    initial: Int,
    back: () -> Unit,
    artworkSource: AccountArtworkSource? = null,
    adult: Boolean = false,
) {
    if (images.isEmpty()) return
    val pager = rememberPagerState(initialPage = initial.coerceIn(images.indices)) { images.size }
    val scope = rememberCoroutineScope()
    Box(modifier = Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
        HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = if (images.size > 1) 1 else 0) { page ->
            CoilZoomAsyncImage(
                model = if (artworkSource == null) imageModel(images[page]) else {
                    accountArtworkModel(artworkSource, fanboxImage(images[page], adult, accountOnly = true))
                },
                contentDescription = "画像 ${page + 1} / ${images.size}",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        }
        IconButton(onClick = back, modifier = Modifier.align(Alignment.TopStart)) {
            Icon(Icons.Rounded.Close, contentDescription = "閉じる", tint = Color.White)
        }
        if (images.size > 1) {
            Row(modifier = Modifier.align(Alignment.BottomCenter), verticalAlignment = Alignment.CenterVertically) {
                IconHint("前の画像") {
                    IconButton(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }, enabled = pager.currentPage > 0) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBackIos, contentDescription = "前の画像",
                            tint = Color.White.copy(alpha = if (pager.currentPage > 0) 1f else 0.38f))
                    }
                }
                Text("${pager.currentPage + 1} / ${images.size}", color = Color.White, style = MaterialTheme.typography.labelLarge.tabularNumbers)
                IconHint("次の画像") {
                    IconButton(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }, enabled = pager.currentPage < images.lastIndex) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowForwardIos, contentDescription = "次の画像",
                            tint = Color.White.copy(alpha = if (pager.currentPage < images.lastIndex) 1f else 0.38f))
                    }
                }
            }
        }
    }
}

