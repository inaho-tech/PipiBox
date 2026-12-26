package jp.fanbox.api

import okhttp3.Interceptor
import java.security.KeyPair
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import kotlinx.serialization.json.JsonElement
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import java.io.Closeable
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.jsoup.Jsoup

const val FANBOX_LOGIN_URL = "https://www.fanbox.cc/login?return_to=https%3A%2F%2Fwww.fanbox.cc%2Fcreators%2Ffind"

internal const val FANBOX_SITE = "https://www.fanbox.cc"

@Serializable
data class FanboxAccount(val id: String, val name: String, val showAdultContent: Boolean = false, val icon: String? = null)

enum class AccountTimeline(internal val endpoint: String) {
    Home("post.listHome"),
    Supporting("post.listSupporting"),
}

data class AccountFeed(
    val posts: List<Post>,
    val hiddenAdultCount: Int,
    val images: Map<String, AccountPostImages>,
    val next: AccountTimelinePage? = null,
)

@ConsistentCopyVisibility
data class AccountTimelinePage internal constructor(internal val url: Url, internal val source: AccountTimeline)

class VerifiedFanboxSession(val account: FanboxAccount, val session: String)

class FanboxAccountApi internal constructor(
    private val deviceKey: suspend (String) -> KeyPair,
    private val client: HttpClient,
    private val likeDiagnostic: (String) -> Unit = {},
) : Closeable {
    constructor(
        deviceKey: suspend (String) -> KeyPair,
        mock: MockFanbox? = null,
        likeDiagnostic: (String) -> Unit = {},
    ) : this(deviceKey, fanboxHttpClient(mock), likeDiagnostic)

    private val sessions = object : LinkedHashMap<String, FanboxSessionTransport>(12, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FanboxSessionTransport>?): Boolean = size > 12
    }

    suspend fun verify(session: String): FanboxAccount? = verifySession(session)?.account

    suspend fun verifySession(session: String, expectedId: String? = null): VerifiedFanboxSession? {
        val transport = transport(session)
        return transport.authLock.withLock {
            val verified = verifyMetadata(transport, expectedId) ?: return@withLock null
            VerifiedFanboxSession(verified.account, transport.sessionValue)
        }
    }

    suspend fun refreshFromBrowser(session: String, candidate: String, owner: String) {
        val transport = synchronized(sessions) { sessions[session] } ?: return
        transport.authLock.withLock {
            if (transport.ownerId != owner || transport.sessionValue != session) return@withLock
            transport.offerSession(session, candidate)
            confirmRotation(transport, owner)
        }
    }

    fun forgetSession(session: String) = synchronized(sessions) {
        val owner = sessions[session] ?: return@synchronized
        sessions.values.removeAll { it === owner }
    }

    fun currentSession(session: String): String = synchronized(sessions) { sessions[session]?.sessionValue ?: session }

    private fun transport(session: String): FanboxSessionTransport = synchronized(sessions) {
        sessions.getOrPut(session) { FanboxSessionTransport(client, session) }
    }

    private data class VerifiedMetadata(val account: FanboxAccount, val html: String)

    // Called under the account's lock. Never promote a cookie on the strength of Set-Cookie alone.
    private suspend fun confirmRotation(transport: FanboxSessionTransport, owner: String?): VerifiedMetadata? {
        val candidate = transport.pendingSession ?: return null
        if (owner == null || transport.ownerId != owner) return null
        val confirmation = transport.get("$FANBOX_SITE/", "text/html", sessionOverride = candidate)
        if (confirmation.status.value == 401) transport.discardCandidate(candidate)
        if (confirmation.status.value != 200) return null
        val html = confirmation.bodyAsText()
        val confirmed = parseAccount(html)
        if (confirmed?.id != owner) {
            transport.discardCandidate(candidate)
            return null
        }
        val headers = confirmation.headers.getAll(HttpHeaders.SetCookie).orEmpty()
        synchronized(sessions) {
            if (sessions[transport.sessionValue] !== transport) return null
            transport.acceptVerifiedSession(candidate)
            sessions[candidate] = transport
        }
        transport.acceptCookies("$FANBOX_SITE/", headers)
        transport.offerSession(candidate, rotatedFanboxSession(headers))
        return VerifiedMetadata(confirmed, html)
    }

    private suspend fun tryRotation(transport: FanboxSessionTransport, owner: String?) = try {
        confirmRotation(transport, owner)
    } catch (_: java.io.IOException) {
        // Preserve the pending cookie for the next check without failing a completed operation.
        null
    }

    private suspend fun verifyMetadata(transport: FanboxSessionTransport, expectedId: String? = null): VerifiedMetadata? {
        confirmRotation(transport, expectedId ?: transport.ownerId)?.let { return it }
        val response = transport.get("$FANBOX_SITE/", "text/html")
        if (response.status.value == 401) return null
        if (response.status.value != 200) throw accountError(response.status.value)
        val html = response.bodyAsText()
        val account = parseAccount(html) ?: return null
        if (expectedId != null && account.id != expectedId) return null
        transport.verifyOwner(account.id)
        transport.offerSession(transport.sessionValue, rotatedFanboxSession(response.headers.getAll(HttpHeaders.SetCookie).orEmpty()))
        tryRotation(transport, account.id)?.let { return it }
        return VerifiedMetadata(account, html)
    }

    suspend fun timeline(
        session: String,
        source: AccountTimeline,
        showAdultContent: Boolean,
        page: AccountTimelinePage? = null,
    ): AccountFeed {
        require(page == null || page.source == source)
        val url = page?.url?.toString() ?: "https://api.fanbox.cc/${source.endpoint}?limit=20"
        return parseAccountTimeline(accountResponseAt(session, url), showAdultContent, source)
    }

    suspend fun searchCreators(session: String, query: String, page: Int, allowAdult: Boolean): Page<Creator> {
        val url = URLBuilder("https://api.fanbox.cc/creator.search").apply {
            parameters.append("q", query)
            parameters.append("page", page.toString())
        }.buildString()
        val result = readAccountBody<WireCreators>(accountResponseAt(session, url), "検索結果を読み込めませんでした。")
        return Page(result.visibleCreators(allowAdult), result.nextPage?.takeIf { it > page })
    }

    suspend fun recommendedCreators(session: String, allowAdult: Boolean): List<Creator> =
        readAccountBody<WireCreators>(accountResponse(session, "creator.listRecommended?limit=15"), "おすすめを読み込めませんでした。")
            .visibleCreators(allowAdult)

    private fun WireCreators.visibleCreators(allowAdult: Boolean): List<Creator> = creators.mapNotNull {
        accountJson.decodeItem<WireCreator>(it)?.domain(allowAdultProfile = allowAdult, authenticated = true)
    }.distinctBy { it.id }

    suspend fun creator(session: String, id: String, showAdultContent: Boolean): Creator {
        require(id.isCreatorId())
        val body = accountResponse(session, "creator.get?creatorId=$id")
        return readAccountBody<WireCreator>(body, "プロフィールの応答を読み込めませんでした。")
            .domain(allowAdultProfile = showAdultContent, authenticated = true)
            ?: throw FanboxProblem("このプロフィールは公式サイトでご確認ください。")
    }

    suspend fun creatorPages(session: String, id: String): List<PageRef> {
        require(id.isCreatorId())
        val body = accountResponse(session, "post.paginateCreator?creatorId=$id")
        val pages = readAccountBody<WirePages>(body, "投稿一覧の応答を読み込めませんでした。")
        return parseCreatorPages(id, pages.pageUrls)
    }

    suspend fun creatorPosts(session: String, page: PageRef, showAdultContent: Boolean): AccountFeed {
        val body = accountResponseAt(session, page.url)
        val posts = readAccountBody<WirePosts>(body, "投稿一覧の応答を読み込めませんでした。")
        return mapAccountFeed(posts.posts, showAdultContent)
    }

    suspend fun plans(session: String, id: String, allowAdult: Boolean): List<Plan> {
        require(id.isCreatorId())
        val body = accountResponse(session, "plan.listCreator?creatorId=$id")
        return readAccountBody<WirePlans>(body, "プラン一覧を読み込めませんでした。").plans.mapNotNull {
            accountJson.decodeItem<WirePlan>(it)?.domain(allowAdult)
        }
    }

    suspend fun supportedCreators(session: String, showAdultContent: Boolean): SupportedCreators =
        parseSupportedCreators(accountResponse(session, "plan.listSupporting"), showAdultContent)

    suspend fun post(session: String, id: String, showAdultContent: Boolean): Detail {
        require(id.isPostId())
        val raw = try {
            accountJson.decodeFromString<Envelope<WireDetail>>(accountResponse(session, "post.info?postId=$id")).body.post
        } catch (_: SerializationException) {
            throw FanboxProblem("投稿の応答を読み込めませんでした。")
        }
        return buildPostDetail(raw, authenticated = true, allowAdultContent = showAdultContent)
    }

    suspend fun image(session: String, image: FanboxImage): ByteArray? =
        client.getFanboxImage(transport(session).sessionValue, image)

    suspend fun exportImage(session: String?, image: FanboxImage): ByteArray? =
        client.getFanboxImage(session?.let { transport(it).sessionValue }, image, limit = 48L * 1024 * 1024)

    suspend fun following(session: String, allowAdult: Boolean): List<Creator> {
        val result = readAccountBody<WireFollowing>(accountResponse(session, "creator.listFollowing"), "フォロー一覧を読み込めませんでした。")
        return result.creators.mapNotNull { accountJson.decodeItem<WireCreator>(it)?.domain(allowAdult) }.distinctBy { it.id }
    }

    suspend fun setFollow(session: String, owner: String, creatorUserId: String, following: Boolean) {
        require(JsonPrimitive(creatorUserId).numericId() != null && creatorUserId != owner)
        mutate(session, owner, if (following) "follow.create" else "follow.delete", buildJsonObject {
            put("creatorUserId", creatorUserId)
        })
    }

    suspend fun likePost(session: String, owner: String, postId: String) {
        require(postId.isPostId())
        val plainId = buildJsonObject { put("postId", postId) }
        val numericId = postId.toLongOrNull()?.let { number -> buildJsonObject { put("postId", number) } }
        mutate(session, owner, "post.likePost", numericId ?: plainId, alternateBody = plainId.takeIf { numericId != null })
    }

    suspend fun comments(session: String, postId: String, offset: Int = 0): FanboxComments {
        require(postId.isPostId() && offset >= 0)
        val result = readAccountBody<WireComments>(
            accountResponse(session, "post.getComments?postId=$postId&offset=$offset&limit=20"),
            "コメントを読み込めませんでした。",
        )
        val page = result.commentList ?: return FanboxComments(emptyList(), false, null)
        val next = page.nextUrl?.let { fanboxApiPage(it, "post.getComments") }
            ?.takeIf { it.parameters.getAll("postId") == listOf(postId) }
            ?.parameters?.get("offset")?.toIntOrNull()?.takeIf { it > offset }
        return FanboxComments(page.items.mapNotNull { accountJson.decodeItem<FanboxComment>(it) }, true, next)
    }

    suspend fun addComment(session: String, owner: String, postId: String, message: String) {
        require(postId.isPostId() && message.isNotBlank() && message.length <= 1_000)
        mutate(session, owner, "post.addComment", buildJsonObject {
            put("postId", postId)
            put("body", message)
        })
    }

    private suspend fun mutate(
        session: String, owner: String, endpoint: String, body: JsonObject, alternateBody: JsonObject? = null,
    ) {
        val transport = transport(session)
        transport.authLock.withLock {
            try {
                submit(transport, owner, endpoint, body, alternateBody)
            } finally {
                tryRotation(transport, owner)
            }
        }
    }

    private suspend fun submit(
        transport: FanboxSessionTransport, owner: String, endpoint: String, body: JsonObject, alternateBody: JsonObject?,
    ) {
        fun trace(message: String) {
            if (endpoint == "post.likePost") likeDiagnostic(message)
        }
        val metadata = verifyMetadata(transport, owner) ?: throw accountError(401)
        val token = verifiedCsrfToken(metadata.html, owner)
        var payload = body
        var response = transport.post(token, endpoint, payload)
        trace("submit ${response.diagnostic()}")
        if (response.status == 400 && response.error == "general_error" && alternateBody != null) {
            payload = alternateBody
            response = transport.post(token, endpoint, payload)
            trace("alternate payload ${response.diagnostic()}")
        }
        proofRequirement(response.status, response.error)?.let { challenge ->
            completeDeviceVerification(transport, metadata, challenge, ::trace)
            response = transport.post(token, endpoint, payload)
            trace("retry ${response.diagnostic()}")
        }
        if (!response.ok) throw accountError(response.status)
    }

    private suspend fun completeDeviceVerification(
        transport: FanboxSessionTransport, metadata: VerifiedMetadata, challenge: String, trace: (String) -> Unit = {},
    ) {
        val owner = metadata.account.id
        val token = verifiedCsrfToken(metadata.html, owner)
        val verified = try {
            val keys = deviceKey(owner)
            if (challenge == "pop_key_registration_required") {
                val registration = transport.verify(token, keys, register = true)
                trace("register ${registration?.diagnostic() ?: "challenge failed"}")
                registration?.ok == true
            } else {
                val proof = transport.verify(token, keys, register = false)
                trace("verify ${proof?.diagnostic() ?: "challenge failed"}")
                proof?.ok == true || (proof?.status in listOf(400, 403) &&
                    transport.verify(token, keys, register = true)?.ok == true)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            trace("device proof exception=${failure.javaClass.simpleName}")
            false
        }
        if (!verified) throw FanboxProblem("FANBOXの端末認証を完了できませんでした。再試行するか、公式ページでご確認ください。")
        transport.markDeviceVerified()
    }

    private suspend fun accountResponse(session: String, endpoint: String): String =
        accountResponseAt(session, "https://api.fanbox.cc/$endpoint")

    private suspend fun accountResponseAt(session: String, url: String): String {
        val transport = transport(session)
        suspend fun fetch(): Pair<Int, String> {
            val response = transport.get(url, "application/json")
            return response.status.value to response.bodyAsText()
        }

        val generation = transport.authGeneration
        val initial = fetch()
        if (initial.first == 200) {
            if (transport.pendingSession != null) transport.authLock.withLock { tryRotation(transport, transport.ownerId) }
            return initial.second
        }
        if (initial.first !in listOf(401, 403)) throw accountError(initial.first)
        return transport.authLock.withLock {
            var response = if (transport.authGeneration != generation) fetch() else initial
            if (response.first in listOf(401, 403)) {
                val verified = verifyMetadata(transport, transport.ownerId) ?: throw accountError(401)
                val challenge = deviceProofRequired(response.first, response.second)
                if (challenge != null) completeDeviceVerification(transport, verified, challenge)
                response = fetch()
                if (challenge == null) deviceProofRequired(response.first, response.second)?.let {
                    completeDeviceVerification(transport, verified, it)
                    response = fetch()
                }
            }
            tryRotation(transport, transport.ownerId)
            if (response.first != 200) throw accountError(response.first)
            response.second
        }
    }

    override fun close() = client.close()
}

