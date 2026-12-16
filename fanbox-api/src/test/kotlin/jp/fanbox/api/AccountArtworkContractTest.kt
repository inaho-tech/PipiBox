package jp.fanbox.api

import java.net.URI
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountArtworkContractTest {
    @Test
    fun includesTheCoverOfAnAuthorizedPaidPostOnlyInTheAccountFeed() {
        val unlocked = """{"body":{"items":[{
            "id":"20","creatorId":"official","title":"支援者向け","feeRequired":500,
            "isRestricted":false,"hasAdultContent":false,
            "cover":{"url":"https://pixiv.pximg.net/c/thumbnail/fanbox/public/images/post/20/cover/example.jpg"}
        }]}}"""
        val feed = parseAccountTimeline(unlocked, showAdultContent = false)
        assertFalse(feed.posts.single().canRead)
        assertNull(feed.posts.single().cover)
        val authorized = requireNotNull(feed.images.getValue("20").cover)
        assertFalse(authorized.isPublic)
        val restricted = parseAccountTimeline(unlocked.replace("false,\"hasAdultContent", "true,\"hasAdultContent"), false)
        assertNull(restricted.images.getValue("20").cover)
    }

    @Test
    fun restrictsAdultCreatorIconsToTheOfficialAccountPreference() {
        val body = """{"body":{"plans":[{
            "id":"8","creatorId":"official","fee":500,"hasAdultContent":true,
            "user":{"userId":"21","name":"作者","iconUrl":"https://pixiv.pximg.net/c/thumb/fanbox/public/images/user/21/icon/example.jpg"}
        }]}}"""
        assertNull(parseSupportedCreators(body).creators.single().icon)
        val icon = requireNotNull(parseSupportedCreators(body, showAdultContent = true).creators.single().icon)
        assertTrue(icon.adult)
        assertTrue(icon.avatar)
        assertFalse(icon.isPublic)
    }

    @Test
    fun rendersPaidDetailsOnlyForAnAuthenticatedAndAuthorizedSession() {
        val body = """{
            "id":"20","creatorId":"official","title":"支援者向け","feeRequired":500,
            "isRestricted":false,"hasAdultContent":false,"body":{"text":"閲覧できる本文"}
        }"""
        val raw = Json.parseToJsonElement(body).jsonObject
        assertFalse(buildPostDetail(raw).readable)
        val detail = buildPostDetail(raw, authenticated = true)
        assertTrue(detail.readable)
        assertTrue(detail.accountMedia)
        assertEquals("閲覧できる本文", (detail.content.single() as Block.Text).value)

        val restricted = Json.parseToJsonElement(body.replace("false,\"hasAdultContent", "true,\"hasAdultContent")).jsonObject
        assertTrue(buildPostDetail(restricted, authenticated = true).content.isEmpty())

        val adult = Json.parseToJsonElement(body.replace("\"hasAdultContent\":false", "\"hasAdultContent\":true")).jsonObject
        assertThrows(FanboxProblem::class.java) { buildPostDetail(adult, authenticated = true) }
        assertTrue(buildPostDetail(adult, authenticated = true, allowAdultContent = true).readable)

        val lockedAdult = Json.parseToJsonElement(body.replace("\"isRestricted\":false,\"hasAdultContent\":false",
            "\"isRestricted\":true,\"hasAdultContent\":true")).jsonObject
        assertThrows(FanboxProblem::class.java) { buildPostDetail(lockedAdult, allowAdultContent = true) }
        val locked = buildPostDetail(lockedAdult, authenticated = true, allowAdultContent = true)
        assertTrue(locked.post.restricted)
        assertFalse(locked.readable)
        assertTrue(locked.content.isEmpty())
        assertNull(locked.previewArtwork)
    }

    @Test
    fun acceptsTrustedImageDestinationsWithoutAcceptingCredentialsOrOtherHosts() {
        val image = "https://downloads.fanbox.cc/images/post/20/w/1200/example.jpg"
        assertEquals(URI(image), imageDestination(image))
        assertNull(imageDestination("http://downloads.fanbox.cc/images/post/20/example.jpg"))
        assertNull(imageDestination("https://downloads.fanbox.cc.example.org/images/post/20/example.jpg"))
        assertNull(imageDestination("https://account@downloads.fanbox.cc/images/post/20/example.jpg"))
        assertNull(imageDestination("https://downloads.fanbox.cc/images/%2e%2e/control"))
        assertNull(imageDestination("https://pixiv.pximg.net/fanbox/public/files/example.zip"))
    }

    @Test
    fun lockedAdultDetailUsesOnlyTheReturnedPublicCoverForThatPost() {
        val cover = "https://pixiv.pximg.net/fanbox/public/images/post/20/cover/preview.jpg"
        val raw = Json.parseToJsonElement("""{
            "id":"20","creatorId":"official","title":"支援者向け","feeRequired":500,
            "isRestricted":true,"hasAdultContent":true,"coverImageUrl":"$cover",
            "body":{"text":"支援者向け本文"}
        }""").jsonObject
        val detail = buildPostDetail(raw, authenticated = true, allowAdultContent = true)
        assertFalse(detail.readable)
        assertTrue(detail.content.isEmpty())
        assertEquals(cover, detail.previewArtwork?.url)
        assertNull(restrictedAdultCover(cover, "21"))
        assertNull(restrictedAdultCover("$cover?token=fixture", "20"))
        assertNull(restrictedAdultCover(cover.replace("/public/", "/private/"), "20"))
        assertNull(restrictedAdultCover(cover.replace("/cover/", "/image/"), "20"))
    }
}

