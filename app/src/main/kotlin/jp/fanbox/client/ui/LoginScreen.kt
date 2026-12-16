package jp.fanbox.client.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import android.annotation.SuppressLint
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import jp.fanbox.api.FANBOX_LOGIN_URL
import jp.fanbox.api.isFanboxSessionValue
import jp.fanbox.client.Accounts
import kotlinx.coroutines.launch

private const val LOGIN_PROFILE = "fanbox-login"
private const val FANBOX_ORIGIN = "https://www.fanbox.cc/"
private val loginHosts = setOf("www.fanbox.cc", "accounts.pixiv.net", "oauth.secure.pixiv.net", "www.pixiv.net")

@Composable
internal fun LoginScreen(accounts: Accounts, back: () -> Unit, onSignedIn: () -> Unit = back) {
    if (accounts.isMock) {
        MockLoginScreen(accounts, back, onSignedIn)
        return
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val signedIn by rememberUpdatedState(onSignedIn)
    var attempt by remember { mutableIntStateOf(0) }
    var progress by remember { mutableIntStateOf(0) }
    var host by remember { mutableStateOf("www.fanbox.cc") }
    var error by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    var canVerify by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<LoginWebView?>(null) }
    var rendererGone by remember { mutableStateOf(false) }

    fun complete(automatic: Boolean) {
        val session = webView?.session()
        if (checking) return
        if (session == null) {
            if (!automatic) error = "公式ページでログインを完了してください。"
            return
        }
        error = null
        checking = true
        scope.launch {
            try {
                val failure = accounts.signIn(session)
                if (failure == null) signedIn() else error = failure
            } finally {
                checking = false
            }
        }
    }

    Screen("FANBOX ログイン", back) { modifier ->
        Column(modifier = modifier.imePadding()) {
            Text(
                host,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelLarge,
            )
            if (progress < 100 || checking) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            error?.let { message ->
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(message, style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (canVerify) Button(onClick = { complete(false) }, enabled = !checking) {
                            Text("ログイン状態を確認")
                        }
                        ActionIcon(Icons.Rounded.Refresh, "最初からやり直す", {
                            attempt++
                            rendererGone = false
                            error = null
                            progress = 0
                            canVerify = false
                        }, enabled = !checking)
                        ActionIcon(Icons.Rounded.OpenInNew, "公式サイトでログイン", { context.openWeb(FANBOX_LOGIN_URL) })
                    }
                }
            }
            if (!rendererGone) key(attempt) {
                AndroidView(
                    modifier = Modifier.weight(1f).fillMaxSize(),
                    factory = { viewContext ->
                        LoginWebView(
                            context = viewContext,
                            onProgress = { progress = it },
                            onHost = { host = it },
                            onError = { error = it },
                            onReturn = { ready ->
                                canVerify = ready
                                if (ready) complete(true)
                            },
                            onRendererGone = { ended ->
                                if (webView === ended) {
                                    webView = null
                                    rendererGone = true
                                    canVerify = false
                                    progress = 100
                                    error = "ブラウザの描画が停止しました。ログインをやり直せます。"
                                }
                            },
                        ).also { webView = it }
                    },
                    onRelease = { released ->
                        if (webView === released) webView = null
                        released.closeLogin()
                    },
                    update = {},
                )
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private class LoginWebView(
    context: android.content.Context,
    onProgress: (Int) -> Unit,
    onHost: (String) -> Unit,
    private val onError: (String) -> Unit,
    onReturn: (Boolean) -> Unit,
    onRendererGone: (WebView) -> Unit,
) : WebView(context) {
    private val cookies: CookieManager
    private val webStorage: WebStorage
    private var closed = false
    private var rendererGone = false
    private var completed = false

    init {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            WebViewCompat.setProfile(this, LOGIN_PROFILE)
            val profile = WebViewCompat.getProfile(this)
            cookies = profile.cookieManager
            webStorage = profile.webStorage
        } else {
            cookies = CookieManager.getInstance()
            webStorage = WebStorage.getInstance()
        }
        setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            cacheMode = WebSettings.LOAD_NO_CACHE
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            javaScriptCanOpenWindowsAutomatically = false
        }
        cookies.setAcceptThirdPartyCookies(this, false)
        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                if (!closed && !rendererGone) onProgress(newProgress)
            }
        }
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (closed || rendererGone) return true
                if (!request.isForMainFrame || trusted(request.url)) return false
                onError("このログイン方法は公式サイトで利用できます。")
                return true
            }

            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                val uri = Uri.parse(url)
                if (closed || rendererGone || url == "about:blank") return
                if (!trusted(uri)) {
                    view.stopLoading()
                    onError("公式サイト以外への移動を中止しました。")
                    return
                }
                onHost(uri.host.orEmpty())
                if (uri.host != "www.fanbox.cc") {
                    completed = false
                    onReturn(false)
                }
            }

            override fun onPageFinished(view: WebView, url: String) {
                val uri = Uri.parse(url)
                val returned = trusted(uri) && uri.host == "www.fanbox.cc" && uri.path?.trimEnd('/') in setOf("", "/creators/find")
                if (!closed && !rendererGone && returned && !completed) {
                    completed = true
                    onReturn(true)
                }
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, failure: WebResourceError) {
                if (request.isForMainFrame && !closed && !rendererGone) onError("公式ログインページを読み込めませんでした。")
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                if (request.isForMainFrame && !closed && !rendererGone) onError("公式ログインページで確認が必要です。")
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                rendererGone = true
                if (!closed) onRendererGone(view)
                return true
            }
        }
        cookies.removeAllCookies {
            if (!closed && !rendererGone) loadUrl(FANBOX_LOGIN_URL)
        }
    }

    fun session(): String? {
        if (closed || rendererGone || !completed || uriIsNotFanbox()) return null
        val credentials = cookies.getCookie(FANBOX_ORIGIN).orEmpty().split(';')
            .map { it.trim() }
            .filter { it.startsWith("FANBOXSESSID=") }
        return credentials.singleOrNull()?.substringAfter('=')?.takeIf(::isFanboxSessionValue)
    }

    private fun uriIsNotFanbox(): Boolean {
        val current = Uri.parse(url.orEmpty())
        return !trusted(current) || current.host != "www.fanbox.cc"
    }

    fun closeLogin() {
        if (closed) return
        closed = true
        if (!rendererGone) {
            stopLoading()
            webChromeClient = null
            webViewClient = WebViewClient()
            clearCache(true)
        }
        cookies.removeAllCookies { cookies.flush() }
        webStorage.deleteAllData()
        (parent as? ViewGroup)?.removeView(this)
        destroy()
    }

    private fun trusted(uri: Uri): Boolean =
        uri.scheme == "https" && uri.host in loginHosts && uri.userInfo == null && uri.port in listOf(-1, 443)
}

