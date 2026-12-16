package jp.fanbox.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SupportingContractTest {
    @Test
    fun readsCurrentCreatorPlansWithoutRequiringAnyPosts() {
        val result = parseSupportedCreators(
            """{"body":{"plans":[
                {"id":"1","creatorId":"creator-a","title":"応援","fee":500,"hasAdultContent":false,
                 "user":{"userId":"42","name":"作者","iconUrl":"https://example.org/icon.png"}},
                {"id":"2","creatorId":"creator-a","title":"応援プラス","fee":1000,"hasAdultContent":false},
                {"id":"3","creatorId":null,"title":"以前の限定プラン","fee":200,"hasAdultContent":true,
                 "user":{"userId":"46","name":"別の作者","iconUrl":"https://example.org/restricted.png"}}
            ]}}""",
        )
        val (creator, withoutId) = result.creators
        assertEquals(0, result.unavailablePlans)
        assertEquals("creator-a", creator.creatorId)
        assertEquals("作者", creator.name)
        assertEquals(listOf(500, 1000), creator.plans.map { it.fee })
        assertTrue(creator.canOpenInApp)
        assertEquals(FANBOX_SUPPORTING_URL, withoutId.officialUrl)
        assertEquals("別の作者", withoutId.name)
        assertFalse(withoutId.canOpenInApp)
        assertNull(withoutId.icon)
        assertNull(withoutId.plans.single().title)
    }

    @Test
    fun distinguishesAnEmptyPlanListFromAnUnreadableResponse() {
        assertEquals(SupportedCreators(emptyList(), 0), parseSupportedCreators("""{"body":{"plans":[]}}"""))
        assertEquals(SupportedCreators(emptyList(), 1), parseSupportedCreators("""{"body":{"plans":[{"unknown":1}]}}"""))
        assertThrows(FanboxProblem::class.java) { parseSupportedCreators("""{"error":"general_error"}""") }
    }

    @Test
    fun showsTheTitleOfSupporterPostsWithoutPrivatePreviewData() {
        val response = """{"body":{"items":[
            {"id":"20","creatorId":"creator-a","title":"近況","feeRequired":500,"hasAdultContent":false,
             "isRestricted":false,"excerpt":"限定本文","coverImageUrl":"https://example.org/private.png"},
            {"id":"21","creatorId":"creator-a","title":"公開","feeRequired":0,"hasAdultContent":false,"isRestricted":false}
        ]}}"""
        val posts = parseAccountTimeline(response, showAdultContent = false).posts
        assertEquals(listOf("20", "21"), posts.map { it.id })
        assertEquals("近況", posts.first().title)
        assertNull(posts.first().excerpt)
        assertNull(posts.first().cover)
        assertFalse(posts.first().canRead)
    }
}

