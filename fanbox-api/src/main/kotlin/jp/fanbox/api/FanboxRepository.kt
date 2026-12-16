package jp.fanbox.api

import kotlinx.serialization.json.JsonElement
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.readBuffer
import io.ktor.http.HttpHeaders
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import java.io.Closeable
import java.io.IOException
import java.net.URI
import kotlinx.io.readByteArray
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

open class FanboxProblem(message: String) : IOException(message)

/** Read-only, on-demand access to FANBOX's public web data. */
class FanboxRepository(private val mock: MockFanbox? = null) : Closeable {
    private val client = fanboxHttpClient(mock)
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val lock = Mutex()
    private val cache = object : LinkedHashMap<String, Cached>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Cached>?): Boolean = size > 24
    }
    private var limitedUntil = 0L
    private val embedLock = Mutex()
    private val embedCache = object : LinkedHashMap<String, Cached>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Cached>?): Boolean = size > 40
    }

    suspend fun creator(id: String): Creator {
        require(id.isCreatorId())
        return read<WireCreator>("creator.get", "creatorId" to id).domain()
            ?: throw FanboxProblem("このプロフィールは公式サイトでご確認ください。")
    }

    suspend fun search(query: String, page: Int = 0): Page<Creator> {
        val result = read<WireCreators>("creator.search", "q" to query, "page" to page.toString())
        return Page(creators(result), result.nextPage?.takeIf { it > page })
    }

    suspend fun recommended(): List<Creator> =
        creators(read<WireCreators>("creator.listRecommended", "limit" to "15"))

    suspend fun plans(id: String): List<Plan> {
        require(id.isCreatorId())
        return read<WirePlans>("plan.listCreator", "creatorId" to id).plans.mapNotNull {
            decode<WirePlan>(it)?.domain()
        }
    }

    suspend fun creatorPages(id: String, refresh: Boolean = false): List<PageRef> {
        require(id.isCreatorId())
        val pages = read<WirePages>("post.paginateCreator", "creatorId" to id, refresh = refresh)
        return parseCreatorPages(id, pages.pageUrls)
    }

    suspend fun posts(page: PageRef, refresh: Boolean = false): List<Post> =
        unpack<WirePosts>(request(page.url, refresh)).posts.mapNotNull { decode<WirePost>(it)?.domain() }

    suspend fun post(id: String): Detail {
        require(id.isPostId())
        return buildPostDetail(read<WireDetail>("post.info", "postId" to id).post)
    }

    suspend fun resolveEmbed(link: Block.Link): Block.Link? {
        if (mock != null) return null
        val frame = link.preview?.iframeUrl?.let(::iframelyFrameUrl) ?: return null
        val cached = embedLock.withLock { embedCache[frame]?.takeIf { System.nanoTime() / 1_000_000 - it.at < 600_000 } }
        val html = cached?.body ?: withTimeoutOrNull(5_000) { readEmbedFrame(frame) } ?: return null
        val resolved = parseIframelyCard(html, link) ?: return null
        if (cached == null) embedLock.withLock { embedCache[frame] = Cached(System.nanoTime() / 1_000_000, html) }
        return resolved
    }

    private suspend fun readEmbedFrame(frame: String): String? {
        var destination = frame
        repeat(3) {
            val response = client.prepareGet(destination) {
                header(HttpHeaders.Accept, "text/html")
                header(HttpHeaders.Referrer, "$FANBOX_SITE/")
            }.execute { result ->
                val status = result.status.value
                val location = result.headers[HttpHeaders.Location]
                val html = if (status == 200 && result.headers[HttpHeaders.ContentType]?.startsWith("text/html", ignoreCase = true) == true) {
                    val limit = 256L * 1024
                    result.bodyAsChannel().readBuffer(limit + 1).readByteArray()
                        .takeIf { it.size <= limit }?.decodeToString()
                } else null
                Triple(status, location, html)
            }
            val (status, location, html) = response
            if (status !in setOf(301, 302, 303, 307, 308)) return html
            if (location == null) return null
            val redirect = runCatching { URI(destination).resolve(location).toASCIIString() }.getOrNull() ?: return null
            destination = iframelyFrameUrl(redirect) ?: return null
        }
        return null
    }

    suspend fun clearCache() {
        lock.withLock { cache.clear() }
        embedLock.withLock { embedCache.clear() }
    }

    private fun creators(result: WireCreators) = result.creators.mapNotNull { decode<WireCreator>(it)?.domain() }

    private suspend inline fun <reified T> read(path: String, vararg query: Pair<String, String>, refresh: Boolean = false): T {
        val url = URLBuilder("https://api.fanbox.cc/$path").apply {
            query.forEach { (key, value) -> parameters.append(key, value) }
        }.buildString()
        return unpack(request(url, refresh))
    }

    private inline fun <reified T> unpack(body: String): T = try {
        json.decodeFromString<Envelope<T>>(body).body
    } catch (_: SerializationException) {
        throw FanboxProblem("FANBOX の応答を読み込めませんでした。")
    }

    private inline fun <reified T> decode(element: JsonElement): T? = try {
        json.decodeFromJsonElement(kotlinx.serialization.serializer<T>(), element)
    } catch (_: SerializationException) {
        null
    }

    private suspend fun request(url: String, refresh: Boolean): String = lock.withLock {
        val now = System.nanoTime() / 1_000_000
        val previous = cache[url]
        if (!refresh && previous != null && now - previous.at < 90_000) return@withLock previous.body
        if (now < limitedUntil) throw FanboxProblem("アクセスが集中しています。時間をおいて再試行してください。")
        for (attempt in 0..2) {
            val response = client.get(url) {
                header(HttpHeaders.Origin, "https://www.fanbox.cc")
                header(HttpHeaders.Referrer, "https://www.fanbox.cc/")
                header(HttpHeaders.Accept, "application/json")
            }
            when (response.status.value) {
                200 -> {
                    val body = response.bodyAsText()
                    if ('<' == body.firstOrNull { !it.isWhitespace() }) {
                        throw FanboxProblem("ブラウザで公式ページをご確認ください。")
                    }
                    cache[url] = Cached(System.nanoTime() / 1_000_000, body)
                    return@withLock body
                }
                401, 403 -> throw FanboxProblem("閲覧には公式サイトでの確認が必要です。")
                404 -> throw FanboxProblem("対象が見つかりませんでした。")
                429 -> {
                    val seconds = response.headers[HttpHeaders.RetryAfter]?.toLongOrNull()?.coerceIn(1, 86_400) ?: 60
                    limitedUntil = System.nanoTime() / 1_000_000 + seconds * 1_000
                    throw FanboxProblem("FANBOX のアクセス上限に達しました。時間をおいて再試行してください。")
                }
                500, 502, 503, 504 -> if (attempt < 2) {
                    delay(600L shl attempt)
                } else throw FanboxProblem("FANBOX で一時的な障害が発生しています。")
                else -> throw FanboxProblem("FANBOX の応答を取得できませんでした（HTTP ${response.status.value}）。")
            }
        }
        error("Retry loop exhausted")
    }

    override fun close() = client.close()
    private data class Cached(val at: Long, val body: String)
}


internal fun fanboxApiPage(value: String, endpoint: String): Url? {
    val url = runCatching { Url(value) }.getOrNull() ?: return null
    return url.takeIf {
        value.startsWith("https://") && it.protocol.name == "https" && it.host == "api.fanbox.cc" &&
            it.port == 443 && it.user == null && it.password == null && it.fragment.isEmpty() &&
            it.encodedPath == "/$endpoint"
    }
}

internal fun parseCreatorPages(id: String, pageUrls: List<String>): List<PageRef> = pageUrls.mapNotNull { value ->
    val url = fanboxApiPage(value, "post.listCreator") ?: return@mapNotNull null
    if (url.parameters.getAll("creatorId") != listOf(id)) return@mapNotNull null
    PageRef(url.toString(), url.parameters["firstPublishedDatetime"]?.take(7))
}.distinct()
