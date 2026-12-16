package jp.fanbox.client.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.retain.retain
import androidx.compose.runtime.setValue
import jp.fanbox.api.AccountFeed
import jp.fanbox.api.AccountPostImages
import jp.fanbox.api.AccountTimelinePage
import jp.fanbox.api.Post
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal data class HomePage<C>(
    val posts: List<Post>,
    val next: C?,
    val artwork: Map<String, AccountPostImages> = emptyMap(),
    val hasHiddenAdult: Boolean = false,
)

internal fun AccountFeed.homePage() = HomePage<AccountTimelinePage>(posts, next, images, hiddenAdultCount > 0)

internal class HomePaging<C>(first: HomePage<C>?) {
    var page by mutableStateOf(first)
        private set
    var appending by mutableStateOf(false)
        private set
    var appendError by mutableStateOf<String?>(null)
        private set
    var canAutoAppend by mutableStateOf(first?.posts?.isNotEmpty() == true)
        private set

    private val consumed = mutableSetOf<C>()
    private var task: Job? = null
    private var loadNext: (() -> Unit)? = null

    fun attach(scope: CoroutineScope, fetch: suspend (C) -> HomePage<C>) {
        loadNext = { launchAppend(scope, fetch) }
    }

    fun append() { loadNext?.invoke() }

    private fun launchAppend(scope: CoroutineScope, fetch: suspend (C) -> HomePage<C>) {
        val current = page ?: return
        val cursor = current.next ?: return
        if (appending) return
        appending = true
        appendError = null
        task = scope.launch {
            try {
                val next = fetch(cursor)
                consumed.add(cursor)
                val known = current.posts.mapTo(HashSet()) { it.id }
                val added = next.posts.filter { known.add(it.id) }
                page = HomePage(
                    posts = current.posts + added,
                    next = next.next?.takeUnless { it in consumed },
                    artwork = current.artwork + next.artwork,
                    hasHiddenAdult = current.hasHiddenAdult || next.hasHiddenAdult,
                )
                canAutoAppend = added.isNotEmpty()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (problem: Exception) {
                appendError = problem.userMessage()
            } finally {
                appending = false
            }
        }
    }

    fun detach() {
        loadNext = null
        task?.cancel()
    }
}

@Composable
internal fun <C> rememberHomePaging(first: HomePage<C>?, fetch: suspend (C) -> HomePage<C>): HomePaging<C> {
    val scope = rememberCoroutineScope()
    val currentFetch by rememberUpdatedState(fetch)
    val paging = retain(first) { HomePaging(first) }
    DisposableEffect(paging, scope) {
        paging.attach(scope) { cursor -> currentFetch(cursor) }
        onDispose { paging.detach() }
    }
    return paging
}

@Composable
internal fun <C> AutoAppendHome(list: LazyListState, paging: HomePaging<C>, visiblePostCount: Int, active: Boolean) {
    val nearEnd by remember(list) {
        derivedStateOf {
            val layout = list.layoutInfo
            val last = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            last >= 0 && last >= layout.totalItemsCount - 4
        }
    }
    val page = paging.page
    LaunchedEffect(paging, page?.next, nearEnd, visiblePostCount, active, paging.appending, paging.appendError) {
        if (active && nearEnd && visiblePostCount > 0 && paging.canAutoAppend && !paging.appending && paging.appendError == null) {
            paging.append()
        }
    }
}

@Composable
internal fun <C> HomePagingFooter(paging: HomePaging<C>, visiblePostCount: Int) {
    val page = paging.page ?: return
    val error = paging.appendError
    when {
        paging.appending -> Loading()
        error != null -> Failure(error, paging::append)
        page.next != null && (!paging.canAutoAppend || visiblePostCount == 0) ->
            TextButton(onClick = paging::append) { Text("さらに読み込む") }
        page.next == null && visiblePostCount > 0 ->
            Text("ここまで", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

