package jp.fanbox.client.ui

import android.content.ContextWrapper
import jp.fanbox.client.MainActivity
import jp.fanbox.client.connectionMessage
import androidx.compose.material3.Surface
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.setValue
import jp.fanbox.api.webUrl
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import jp.fanbox.api.AccountPostImages
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.ui.text.font.FontWeight
import com.mrl.pixiv.common.compose.theme.tabularNumbers
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.retain.retain
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mrl.pixiv.common.compose.ui.VerticalScrollbar
import jp.fanbox.api.FanboxProblem
import jp.fanbox.api.FanboxTarget
import jp.fanbox.api.Post
import jp.fanbox.client.SavedPost
import jp.fanbox.client.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect

internal data class Load<T>(val data: T? = null, val loading: Boolean = true, val error: String? = null)

@Composable
internal fun PipiBoxIcon(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(R.drawable.pipibox_mark),
        contentDescription = null,
        modifier = modifier.clip(MaterialTheme.shapes.large).background(colorResource(R.color.pipibox_ink)),
    )
}

@Composable
internal fun <T> loadData(vararg keys: Any?, retainOnBack: Boolean = false, fetch: suspend () -> T): State<Load<T>> {
    val result = if (retainOnBack) retain(*keys) { mutableStateOf(Load<T>()) }
    else remember(*keys) { mutableStateOf(Load<T>()) }
    val online = LocalOnline.current
    LaunchedEffect(result, online) {
        if (!result.value.loading && (result.value.error == null || !online)) return@LaunchedEffect
        result.value = try {
            Load(data = fetch(), loading = false)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (problem: Exception) {
            Load(loading = false, error = problem.userMessage(online))
        }
    }
    return result
}

internal fun Exception.userMessage(online: Boolean = true) = connectionMessage(online)

@Composable
internal fun Screen(
    title: String,
    back: (() -> Unit)? = null,
    action: @Composable () -> Unit = {},
    belowBar: @Composable () -> Unit = {},
    content: @Composable (Modifier) -> Unit,
) {
    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        if (back != null) IconButton(onClick = back) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "戻る")
                        }
                    },
                    actions = { action() },
                )
                if (!LocalOnline.current) Surface(
                    modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                ) {
                    Text("オフライン", Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onTertiaryContainer)
                }
                belowBar()
            }
        },
    ) { padding -> content(Modifier.fillMaxSize().padding(padding)) }
}

@Composable
internal fun ScreenList(
    modifier: Modifier,
    root: Boolean = false,
    state: LazyListState = rememberLazyListState(),
    scrollbar: Boolean = false,
    onScroll: (Boolean) -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    LaunchedEffect(state) {
        var previous = 0L
        snapshotFlow {
            state.firstVisibleItemIndex.toLong() * 1_000_000 + state.firstVisibleItemScrollOffset
        }.collect { position ->
            if (position != previous) onScroll(position > previous)
            previous = position
        }
    }
    Box(modifier = modifier) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = state,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = if (root) 100.dp else 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
        if (scrollbar) VerticalScrollbar(
            state = state,
            modifier = Modifier.align(Alignment.CenterEnd).windowInsetsPadding(WindowInsets.navigationBars),
        )
    }
}

@Composable
internal fun Notice(title: String, description: String? = null, action: @Composable () -> Unit = {}) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (!description.isNullOrBlank()) Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant)
        action()
    }
}

@Composable
internal fun EmptyState(
    icon: ImageVector,
    title: String,
    description: String? = null,
    action: @Composable () -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 32.dp), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = 360.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.size(56.dp).clip(CircleShape).background(colors.secondaryContainer), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(26.dp), tint = colors.onSecondaryContainer)
            }
            Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            description?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            action()
        }
    }
}

@Composable
internal fun EmptyStateAction(label: String, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) { ControlLabel(label) }
}

