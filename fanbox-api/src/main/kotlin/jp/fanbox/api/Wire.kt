package jp.fanbox.api

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

@Serializable internal data class Envelope<T>(val body: T)
@Serializable internal data class WireUser(val name: String? = null, val iconUrl: String? = null, val userId: JsonPrimitive? = null)
@Serializable internal data class WireCreator(
    val creatorId: String,
    val user: WireUser? = null,
    val hasAdultContent: Boolean? = null,
    val description: String? = null,
    val coverImageUrl: String? = null,
    val isFollowed: Boolean? = null,
    val profileLinks: List<String> = emptyList(),
) {
    fun domain(allowAdultProfile: Boolean = false, authenticated: Boolean = false): Creator? {
        if (!creatorId.isCreatorId() || hasAdultContent == null || (hasAdultContent && !allowAdultProfile)) return null
        val name = user?.name?.takeIf(String::isNotBlank) ?: return null
        val avatar = if (authenticated) user.iconUrl?.let { fanboxAvatar(it, adult = hasAdultContent) } else null
        if (hasAdultContent) return Creator(
            creatorId, name, null, null, null, emptyList(), adult = true,
            userId = user.userId.numericId(), followed = isFollowed, accountIcon = avatar,
        )
        return Creator(creatorId, name, user.iconUrl?.secureUrl(), coverImageUrl?.secureUrl(), description,
            profileLinks.mapNotNull { it.webUrl() }, userId = user.userId.numericId(), followed = isFollowed, accountIcon = avatar)
    }
}

@Serializable internal data class WireCreators(val creators: List<JsonElement>, val nextPage: Int? = null)
@Serializable internal data class WirePosts(val posts: List<JsonElement>)
@Serializable internal data class WirePages(val pageUrls: List<String>)
@Serializable internal data class WireDetail(val post: JsonObject)
@Serializable internal data class WirePlans(val plans: List<JsonElement>)
@Serializable internal data class WirePlan(
    val title: String, val fee: Int, val description: String? = null,
    val id: JsonPrimitive? = null,
    val coverImageUrl: String? = null, val hasAdultContent: Boolean? = null,
) {
    fun domain(allowAdult: Boolean = false): Plan? {
        val adult = hasAdultContent ?: return null
        if (adult && !allowAdult) return null
        val cover = coverImageUrl?.secureUrl()
        return Plan(
            title, fee, description, cover.takeUnless { adult },
            id = id.numericId(),
            accountCover = cover?.takeIf { adult }?.let { fanboxImage(it, adult = true, accountOnly = true) },
        )
    }
}

@Serializable internal data class WireCover(val url: String? = null)
@Serializable internal data class WireAdjacent(val id: String)
@Serializable internal data class WirePost(
    val id: String, val creatorId: String, val title: String,
    val user: WireUser? = null,
    val publishedDatetime: String? = null,
    val updatedDatetime: String? = null,
    val cover: WireCover? = null,
    val coverImageUrl: String? = null,
    val excerpt: String? = null,
    val type: String? = null,
    val feeRequired: Int? = null,
    val isRestricted: Boolean? = null,
    val hasAdultContent: Boolean? = null,
    val isLiked: Boolean? = null,
    val likeCount: Int? = null,
    val commentCount: Int? = null,
    val tags: List<String> = emptyList(),
    val body: JsonElement? = null,
    val prevPost: WireAdjacent? = null,
    val nextPost: WireAdjacent? = null,
) {
    fun accountImages(): AccountPostImages {
        val adult = hasAdultContent == true
        val icon = user?.iconUrl?.let { fanboxAvatar(it, adult) }
        val image = if (isRestricted == false) {
            listOfNotNull(coverImageUrl, cover?.url).firstNotNullOfOrNull { fanboxImage(it, adult, accountOnly = feeRequired != 0) }
        } else restrictedPreview()
        return AccountPostImages(icon, image)
    }

    fun restrictedPreview(): FanboxImage? = if (hasAdultContent == true && isRestricted == true) {
        listOfNotNull(coverImageUrl, cover?.url).firstNotNullOfOrNull { restrictedAdultCover(it, id) }
    } else null

    fun domain(allowAdultTitle: Boolean = false): Post? {
        if (!id.isPostId() || !creatorId.isCreatorId() || hasAdultContent == null) return null
        if (hasAdultContent && (!allowAdultTitle || isRestricted == null)) return null
        val previewAllowed = feeRequired == 0 && isRestricted == false && !hasAdultContent
        return Post(
            id, creatorId, user?.name, user?.iconUrl?.secureUrl()?.takeUnless { hasAdultContent },
            title, publishedDatetime, updatedDatetime,
            if (previewAllowed) (coverImageUrl ?: cover?.url)?.secureUrl() else null,
            excerpt.takeIf { previewAllowed }, type, feeRequired, isRestricted != false,
            likeCount, commentCount, if (hasAdultContent) emptyList() else tags, adult = hasAdultContent,
        )
    }
}

@Serializable internal data class WireContent(
    val text: String? = null,
    val video: WireEmbed? = null,
    val images: List<JsonElement> = emptyList(),
    val files: List<JsonElement> = emptyList(),
    val blocks: List<JsonElement> = emptyList(),
    val imageMap: Map<String, JsonElement> = emptyMap(),
    val fileMap: Map<String, JsonElement> = emptyMap(),
    val urlEmbedMap: Map<String, JsonElement> = emptyMap(),
    val embedMap: Map<String, JsonElement> = emptyMap(),
)
@Serializable internal data class WireBlock(
    val type: String, val text: String? = null, val imageId: String? = null,
    val fileId: String? = null, val embedId: String? = null, val urlEmbedId: String? = null,
    val links: List<WireLink> = emptyList(),
)
@Serializable internal data class WireLink(val offset: Int, val length: Int, val url: String)
@Serializable internal data class WireImage(
    val thumbnailUrl: String? = null, val originalUrl: String? = null,
    val width: Int? = null, val height: Int? = null,
) {
    fun domain(): Block.Image? {
        val original = originalUrl?.secureUrl() ?: return null
        val ratio = if (width != null && height != null && width > 0 && height > 0) width.toFloat() / height else null
        return Block.Image(thumbnailUrl?.secureUrl() ?: original, original, ratio)
    }
}
@Serializable internal data class WireUrl(
    val url: String? = null,
    val html: String? = null,
    val postInfo: JsonElement? = null,
    val title: String? = null,
    val description: String? = null,
    val thumbnailUrl: String? = null,
)
@Serializable internal data class WireEmbed(
    val serviceProvider: String? = null, val videoId: String? = null, val contentId: String? = null,
    val url: String? = null, val html: String? = null,
    val title: String? = null, val description: String? = null, val thumbnailUrl: String? = null,
)

