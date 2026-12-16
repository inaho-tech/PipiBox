package jp.fanbox.client.ui

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import jp.fanbox.api.FanboxAccount
import jp.fanbox.api.fanboxImage
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import jp.fanbox.api.FanboxImage
import jp.fanbox.client.Accounts

internal data class AccountArtworkSource(val accounts: Accounts, val id: String)

@Composable
internal fun AccountArtwork(
    source: AccountArtworkSource,
    image: FanboxImage,
    modifier: Modifier = Modifier,
    label: String? = null,
    contentScale: ContentScale = ContentScale.Crop,
    fallback: ImageVector = Icons.Rounded.Image,
    fallbackAvatar: Boolean = false,
) {
    val model = accountArtworkModel(source, image)
    var failed by remember(model) { mutableStateOf(false) }
    if ((model == null || failed) && fallbackAvatar) Avatar(null, modifier)
    else if (model == null || failed) {
        Box(modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            Icon(fallback, contentDescription = if (failed) "画像を読み込めませんでした" else null, modifier = Modifier.size(24.dp))
        }
    } else {
        AsyncImage(model, contentDescription = label, modifier = modifier, contentScale = contentScale, onError = { failed = true })
    }
}

@Composable
internal fun accountArtworkModel(source: AccountArtworkSource, image: FanboxImage?): Any? {
    if (image == null) return null
    // 公開 CDN 画像を除き、認証済みの画像を Coil の共有キャッシュに残さない。
    if (image.isPublic) return image.url
    val cached = remember(source, image) { source.accounts.cachedImage(source.id, image) }
    if (cached != null) return privateArtworkModel(cached)
    val loaded by loadData(source, image) { source.accounts.image(source.id, image) }
    return privateArtworkModel(loaded.data)
}

@Composable
private fun privateArtworkModel(bytes: ByteArray?): ImageRequest? {
    val context = LocalContext.current
    if (bytes == null) return null
    return remember(context, bytes) {
        ImageRequest.Builder(context)
            .data(java.nio.ByteBuffer.wrap(bytes))
            .memoryCachePolicy(CachePolicy.DISABLED)
            .diskCachePolicy(CachePolicy.DISABLED)
            .build()
    }
}

@Composable
internal fun StoredAccountAvatar(accounts: Accounts, account: FanboxAccount) {
    val modifier = Modifier.size(36.dp).clip(CircleShape)
    val image = account.icon?.let { fanboxImage(it, adult = false) }
    if (image?.isPublic == true) {
        Avatar(image.url, modifier)
        return
    }
    val loaded by loadData(account.id, image) { accounts.storedAccountAvatar(account.id) }
    val model = privateArtworkModel(loaded.data)
    var failed by remember(model) { mutableStateOf(false) }
    if (model == null || failed) Avatar(null, modifier)
    else AsyncImage(model, null, modifier, contentScale = ContentScale.Crop, onError = { failed = true })
}