@Composable
internal fun ControlLabel(text: String, modifier: Modifier = Modifier, style: TextStyle = LocalTextStyle.current) {
    Text(text, modifier = modifier, style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
}

@Composable
internal fun Loading() {
    Box(modifier = Modifier.fillMaxWidth().height(76.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(modifier = Modifier.size(28.dp))
    }
}

@Composable
internal fun Failure(message: String, retry: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(message, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        ActionIcon(Icons.Rounded.Refresh, "再試行", retry)
    }
}

private const val PixivDefaultAvatar = "https://s.pximg.net/common/images/no_profile.png"

@Composable
internal fun Avatar(url: String?, modifier: Modifier = Modifier.size(38.dp)) {
    var failed by remember(url) { mutableStateOf(false) }
    val source = if (failed) PixivDefaultAvatar else url?.takeIf(String::isNotBlank) ?: PixivDefaultAvatar
    var defaultFailed by remember { mutableStateOf(false) }
    if (source == PixivDefaultAvatar && defaultFailed) {
        Icon(Icons.Rounded.Person, contentDescription = null, modifier = modifier.padding(6.dp))
    } else AsyncImage(
        model = source,
        contentDescription = null,
        modifier = modifier.clip(CircleShape),
        contentScale = ContentScale.Crop,
        onError = { if (source == PixivDefaultAvatar) defaultFailed = true else failed = true },
    )
}

@Composable
internal fun PostCard(
    post: Post,
    saved: SavedPost?,
    style: String,
    open: () -> Unit,
    toggleLater: () -> Unit,
    artworkSource: AccountArtworkSource? = null,
    artwork: AccountPostImages? = null,
    modifier: Modifier = Modifier,
    linkCreator: Boolean = true,
) {
    val openTarget = LocalOpenFanboxTarget.current
    Card(modifier = modifier.fillMaxWidth().pressableCard("投稿を開く", open), shape = MaterialTheme.shapes.extraLarge) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                val openCreator: (() -> Unit)? = if (linkCreator) {
                    { openTarget(FanboxTarget.Creator(post.creatorId)) }
                } else null
                CreatorDestination(
                    name = post.creatorName ?: "@${post.creatorId}",
                    subtitle = post.published?.take(10),
                    modifier = Modifier.weight(1f),
                    onClick = openCreator,
                ) {
                    val avatar = artwork?.avatar
                    if (artworkSource != null && avatar != null) {
                        AccountArtwork(artworkSource, avatar, Modifier.size(38.dp).clip(CircleShape), fallbackAvatar = true)
                    } else Avatar(post.creatorIcon)
                }
                val later = saved?.later == true
                SelectIcon(if (later) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                    "あとで読む", later, toggleLater)
            }
            val cover = artwork?.cover
            val hasCover = (cover != null && artworkSource != null) || post.cover != null
            val coverContent: @Composable (Modifier) -> Unit = { modifier ->
                val imageModifier = modifier.clip(MaterialTheme.shapes.large)
                if (cover != null && artworkSource != null) {
                    AccountArtwork(artworkSource, cover, imageModifier, "投稿のサムネイル")
                } else {
                    AsyncImage(model = post.cover, contentDescription = "投稿のサムネイル",
                        modifier = imageModifier, contentScale = ContentScale.Crop)
                }
            }
            val titleWeight = if (saved?.read == true) FontWeight.Medium else FontWeight.SemiBold
            if (style == "compact" && hasCover) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(post.title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = titleWeight)
                    coverContent(Modifier.size(64.dp))
                }
            } else {
                if (hasCover) coverContent(Modifier.fillMaxWidth().aspectRatio(if (style == "large") 1.25f else 1.9f))
                Text(post.title, style = MaterialTheme.typography.titleMedium, fontWeight = titleWeight)
            }
            if (style != "compact") post.excerpt?.takeIf(String::isNotBlank)?.let {
                LinkedText(it, maxLines = if (style == "large") 2 else 1,
                    style = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
            }
            PostSignals(post, read = saved?.read == true)
        }
    }
}

@Composable
internal fun CreatorDestination(
    name: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    avatar: @Composable () -> Unit,
) {
    val shape = MaterialTheme.shapes.medium
    val destination = if (onClick == null) modifier else modifier.clip(shape).clickable(
        onClickLabel = "クリエイターを開く", role = Role.Button, onClick = onClick,
    )
    Row(destination.heightIn(min = 48.dp), horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
        avatar()
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            subtitle?.let { Text(it, style = MaterialTheme.typography.labelSmall.tabularNumbers, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if (onClick != null) DestinationChevron()
    }
}

@Composable
internal fun DestinationChevron() {
    Icon(Icons.AutoMirrored.Rounded.ArrowForwardIos, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun Modifier.pressableCard(label: String? = null, open: () -> Unit): Modifier {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.975f else 1f,
        animationSpec = spring(dampingRatio = 0.64f, stiffness = 550f), label = "カードの押下")
    return graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(interactionSource = interactions, indication = androidx.compose.foundation.LocalIndication.current,
            onClickLabel = label, role = Role.Button, onClick = open)
}

@Composable
internal fun PostSignals(post: Post, read: Boolean = true) {
    val locked = post.restricted || (post.fee ?: 0) > 0
    if (read && !locked && !post.adult && (post.likes ?: 0) == 0 && (post.comments ?: 0) == 0) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (!read) IconValue(Icons.Rounded.Visibility, "未読")
        if (post.adult) IconValue(Icons.Rounded.Info, "年齢制限", "R18")
        if (locked) {
            IconValue(Icons.Rounded.Lock, "支援者限定", post.fee?.takeIf { it > 0 }?.let { "¥$it" })
        }
        post.likes?.takeIf { it > 0 }?.let { IconValue(Icons.Rounded.Favorite, "いいね", it.toString()) }
        post.comments?.takeIf { it > 0 }?.let { IconValue(Icons.AutoMirrored.Rounded.Comment, "コメント", it.toString()) }
    }
}

internal fun Context.openWeb(url: String) {
    var owner: Context = this
    while (owner is ContextWrapper && owner !is MainActivity && owner.baseContext !== owner) owner = owner.baseContext
    if (owner is MainActivity && owner.mockMode) {
        Toast.makeText(this, "モックモードでは外部サイトを開きません。", Toast.LENGTH_SHORT).show()
        return
    }
    val safe = url.webUrl() ?: return
    try {
        val view = Intent(Intent.ACTION_VIEW, Uri.parse(safe)).addCategory(Intent.CATEGORY_BROWSABLE)
        val chooser = Intent.createChooser(view, null).putExtra(
            Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(this, jp.fanbox.client.MainActivity::class.java)),
        )
        startActivity(chooser)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, "ブラウザを開けませんでした。", Toast.LENGTH_SHORT).show()
    }
}

internal fun Context.share(url: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url)
    startActivity(Intent.createChooser(send, null))
}

