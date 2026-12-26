package jp.fanbox.api

import java.security.KeyPairGenerator
import java.security.spec.ECGenParameterSpec
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionRecoveryTest {
    private val owner = "91000001"
    private val html = """<head><meta name="metadata" content='{"context":{"user":{"userId":"91000001","name":"Test"}}}'></head>"""
    private val rotation = "FANBOXSESSID=fresh; Domain=fanbox.cc; Path=/; Secure; HttpOnly"

    @Test
    fun apiRotationSurvivesATemporaryVerificationFailure() = runBlocking {
        var checks = 0
        var oldUsable = true
        val requests = Interceptor { chain ->
            val request = chain.request()
            val fresh = request.header("Cookie") == "FANBOXSESSID=fresh"
            when {
                request.url.host == "api.fanbox.cc" -> {
                    oldUsable = false
                    request.reply(200, """{"body":{"creators":[]}}""", rotation)
                }
                fresh && ++checks == 1 -> throw java.io.IOException("Offline")
                fresh || oldUsable -> request.reply(200, html, type = "text/html")
                else -> request.reply(401, "")
            }
        }
        FanboxAccountApi({ error("unexpected proof") }, fanboxHttpClient(requests)).use { api ->
            assertEquals(owner, api.verify("initial")?.id)
            api.searchCreators("initial", "test", 1, false)
            assertEquals("initial", api.currentSession("initial"))
            assertEquals("fresh", api.verifySession("initial", owner)?.session)
            assertEquals("fresh", api.currentSession("initial"))
            assertEquals(2, checks)
        }
    }

    @Test
    fun browserRotationRejectsDifferentOwnersAndStaleUpdates() = runBlocking {
        val requests = Interceptor { chain ->
            val request = chain.request()
            val content = if (request.header("Cookie") == "FANBOXSESSID=other") html.replace(owner, "91000002") else html
            request.reply(200, content, type = "text/html")
        }
        FanboxAccountApi({ error("unexpected proof") }, fanboxHttpClient(requests)).use { api ->
            api.verify("initial")
            api.refreshFromBrowser("initial", "other", owner)
            assertEquals("initial", api.currentSession("initial"))
            api.refreshFromBrowser("initial", "fresh", owner)
            api.refreshFromBrowser("initial", "stale", owner)
            assertEquals("fresh", api.currentSession("initial"))
            api.forgetSession("fresh")
            api.refreshFromBrowser("fresh", "stale", owner)
            assertEquals("fresh", api.currentSession("fresh"))
        }
    }

    @Test
    fun concurrentApiRotationOnlyConfirmsOnce() = runBlocking {
        val confirmations = java.util.concurrent.atomic.AtomicInteger()
        val requests = Interceptor { chain ->
            val request = chain.request()
            if (request.url.host == "api.fanbox.cc") {
                request.reply(200, """{"body":{"creators":[]}}""", rotation)
            } else {
                if (request.header("Cookie") == "FANBOXSESSID=fresh") confirmations.incrementAndGet()
                request.reply(200, html, type = "text/html")
            }
        }
        FanboxAccountApi({ error("unexpected proof") }, fanboxHttpClient(requests)).use { api ->
            api.verify("initial")
            kotlinx.coroutines.coroutineScope {
                repeat(5) { launch { api.searchCreators("initial", "test", 1, false) } }
            }
            assertEquals("fresh", api.currentSession("initial"))
            assertEquals(1, confirmations.get())
        }
    }

    @Test
    fun authenticatedCreatorSearchKeepsAdultProfilesOnlyWhenAllowed() = runBlocking {
        val query = "創作者 & 絵"
        val session = "fixture-session"
        val body = """{"body":{"creators":[{"creatorId":"all-ages","user":{"name":"一般"},"hasAdultContent":false},
            {"creatorId":"adult-creator","user":{"name":"年齢制限あり","iconUrl":"https://downloads.fanbox.cc/images/icon.jpg"},
            "hasAdultContent":true,"description":"限定プロフィール"}],"nextPage":3}}"""
        val requests = Interceptor { chain ->
            val request = chain.request()
            assertEquals("/creator.search", request.url.encodedPath)
            assertEquals(query, request.url.queryParameter("q"))
            assertEquals("2", request.url.queryParameter("page"))
            assertEquals("FANBOXSESSID=$session", request.header("Cookie"))
            request.reply(200, body)
        }
        FanboxAccountApi({ error("No device verification expected") }, fanboxHttpClient(requests)).use { api ->
            val withAdult = api.searchCreators(session, query, 2, allowAdult = true)
            val withoutAdult = api.searchCreators(session, query, 2, allowAdult = false)
            assertEquals(listOf("all-ages", "adult-creator"), withAdult.items.map { it.id })
            assertEquals(listOf("all-ages"), withoutAdult.items.map { it.id })
            assertEquals(3, withAdult.nextPage)
            val adult = withAdult.items.last()
            assertEquals(null, adult.description)
            assertTrue(adult.accountIcon?.avatar == true)
        }
    }

    @Test
    fun paidPostRetriesAfterOfficialDeviceVerificationAndReusesTheCookie() = runBlocking {
        val fixture = MockFanbox(byteArrayOf(1))
        val mockUser = MockFanbox.users.first()
        var blockedReads = 0
        var registrations = 0
        val requests = Interceptor { chain ->
            val request = chain.request()
            when (request.url.encodedPath) {
                "/post.info" -> if (request.header("Cookie").orEmpty().contains("fixture_proof=verified")) {
                    fixture.intercept(chain)
                } else {
                    blockedReads++
                    request.reply(403, """{"error":"pop_key_registration_required"}""")
                }
                "/pop.createChallenge" -> request.reply(200, """{"body":{"challenge":"test-proof"}}""")
                "/pop.registerKey" -> {
                    registrations++
                    request.reply(200, """{"body":{}}""",
                        "fixture_proof=verified; Domain=fanbox.cc; Path=/; Secure; HttpOnly")
                }
                else -> fixture.intercept(chain)
            }
        }
        FanboxAccountApi({
            assertEquals(mockUser.id, it)
            KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        }, fanboxHttpClient(requests)).use { api ->
            val session = MockFanbox.session(mockUser.id)
            assertEquals(mockUser.id, api.verifySession(session)?.account?.id)
            assertTrue(api.post(session, "103", true).readable)
            assertTrue(api.post(session, "103", true).readable)
            assertEquals(1, blockedReads)
            assertEquals(1, registrations)
        }
    }

    @Test
    fun sessionRotationRequiresAnExplicitDomainCookieAndTheSameAccount() = runBlocking {
        val metadata = """<head><meta name="metadata" content='{"context":{"user":{"userId":"91000001","name":"確認用"}}}'></head>"""
        val otherMetadata = metadata.replace("91000001", "91000002")
        val oldSession = "fixture-old"
        val newSession = "fixture-new"
        val header = "FANBOXSESSID=$newSession; Domain=fanbox.cc; Path=/; Secure; HttpOnly"
        val expected = "91000001"

        for (sameAccount in listOf(false, true)) {
            val requests = Interceptor { chain ->
                val request = chain.request()
                if (request.header("Cookie") == "FANBOXSESSID=$oldSession") {
                    request.reply(200, metadata, header, "text/html")
                } else {
                    request.reply(200, if (sameAccount) metadata else otherMetadata, type = "text/html")
                }
            }
            FanboxAccountApi({ error("No device verification expected") }, fanboxHttpClient(requests)).use { api ->
                val response = requireNotNull(api.verifySession(oldSession, expectedId = expected))
                assertEquals(expected, response.account.id)
                assertEquals(if (sameAccount) newSession else oldSession, response.session)
            }
        }
        assertEquals(null, rotatedFanboxSession(listOf("FANBOXSESSID=other; Path=/; Secure")))
    }

    private fun Request.reply(code: Int, body: String, cookie: String? = null, type: String = "application/json"): Response {
        val response = Response.Builder().request(this).protocol(Protocol.HTTP_1_1).code(code).message("Test")
            .header("Content-Type", type).body(body.toResponseBody(type.toMediaType()))
        cookie?.let { response.header("Set-Cookie", it) }
        return response.build()
    }
}

