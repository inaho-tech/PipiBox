package jp.fanbox.client.ui

import android.content.ClipData
import android.content.ActivityNotFoundException
import android.provider.OpenableColumns
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.ui.text.style.TextOverflow
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import com.mrl.pixiv.setting.components.SettingGroup
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.provider.DocumentsContract
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import jp.fanbox.api.Block
import jp.fanbox.api.Detail
import jp.fanbox.api.FanboxProblem
import jp.fanbox.api.fanboxImage
import jp.fanbox.client.ClientStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class ExportFormat(val label: String, val summary: String, val suffix: String, val mime: String) {
    ImagesPdf("画像のみ・PDF", "画像1枚を余白なしで1ページに", "images.pdf", "application/pdf"),
    ImagesZip("画像のみ・ZIP", "元の画像ファイルをまとめる", "images.zip", "application/zip"),
    FullPdf("本文と画像・PDF", "本文、画像、リンクを投稿順にまとめる", "post.pdf", "application/pdf"),
}

internal data class ExportAction(val enabled: Boolean, val open: () -> Unit)

@Composable
internal fun rememberPostExport(store: ClientStore, detail: Detail?, accountId: String?): ExportAction {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val owner = accountId.takeIf { detail?.accountMedia == true || detail?.post?.adult == true }
    var choose by rememberSaveable { mutableStateOf(false) }
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingOwner by rememberSaveable { mutableStateOf<String?>(null) }
    var workingFormat by remember { mutableStateOf<ExportFormat?>(null) }
    val busy = workingFormat != null
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var savedUri by rememberSaveable { mutableStateOf<String?>(null) }
    var savedName by rememberSaveable { mutableStateOf<String?>(null) }
    var savedMime by rememberSaveable { mutableStateOf<String?>(null) }
    var openError by rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val format = pending?.let(ExportFormat::valueOf)
        val id = pendingId
        val requestedOwner = pendingOwner
        pending = null
        pendingId = null
        pendingOwner = null
        val uri = result.data?.data?.takeIf { result.resultCode == Activity.RESULT_OK && it.scheme == "content" }
        if (uri != null && format != null && id != null) {
            workingFormat = format
            scope.launch {
                try {
                    savePost(context, store, id, requestedOwner, format, uri)
                    savedName = withContext(Dispatchers.IO) { savedFileName(context, uri) } ?: "FANBOX-$id-${format.suffix}"
                    savedMime = format.mime
                    savedUri = uri.toString()
                    openError = null
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    message = (error as? FanboxProblem)?.message ?: "ファイルを保存できませんでした。保存先や通信状態をご確認ください。"
                } finally {
                    workingFormat = null
                }
            }
        }
    }
    if (choose && detail != null) {
        val hasImages = detail.content.any { it is Block.Image }
        SaveFormatSheet(hasImages, dismiss = { choose = false }) { format ->
            choose = false
            pending = format.name
            pendingId = detail.post.id
            pendingOwner = owner
            try {
                picker.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = format.mime
                    putExtra(Intent.EXTRA_TITLE, "FANBOX-${detail.post.id}-${format.suffix}")
                })
            } catch (_: android.content.ActivityNotFoundException) {
                pending = null
                pendingId = null
                pendingOwner = null
                message = "この端末で保存先を選択できませんでした。"
            }
        }
    }
    workingFormat?.let { format ->
        AlertDialog(onDismissRequest = {}, title = { Text("ファイルを作成中") },
            text = {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                    Text(format.label)
                }
            }, confirmButton = {})
    }
    savedUri?.let { destination ->
        val dismiss = {
            savedUri = null
            openError = null
        }
        AlertDialog(
            onDismissRequest = dismiss,
            icon = { Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("保存完了") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(savedName.orEmpty(), maxLines = 3, overflow = TextOverflow.Ellipsis)
                    openError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val uri = Uri.parse(destination)
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, savedMime ?: "application/octet-stream")
                        clipData = ClipData.newRawUri(savedName.orEmpty(), uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    try {
                        context.startActivity(intent)
                        dismiss()
                    } catch (_: ActivityNotFoundException) {
                        openError = "この形式を開けるアプリが見つかりません。"
                    } catch (_: SecurityException) {
                        openError = "この保存先からファイルを開けませんでした。"
                    }
                }) { Text("ファイルを開く") }
            },
            dismissButton = { TextButton(onClick = dismiss) { Text("閉じる") } },
        )
    }
    message?.let { notice ->
        AlertDialog(onDismissRequest = { message = null }, title = { Text(notice) },
            confirmButton = { TextButton(onClick = { message = null }) { Text("閉じる") } })
    }
    return ExportAction(detail?.readable == true && !busy && pending == null) { choose = true }
}

