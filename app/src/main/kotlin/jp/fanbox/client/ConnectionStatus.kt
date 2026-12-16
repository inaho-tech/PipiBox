package jp.fanbox.client

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.io.IOException
import java.net.SocketTimeoutException
import jp.fanbox.api.FanboxProblem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class ConnectionStatus(context: Context) : AutoCloseable {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private val state = MutableStateFlow(hasInternet())
    val online = state.asStateFlow()

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            state.value = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }

        override fun onLost(network: Network) {
            state.value = hasInternet()
        }
    }

    init {
        manager.registerDefaultNetworkCallback(callback)
    }

    private fun hasInternet() = manager.getNetworkCapabilities(manager.activeNetwork)
        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true

    override fun close() {
        manager.unregisterNetworkCallback(callback)
    }
}

internal fun Exception.connectionMessage(online: Boolean): String = when {
    this is FanboxProblem -> message ?: "FANBOXでエラーが発生しました。"
    !online && this is IOException -> "オフラインです。接続が戻ってから再試行してください。"
    this is SocketTimeoutException -> "FANBOXからの応答がタイムアウトしました。"
    this is IOException -> "FANBOXに接続できません。通信状態を確認してください。"
    else -> "処理を完了できませんでした。"
}

