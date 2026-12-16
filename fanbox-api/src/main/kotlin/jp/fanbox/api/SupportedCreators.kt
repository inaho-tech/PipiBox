package jp.fanbox.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

const val FANBOX_SUPPORTING_URL = "https://www.fanbox.cc/creators/supporting"

data class SupportedCreators(val creators: List<SupportedCreator>, val unavailablePlans: Int)

data class SupportedCreator(
    val key: String,
    val creatorId: String?,
    val name: String?,
    val icon: FanboxImage?,
    val canOpenInApp: Boolean,
    val plans: List<SupportingPlan>,
) {
    val officialUrl: String
        get() = creatorId?.let { "$FANBOX_SUPPORTING_URL/@$it" } ?: FANBOX_SUPPORTING_URL
}

data class SupportingPlan(val title: String?, val fee: Int?)

private val plansJson = Json { ignoreUnknownKeys = true }

internal fun parseSupportedCreators(body: String, showAdultContent: Boolean = false): SupportedCreators {
    val items = try {
        plansJson.decodeFromString<Envelope<WirePlans>>(body).body.plans
    } catch (_: SerializationException) {
        throw FanboxProblem("支援プランの応答を読み込めませんでした。")
    }
    val valid = items.mapNotNull { item -> plansJson.decodeItem<WireSupportingPlan>(item)?.takeIf { it.id.isNotBlank() } }
    val creators = valid.distinctBy { it.id }.groupBy { plan ->
        val creator = plan.creatorId?.takeIf { it.isCreatorId() }
        val userId = plan.user?.userId?.takeIf { it.isPostId() }
        when {
            creator != null -> "creator:$creator"
            userId != null -> "user:$userId"
            else -> "plan:${plan.id}"
        }
    }.map { (key, plans) ->
        val showMedia = plans.all { it.hasAdultContent == false }
        val id = plans.firstNotNullOfOrNull { it.creatorId?.takeIf { value -> value.isCreatorId() } }
        SupportedCreator(
            key = key,
            creatorId = id,
            name = plans.firstNotNullOfOrNull { it.user?.name?.takeIf(String::isNotBlank) },
            icon = plans.firstNotNullOfOrNull { plan ->
                val adult = plan.hasAdultContent
                if (adult == null || (adult && !showAdultContent)) null
                else plan.user?.iconUrl?.let { fanboxAvatar(it, adult) }
            },
            canOpenInApp = id != null && (showMedia || (showAdultContent && plans.all { it.hasAdultContent != null })),
            plans = plans.map {
                SupportingPlan(
                    title = if (it.hasAdultContent == false) it.title?.takeIf(String::isNotBlank) else null,
                    fee = it.fee?.takeIf { amount -> amount > 0 },
                )
            },
        )
    }
    return SupportedCreators(creators, unavailablePlans = items.size - valid.size)
}

@Serializable
private data class WireSupportingPlan(
    val id: String,
    val creatorId: String? = null,
    val title: String? = null,
    val fee: Int? = null,
    val hasAdultContent: Boolean? = null,
    val user: WireSupportingUser? = null,
)

@Serializable
private data class WireSupportingUser(val userId: String? = null, val name: String? = null, val iconUrl: String? = null)