@Composable
private fun SaveFormatSheet(hasImages: Boolean, dismiss: () -> Unit, choose: (ExportFormat) -> Unit) {
    var selection by rememberSaveable(hasImages) { mutableStateOf(if (hasImages) ExportFormat.ImagesPdf else ExportFormat.FullPdf) }
    ModalBottomSheet(onDismissRequest = dismiss) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("投稿を保存", style = MaterialTheme.typography.headlineSmall)
            SettingGroup {
                ExportFormat.entries.forEach { format ->
                    item {
                        val enabled = hasImages || format == ExportFormat.FullPdf
                        val icon = when (format) {
                            ExportFormat.ImagesPdf -> Icons.Rounded.Image
                            ExportFormat.ImagesZip -> Icons.Rounded.Folder
                            ExportFormat.FullPdf -> Icons.Rounded.Book
                        }
                        androidx.compose.material3.SegmentedListItem(
                            onClick = { selection = format }, enabled = enabled,
                            modifier = Modifier.semantics { selected = selection == format },
                            shapes = com.mrl.pixiv.setting.components.settingSegmentShapes(),
                            colors = com.mrl.pixiv.setting.components.settingSegmentColors(),
                            leadingContent = { Icon(icon, null) },
                            supportingContent = { Text(if (enabled) format.summary else "この投稿に画像はありません") },
                            trailingContent = { RadioButton(selection == format, onClick = null, enabled = enabled) },
                            content = { Text(format.label) },
                        )
                    }
                }
            }
            Button(onClick = { choose(selection) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                Text("保存先を選ぶ", Modifier.padding(start = 8.dp))
            }
        }
    }
}

private fun savedFileName(context: Context, uri: Uri): String? = try {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0)?.takeIf(String::isNotBlank) else null }
} catch (_: Exception) {
    null
}

private suspend fun savePost(context: Context, store: ClientStore, id: String, owner: String?, format: ExportFormat, uri: Uri) {
    var saved = false
    try {
        withContext(Dispatchers.IO) {
            val detail = if (owner == null) store.repository.post(id) else store.accounts.post(owner, id)
            if (!detail.readable || (owner == null && detail.accountMedia)) throw FanboxProblem("この投稿の閲覧権限を確認できませんでした。")
            val readImage: suspend (Block.Image) -> ByteArray = { block ->
                currentCoroutineContext().ensureActive()
                val image = fanboxImage(block.original, detail.post.adult, detail.accountMedia)
                image?.let { store.accounts.exportImage(owner, it) }
                    ?: throw FanboxProblem("元画像を取得できませんでした。")
            }
            val output = File.createTempFile("fanbox-export-", ".tmp", context.cacheDir)
            try {
                val images = detail.content.filterIsInstance<Block.Image>()
                if (format != ExportFormat.FullPdf && images.isEmpty()) throw FanboxProblem("保存できる画像がありません。")
                when (format) {
                    ExportFormat.ImagesZip -> ZipOutputStream(output.outputStream().buffered()).use { zip ->
                        images.forEachIndexed { index, image ->
                            val bytes = readImage(image)
                            val mime = BitmapFactory.Options().apply { inJustDecodeBounds = true }.let {
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, it)
                                it.outMimeType
                            }
                            val extension = when (mime) {
                                "image/jpeg" -> "jpg"
                                "image/png" -> "png"
                                "image/webp" -> "webp"
                                "image/gif" -> "gif"
                                "image/avif" -> "avif"
                                "image/heif", "image/heic" -> "heic"
                                "image/bmp" -> "bmp"
                                else -> throw FanboxProblem("保存できない画像形式が含まれています。")
                            }
                            zip.putNextEntry(ZipEntry("${(index + 1).toString().padStart(3, '0')}.$extension"))
                            zip.write(bytes)
                            zip.closeEntry()
                        }
                    }
                    else -> {
                        val document = PdfDocument()
                        val pages = PostPdf(document)
                        try {
                            if (format == ExportFormat.ImagesPdf) {
                                val pixelBudget = (21_000_000 / images.size).coerceIn(100_000, 8_000_000)
                                images.forEach { pages.imagePage(readImage(it), pixelBudget) }
                            }
                            else {
                                pages.text(detail.post.title, 24f)
                                pages.text(listOfNotNull(detail.post.creatorName, detail.post.published?.take(10), detail.post.url).joinToString("\n"), 14f)
                                detail.content.forEach { block ->
                                    currentCoroutineContext().ensureActive()
                                    when (block) {
                                        is Block.Image -> pages.image(readImage(block))
                                        is Block.Text -> {
                                            pages.text(block.value, if (block.heading) 18f else 13f)
                                            val links = block.links.map { it.url }.distinct()
                                            if (links.isNotEmpty()) pages.text(links.joinToString("\n"), 11f)
                                        }
                                        is Block.Link -> pages.text("${block.title}\n${block.url}", 12f)
                                        Block.External -> pages.text("添付ファイル・埋め込みの参照先\n${detail.post.url}", 12f)
                                    }
                                }
                            }
                            pages.finish()
                            output.outputStream().buffered().use(document::writeTo)
                        } finally {
                            pages.finish()
                            document.close()
                        }
                    }
                }
                currentCoroutineContext().ensureActive()
                if (owner != null && !store.accounts.canExport(owner, detail.post.adult)) {
                    throw FanboxProblem("投稿の閲覧権限が変わりました。")
                }
                val destination = context.contentResolver.openOutputStream(uri, "w")
                    ?: throw FanboxProblem("保存先に書き込めません。")
                destination.use { stream -> output.inputStream().use { it.copyTo(stream) } }
                saved = true
            } finally {
                output.delete()
            }
        }
    } finally {
        if (!saved) withContext(NonCancellable + Dispatchers.IO) {
            if (DocumentsContract.isDocumentUri(context, uri)) {
                try {
                    DocumentsContract.deleteDocument(context.contentResolver, uri)
                } catch (_: Exception) {
                    // Some document providers do not support deletion.
                }
            }
        }
    }
}

