package jp.fanbox.client

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// Repository ID stays the same when the owner renames the repository.
private const val LatestReleaseApi = "https://api.github.com/repositories/1499303345/releases/latest"
private val releaseRoots = listOf("PipiBox", "pixbox").map { "https://github.com/inaho-tech/$it/releases" }
private val releaseJson = Json { ignoreUnknownKeys = true }
private const val MaxApkBytes = 128L * 1024 * 1024
private val versionPattern = Regex("v?(0|[1-9][0-9]{0,7})\\.(0|[1-9][0-9]{0,7})\\.(0|[1-9][0-9]{0,7})")
private val digestPattern = Regex("sha256:([0-9a-fA-F]{64})")

internal data class AppRelease(val tag: String, val version: String, val notes: String, val url: String, val size: Long, val sha256: String?)

internal sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data object NoRelease : UpdateState
    data class Available(val release: AppRelease) : UpdateState
    data class Downloading(val release: AppRelease, val bytes: Long) : UpdateState
    data class Ready(val release: AppRelease, val apk: File) : UpdateState
    data class Error(val message: String, val release: AppRelease? = null) : UpdateState
}

@Serializable
private data class GitHubRelease(
    @SerialName("tag_name") val tag: String,
    @SerialName("html_url") val htmlUrl: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val body: String? = null,
    val assets: List<GitHubAsset> = emptyList(),
)

@Serializable
private data class GitHubAsset(
    val name: String,
    val state: String,
    val size: Long,
    @SerialName("browser_download_url") val url: String,
    val digest: String? = null,
)

private fun versionParts(value: String) = versionPattern.matchEntire(value)?.groupValues?.drop(1)?.map(String::toInt)

internal fun newestPipiBoxRelease(
    response: String,
    installedVersion: String,
    onReleasesUrl: (String) -> Unit = {},
): UpdateState {
    val result = releaseJson.decodeFromString<GitHubRelease>(response)
    val installed = versionParts(installedVersion) ?: return UpdateState.NoRelease
    val candidate = versionParts(result.tag) ?: return UpdateState.NoRelease
    if (result.draft || result.prerelease) return UpdateState.NoRelease
    // Resolve the browser link even when there is no newer APK to download.
    releaseRoots.firstOrNull { root ->
        result.htmlUrl.equals("$root/tag/${result.tag}", ignoreCase = true)
    }?.let(onReleasesUrl)
    val firstDifference = candidate.zip(installed).firstOrNull { it.first != it.second }
    if (firstDifference == null || firstDifference.first < firstDifference.second) return UpdateState.UpToDate
    val version = result.tag.removePrefix("v")
    val name = "PipiBox-$version.apk"
    val asset = listOf(name, "PixBox-$version.apk").firstNotNullOfOrNull { filename ->
        result.assets.firstOrNull { asset ->
            asset.name == filename && asset.state == "uploaded" && asset.size in 1..MaxApkBytes &&
                releaseRoots.any { root ->
                    asset.url.startsWith("$root/", ignoreCase = true) &&
                        asset.url.drop(root.length) == "/download/${result.tag}/$filename"
                }
        }
    }
        ?: return UpdateState.Error("署名済みの $name がリリースに見つかりません。")
    val digest = asset.digest?.let {
        digestPattern.matchEntire(it)?.groupValues?.get(1)?.lowercase()
            ?: return UpdateState.Error("リリースのチェックサムを確認できませんでした。")
    }
    return UpdateState.Available(AppRelease(result.tag, version, result.body.orEmpty().take(20_000), asset.url, asset.size, digest))
}

@Suppress("DEPRECATION")
internal class AppUpdates(private val context: Context, private val scope: CoroutineScope, private val mock: Boolean) {
    private val manager = context.packageManager
    private val signingFlag = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    val installedVersion: String = manager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    var releasesUrl = releaseRoots.first()
        private set
    private val directory = File(context.cacheDir, "pipibox-updates")
    private val mutableState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state = mutableState.asStateFlow()
    private val startupRelease = MutableStateFlow<AppRelease?>(null)
    val prompt = startupRelease.asStateFlow()

    fun dismissPrompt() {
        startupRelease.value = null
    }

    private var transfer: Job? = null

