package jp.fanbox.api

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MockFanboxTest {
    @Test
    fun exercisesPublicAndSignedInOperationsWithoutExternalData() = runBlocking {
        val bytes = byteArrayOf(1, 2, 3)
        val mock = MockFanbox(bytes)
        val owner = MockFanbox.users.first()
        val session = MockFanbox.session(owner.id)
        FanboxRepository(mock).use { repository ->
            assertEquals("小さな制作ノート", repository.post("101").post.title)
            assertEquals(2, repository.recommended().size)
            assertFalse(repository.post("103").readable)
            assertTrue(repository.creatorPages("sample-studio").isNotEmpty())
        }
        FanboxAccountApi({ error("Unexpected device auth request") }, mock).use { accounts ->
            assertEquals(owner, accounts.verify(session))
            val page = accounts.timeline(session, AccountTimeline.Home, showAdultContent = true)
            assertEquals(2, page.posts.size)
            assertTrue(accounts.timeline(session, AccountTimeline.Home, true, page.next).posts.isNotEmpty())
            assertTrue(accounts.post(session, "103", true).readable)
            assertEquals(false, accounts.post(session, "101", true).liked)
            accounts.likePost(session, owner.id, "101")
            assertEquals(true, accounts.post(session, "101", true).liked)
            assertArrayEquals(bytes, accounts.exportImage(session, fanboxImage(MockFanbox.ImageUrl, false)!!))
        }
    }
}

