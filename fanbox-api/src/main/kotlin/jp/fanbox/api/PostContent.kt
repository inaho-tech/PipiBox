package jp.fanbox.api

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

private val postContentJson = Json { ignoreUnknownKeys = true; coerceInputValues = true }

internal fun buildPostDetail(
    raw: JsonObject,
    authenticated: Boolean = false,
    allowAdultContent: Boolean = false,
): Detail {
    val wire = postContentJson.decodeItem<WirePost>(raw)
        ?: throw FanboxProblem("投稿の形式に対応していません。")
    val post = wire.domain(allowAdultTitle = authenticated && allowAdultContent)
        ?: throw FanboxProblem("この投稿は公式サイトでご確認ください。")
    val canRead = post.canRead || (authenticated && wire.isRestricted == false)
    val readable = canRead && wire.body != null
    val content = if (readable) blocks(wire.body, authenticated && allowAdultContent) else emptyList()
    return Detail(
        post = post,
        content = content,
        previous = wire.prevPost?.id?.takeIf { it.isPostId() },
        next = wire.nextPost?.id?.takeIf { it.isPostId() },
        readable = readable,
        accountMedia = readable && !post.canRead,
        liked = wire.isLiked.takeIf { authenticated },
        previewArtwork = if (readable) wire.accountImages().cover ?: content.filterIsInstance<Block.Image>().firstOrNull()?.let {
            fanboxImage(it.thumbnail, post.adult, accountOnly = !post.canRead)
        } else if (authenticated && allowAdultContent) wire.restrictedPreview() else null,
    )
}

private fun blocks(raw: JsonElement?, allowAdult: Boolean): List<Block> {
    val body = raw?.let { postContentJson.decodeItem<WireContent>(it) } ?: return listOf(Block.External)
    if (body.blocks.isEmpty()) return buildList {
        body.text?.let { add(Block.Text(it, false, webLinkSpans(it))) }
        body.images.forEach { add(postContentJson.decodeItem<WireImage>(it)?.domain() ?: Block.External) }
        body.files.forEach { add(Block.External) }
        body.video?.let { add(it.asLink() ?: Block.External) }
        if (isEmpty()) add(Block.External)
    }
    return body.blocks.map { element ->
        val block = postContentJson.decodeItem<WireBlock>(element) ?: return@map Block.External
        when (block.type) {
            "image" -> body.imageMap[block.imageId]?.let { postContentJson.decodeItem<WireImage>(it)?.domain() } ?: Block.External
            "url_embed" -> body.urlEmbedMap[block.urlEmbedId]?.let {
                postContentJson.decodeItem<WireUrl>(it)?.asLink(allowAdult)
            } ?: Block.External
            "embed" -> body.embedMap[block.embedId]?.let { postContentJson.decodeItem<WireEmbed>(it)?.asLink() } ?: Block.External
            "p", "header" -> {
                val value = block.text.orEmpty()
                val links = block.links.mapNotNull {
                    if (it.offset < 0 || it.length <= 0 || it.offset > value.length - it.length) null
                    else it.url.webUrl()?.let { url -> LinkSpan(it.offset, it.length, url) }
                }
                Block.Text(value, block.type == "header", webLinkSpans(value, links))
            }
            else -> Block.External
        }
    }
}

private fun WireUrl.asLink(allowAdult: Boolean): Block.Link? {
    val wire = postInfo?.let { postContentJson.decodeItem<WirePost>(it) }
    val linkedPost = wire?.domain(allowAdultTitle = allowAdult)
    val postLink = wire?.takeIf { it.id.isPostId() && it.creatorId.isCreatorId() }?.let { postUrl(it.creatorId, it.id) }
    if (postLink != null) return Block.Link(linkedPost?.title ?: postLink, postLink, linkedPost)
    return contentLink(url, html, title, description, thumbnailUrl)
}

private val webAddress = Regex("""(?i)(?<![a-z0-9_@])(?:https?://|www\.)[^\s\p{Z}<>「」『』【】〈〉《》（）、。！？"“”]+""")

fun webLinkSpans(text: String, explicit: List<LinkSpan> = emptyList()): List<LinkSpan> {
    val links = mutableListOf<LinkSpan>()
    fun add(link: LinkSpan) {
        if (links.none { it.offset < link.offset + link.length && link.offset < it.offset + it.length }) links += link
    }
    explicit.forEach(::add)
    webAddress.findAll(text).forEach { match ->
        var address = match.value.trimEnd('.', '!', '?', ',', ';', ':', '\'', '’', '）')
        while (address.endsWith(')') && address.count { it == ')' } > address.count { it == '(' }) address = address.dropLast(1)
        val candidate = if (address.startsWith("www.", ignoreCase = true)) "https://$address" else address
        candidate.webUrl()?.let { add(LinkSpan(match.range.first, address.length, it)) }
    }
    return links.sortedBy { it.offset }
}
