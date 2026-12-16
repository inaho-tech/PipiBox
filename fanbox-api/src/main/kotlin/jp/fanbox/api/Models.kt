package jp.fanbox.api

import java.net.URI
import kotlinx.serialization.Serializable

sealed interface FanboxTarget {
    data class Creator(val id: String) : FanboxTarget
    data class Post(val id: String) : FanboxTarget

    companion object {
        fun parse(input: String): FanboxTarget? {
            val url = runCatching { URI(input.trim()) }.getOrNull() ?: return null
            if (!url.scheme.equals("https", ignoreCase = true) || url.userInfo != null || url.port !in listOf(-1, 443)) return null
            val host = url.host?.lowercase() ?: return null
            val path = url.path.trim('/').split('/')
            if (host in setOf("www.pixiv.net", "pixiv.net") &&
                path.size == 5 && path.take(2) == listOf("fanbox", "creator") &&
                path[2].all(Char::isDigit) && path[3] == "post" && path[4].isPostId()
            ) return Post(path[4])
            if (host == "www.fanbox.cc" || host == "fanbox.cc") {
                if (path.size == 2 && path[0] == "posts" && path[1].isPostId()) return Post(path[1])
                val creator = path.first().removePrefix("@")
                if (!path.first().startsWith('@') || !creator.isCreatorId()) return null
                return when {
                    path.size == 1 || path == listOf(path.first(), "posts") -> Creator(creator)
                    path.size == 3 && path[1] == "posts" && path[2].isPostId() -> Post(path[2])
                    else -> null
                }
            }
            val creator = host.removeSuffix(".fanbox.cc")
            if (!host.endsWith(".fanbox.cc") || !creator.isCreatorId()) return null
            return when {
                path == listOf("") || path == listOf("posts") -> Creator(creator)
                path.size == 2 && path[0] == "posts" && path[1].isPostId() -> Post(path[1])
                else -> null
            }
        }
    }
}

internal fun String.isCreatorId(): Boolean = matches(Regex("[a-zA-Z0-9_-]{1,64}"))
internal fun String.isPostId(): Boolean = matches(Regex("[0-9]{1,20}"))
fun String.secureUrl(): String? {
    val uri = runCatching { URI(this) }.getOrNull() ?: return null
    return takeIf { uri.scheme == "https" && uri.host != null && uri.userInfo == null }
}

fun String.webUrl(): String? {
    val uri = runCatching { URI(trim()) }.getOrNull() ?: return null
    return uri.toASCIIString().takeIf { uri.scheme?.lowercase() in setOf("http", "https") && uri.host != null && uri.userInfo == null }
}

fun creatorUrl(id: String) = "https://www.fanbox.cc/@${id}"
fun creatorPlansUrl(id: String) = "${creatorUrl(id)}/plans"

fun creatorPlanUrl(creatorId: String, planId: String): String? =
    if (creatorId.isCreatorId() && planId.isPostId()) "${creatorPlansUrl(creatorId)}/$planId" else null
fun postUrl(creatorId: String, postId: String) = "${creatorUrl(creatorId)}/posts/${postId}"

@Serializable
data class Creator(
    val id: String,
    val name: String,
    val icon: String?,
    val cover: String?,
    val description: String?,
    val links: List<String>,
    val adult: Boolean = false,
    @kotlinx.serialization.Transient val userId: String? = null,
    @kotlinx.serialization.Transient val followed: Boolean? = null,
    @kotlinx.serialization.Transient val accountIcon: FanboxImage? = null,
)

@Serializable
data class Post(
    val id: String,
    val creatorId: String,
    val creatorName: String?,
    val creatorIcon: String?,
    val title: String,
    val published: String?,
    val updated: String?,
    val cover: String?,
    val excerpt: String?,
    val format: String?,
    val fee: Int?,
    val restricted: Boolean,
    val likes: Int?,
    val comments: Int?,
    val tags: List<String>,
    val adult: Boolean = false,
) {
    val url get() = postUrl(creatorId, id)
    val canRead get() = fee == 0 && !restricted && !adult
}

data class Page<T>(val items: List<T>, val nextPage: Int? = null)
data class Plan(
    val title: String,
    val fee: Int,
    val description: String?,
    val cover: String?,
    val id: String? = null,
    val accountCover: FanboxImage? = null,
)
@ConsistentCopyVisibility
data class PageRef internal constructor(internal val url: String, val month: String?)
data class Detail(
    val post: Post,
    val content: List<Block>,
    val previous: String?,
    val next: String?,
    val readable: Boolean = post.canRead,
    val accountMedia: Boolean = false,
    val liked: Boolean? = null,
    val previewArtwork: FanboxImage? = null,
)

sealed interface Block {
    data class Text(val value: String, val heading: Boolean, val links: List<LinkSpan>) : Block
    data class Image(val thumbnail: String, val original: String, val aspectRatio: Float?) : Block
    data class Link(val title: String, val url: String, val embeddedPost: Post? = null, val preview: LinkPreview? = null) : Block
    data object External : Block
}

data class LinkPreview(val site: String, val summary: String? = null, val thumbnail: String? = null, val iframeUrl: String? = null)

data class LinkSpan(val offset: Int, val length: Int, val url: String)