internal fun fanboxHttpClient(mock: Interceptor? = null) = HttpClient(OkHttp) {
    if (mock != null) engine { config { addInterceptor(mock) } }
    followRedirects = false
    install(HttpTimeout) {
        connectTimeoutMillis = 8_000
        requestTimeoutMillis = 15_000
        socketTimeoutMillis = 12_000
    }
}

fun isFanboxSessionValue(value: String): Boolean =
    value.length in 1..1024 && value.all { it in '!'..'~' && it !in "\"\\,;" }

internal fun sessionCookie(value: String): String {
    require(isFanboxSessionValue(value))
    return "FANBOXSESSID=$value"
}

private val accountJson = Json { ignoreUnknownKeys = true }

private fun parseMetadata(html: String): WireMetadata {
    val metadata = Jsoup.parse(html).selectFirst("head meta[name=metadata][content]")?.attr("content")
        ?: throw FanboxProblem("FANBOX のログイン状態を確認できませんでした。")
    return try {
        accountJson.decodeFromString<WireMetadata>(metadata)
    } catch (_: SerializationException) {
        throw FanboxProblem("FANBOX のアカウント情報を読み込めませんでした。")
    }
}

internal fun verifiedCsrfToken(html: String, owner: String): String {
    val metadata = parseMetadata(html)
    val token = metadata.csrfToken
    if (metadata.context.user.userId.numericId() != owner || token.isNullOrBlank() ||
        token.length > 1_024 || token.any { it !in '!'..'~' }
    ) throw FanboxProblem("ログイン状態を確認できません。マイページで再確認してください。")
    return token
}

