package jp.fanbox.client.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage as CoilImage
import coil3.compose.AsyncImagePainter
import jp.fanbox.api.MockFanbox
import jp.fanbox.client.Accounts
import jp.fanbox.client.ClientStore
import jp.fanbox.client.R
import kotlinx.coroutines.launch

internal val LocalMockMode = staticCompositionLocalOf { false }

@Composable
internal fun imageModel(model: Any?): Any? =
    if (LocalMockMode.current && model is String) {
        if (model == MockFanbox.AvatarUrl || "no_profile" in model) R.drawable.mock_avatar else R.drawable.mock_artwork
    } else model

@Composable
internal fun AsyncImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    onError: ((AsyncImagePainter.State.Error) -> Unit)? = null,
) {
    CoilImage(imageModel(model), contentDescription, modifier, contentScale = contentScale, onError = onError)
}

@Composable
internal fun MockLoginScreen(accounts: Accounts, back: () -> Unit, onSignedIn: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Screen("モックログイン", back) { modifier ->
        ScreenList(modifier) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    MockFanbox.users.forEach { user ->
                        Button(enabled = !busy, onClick = {
                            busy = true
                            scope.launch {
                                error = accounts.signInMock(user.id)
                                busy = false
                                if (error == null) onSignedIn()
                            }
                        }) { Text(user.name) }
                    }
                    error?.let { Text(it) }
                }
            }
        }
    }
}

@Composable
internal fun MockOfficialScreen(store: ClientStore, title: String, url: String, back: () -> Unit) {
    val path = android.net.Uri.parse(url).pathSegments
    val creator = path.firstOrNull()?.removePrefix("@")
    val planId = path.getOrNull(2)
    val plans by loadData(url) {
        if (path.getOrNull(1) == "plans" && creator != null) {
            store.repository.plans(creator).filter { planId == null || it.id == planId }
        } else emptyList()
    }
    Screen(title, back) { modifier ->
        ScreenList(modifier) {
            if (plans.loading) item { Loading() }
            else if (plans.data.isNullOrEmpty()) item { Notice("モックページ", "公式ページの表示例です。") }
            plans.data.orEmpty().forEach { plan ->
                item {
                    Notice(plan.title, "月額 ¥${plan.fee}") {
                        if (planId != null) Text("モックのお支払い画面です。")
                        plan.description?.let { Text(it) }
                    }
                }
            }
        }
    }
}

