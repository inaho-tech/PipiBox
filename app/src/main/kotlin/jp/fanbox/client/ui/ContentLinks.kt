package jp.fanbox.client.ui

import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import jp.fanbox.api.Block
import jp.fanbox.api.FanboxAccount
import jp.fanbox.api.FanboxProblem
import jp.fanbox.api.FanboxTarget
import jp.fanbox.api.LinkSpan
import jp.fanbox.api.Post
import jp.fanbox.api.webLinkSpans
import jp.fanbox.client.ClientStore

internal val LocalOpenFanboxTarget = staticCompositionLocalOf<(FanboxTarget) -> Boolean> { { false } }

@Composable
internal fun rememberOpenContentLink(): (String) -> Unit {
    val context = LocalContext.current
    val openTarget = LocalOpenFanboxTarget.current
    return remember(context, openTarget) {
        { url ->
            val target = FanboxTarget.parse(url)
            if (target == null || !openTarget(target)) context.openWeb(url)
        }
    }
}

@Composable
internal fun LinkedText(
    text: String,
    modifier: Modifier = Modifier,
    links: List<LinkSpan>? = null,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    maxLines: Int = Int.MAX_VALUE,
    selectedMatch: IntRange? = null,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
) {
    val open = rememberOpenContentLink()
    val color = MaterialTheme.colorScheme.primary
    val highlight = SpanStyle(color = MaterialTheme.colorScheme.onTertiaryContainer, background = MaterialTheme.colorScheme.tertiaryContainer)
    val annotated = remember(text, links, color, open, selectedMatch, highlight) {
        buildAnnotatedString {
            append(text)
            selectedMatch?.let { addStyle(highlight, it.first, it.last + 1) }
            val spans = links ?: webLinkSpans(text)
            spans.forEach { link ->
                addLink(LinkAnnotation.Url(link.url, TextLinkStyles(SpanStyle(color = color, textDecoration = TextDecoration.Underline))) {
                    open(link.url)
                }, link.offset, link.offset + link.length)
            }
        }
    }
    Text(annotated, modifier, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis, onTextLayout = { onTextLayout?.invoke(it) })
}

@Composable
internal fun LinkedPostCard(
    url: String,
    target: FanboxTarget.Post,
    embedded: Post?,
    profile: FanboxAccount?,
    store: ClientStore,
) {
    val safeEmbedded = embedded?.takeIf { it.id == target.id && (!it.adult || profile?.showAdultContent == true) }
    val result by loadData(target.id, safeEmbedded, profile) {
        if (safeEmbedded?.cover != null && !safeEmbedded.excerpt.isNullOrBlank()) null
        else if (profile == null) store.repository.post(target.id)
        else try {
            store.accounts.post(profile.id, target.id)
        } catch (failure: FanboxProblem) {
            store.repository.post(target.id)
        }
    }
    val detail = result.data
    val post = detail?.post ?: safeEmbedded
    val artwork = detail?.previewArtwork
    val summary = post?.excerpt?.takeIf(String::isNotBlank) ?: detail?.content?.filterIsInstance<Block.Text>()
        ?.firstOrNull { it.value.isNotBlank() }?.value?.take(240)
    val open = rememberOpenContentLink()
    ContentPreviewCard(
        title = post?.title ?: "FANBOXの投稿",
        subtitle = post?.creatorName ?: post?.creatorId?.let { "@$it" },
        summary = summary ?: url.takeIf { post == null },
        actionLabel = "リンク先の投稿を開く",
        open = { open(url) },
    ) {
        val image = Modifier.size(76.dp).clip(MaterialTheme.shapes.medium)
        when {
            artwork?.isPublic == true -> AsyncImage(artwork.url, null, image, contentScale = ContentScale.Crop)
            artwork != null && profile != null -> AccountArtwork(AccountArtworkSource(store.accounts, profile.id), artwork, image)
            post?.cover != null -> AsyncImage(post.cover, null, image, contentScale = ContentScale.Crop)
            else -> Icon(Icons.AutoMirrored.Rounded.List, null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
internal fun ExternalLinkCard(link: Block.Link, store: ClientStore, open: (String) -> Unit) {
    val frame = link.preview?.iframeUrl
    val resolved = if (frame == null) null else {
        val result by loadData(link) { store.repository.resolveEmbed(link) }
        result
    }
    val destination = resolved?.data ?: link
    val preview = destination.preview
    val unresolved = frame != null && destination.url == frame
    ContentPreviewCard(
        title = destination.title,
        subtitle = preview?.site?.takeIf { !unresolved && it != destination.title },
        summary = when {
            unresolved && resolved?.loading == true -> "リンク先を確認中"
            unresolved -> "リンク先をブラウザで開く"
            else -> preview?.summary ?: destination.url
        },
        actionLabel = "リンク先を開く",
        open = { open(destination.url) },
    ) {
        val thumbnail = preview?.thumbnail
        var failed by remember(thumbnail) { mutableStateOf(false) }
        val icon = if (preview?.site == "YouTube" || preview?.site == "Vimeo") Icons.Rounded.PlayArrow else Icons.Rounded.OpenInNew
        val iconPreview: @Composable () -> Unit = {
            Icon(icon, null, Modifier.size(26.dp), tint = MaterialTheme.colorScheme.primary)
        }
        if (thumbnail == null) iconPreview()
        else {
            Box(Modifier.size(76.dp).clip(MaterialTheme.shapes.medium), contentAlignment = Alignment.Center) {
                iconPreview()
                if (!failed) AsyncImage(thumbnail, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop, onError = { failed = true })
            }
        }
    }
}

@Composable
private fun ContentPreviewCard(
    title: String,
    subtitle: String?,
    summary: String?,
    actionLabel: String,
    open: () -> Unit,
    leading: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().pressableCard(actionLabel, open),
        shape = MaterialTheme.shapes.large,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            leading()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!summary.isNullOrBlank()) Text(summary, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.AutoMirrored.Rounded.ArrowForwardIos, null, Modifier.size(16.dp))
        }
    }
}

