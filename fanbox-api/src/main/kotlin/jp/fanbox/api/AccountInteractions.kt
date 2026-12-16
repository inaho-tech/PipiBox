package jp.fanbox.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

@Serializable
data class FanboxComment(
    val id: String,
    val body: String,
    val user: CommentAuthor? = null,
)

@Serializable
data class CommentAuthor(val name: String)

data class FanboxComments(val items: List<FanboxComment>, val acceptsComments: Boolean, val nextOffset: Int?)

@Serializable
internal data class WireComments(val commentList: WireCommentPage? = null)

@Serializable
internal data class WireCommentPage(val items: List<JsonElement>, val nextUrl: String? = null)

@Serializable
internal data class WireFollowing(val creators: List<JsonElement>)

internal fun JsonPrimitive?.numericId(): String? =
    this?.contentOrNull?.takeIf { it.matches(Regex("[1-9][0-9]{0,19}")) }