    fun check(force: Boolean = false) {
        val current = state.value
        if (current is UpdateState.Checking || current is UpdateState.Downloading || current is UpdateState.Ready || (!force && current != UpdateState.Idle)) return
        if (mock) {
            mutableState.value = UpdateState.NoRelease
            return
        }
        mutableState.value = UpdateState.Checking
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) { checkLatest() }
                mutableState.value = result
                if (!force && result is UpdateState.Available) startupRelease.value = result.release
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutableState.value = UpdateState.Error((failure as? UpdateFailure)?.message ?: "更新を確認できませんでした。通信状態をご確認ください。")
            }
        }
    }

    private fun checkLatest(): UpdateState {
        val connection = connect(URI(LatestReleaseApi), "application/vnd.github+json")
        try {
            return when (connection.responseCode) {
                200 -> {
                    val response = connection.inputStream.use { it.readBoundedText() }
                    newestPipiBoxRelease(response, installedVersion) { releasesUrl = it }
                }
                404 -> UpdateState.NoRelease
                403, 429 -> throw UpdateFailure("GitHubの利用制限に達しました。時間をおいて再試行してください。")
                else -> throw IOException("Release HTTP ${connection.responseCode}")
            }
        } finally {
            connection.disconnect()
        }
    }

    fun download(release: AppRelease) {
        if (mock || transfer?.isActive == true) return
        val expected = when (val current = state.value) {
            is UpdateState.Available -> current.release
            is UpdateState.Error -> current.release
            else -> null
        }
        if (release != expected) return
        mutableState.value = UpdateState.Downloading(release, 0)
        transfer = scope.launch {
            try {
                val apk = withContext(Dispatchers.IO) { downloadAndVerify(release) }
                mutableState.value = UpdateState.Ready(release, apk)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                mutableState.value = UpdateState.Error((failure as? UpdateFailure)?.message ?: "ダウンロードできませんでした。通信状態や空き容量をご確認ください。", release)
            }
        }
    }

    fun cancelDownload() {
        val current = state.value as? UpdateState.Downloading ?: return
        transfer?.cancel()
        mutableState.value = UpdateState.Available(current.release)
    }

    fun downloadMissing(ready: UpdateState.Ready) {
        if (state.value != ready) return
        mutableState.value = UpdateState.Available(ready.release)
        download(ready.release)
    }

    private suspend fun downloadAndVerify(release: AppRelease): File {
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot create update directory")
        val partial = File.createTempFile("download-", ".part", directory)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val request = openApk(URI(release.url))
            try {
                var bytes = 0L
                var reported = -1L
                request.inputStream.use { input -> partial.outputStream().buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        bytes += count
                        if (bytes > release.size) throw UpdateFailure("APKのサイズが一致しません。")
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        val percent = bytes * 100 / release.size
                        if (percent != reported) {
                            currentCoroutineContext().ensureActive()
                            mutableState.update { current ->
                                if (current is UpdateState.Downloading && current.release == release) UpdateState.Downloading(release, bytes)
                                else current
                            }
                            reported = percent
                        }
                    }
                } }
                if (bytes != release.size) throw UpdateFailure("APKのダウンロードが途中で終了しました。")
            } finally {
                request.disconnect()
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (release.sha256 != null && actual != release.sha256) throw UpdateFailure("APKのチェックサムが一致しません。")
            val apk = File(directory, "PipiBox-${release.version}.apk")
            if (!partial.renameTo(apk)) throw IOException("Cannot save update APK")
            if (!verifiedApk(apk, release)) {
                apk.delete()
                throw UpdateFailure("APKの署名・アプリID・バージョンを確認できませんでした。")
            }
            return apk
        } finally {
            partial.delete()
        }
    }

    private fun openApk(start: URI): HttpsURLConnection {
        var url = start
        repeat(5) {
            val host = url.host?.lowercase()
            if (url.scheme != "https" || url.userInfo != null || url.port !in listOf(-1, 443) ||
                host !in setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com", "github-releases.githubusercontent.com") ||
                (host == "github.com" && releaseRoots.none { root ->
                    url.rawPath.startsWith(URI(root).path + "/download/", ignoreCase = true) &&
                        url.rawPath.substringAfterLast('/') == start.rawPath.substringAfterLast('/')
                })
            ) throw UpdateFailure("GitHub Releasesのダウンロード先を確認できませんでした。")
            val connection = connect(url, "application/octet-stream")
            try {
                val status = connection.responseCode
                if (status == 200) return connection
                if (status !in setOf(301, 302, 303, 307, 308)) throw IOException("Asset HTTP $status")
                url = url.resolve(connection.getHeaderField("Location") ?: throw IOException("Missing redirect"))
            } catch (failure: Exception) {
                connection.disconnect()
                throw failure
            }
            connection.disconnect()
        }
        throw IOException("Too many redirects")
    }

    private fun verifiedApk(file: File, release: AppRelease): Boolean {
        val current = manager.getPackageInfo(context.packageName, signingFlag)
        val proposed = manager.getPackageArchiveInfo(file.absolutePath, signingFlag) ?: return false
        return proposed.packageName == context.packageName && proposed.versionName == release.version &&
            proposed.code() > current.code() && current.signers().isNotEmpty() && proposed.signers() == current.signers()
    }

    fun installIntent(ready: UpdateState.Ready): Intent? {
        if (state.value != ready || !ready.apk.isFile) return null
        if (!manager.canRequestPackageInstalls()) {
            return Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", ready.apk)
        return Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    private fun PackageInfo.code(): Long = if (Build.VERSION.SDK_INT >= 28) longVersionCode else versionCode.toLong()
    private fun PackageInfo.signers() = (if (Build.VERSION.SDK_INT >= 28) signingInfo?.apkContentsSigners else signatures)?.toSet().orEmpty()
}

private fun connect(uri: URI, accept: String): HttpsURLConnection = (uri.toURL().openConnection() as HttpsURLConnection).apply {
    instanceFollowRedirects = false
    connectTimeout = 10_000
    readTimeout = 12_000
    setRequestProperty("Accept", accept)
    setRequestProperty("User-Agent", "PipiBox")
}

private fun InputStream.readBoundedText(): String {
    val limit = 512 * 1024
    val buffer = ByteArray(8192)
    val output = java.io.ByteArrayOutputStream()
    while (true) {
        val count = read(buffer)
        if (count < 0) return output.toString(Charsets.UTF_8.name())
        if (output.size() + count > limit) throw IOException("Release response too large")
        output.write(buffer, 0, count)
    }
}

private class UpdateFailure(message: String) : IOException(message)