internal fun parseAccount(html: String): FanboxAccount? {
    val user = parseMetadata(html).context.user
    val id = user.userId?.contentOrNull ?: return null
    if (!id.matches(Regex("[1-9][0-9]{0,19}")) || user.name.isNullOrBlank()) {
        throw FanboxProblem("FANBOX のアカウント情報を確認できませんでした。")
    }
    return FanboxAccount(id, user.name, showAdultContent = user.showAdultContent == true, icon = user.iconUrl?.let { fanboxImage(it, adult = false) }?.url)
}

class FanboxHttpProblem(val status: Int, message: String) : FanboxProblem(message)

private fun accountError(status: Int) = FanboxHttpProblem(status, when (status) {
    400 -> "FANBOXがこの操作を受け付けませんでした（HTTP 400）。"
    401 -> "FANBOXのセッションが切れました。再ログインしてください。"
    403 -> "FANBOXの権限または追加認証が必要です（HTTP 403）。"
    429 -> "FANBOX へのアクセスが集中しています。時間をおいて再試行してください。"
    else -> "FANBOXでエラーが発生しました（HTTP $status）。"
})

@Serializable private data class WireMetadata(val context: WireAccountContext, val csrfToken: String? = null)
@Serializable private data class WireAccountContext(val user: WireAccount)
@Serializable private data class WireAccount(
    val userId: JsonPrimitive?,
    val name: String? = null,
    val iconUrl: String? = null,
    val showAdultContent: Boolean? = null,
)
@Serializable private data class WireTimeline(val items: List<JsonElement>, val nextUrl: String? = null)

