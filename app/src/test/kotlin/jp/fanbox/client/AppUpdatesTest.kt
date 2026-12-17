package jp.fanbox.client

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdatesTest {
    private val release = """{
        "tag_name":"v0.3.10","draft":false,"prerelease":false,"body":"Preview",
        "assets":[{"name":"PipiBox-0.3.10.apk","state":"uploaded","size":1234,
        "browser_download_url":"https://github.com/inaho-tech/PipiBox/releases/download/v0.3.10/PipiBox-0.3.10.apk"}]
    }"""

    @Test
    fun comparesVersionsNumericallyAndSkipsPrereleases() {
        assertTrue(newestPipiBoxRelease(release, "0.3.9") is UpdateState.Available)
        assertEquals(UpdateState.UpToDate, newestPipiBoxRelease(release, "0.3.11"))
        assertEquals(UpdateState.NoRelease, newestPipiBoxRelease(release.replace("\"prerelease\":false", "\"prerelease\":true"), "0.3.9"))
    }

    @Test
    fun rejectsAssetsFromAnotherRepositoryAndInvalidDigests() {
        val external = release.replace("github.com/inaho-tech/", "github.com/elsewhere/")
        assertTrue(newestPipiBoxRelease(external, "0.3.9") is UpdateState.Error)
        val wrongDigest = release.replace("\"size\":1234", "\"size\":1234,\"digest\":\"sha256:00\"")
        assertTrue(newestPipiBoxRelease(wrongDigest, "0.3.9") is UpdateState.Error)
    }

    @Test
    fun resolvesReleasePageEvenWhenAlreadyUpToDate() {
        for (repo in listOf("pixbox", "PipiBox", "other")) {
            val root = "https://github.com/inaho-tech/$repo/releases"
            val response = release.replaceFirst("{", """{"html_url":"$root/tag/v0.3.10",""")
            var link: String? = null
            assertEquals(UpdateState.UpToDate, newestPipiBoxRelease(response, "0.3.10") { link = it })
            assertEquals(if (repo == "other") null else root, link)
        }
    }

    @Test
    fun handlesBothRepositoryAndApkNamesAndPrefersNewBrand() {
        for (repo in listOf("pixbox", "PipiBox", "pipibox")) {
            val current = release.replace("/PipiBox/releases", "/$repo/releases")
            val legacy = current.replace("PipiBox-", "PixBox-")
            val both = current.replace("\"assets\":[", "\"assets\":[" + legacy.substringAfter("\"assets\":[").substringBefore("]") + ",")
            assertTrue(newestPipiBoxRelease(legacy, "0.3.9") is UpdateState.Available)
            val choice = newestPipiBoxRelease(both, "0.3.9") as UpdateState.Available
            assertEquals("https://github.com/inaho-tech/$repo/releases/download/v0.3.10/PipiBox-0.3.10.apk", choice.release.url)
        }
        assertTrue(newestPipiBoxRelease(release.replace("/PipiBox/releases", "/PipiBox-other/releases"), "0.3.9") is UpdateState.Error)
    }
}