private class PostPdf(private val document: PdfDocument) {
    private var page: PdfDocument.Page? = null
    private var number = 0
    private var y = Margin.toFloat()
    private var pixels = 0L

    fun text(value: String, size: Float) {
        if (value.isBlank()) return
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size }
        val layout = StaticLayout.Builder.obtain(value, 0, value.length, paint, Width - 2 * Margin)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(3f, 1f).build()
        for (line in 0 until layout.lineCount) {
            val top = layout.getLineTop(line)
            val height = layout.getLineBottom(line) - top
            if (y + height > Height - Margin) finish()
            val canvas = currentPage().canvas
            canvas.save()
            canvas.clipRect(Margin.toFloat(), y, (Width - Margin).toFloat(), y + height)
            canvas.translate(Margin.toFloat(), y - top)
            layout.draw(canvas)
            canvas.restore()
            y += height
        }
        y += 9f
    }

    fun imagePage(bytes: ByteArray, pixelBudget: Int) {
        val bounds = imageBounds(bytes)
        val width = bounds.outWidth
        val height = bounds.outHeight
        val scale = minOf(1.0, 14_400.0 / maxOf(width, height))
        val pageWidth = (width * scale).toInt().coerceAtLeast(1)
        val pageHeight = (height * scale).toInt().coerceAtLeast(1)
        val bitmap = decodeImage(bytes, bounds, pixelBudget)
        finish()
        page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, ++number).create())
        currentPage().canvas.drawBitmap(bitmap, null, RectF(0f, 0f, pageWidth.toFloat(), pageHeight.toFloat()),
            Paint(Paint.FILTER_BITMAP_FLAG))
        finish()
    }

    fun image(bytes: ByteArray) {
        val bitmap = decodeImage(bytes, imageBounds(bytes), 1_960_000, maxSide = 1_400)
        val availableWidth = Width - 2f * Margin
        val availableHeight = Height - 2f * Margin
        val scale = minOf(availableWidth / bitmap.width, availableHeight / bitmap.height)
        val width = bitmap.width * scale
        val height = bitmap.height * scale
        if (y + height > Height - Margin && page != null) finish()
        val left = (Width - width) / 2f
        currentPage().canvas.drawBitmap(bitmap, null, RectF(left, y, left + width, y + height), Paint(Paint.FILTER_BITMAP_FLAG))
        y += height + 12f
    }

    private fun imageBounds(bytes: ByteArray): BitmapFactory.Options =
        BitmapFactory.Options().apply {
            inJustDecodeBounds = true
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, this)
            if (outWidth <= 0 || outHeight <= 0) throw FanboxProblem("PDFにできない画像が含まれています。")
        }

    private fun decodeImage(bytes: ByteArray, bounds: BitmapFactory.Options, pixelBudget: Int, maxSide: Int = 8_192): Bitmap {
        bounds.inJustDecodeBounds = false
        var sample = 1
        fun size() = (1 + (bounds.outWidth - 1) / sample).toLong() * (1 + (bounds.outHeight - 1) / sample)
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide || size() > pixelBudget) sample *= 2
        pixels += size()
        if (pixels > 21_000_000) throw FanboxProblem("画像の合計サイズがPDFの上限を超えました。ZIPで保存してください。")
        bounds.inSampleSize = sample
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            ?: throw FanboxProblem("PDFにできない画像が含まれています。")
    }

    fun finish() {
        page?.let(document::finishPage)
        page = null
        y = Margin.toFloat()
    }

    private fun currentPage(): PdfDocument.Page = page ?: document.startPage(
        PdfDocument.PageInfo.Builder(Width, Height, ++number).create(),
    ).also { page = it }

    companion object {
        private const val Width = 595
        private const val Height = 842
        private const val Margin = 42
    }
}

