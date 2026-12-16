package jp.fanbox.api

import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.jsoup.nodes.Entities

/** A local fixture transport. It never calls the interceptor's network chain. */
class MockFanbox(private val image: ByteArray, private val avatar: ByteArray = image) : Interceptor {
    private val liked = ConcurrentHashMap<String, MutableSet<String>>()
    private val followed = ConcurrentHashMap<String, MutableSet<String>>()
    private val replies = ConcurrentHashMap<String, List<JsonObject>>()
    private val creators = mapOf("sample-studio" to "サンプル制作室", "paper-note" to "紙とノート")
    private val posts = listOf(
        FixturePost("101", "sample-studio", "小さな制作ノート", "2026-12-12", hasImage = true),
        FixturePost("102", "paper-note", "今週のニュース", "2026-12-10"),
        FixturePost("103", "sample-studio", "支援者向けの作業ログ", "2026-12-08", hasImage = true, fee = 500),
        FixturePost("104", "paper-note", "スケッチの記録", "2026-11-23", fee = 300, locked = true),
    )

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url
        val owner = users.firstOrNull { user -> request.header("Cookie").orEmpty().split(';').any {
            it.trim() == "FANBOXSESSID=${session(user.id)}"
        } }
        if (url.host == "www.fanbox.cc") {
            val metadata = buildJsonObject {
                put("csrfToken", "fixture-token")
                putJsonObject("context") { put("user", owner?.let(::userJson) ?: buildJsonObject { put("userId", kotlinx.serialization.json.JsonNull) }) }
            }
            return response(request, 200, "<head><meta name=\"metadata\" content=\"${Entities.escape(metadata.toString()).replace("\"", "&quot;")}\"></head>"
                .toByteArray(), "text/html")
        }
        if (url.host == "downloads.fanbox.cc" && url.encodedPath.startsWith("/images/mock/")) {
            return response(request, 200, if (request.url.toString() == AvatarUrl) avatar else image, "image/png")
        }
        if (url.host != "api.fanbox.cc") return failure(request)
        val endpoint = url.encodedPath.removePrefix("/")
        val creatorId = url.queryParameter("creatorId").orEmpty()
        val postId = url.queryParameter("postId").orEmpty()
        val data = if (request.method == "POST") request.body?.let { body ->
            val buffer = Buffer()
            body.writeTo(buffer)
            Json.parseToJsonElement(buffer.readUtf8()) as? JsonObject
        }.orEmpty() else emptyMap()
        fun argument(name: String) = (data[name] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val signedIn = owner != null
        val payload = when (endpoint) {
            "creator.get" -> if (creatorId in creators) creatorJson(creatorId, owner?.id) else null
            "creator.search" -> buildJsonObject {
                val query = url.queryParameter("q").orEmpty()
                put("creators", JsonArray(creators.filter { (id, name) -> id.contains(query, true) || name.contains(query, true) }
                    .keys.map { creatorJson(it, owner?.id) }))
            }
            "creator.listRecommended" -> buildJsonObject { put("creators", JsonArray(creators.keys.map { creatorJson(it, owner?.id) })) }
            "creator.listFollowing" -> buildJsonObject {
                put("creators", JsonArray(follows(owner?.id).map { creatorJson(it, owner?.id) }))
            }
            "post.paginateCreator" -> buildJsonObject {
                put("pageUrls", JsonArray(posts.filter { it.creator == creatorId }.map { it.date.take(7) }.distinct().map { month ->
                    JsonPrimitive("https://api.fanbox.cc/post.listCreator?creatorId=$creatorId&firstPublishedDatetime=${month}-28")
                }))
            }
            "post.listCreator" -> buildJsonObject {
                val month = url.queryParameter("firstPublishedDatetime").orEmpty().take(7)
                put("posts", JsonArray(posts.filter { it.creator == creatorId && it.date.startsWith(month) }.map { postJson(it, owner?.id) }))
            }
            "post.listHome", "post.listSupporting" -> buildJsonObject {
                val entries = if (endpoint == "post.listSupporting") posts.filter { it.creator == "sample-studio" } else posts
                val second = url.queryParameter("page") == "2"
                put("items", JsonArray((if (second) entries.drop(2) else entries.take(2)).map { postJson(it, owner?.id) }))
                if (!second && entries.size > 2) put("nextUrl", "https://api.fanbox.cc/$endpoint?page=2")
            }
            "post.info" -> posts.firstOrNull { it.id == postId }?.let { post ->
                buildJsonObject { put("post", postJson(post, owner?.id, detail = true)) }
            }
            "plan.listCreator", "plan.listSupporting" -> buildJsonObject {
                val id = if (endpoint == "plan.listSupporting") "sample-studio" else creatorId
                put("plans", JsonArray(if (id in creators) listOf(planJson(id)) else emptyList()))
            }
            "post.likePost" -> if (!signedIn || posts.none { it.id == argument("postId") }) null else {
                likes(owner.id).add(argument("postId"))
                buildJsonObject {}
            }
            "follow.create", "follow.delete" -> if (!signedIn) null else {
                val creator = creators.keys.firstOrNull { creatorUserId(it) == argument("creatorUserId") }
                if (creator != null) {
                    if (endpoint == "follow.create") follows(owner.id).add(creator) else follows(owner.id).remove(creator)
                }
                buildJsonObject {}
            }
            "post.getComments" -> buildJsonObject {
                putJsonObject("commentList") {
                    put("items", JsonArray(listOf(comment("1", "モック投稿へのコメント例です。", "サンプル読者")) + replies[postId].orEmpty()))
                }
            }
            "post.addComment" -> if (!signedIn) null else {
                replies.compute(argument("postId")) { _, previous ->
                    val items = previous.orEmpty()
                    items + comment((items.size + 2).toString(), argument("body"), owner.name)
                }
                buildJsonObject {}
            }
            else -> null
        }
        return if (payload == null) failure(request) else response(request, 200, buildJsonObject { put("body", payload) }.toString().toByteArray(), "application/json")
    }

    private fun likes(id: String?) = liked.computeIfAbsent(id.orEmpty()) { ConcurrentHashMap.newKeySet<String>().apply {
        if (id != null) add("102")
    } }

    private fun follows(id: String?) = followed.computeIfAbsent(id.orEmpty()) { ConcurrentHashMap.newKeySet<String>().apply {
        if (id != null) add("paper-note")
    } }

    private fun creatorUserId(id: String) = if (id == "sample-studio") "91000011" else "91000012"

    private fun creatorJson(id: String, owner: String?) = buildJsonObject {
        put("creatorId", id)
        put("hasAdultContent", false)
        put("isFollowed", id in follows(owner))
        put("description", "UI確認用のモックプロフィールです。")
        put("coverImageUrl", ImageUrl)
        put("user", userJson(FanboxAccount(creatorUserId(id), creators.getValue(id), icon = AvatarUrl)))
    }

    private fun userJson(user: FanboxAccount) = buildJsonObject {
        put("userId", user.id)
        put("name", user.name)
        put("showAdultContent", user.showAdultContent)
        put("iconUrl", user.icon ?: AvatarUrl)
    }

    private fun postJson(post: FixturePost, owner: String?, detail: Boolean = false): JsonObject = buildJsonObject {
        val restricted = post.locked || (owner == null && post.fee > 0)
        put("id", post.id)
        put("creatorId", post.creator)
        put("title", post.title)
        put("publishedDatetime", "${post.date}T12:00:00+09:00")
        put("updatedDatetime", "${post.date}T12:00:00+09:00")
        put("feeRequired", post.fee)
        put("hasAdultContent", false)
        put("isRestricted", restricted)
        put("isLiked", post.id in likes(owner))
        put("likeCount", if (post.id in likes(owner)) 13 else 12)
        put("commentCount", 1)
        put("type", "article")
        put("excerpt", "検索、ブックマーク、保存を確認できるモック投稿です。")
        if (post.hasImage) put("coverImageUrl", ImageUrl)
        put("user", userJson(FanboxAccount(creatorUserId(post.creator), creators.getValue(post.creator), icon = AvatarUrl)))
        if (detail && !restricted) putJsonObject("body") {
            put("blocks", JsonArray(buildList {
                add(textBlock("制作の記録", "header"))
                add(textBlock("検索の確認用です。検索すると、この段落で検索が3回見つかります。"))
                if (post.hasImage) add(buildJsonObject { put("type", "image"); put("imageId", "sample") })
                add(textBlock("続きの段落にも検索という語があります。"))
                if (post.id != "102") add(textBlock("関連投稿 https://www.fanbox.cc/@paper-note/posts/102"))
            }))
            if (post.hasImage) putJsonObject("imageMap") {
                putJsonObject("sample") {
                    put("thumbnailUrl", ImageUrl)
                    put("originalUrl", ImageUrl)
                    put("width", 800)
                    put("height", 480)
                }
            }
        }
    }

    private fun textBlock(text: String, type: String = "p") = buildJsonObject { put("type", type); put("text", text) }

    private fun planJson(id: String) = buildJsonObject {
        put("id", "1")
        put("creatorId", id)
        put("title", "モック応援プラン")
        put("description", "支援画面を確認するためのサンプルです。")
        put("fee", if (id == "sample-studio") 500 else 300)
        put("hasAdultContent", false)
        put("coverImageUrl", ImageUrl)
        put("user", userJson(FanboxAccount(creatorUserId(id), creators.getValue(id), icon = AvatarUrl)))
    }

    private fun comment(id: String, text: String, author: String) = buildJsonObject {
        put("id", id)
        put("body", text)
        putJsonObject("user") { put("name", author) }
    }

    private fun failure(request: Request) = response(request, 404, """{"error":"fixture_not_found"}""".toByteArray(), "application/json")

    private fun response(request: Request, code: Int, body: ByteArray, type: String) = Response.Builder()
        .request(request).protocol(Protocol.HTTP_1_1).code(code).message("Mock FANBOX")
        .header("Content-Type", type).body(body.toResponseBody(type.toMediaType())).build()

    private data class FixturePost(
        val id: String, val creator: String, val title: String, val date: String,
        val hasImage: Boolean = false, val fee: Int = 0, val locked: Boolean = false,
    )

    companion object {
        const val AvatarUrl = "https://downloads.fanbox.cc/images/mock/avatar.png"
        const val ImageUrl = "https://downloads.fanbox.cc/images/mock/sample.png"
        val users = listOf(
            FanboxAccount("91000001", "モックユーザー", showAdultContent = true, icon = AvatarUrl),
            FanboxAccount("91000002", "モック読者", icon = AvatarUrl),
        )

        fun session(id: String) = "fixture-$id"
    }
}

