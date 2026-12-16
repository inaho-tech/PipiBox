package jp.fanbox.api

import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.utils.io.readBuffer
import java.net.URI
import java.util.Locale
import kotlinx.io.readByteArray

private const val MAX_IMAGE_BYTES = 8L * 1024 * 1024

@ConsistentCopyVisibility
data class FanboxImage internal constructor(
    val url: String,
    val adult: Boolean,
    val isPublic: Boolean,
    val avatar: Boolean = false,
    internal val publicCoverPostId: String? = null,
)

data class AccountPostImages(val avatar: FanboxImage?, val cover: FanboxImage?)

fun fanboxImage(url: String, adult: Boolean, accountOnly: Boolean = false): FanboxImage? {
    val destination = imageDestination(url) ?: return null
    val publicCdn = destination.host == "pixiv.pximg.net" && "/fanbox/public/images/" in destination.path
    val publicAvatar = destination.host == "i.pximg.net" && destination.path.startsWith("/user-profile/img/")
    val isPublic = !adult && !accountOnly && destination.rawQuery == null && (publicCdn || publicAvatar)
    return FanboxImage(destination.toASCIIString(), adult, isPublic)
}

internal fun fanboxAvatar(url: String, adult: Boolean): FanboxImage? =
    fanboxImage(url, adult)?.copy(avatar = true)

internal fun restrictedAdultCover(url: String, postId: String): FanboxImage? {
    if (!postId.isPostId()) return null
    val target = imageDestination(url)?.takeIf { it.isPublicPostCover(postId) } ?: return null
    return FanboxImage(target.toASCIIString(), adult = true, isPublic = false, publicCoverPostId = postId)
}

private fun URI.isPublicPostCover(postId: String): Boolean =
    host.equals("pixiv.pximg.net", ignoreCase = true) && rawQuery == null &&
        path.matches(Regex("(?:/c/[a-zA-Z0-9_-]+)?/fanbox/public/images/post/$postId/cover/[^/]+"))

internal fun imageDestination(value: String): URI? {
    val uri = runCatching { URI(value) }.getOrNull() ?: return null
    val host = uri.host?.lowercase(Locale.ROOT) ?: return null
    if (uri.scheme != "https" || uri.userInfo != null || uri.port !in listOf(-1, 443) || uri.fragment != null) return null
    val path = uri.path ?: return null
    if (path.split('/').any { it == ".." || it == "." } || '\\' in path) return null
    return when (host) {
        "downloads.fanbox.cc", "fanbox.pixiv.net" -> uri.takeIf { path.startsWith("/images/") }
        "pixiv.pximg.net" -> uri.takeIf { "/fanbox/" in path && "/images/" in path }
        "i.pximg.net" -> uri.takeIf { path.startsWith("/user-profile/img/") }
        else -> null
    }
}

internal suspend fun HttpClient.getFanboxImage(session: String?, image: FanboxImage, limit: Long = MAX_IMAGE_BYTES): ByteArray? {
    fun destination(url: String): URI? = imageDestination(url)?.takeIf { target ->
        image.publicCoverPostId?.let(target::isPublicPostCover) ?: true
    }
    var target = destination(image.url) ?: return null
    repeat(3) {
        val result = prepareGet(target.toASCIIString()) {
            header(HttpHeaders.Accept, "image/*")
            header(HttpHeaders.Referrer, "$FANBOX_SITE/")
            header(HttpHeaders.CacheControl, "no-store")
            if (image.publicCoverPostId == null && session != null && target.host.equals("downloads.fanbox.cc", ignoreCase = true)) {
                header(HttpHeaders.Cookie, sessionCookie(session))
            }
        }.execute { response ->
            when (response.status.value) {
                301, 302, 303, 307, 308 -> response.headers[HttpHeaders.Location]?.let { location ->
                    val redirect = runCatching { target.resolve(location).toASCIIString() }.getOrNull()
                    redirect?.let(::destination)?.let { ImageResponse.Redirect(it) }
                }
                200 -> {
                    val length = response.headers[HttpHeaders.ContentLength]?.toLongOrNull()
                    val type = response.headers[HttpHeaders.ContentType].orEmpty()
                    if ((length == null || length in 1..limit) && type.startsWith("image/", ignoreCase = true) &&
                        !type.startsWith("image/svg", ignoreCase = true)
                    ) {
                        response.bodyAsChannel().readBuffer(limit + 1).readByteArray()
                            .takeIf { it.isNotEmpty() && it.size <= limit }?.let { ImageResponse.Bytes(it) }
                    } else null
                }
                else -> null
            }
        }
        when (result) {
            is ImageResponse.Bytes -> return result.value
            is ImageResponse.Redirect -> target = result.target
            null -> return null
        }
    }
    return null
}

private sealed interface ImageResponse {
    data class Redirect(val target: URI) : ImageResponse
    class Bytes(val value: ByteArray) : ImageResponse
}

