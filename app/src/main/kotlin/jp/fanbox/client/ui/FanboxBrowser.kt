package jp.fanbox.client.ui

import android.annotation.SuppressLint
import android.net.Uri
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import jp.fanbox.api.isFanboxSessionValue

private const val HelpHost = "fanbox.pixiv.help"
private const val BrowserCookieOrigin = "https://www.fanbox.cc/"
private const val BrowserCookieScope = "Domain=fanbox.cc; Path=/; Secure; HttpOnly; SameSite=Lax"

@Composable
internal fun FanboxBrowser(
    title: String, url: String, owner: String?, session: String?,
    onSessionChanged: (String, String, String) -> Unit, back: () -> Unit,
) {
    val context = LocalContext.current
    var view by remember { mutableStateOf<FanboxWebView?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var rendererGone by remember { mutableStateOf(false) }
    var loading by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var address by remember(url) { mutableStateOf(url) }
    fun backOrClose() {
        val web = view
        if (!rendererGone && web?.canGoBack() == true) web.goBack() else back()
    }
    BackHandler { backOrClose() }
    Screen(title, ::backOrClose, action = {
        ActionIcon(Icons.Rounded.Refresh, "再読み込み", {
            if (rendererGone) {
                rendererGone = false
                error = null
                loading = 0
                attempt++
            } else view?.reload()
        })
        ActionIcon(Icons.Rounded.OpenInNew, "外部ブラウザで開く", { context.openWeb(address) })
    }) { modifier ->
        Column(modifier.imePadding()) {
            if (loading < 100) LinearProgressIndicator(progress = { loading / 100f }, modifier = Modifier.fillMaxWidth())
            error?.let { Text(it, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.error) }
            if (!rendererGone) key(attempt) {
                AndroidView(
                    modifier = Modifier.weight(1f).fillMaxSize(),
                    factory = { ctx ->
                        FanboxWebView(ctx, url, owner, session, onSessionChanged, { loading = it }, { address = it; error = null },
                            { error = it }, { external -> context.openWeb(external) }, onRendererGone = { ended ->
                                if (view === ended) {
                                    view = null
                                    rendererGone = true
                                    loading = 100
                                    error = "ブラウザの描画が停止しました。再読み込みして開き直せます。"
                                }
                            }).also { view = it }
                    },
                    onRelease = { released ->
                        if (view === released) view = null
                        released.disposeBrowser()
                    },
                    update = {},
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private class FanboxWebView(
    context: android.content.Context,
    initialUrl: String,
    private val owner: String?,
    private val session: String?,
    private val onSessionChanged: (String, String, String) -> Unit,
    progress: (Int) -> Unit,
    address: (String) -> Unit,
    error: (String) -> Unit,
    external: (String) -> Unit,
    onRendererGone: (WebView) -> Unit,
) : WebView(context) {
    private val cookies: CookieManager
    private var closed = false
    private var rendererGone = false
    private var pendingUrl: String? = null
    private var usesFanboxCookie = false
    private var sessionInstalled = false

    init {
        cookies = if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            WebViewCompat.setProfile(this, "fanbox_official_${owner ?: "guest"}")
            WebViewCompat.getProfile(this).cookieManager
        } else CookieManager.getInstance()
        // Keep WebView's GL functor out of the Android render thread used by Compose layers.
        setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            javaScriptCanOpenWindowsAutomatically = false
        }
        cookies.setAcceptThirdPartyCookies(this, false)
        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                if (!closed && !rendererGone) progress(newProgress)
            }
        }
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (closed || rendererGone) return true
                if (!request.isForMainFrame || trustedBrowserOrigin(request.url)) return false
                if (request.url.scheme == "https") {
                    address(request.url.toString())
                    if (request.hasGesture()) external(request.url.toString())
                    else error("続きは右上のブラウザボタンから開けます。")
                }
                return true
            }

            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                if (closed || rendererGone) return
                if (trustedBrowserOrigin(Uri.parse(url))) address(url) else view.stopLoading()
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, errorDetail: WebResourceError) {
                if (request.isForMainFrame && !closed && !rendererGone) error("FANBOXのページを読み込めませんでした。")
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                rendererGone = true
                pendingUrl = null
                Log.w("FanboxBrowser", "WebView renderer exited (crash=${detail.didCrash()})")
                if (!closed) onRendererGone(view)
                return true
            }
        }
        val initial = Uri.parse(initialUrl)
        if (trustedBrowserOrigin(initial) && initial.host == "www.fanbox.cc") {
            usesFanboxCookie = true
            pendingUrl = initialUrl
            val cookie = session?.takeIf(::isFanboxSessionValue)?.let { "FANBOXSESSID=$it; $BrowserCookieScope" }
                ?: "FANBOXSESSID=; Max-Age=0; $BrowserCookieScope"
            cookies.setCookie(BrowserCookieOrigin, cookie) { success ->
                sessionInstalled = success
                if (!closed && !rendererGone) pendingUrl?.let(::loadUrl)
                pendingUrl = null
            }
        } else if (trustedBrowserOrigin(initial) && initial.host == HelpHost) {
            loadUrl(initialUrl)
        } else error("FANBOXのページを開けませんでした。")
    }

    fun disposeBrowser() {
        if (closed) return
        closed = true
        pendingUrl = null
        if (!rendererGone) {
            stopLoading()
            webChromeClient = null
            webViewClient = WebViewClient()
        }
        if (sessionInstalled && owner != null && session != null) {
            val updated = runCatching {
                cookies.getCookie(BrowserCookieOrigin).orEmpty().split(';').map { it.trim() }
                    .singleOrNull { it.startsWith("FANBOXSESSID=") }?.substringAfter('=')?.takeIf(::isFanboxSessionValue)
            }.getOrNull()
            if (updated != null && updated != session) onSessionChanged(owner, session, updated)
        }
        if (usesFanboxCookie) cookies.setCookie(BrowserCookieOrigin, "FANBOXSESSID=; Max-Age=0; $BrowserCookieScope")
        (parent as? ViewGroup)?.removeView(this)
        destroy()
    }
}

private fun trustedBrowserOrigin(uri: Uri): Boolean {
    if (uri.scheme != "https" || uri.userInfo != null || uri.port !in listOf(-1, 443)) return false
    val host = uri.host ?: return false
    return host == HelpHost || host == "fanbox.cc" || host.endsWith(".fanbox.cc") ||
        host in setOf("accounts.pixiv.net", "oauth.secure.pixiv.net", "www.pixiv.net", "payment.pixiv.net", "coban.pixiv.net")
}

