package jp.fanbox.client

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdatesTest {
    private val release = """{
        "tag_name":"v0.3.10","draft":false,"prerelease":false,"body":"Preview",
        "assets":[{"name":"PixBox-0.3.10.apk","state":"uploaded","size":1234,
        "browser_download_url":"https://github.com/inaho-tech/pixbox/releases/download/v0.3.10/PixBox-0.3.10.apk"}]
    }"""

    @Test
    fun comparesVersionsNumericallyAndSkipsPrereleases() {
        assertTrue(newestPixBoxRelease(release, "0.3.9") is UpdateState.Available)
        assertEquals(UpdateState.UpToDate, newestPixBoxRelease(release, "0.3.11"))
        assertEquals(UpdateState.NoRelease, newestPixBoxRelease(release.replace("\"prerelease\":false", "\"prerelease\":true"), "0.3.9"))
    }

    @Test
    fun rejectsAssetsFromAnotherRepositoryAndInvalidDigests() {
        val external = release.replace("github.com/inaho-tech/pixbox", "github.com/elsewhere/pixbox")
        assertTrue(newestPixBoxRelease(external, "0.3.9") is UpdateState.Error)
        val wrongDigest = release.replace("\"size\":1234", "\"size\":1234,\"digest\":\"sha256:00\"")
        assertTrue(newestPixBoxRelease(wrongDigest, "0.3.9") is UpdateState.Error)
    }
}
