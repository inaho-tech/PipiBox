package jp.fanbox.client.ui

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.rounded.Person
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import jp.fanbox.api.FANBOX_SUPPORTING_URL
import jp.fanbox.api.SupportedCreator
import jp.fanbox.client.AccountState
import jp.fanbox.client.AccountStatus
import jp.fanbox.client.ClientStore
import jp.fanbox.client.LocalData

@Composable
internal fun SupportedCreatorsScreen(
    state: AccountState,
    store: ClientStore,
    data: LocalData,
    back: () -> Unit,
    openCreator: (String) -> Unit,
    login: () -> Unit,
) {
    val context = LocalContext.current
    val active = state.current?.takeIf { it.id == data.accountId }
    val ready = active?.takeIf { state.status == AccountStatus.SignedIn }
    var retry by rememberSaveable { mutableIntStateOf(0) }
    val result by loadData(ready?.id, retry, retainOnBack = true) {
        ready?.let { store.accounts.supportedCreators(it.id) }
    }

    val latest = result
    Screen("支援中のクリエイター", back, action = {
        if (ready != null) ActionIcon(
            Icons.Rounded.Refresh, "支援一覧を更新", { retry++ }, enabled = !latest.loading,
        )
        ActionIcon(Icons.Rounded.OpenInNew, "公式の支援一覧", { context.openWeb(FANBOX_SUPPORTING_URL) })
    }) { modifier ->
        ScreenList(modifier, scrollbar = data.preferences.scrollbar) {
            if (active != null) item {
                Text(active.name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            when {
                state.busy && ready == null -> item { Loading() }
                state.status == AccountStatus.Unverified -> item {
                    Failure(state.error ?: "ログイン状態を確認できませんでした。") { store.accounts.recheck(force = true) }
                }
                ready == null -> item {
                    Notice("支援しているアカウントでログインしてください。") {
                        Button(onClick = login) {
                            Text(if (state.status == AccountStatus.Expired) "再ログイン" else "FANBOX にログイン")
                        }
                    }
                }
                latest.loading -> item { Loading() }
                latest.error != null -> item { Failure(latest.error) { retry++ } }
                else -> latest.data?.let { supported ->
                    if (supported.creators.isEmpty() && supported.unavailablePlans == 0) {
                        item { EmptyState(Icons.Rounded.Star, "支援中のクリエイターはいません") }
                    }
                    items(supported.creators, key = { it.key }) { creator ->
                        SupportingCreatorCard(creator, AccountArtworkSource(store.accounts, ready.id), Modifier.animateItem()) {
                            val id = creator.creatorId
                            if (id != null && creator.canOpenInApp) openCreator(id)
                            else context.openWeb(creator.officialUrl)
                        }
                    }
                    if (supported.unavailablePlans > 0) {
                        item { Notice("表示できないプランが ${supported.unavailablePlans} 件あります。") }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SupportingCreatorCard(creator: SupportedCreator, artworkSource: AccountArtworkSource, modifier: Modifier = Modifier, open: () -> Unit) {
    val destination = if (creator.canOpenInApp) "クリエイターを開く" else "公式サイトで開く"
    Card(modifier = modifier.fillMaxWidth().pressableCard(destination, open), shape = MaterialTheme.shapes.extraLarge) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val avatar = creator.icon
            if (avatar == null) Avatar(null) else {
                AccountArtwork(artworkSource, avatar, Modifier.size(38.dp).clip(CircleShape), fallbackAvatar = true)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    creator.name ?: creator.creatorId?.let { "@$it" } ?: "クリエイター名を取得できません",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                creator.plans.forEach { plan ->
                    val summary = listOfNotNull(plan.title, plan.fee?.let { "月額 ¥$it" }).joinToString("  ·  ")
                    if (summary.isNotEmpty()) Text(
                        summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Icon(
                if (creator.canOpenInApp) Icons.AutoMirrored.Rounded.ArrowForwardIos else Icons.Rounded.OpenInNew,
                contentDescription = if (creator.canOpenInApp) null else "公式サイトで開く",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

