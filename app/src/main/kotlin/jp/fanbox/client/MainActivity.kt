package jp.fanbox.client

import android.os.Build
import android.view.Window
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import jp.fanbox.api.FanboxTarget
import jp.fanbox.client.ui.ClientApp

class MainActivity : ComponentActivity() {
    private val store by viewModels<ClientStore>()
    internal val mockMode get() = store.mockMode
    private var pendingTarget by mutableStateOf<FanboxTarget?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 31) splashScreen.setOnExitAnimationListener { it.remove() }
        enableEdgeToEdge()
        if (store.appLock.enabled.value) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        lifecycleScope.launch {
            store.appLock.enabled.collect { enabled ->
                if (enabled) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
        }
        lifecycleScope.launch {
            store.local.map { it.preferences.focusMode }.distinctUntilChanged().collect(window::applyFocusMode)
        }
        if (savedInstanceState == null) receive(intent)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    delay(15 * 60_000L)
                    if (!store.mockMode && !store.appLock.locked.value &&
                        store.accounts.ui.value.status in setOf(AccountStatus.SignedIn, AccountStatus.Unverified)
                    ) store.accounts.recheck()
                }
            }
        }
        setContent { ClientApp(store, pendingTarget) { pendingTarget = null } }
    }

    override fun onStart() {
        super.onStart()
        store.accounts.recheck()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) window.applyFocusMode(store.local.value.preferences.focusMode)
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && store.local.value.preferences.lockOnBackground) store.appLock.backgrounded()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receive(intent)
    }

    private fun receive(intent: Intent) {
        if (intent.action == Intent.ACTION_VIEW) {
            pendingTarget = intent.dataString?.let(FanboxTarget::parse)
        }
    }
}

internal fun Window.applyFocusMode(enabled: Boolean) {
    val insets = WindowCompat.getInsetsController(this, decorView)
    val bars = WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars()
    insets.systemBarsBehavior = if (enabled) WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    else WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
    if (enabled) insets.hide(bars) else insets.show(bars)
}

