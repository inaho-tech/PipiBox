package jp.fanbox.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountTimelineVisibilityTest {
    @Test
    fun showsLockedAdultTitlesOnlyWhenAdultVisibilityIsAllowed() {
        val body = """{"body":{"items":[
            {"id":"1","creatorId":"official","title":"公開","feeRequired":0,"isRestricted":false,"hasAdultContent":false},
            {"id":"2","creatorId":"official","title":"年齢制限あり","feeRequired":0,"isRestricted":false,"hasAdultContent":true,
             "excerpt":"プレビュー","coverImageUrl":"https://example.org/cover.png","tags":["タグ"]},
            {"id":"3","creatorId":"official","title":"閲覧制限中","feeRequired":500,"isRestricted":true,"hasAdultContent":true,
             "excerpt":"限定プレビュー","coverImageUrl":"https://downloads.fanbox.cc/images/post/3/cover.jpg","tags":["限定タグ"],
             "cover":{"url":"https://pixiv.pximg.net/c/1200x630_90_a2_g5/fanbox/public/images/post/3/cover/preview.jpg"}},
            {"id":"4","creatorId":"official","title":"区分不明","feeRequired":0,"isRestricted":false},
            {"id":"5","creatorId":"official","title":"閲覧権限不明","feeRequired":500,"hasAdultContent":true}
        ]}}"""

        val hidden = parseAccountTimeline(body, showAdultContent = false)
        assertEquals(listOf("1"), hidden.posts.map { it.id })
        assertEquals(3, hidden.hiddenAdultCount)

        val allowed = parseAccountTimeline(body, showAdultContent = true)
        assertEquals(listOf("1", "2", "3"), allowed.posts.map { it.id })
        assertEquals(1, allowed.hiddenAdultCount)
        val adult = allowed.posts.last()
        assertTrue(adult.adult)
        assertTrue(adult.restricted)
        assertEquals(500, adult.fee)
        assertFalse(adult.canRead)
        assertNull(adult.excerpt)
        assertNull(adult.cover)
        val preview = requireNotNull(allowed.images.getValue(adult.id).cover)
        assertTrue(preview.adult)
        assertFalse(preview.isPublic)
        assertEquals("3", preview.publicCoverPostId)
        assertNull(hidden.images[adult.id])
        assertTrue(adult.tags.isEmpty())
    }

    @Test
    fun readsAdultVisibilityFromTheOfficialAccountMetadata() {
        val html = """<html><head><meta name="metadata" content='{"context":{"user":{"userId":"123","name":"読者","showAdultContent":true}}}'></head></html>"""
        assertTrue(requireNotNull(parseAccount(html)).showAdultContent)
        assertFalse(requireNotNull(parseAccount(html.replace(",\"showAdultContent\":true", ""))).showAdultContent)
    }
}