internal fun parseAccountTimeline(
    body: String,
    showAdultContent: Boolean,
    source: AccountTimeline = AccountTimeline.Home,
): AccountFeed {
    val timeline = readAccountBody<WireTimeline>(body, "タイムラインの応答を読み込めませんでした。")
    val next = timeline.nextUrl?.takeIf(String::isNotBlank)?.let {
        val url = fanboxApiPage(it, source.endpoint)
            ?: throw FanboxProblem("FANBOX の次ページ URL を確認できませんでした。")
        AccountTimelinePage(url, source)
    }
    return mapAccountFeed(timeline.items, showAdultContent).copy(next = next)
}

private inline fun <reified T> readAccountBody(body: String, error: String): T = try {
    accountJson.decodeFromString<Envelope<T>>(body).body
} catch (_: SerializationException) {
    throw FanboxProblem(error)
}

private fun mapAccountFeed(items: List<JsonElement>, showAdultContent: Boolean): AccountFeed {
    val decoded = items.mapNotNull { accountJson.decodeItem<WirePost>(it) }.distinctBy { it.id }
    val allowed = decoded.mapNotNull { wire ->
        wire.domain(allowAdultTitle = showAdultContent)?.let { post -> post to wire.accountImages() }
    }
    return AccountFeed(
        posts = allowed.map { it.first },
        hiddenAdultCount = decoded.count { it.hasAdultContent == true && (!showAdultContent || it.isRestricted == null) },
        images = allowed.associate { (post, images) -> post.id to images },
    )
}

internal inline fun <reified T> Json.decodeItem(item: JsonElement): T? = try {
    decodeFromJsonElement(kotlinx.serialization.serializer<T>(), item)
} catch (_: SerializationException) {
    null
}

