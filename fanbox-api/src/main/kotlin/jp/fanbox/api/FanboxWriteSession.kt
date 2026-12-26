package jp.fanbox.api

import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import okhttp3.HttpUrl
import io.ktor.http.content.TextContent
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import java.math.BigInteger
import java.security.KeyPair
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl

internal data class FanboxWriteResponse(
    val status: Int, val body: JsonObject?, val html: Boolean, val browserCheck: Boolean,
) {
    fun diagnostic() = "http=$status html=$html browser_check=$browserCheck error=${error?.takeIf { it.matches(Regex("[a-z_]{3,42}")) } ?: "-"}"
    val ok get() = status in 200..299 && error == null
    val error get() = (body?.get("error") as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
}

internal class FanboxSessionTransport(private val client: HttpClient, session: String) {
    val authLock = kotlinx.coroutines.sync.Mutex()
    @Volatile var pendingSession: String? = null
        private set

    @Synchronized
    fun offerSession(sent: String, candidate: String?) {
        if (sent == sessionValue && candidate != null && candidate != sent && isFanboxSessionValue(candidate)) {
            pendingSession = candidate
        }
    }

    @Synchronized
    fun discardCandidate(candidate: String) {
        if (pendingSession == candidate) pendingSession = null
    }
    @Volatile var sessionValue = session
        private set
    @Volatile var authGeneration = 0
        private set
    @Volatile var ownerId: String? = null
        private set

    fun verifyOwner(id: String) {
        if (ownerId != null && ownerId != id) throw FanboxProblem("FANBOXのアカウントを再確認してください。")
        ownerId = id
    }

    fun markDeviceVerified() { authGeneration++ }

    private val cookies = linkedMapOf<Triple<String, String, String>, Cookie>()

    suspend fun post(token: String, endpoint: String, body: JsonObject? = null): FanboxWriteResponse {
        val url = "https://api.fanbox.cc/$endpoint".toHttpUrl()
        val sent = sessionValue
        val response = client.post(url.toString()) {
            header(HttpHeaders.Origin, FANBOX_SITE)
            header(HttpHeaders.Referrer, "$FANBOX_SITE/")
            header(HttpHeaders.Accept, "application/json")
            header(HttpHeaders.Cookie, cookieHeader(url, sent))
            header("X-CSRF-Token", token)
            if (body != null) setBody(TextContent(body.toString(), ContentType.Application.Json))
        }
        val headers = response.headers.getAll(HttpHeaders.SetCookie).orEmpty()
        acceptCookies(url.toString(), headers)
        offerSession(sent, rotatedFanboxSession(headers))
        val content = response.bodyAsText()
        val json = responseJson(content)
        val html = content.trimStart().startsWith("<")
        val status = if (html && response.status.value in 200..299) 403 else response.status.value
        return FanboxWriteResponse(status, json, html, response.headers["cf-mitigated"] == "challenge")
    }

    suspend fun get(address: String, accept: String, sessionOverride: String? = null): HttpResponse {
        val url = address.toHttpUrl()
        require(url.isHttps && url.port == 443 && url.username.isEmpty() && url.password.isEmpty() &&
            url.host in setOf("www.fanbox.cc", "api.fanbox.cc"))
        val sent = sessionValue
        val response = client.get(address) {
            header(HttpHeaders.Origin, FANBOX_SITE)
            header(HttpHeaders.Referrer, "$FANBOX_SITE/")
            header(HttpHeaders.Accept, accept)
            header(HttpHeaders.CacheControl, "no-store")
            header(HttpHeaders.Cookie, if (sessionOverride == null) cookieHeader(url, sent) else sessionCookie(sessionOverride))
        }
        if (sessionOverride == null) {
            val headers = response.headers.getAll(HttpHeaders.SetCookie).orEmpty()
            acceptCookies(address, headers)
            if (url.host == "api.fanbox.cc") offerSession(sent, rotatedFanboxSession(headers))
        }
        return response
    }

    @Synchronized
    fun acceptVerifiedSession(session: String) {
        require(isFanboxSessionValue(session))
        if (sessionValue != session) {
            sessionValue = session
            pendingSession = null
            authGeneration++
        }
    }

    private fun cookieHeader(url: HttpUrl, sent: String): String = synchronized(cookies) {
        val now = System.currentTimeMillis()
        cookies.values.removeAll { it.expiresAt <= now }
        buildList {
            add(sessionCookie(sent))
            // Cookies stay scoped to their original host/domain and path.
            cookies.values.filter { it.matches(url) }.forEach { add("${it.name}=${it.value}") }
        }.joinToString("; ")
    }

    fun acceptCookies(origin: String, headers: List<String>) = synchronized(cookies) {
        val url = origin.toHttpUrl()
        headers.forEach { header ->
            val cookie = Cookie.parse(url, header) ?: return@forEach
            if (cookie.name.equals("FANBOXSESSID", ignoreCase = true) ||
                cookie.value.isNotEmpty() && !isFanboxSessionValue(cookie.value)
            ) return@forEach
            cookies[Triple(cookie.name, cookie.domain, cookie.path)] = cookie
        }
    }

    suspend fun verify(token: String, keys: KeyPair, register: Boolean): FanboxWriteResponse? {
        val response = post(token, "pop.createChallenge")
        val payload = response.body?.get("body") as? JsonObject
        val challenge = (payload?.get("challenge") as? JsonPrimitive)?.contentOrNull
        if (!response.ok || challenge.isNullOrEmpty() || challenge.length > 4_096) return null
        val signed = signChallenge(keys, challenge)
        val publicKey = keys.public as ECPublicKey
        val body = buildJsonObject {
            if (register) putJsonObject("publicKey") {
                put("crv", "P-256")
                put("ext", true)
                putJsonArray("key_ops") { add("verify") }
                put("kty", "EC")
                put("x", fixedCoordinate(publicKey.w.affineX).base64Url())
                put("y", fixedCoordinate(publicKey.w.affineY).base64Url())
            }
            put("signature", signed.base64Url())
            put("returnTo", "$FANBOX_SITE/")
        }
        return post(token, if (register) "pop.registerKey" else "pop.verifySignature", body)
    }
}

private fun signChallenge(keys: KeyPair, challenge: String): ByteArray {
    val der = Signature.getInstance("SHA256withECDSA").run {
        initSign(keys.private)
        update(ByteArray(challenge.length) { challenge[it].code.toByte() })
        sign()
    }
    return p256Signature(der)
}

internal fun p256Signature(der: ByteArray): ByteArray {
    require(der.size in 8..72 && der[0] == 0x30.toByte() && der[1].toInt() == der.size - 2)
    fun coordinate(offset: Int): ByteArray {
        require(offset + 2 < der.size && der[offset] == 0x02.toByte())
        val size = der[offset + 1].toInt()
        require(size in 1..33 && offset + 2 + size <= der.size)
        return fixedCoordinate(BigInteger(der.copyOfRange(offset + 2, offset + 2 + size)))
    }
    val second = 4 + der[3].toInt()
    return coordinate(2) + coordinate(second)
}

private fun fixedCoordinate(number: BigInteger): ByteArray {
    require(number.signum() >= 0 && number.bitLength() <= 256)
    val bytes = number.toByteArray()
    val from = (bytes.size - 32).coerceAtLeast(0)
    return ByteArray(32).also { bytes.copyInto(it, 32 - (bytes.size - from), from) }
}

private fun ByteArray.base64Url() = Base64.getUrlEncoder().withoutPadding().encodeToString(this)

internal fun responseJson(content: String): JsonObject? =
    runCatching { Json.parseToJsonElement(content) as? JsonObject }.getOrNull()

internal fun deviceProofRequired(status: Int, content: String): String? =
    proofRequirement(status, (responseJson(content)?.get("error") as? JsonPrimitive)?.contentOrNull)

internal fun proofRequirement(status: Int, error: String?): String? =
    error?.takeIf { status == 403 && it in setOf("pop_key_registration_required", "pop_signature_required") }

internal fun rotatedFanboxSession(headers: List<String>): String? {
    val origin = "$FANBOX_SITE/".toHttpUrl()
    return headers.mapNotNull { Cookie.parse(origin, it) }.lastOrNull {
        it.name == "FANBOXSESSID" && it.domain == "fanbox.cc" && !it.hostOnly && it.secure && it.path == "/" &&
            it.expiresAt > System.currentTimeMillis() && isFanboxSessionValue(it.value)
    }?.value
}
