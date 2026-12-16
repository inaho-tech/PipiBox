package jp.fanbox.client.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Comment
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import jp.fanbox.api.FanboxComment
import jp.fanbox.client.Accounts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun PostComments(accounts: Accounts, owner: String, postId: String, dismiss: () -> Unit) {
    var refresh by remember { mutableIntStateOf(0) }
    val first by loadData(owner, postId, refresh) { accounts.comments(owner, postId) }
    var appended by remember(refresh) { mutableStateOf(emptyList<FanboxComment>()) }
    var next by remember(first.data) { mutableStateOf(first.data?.nextOffset) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    fun submit(operation: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                operation()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = failure.userMessage()
            } finally {
                busy = false
            }
        }
    }
    ModalBottomSheet(onDismissRequest = dismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("コメント", style = MaterialTheme.typography.headlineSmall)
            val comments = (first.data?.items.orEmpty() + appended).distinctBy { it.id }
            LazyColumn(
                modifier = Modifier.heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.38f).dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (first.loading || busy) item { Loading() }
                first.error?.let { item { Failure(it) { refresh++ } } }
                if (!first.loading && first.error == null && comments.isEmpty()) item {
                    val title = if (first.data?.acceptsComments == true) "コメントはまだありません" else "この投稿ではコメントを利用できません"
                    EmptyState(Icons.AutoMirrored.Rounded.Comment, title)
                }
                items(comments, key = { it.id }) { comment ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(comment.user?.name ?: "FANBOXユーザー", style = MaterialTheme.typography.labelLarge)
                        Text(comment.body)
                        HorizontalDivider(Modifier.padding(top = 6.dp))
                    }
                }
                next?.let { offset -> item {
                    TextButton(enabled = !busy, onClick = {
                        submit {
                            val page = accounts.comments(owner, postId, offset)
                            appended += page.items
                            next = page.nextOffset
                        }
                    }) { Text("コメントをさらに表示") }
                } }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (first.data?.acceptsComments == true) {
                Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Bottom) {
                    OutlinedTextField(message, { message = it.take(1_000) }, Modifier.weight(1f), label = { Text("コメントを書く") },
                        maxLines = 3, enabled = !busy)
                    Button(enabled = !busy && message.isNotBlank(), onClick = {
                        val submitted = message.trim()
                        submit {
                            accounts.addComment(owner, postId, submitted)
                            message = ""
                            refresh++
                        }
                    }) { Text("送信") }
                }
            }
        }
    }
}

