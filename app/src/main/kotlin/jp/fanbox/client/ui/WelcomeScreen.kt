package jp.fanbox.client.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.People
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import jp.fanbox.client.R

@Composable
internal fun WelcomeScreen(
    login: () -> Unit,
    guest: () -> Unit,
    busy: Boolean,
    continueSignedIn: (() -> Unit)? = null,
) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    BackHandler(step > 0) { step-- }
    Screen("", back = if (step > 0) ({ step-- }) else null, action = {
        if (step < 2) TextButton(onClick = { step = 2 }) { Text("スキップ") }
    }) { modifier ->
        val motion = MaterialTheme.motionScheme
        AnimatedContent(step, modifier, transitionSpec = {
            val forward = if (targetState > initialState) 1 else -1
            (slideInHorizontally(motion.defaultSpatialSpec()) { forward * it / 5 } + fadeIn(motion.defaultEffectsSpec())) togetherWith
                (slideOutHorizontally(motion.defaultSpatialSpec()) { -forward * it / 5 } + fadeOut(motion.fastEffectsSpec()))
        }, label = "初回案内") { page ->
            ScreenList(Modifier, scrollbar = false) {
                item {
                    Box(Modifier.fillMaxWidth().padding(top = 28.dp), contentAlignment = Alignment.TopCenter) {
                        Column(
                            Modifier.widthIn(max = 420.dp).fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            PipiBoxIcon(Modifier.size(76.dp))
                            Text(
                                when (page) {
                                    0 -> "${stringResource(R.string.app_name)}へようこそ"
                                    1 -> "読みたい投稿を手元に"
                                    else -> "FANBOXをはじめる"
                                },
                                style = MaterialTheme.typography.headlineMedium,
                                textAlign = TextAlign.Center,
                            )
                            when (page) {
                                0 -> {
                                    WelcomeFeature(Icons.Rounded.Home, "公開投稿を読む", "クリエイターを探して、アプリ内で投稿を開けます。")
                                    WelcomeFeature(Icons.Rounded.People, "支援中の投稿を追う", "ログインすると、フォロー中・支援中の投稿をホームで読めます。")
                                }
                                1 -> {
                                    WelcomeFeature(Icons.Rounded.Bookmark, "あとで読む", "気になる投稿をライブラリに保存できます。")
                                    WelcomeFeature(Icons.Rounded.Download, "PDF・ZIPに保存", "保存が許可されている投稿をファイルにできます。")
                                }
                                else -> Text(
                                    "ログインすると支援中の投稿を閲覧できます。ゲストでも公開投稿を閲覧できます。",
                                    style = MaterialTheme.typography.bodyMedium,
                                    textAlign = TextAlign.Center,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (page < 2) {
                                Button(onClick = { step = page + 1 }, shapes = ButtonDefaults.shapes(),
                                    modifier = Modifier.fillMaxWidth()) { Text("次へ") }
                            } else {
                                val primary = continueSignedIn ?: login
                                Button(onClick = primary, enabled = !busy, shapes = ButtonDefaults.shapes(),
                                    modifier = Modifier.fillMaxWidth()) {
                                    Text(if (continueSignedIn != null) "現在のアカウントで続ける" else "FANBOXにログイン")
                                }
                                if (continueSignedIn != null) {
                                    FilledTonalButton(onClick = login, enabled = !busy, shapes = ButtonDefaults.shapes(),
                                        modifier = Modifier.fillMaxWidth()) { Text("FANBOXにログイン") }
                                }
                                OutlinedButton(onClick = guest, enabled = !busy, shapes = ButtonDefaults.shapes(),
                                    modifier = Modifier.fillMaxWidth()) { Text("ゲストで使う") }
                                ConsentNotice()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConsentNotice() {
    var open by rememberSaveable { mutableStateOf(false) }
    val linkColor = MaterialTheme.colorScheme.primary
    Text(
        buildAnnotatedString {
            append("ログインまたはゲスト利用を開始すると、\n")
            withStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)) {
                append("免責事項")
            }
            append("を読み、同意したものとみなします。")
        },
        modifier = Modifier.fillMaxWidth().clickable(onClickLabel = "免責事項を読む") { open = true }
            .padding(vertical = 8.dp),
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text("免責事項") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    NoticeSection("非公式アプリについて",
                        "PipiBoxは独立して開発された非公式アプリです。ピクシブ株式会社が提供・運営するアプリではありません。")
                    NoticeSection("アカウントと利用規約",
                        "各サービスの利用規約と年齢制限を守ってください。ログイン状態を維持するため、端末にセッション情報を保存します。いいねやフォローは実際のアカウントに反映されます。")
                    NoticeSection("投稿の保存と利用",
                        "投稿の権利はクリエイターなどの権利者に帰属します。保存機能が使えること自体は、利用の許可を意味しません。法令や利用規約、権利者の許諾の範囲を守り、無断転載や再配布はお控えください。")
                    NoticeSection("支援と決済",
                        "支援の申し込みや解約は公式サービスで行います。手続きの前に、公式画面で金額、更新条件、解約方法をご確認ください。PipiBoxを削除しても支援は解約されません。")
                    NoticeSection("動作と責任の範囲",
                        "サービスの仕様変更や通信障害などにより、表示や保存に失敗する場合があります。情報の正確性や継続的な動作は保証できません。重要な情報は公式画面でもご確認ください。開発者の故意・重過失による損害を含め、法令上の責任を本記載により免除・制限するものではありません。")
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("閉じる") } },
        )
    }
}

@Composable
private fun NoticeSection(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(body, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun WelcomeFeature(icon: ImageVector, title: String, summary: String) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
                Icon(icon, null, Modifier.padding(10.dp).size(22.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

