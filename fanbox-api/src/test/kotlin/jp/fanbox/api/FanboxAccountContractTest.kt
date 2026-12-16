package jp.fanbox.api

import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FanboxAccountContractTest {
    @Test
    fun readsTheOfficialMetadataAndDistinguishesGuestFromAccount() {
        val member = page("""{"context":{"user":{"userId":"123456","name":"読者 &amp; 作家"}}}""")
        assertEquals(FanboxAccount("123456", "読者 & 作家"), parseAccount(member))
        assertNull(parseAccount(page("""{"context":{"user":{"userId":null,"name":""}}}""")))
    }

    @Test
    fun blockedOrMalformedPagesDoNotLookLikeAnExpiredSession() {
        assertThrows(FanboxProblem::class.java) { parseAccount("<html><head><title>Verify</title></head></html>") }
        assertThrows(FanboxProblem::class.java) { parseAccount(page("""{"context":{"user":{"name":"未知"}}}""")) }
        assertThrows(FanboxProblem::class.java) { parseAccount(page("""{"context":{"user":{"userId":"../private","name":"未知"}}}""")) }
    }

    @Test
    fun validatesSessionValuesBeforeTheyReachTheCookieHeader() {
        assertTrue(isFanboxSessionValue("fixture_0123-ABC%2B"))
        assertFalse(isFanboxSessionValue("fixture\r\nHost: example.org"))
        assertFalse(isFanboxSessionValue("fixture; extra=value"))
        assertFalse(isFanboxSessionValue(""))
    }

    @Test
    fun onlyUsesACsrfTokenBelongingToTheActiveAccount() {
        val member = page("""{"csrfToken":"fixture-token","context":{"user":{"userId":"123456","name":"読者"}}}""")
        assertEquals("fixture-token", verifiedCsrfToken(member, "123456"))
        assertThrows(FanboxProblem::class.java) { verifiedCsrfToken(member, "654321") }
        val unverified = page("""{"csrfToken":"bad\r\nheader","context":{"user":{"userId":"123456","name":"読者"}}}""")
        assertThrows(FanboxProblem::class.java) { verifiedCsrfToken(unverified, "123456") }
    }

    @Test
    fun timelineCursorStaysOnTheSameFanboxEndpoint() {
        fun response(url: String?) = """{"body":{"items":[],"nextUrl":${url?.let { "\"$it\"" } ?: "null"}}}"""
        val valid = "https://api.fanbox.cc/post.listHome?maxId=2"
        assertEquals(valid, parseAccountTimeline(response(valid), true).next?.url.toString())
        assertNull(parseAccountTimeline(response(null), true).next)
        listOf("https://example.invalid/post.listHome", "https://api.fanbox.cc/post.listSupporting", "https://evil@api.fanbox.cc/post.listHome").forEach {
            assertThrows(FanboxProblem::class.java) { parseAccountTimeline(response(it), true) }
        }
    }

    @Test
    fun preservesTheAccountAvatarFromFanboxMetadata() {
        val url = "https://i.pximg.net/user-profile/img/2026/01/01/00/00/00/100_fixture.jpg"
        val member = page("""{"context":{"user":{"userId":"123456","name":"読者","iconUrl":"$url"}}}""")
        assertEquals(url, parseAccount(member)?.icon)
        assertTrue(fanboxImage(url, adult = false)?.isPublic == true)
        assertNull(fanboxImage("https://i.pximg.net/img-original/example.jpg", adult = false))
    }

    @Test
    fun convertsTheDeviceProofToTheWebCryptoSignatureFormat() {
        val device = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val challenge = "fixture-challenge".toByteArray()
        val der = Signature.getInstance("SHA256withECDSA").run {
            initSign(device.private)
            update(challenge)
            sign()
        }
        val proof = p256Signature(der)
        assertEquals(64, proof.size)
        assertTrue(Signature.getInstance("SHA256withECDSAinP1363Format").run {
            initVerify(device.public)
            update(challenge)
            verify(proof)
        })
    }

    private fun page(metadata: String) = """<html><head><meta name="metadata" content='$metadata'></head></html>"""
}

