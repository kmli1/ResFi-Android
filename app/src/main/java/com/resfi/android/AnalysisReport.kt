package com.resfi.android

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.provider.DocumentsContract
import android.view.View
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ComposeViewContext
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val REPORT_WIDTH = 1440
private const val PDF_WIDTH = 595
private const val PDF_HEIGHT = 842
private const val PDF_MARGIN = 24
private const val PDF_IMAGE_TOP = 62
private const val PAGE_OVERLAP = 96
private const val REPORT_CACHE = "analysis-reports"

internal val LocalReportCapture = staticCompositionLocalOf { false }

internal class AnalysisReportSection(
    val id: String,
    val title: String,
    val content: @Composable () -> Unit
)

private enum class ReportFormat(val label: String, val extension: String, val mimeType: String) {
    PDF("PDF Raporu Al", "pdf", "application/pdf"),
    PNG("Ayrı PNG Ekran Görüntüleri Al", "png", "image/png"),
    JPG("Ayrı JPG Ekran Görüntüleri Al", "jpg", "image/jpeg"),
    LONG_PNG("Uzun PNG Ekran Görüntüsü Al", "png", "image/png"),
    ZIP("Tüm Ekran Görüntülerini ZIP Olarak Al", "zip", "application/zip")
}

private data class ReportFiles(val files: List<File>, val mimeType: String)

@Composable
internal fun AnalysisReportButton(
    sections: List<AnalysisReportSection>,
    originalUri: Uri?,
    images: List<Pair<String, Bitmap>>,
    analyzedAt: Long,
    screenWidthPx: Int,
    enabled: Boolean
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val parentComposition = rememberCompositionContext()
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val shapes = MaterialTheme.shapes
    val scope = rememberCoroutineScope()
    var choosingFormat by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf<ReportFiles?>(null) }

    val saveFile = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val file = ready?.files?.singleOrNull()
        val uri = result.data?.data
        if (file != null && uri != null) {
            busy = true
            scope.launch {
                saveReport(context) { copyReportFile(context, file, uri) }
                busy = false
            }
        }
    }
    val saveFolder = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { tree ->
        val report = ready
        if (report != null && tree != null) {
            busy = true
            scope.launch {
                saveReport(context) {
                    val parent = DocumentsContract.buildDocumentUriUsingTree(
                        tree, DocumentsContract.getTreeDocumentId(tree)
                    )
                    val created = mutableListOf<Uri>()
                    try {
                        report.files.forEach { file ->
                            val uri = DocumentsContract.createDocument(
                                context.contentResolver, parent, report.mimeType, file.name
                            ) ?: throw IOException("Dosya oluşturulamadı")
                            created.add(uri)
                            copyReportFile(context, file, uri)
                        }
                    } catch (error: Exception) {
                        created.forEach { uri ->
                            runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
                        }
                        throw error
                    }
                }
                busy = false
            }
        }
    }

    Button(
        onClick = { choosingFormat = true },
        enabled = enabled && screenWidthPx > 0 && !busy,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(if (busy) "Rapor işleniyor…" else "Rapor Al")
    }

    if (choosingFormat) {
        AlertDialog(
            onDismissRequest = { choosingFormat = false },
            title = { Text("Rapor Al") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    ReportFormat.entries.forEach { format ->
                        TextButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                choosingFormat = false
                                busy = true
                                val captureDensity = Density(
                                    REPORT_WIDTH * density.density / screenWidthPx,
                                    density.fontScale
                                )
                                val viewContext = ComposeViewContext(hostView, parentComposition)
                                scope.launch {
                                    try {
                                        ready = createReport(
                                            context, format, sections, originalUri, images, analyzedAt,
                                            colors.background.toArgb(),
                                            gap = with(captureDensity) { 14.dp.roundToPx() }
                                        ) { section ->
                                            ComposeView(hostView.context).apply {
                                                setContent {
                                                    MaterialTheme(colors, typography = typography, shapes = shapes) {
                                                        CompositionLocalProvider(
                                                            LocalDensity provides captureDensity,
                                                            LocalLayoutDirection provides direction,
                                                            LocalReportCapture provides true
                                                        ) {
                                                            Box(
                                                                Modifier.fillMaxWidth()
                                                                    .background(colors.background)
                                                                    .padding(horizontal = 16.dp)
                                                            ) { section.content() }
                                                        }
                                                    }
                                                }
                                                try {
                                                    createComposition(viewContext)
                                                    measure(
                                                        View.MeasureSpec.makeMeasureSpec(REPORT_WIDTH, View.MeasureSpec.EXACTLY),
                                                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                                                    )
                                                    layout(0, 0, measuredWidth, measuredHeight)
                                                } catch (error: Throwable) {
                                                    disposeComposition()
                                                    throw error
                                                }
                                            }
                                        }
                                    } catch (error: CancellationException) {
                                        throw error
                                    } catch (error: OutOfMemoryError) {
                                        Toast.makeText(context, "Rapor için yeterli bellek yok.", Toast.LENGTH_LONG).show()
                                    } catch (error: Exception) {
                                        Toast.makeText(context, "Rapor oluşturulamadı.", Toast.LENGTH_LONG).show()
                                    } finally {
                                        busy = false
                                    }
                                }
                            }
                        ) { Text(format.label) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choosingFormat = false }) { Text("Vazgeç") } }
        )
    }

    ready?.let { report ->
        AlertDialog(
            onDismissRequest = { if (!busy) ready = null },
            title = { Text("Rapor hazır") },
            text = { Text("${report.files.size} dosya oluşturuldu.") },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        try {
                            val file = report.files.singleOrNull()
                            if (file == null) {
                                saveFolder.launch(null)
                            } else {
                                saveFile.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                                    addCategory(Intent.CATEGORY_OPENABLE)
                                    type = report.mimeType
                                    putExtra(Intent.EXTRA_TITLE, file.name)
                                })
                            }
                        } catch (error: Exception) {
                            Toast.makeText(context, "Dosya seçici açılamadı.", Toast.LENGTH_LONG).show()
                        }
                    }
                ) { Text("Kaydet") }
            },
            dismissButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        try {
                            shareReport(context, report)
                        } catch (error: Exception) {
                            Toast.makeText(context, "Paylaşım açılamadı.", Toast.LENGTH_LONG).show()
                        }
                    }
                ) { Text("Paylaş") }
            }
        )
    }
}

private suspend fun createReport(
    context: Context,
    format: ReportFormat,
    sections: List<AnalysisReportSection>,
    originalUri: Uri?,
    images: List<Pair<String, Bitmap>>,
    analyzedAt: Long,
    background: Int,
    gap: Int,
    createView: (AnalysisReportSection) -> ComposeView
): ReportFiles {
    val folder = File(context.cacheDir, "$REPORT_CACHE/${UUID.randomUUID()}")
    val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss-SSS", Locale.ROOT)
        .format(System.currentTimeMillis())
    val prefix = "ResFi_$stamp"
    // Leave room for the displayed analysis and for a second bitmap when trimming a strip.
    val maxHeight = (Runtime.getRuntime().maxMemory() / (12L * REPORT_WIDTH * 4))
        .coerceIn(1536L, 4096L).toInt()
    try {
        withContext(Dispatchers.IO) {
            if (!folder.mkdirs()) throw IOException("Rapor klasörü oluşturulamadı")
        }
        val files = when (format) {
            ReportFormat.PDF -> {
                val file = File(folder, "$prefix.pdf")
                val date = SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.ROOT).format(analyzedAt)
                writePdf(file, sections, date, maxHeight, createView)
                listOf(file)
            }
            ReportFormat.LONG_PNG -> writeLongPng(
                folder, prefix, sections, maxHeight, background, gap, createView
            )
            ReportFormat.PNG, ReportFormat.JPG, ReportFormat.ZIP -> {
                val jpeg = format == ReportFormat.JPG
                val screenshots = writeScreenshots(
                    folder, prefix, sections, maxHeight, jpeg, createView
                )
                if (format == ReportFormat.ZIP) {
                    val zip = File(folder, "$prefix.zip")
                    withContext(Dispatchers.IO) {
                        writeZip(context, zip, prefix, screenshots, originalUri, images)
                        screenshots.forEach { it.delete() }
                    }
                    listOf(zip)
                } else {
                    screenshots
                }
            }
        }
        return ReportFiles(files, format.mimeType)
    } catch (error: Throwable) {
        withContext(NonCancellable + Dispatchers.IO) { folder.deleteRecursively() }
        throw error
    }
}

private suspend fun writeScreenshots(
    folder: File,
    prefix: String,
    sections: List<AnalysisReportSection>,
    maxHeight: Int,
    jpeg: Boolean,
    createView: (AnalysisReportSection) -> ComposeView
): List<File> {
    val files = mutableListOf<File>()
    val extension = if (jpeg) ReportFormat.JPG.extension else ReportFormat.PNG.extension
    drawSections(sections, createView) { section, view ->
        forEachSlice(view.height, maxHeight) { top, height, part ->
            val suffix = if (view.height > maxHeight) "-${part.toString().padStart(2, '0')}" else ""
            val file = File(folder, "${prefix}_${section.id}$suffix.$extension")
            val bitmap = Bitmap.createBitmap(REPORT_WIDTH, height, Bitmap.Config.ARGB_8888)
            try {
                view.drawSlice(bitmap, sourceY = top, height = height)
                writeImage(file, bitmap, jpeg)
                files.add(file)
            } finally {
                bitmap.recycle()
            }
        }
    }
    return files
}

private suspend fun writeLongPng(
    folder: File,
    prefix: String,
    sections: List<AnalysisReportSection>,
    maxHeight: Int,
    background: Int,
    gap: Int,
    createView: (AnalysisReportSection) -> ComposeView
): List<File> {
    val files = mutableListOf<File>()
    val strip = Bitmap.createBitmap(REPORT_WIDTH, maxHeight, Bitmap.Config.ARGB_8888)
    var used = 0
    suspend fun flush() {
        if (used == 0) return
        val cropped = Bitmap.createBitmap(strip, 0, 0, REPORT_WIDTH, used)
        try {
            val part = (files.size + 1).toString().padStart(2, '0')
            val file = File(folder, "${prefix}_uzun-$part.png")
            writeImage(file, cropped, jpeg = false)
            files.add(file)
            used = 0
        } finally {
            if (cropped !== strip) cropped.recycle()
        }
    }

    try {
        drawSections(sections, createView) { _, view ->
            if (used > 0 && used + gap + view.height > maxHeight) flush()
            if (used == 0) strip.eraseColor(background) else used += gap

            var top = 0
            while (top < view.height) {
                val height = minOf(maxHeight - used, view.height - top)
                view.drawSlice(strip, sourceY = top, height = height, destinationY = used)
                top += height
                used += height
                if (top < view.height) {
                    flush()
                    strip.eraseColor(background)
                }
            }
        }
        flush()
        return files
    } finally {
        strip.recycle()
    }
}

private suspend fun writePdf(
    file: File,
    sections: List<AnalysisReportSection>,
    date: String,
    maxHeight: Int,
    createView: (AnalysisReportSection) -> ComposeView
) {
    val imageWidth = PDF_WIDTH - 2 * PDF_MARGIN
    val pagePixels = minOf(maxHeight, (PDF_HEIGHT - PDF_IMAGE_TOP - PDF_MARGIN) * REPORT_WIDTH / imageWidth)
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    val imagePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    var pageNumber = 0
    val pdf = PdfDocument()
    try {
        drawSections(sections, createView) { section, view ->
            forEachSlice(view.height, pagePixels) { top, height, _ ->
                val bitmap = Bitmap.createBitmap(REPORT_WIDTH, height, Bitmap.Config.ARGB_8888)
                view.drawSlice(bitmap, sourceY = top, height = height)
                withContext(Dispatchers.IO) {
                    pageNumber++
                    val page = pdf.startPage(PdfDocument.PageInfo.Builder(PDF_WIDTH, PDF_HEIGHT, pageNumber).create())
                    try {
                        textPaint.typeface = Typeface.DEFAULT_BOLD
                        textPaint.textSize = 15f
                        page.canvas.drawText(section.title, PDF_MARGIN.toFloat(), 29f, textPaint)
                        textPaint.typeface = Typeface.DEFAULT
                        textPaint.textSize = 10f
                        page.canvas.drawText("Test tarihi  $date", PDF_MARGIN.toFloat(), 47f, textPaint)
                        val number = "Sayfa $pageNumber"
                        page.canvas.drawText(
                            number, PDF_WIDTH - PDF_MARGIN - textPaint.measureText(number), 47f, textPaint
                        )
                        val imageHeight = height * imageWidth.toFloat() / REPORT_WIDTH
                        page.canvas.drawBitmap(
                            bitmap, null,
                            RectF(
                                PDF_MARGIN.toFloat(), PDF_IMAGE_TOP.toFloat(),
                                (PDF_WIDTH - PDF_MARGIN).toFloat(), PDF_IMAGE_TOP + imageHeight
                            ),
                            imagePaint
                        )
                    } finally {
                        pdf.finishPage(page)
                    }
                }
            }
        }
        withContext(Dispatchers.IO) { file.outputStream().buffered().use(pdf::writeTo) }
    } finally {
        pdf.close()
    }
}

private suspend fun drawSections(
    sections: List<AnalysisReportSection>,
    createView: (AnalysisReportSection) -> ComposeView,
    draw: suspend (AnalysisReportSection, ComposeView) -> Unit
) {
    sections.forEach { section ->
        withFrameNanos { }
        val view = createView(section)
        try {
            check(view.height > 0) { "Analiz bölümü çizilemedi" }
            draw(section, view)
        } finally {
            view.disposeComposition()
        }
    }
}

private suspend fun forEachSlice(
    fullHeight: Int,
    limit: Int,
    render: suspend (top: Int, height: Int, part: Int) -> Unit
) {
    var top = 0
    var part = 1
    while (top < fullHeight) {
        val height = minOf(limit, fullHeight - top)
        render(top, height, part++)
        if (top + height == fullHeight) break
        // A line cut at the page boundary remains readable in the overlapping part.
        top += height - PAGE_OVERLAP
    }
}

private fun ComposeView.drawSlice(bitmap: Bitmap, sourceY: Int, height: Int, destinationY: Int = 0) {
    val canvas = Canvas(bitmap)
    canvas.clipRect(0, destinationY, REPORT_WIDTH, destinationY + height)
    canvas.translate(0f, (destinationY - sourceY).toFloat())
    draw(canvas)
}

private suspend fun writeImage(file: File, bitmap: Bitmap, jpeg: Boolean) = withContext(Dispatchers.IO) {
    val format = if (jpeg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG
    file.outputStream().buffered().use { bitmap.encode(format, it) }
}

private fun Bitmap.encode(format: Bitmap.CompressFormat, output: OutputStream) {
    if (!compress(format, 100, output)) throw IOException("Görüntü kodlanamadı")
}

private fun writeZip(
    context: Context,
    file: File,
    prefix: String,
    screenshots: List<File>,
    originalUri: Uri?,
    images: List<Pair<String, Bitmap>>
) {
    // Stage the optional original so a revoked URI grant cannot leave a partial ZIP entry.
    val source = File(file.parentFile, "original.tmp")
    val extension = originalUri?.let { uri ->
        try {
            val resolver = context.contentResolver
            val mime = resolver.getType(uri)
            val copied = resolver.openInputStream(uri)?.use { input ->
                source.outputStream().use { output -> input.copyTo(output) }
            }
            if (copied != null && copied > 0) {
                MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "img"
            } else null
        } catch (error: IOException) {
            null
        } catch (error: SecurityException) {
            null
        }
    }
    try {
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            screenshots.forEach { screenshot ->
                zip.putNextEntry(ZipEntry("ekran-goruntuleri/${screenshot.name}"))
                screenshot.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
            if (extension != null) {
                zip.putNextEntry(ZipEntry("goruntuler/${prefix}_orijinal-kaynak.$extension"))
                source.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
            images.forEach { (name, bitmap) ->
                zip.putNextEntry(ZipEntry("goruntuler/${prefix}_$name.png"))
                bitmap.encode(Bitmap.CompressFormat.PNG, zip)
                zip.closeEntry()
            }
        }
    } finally {
        source.delete()
    }
}

private suspend fun saveReport(context: Context, save: () -> Unit) {
    try {
        withContext(Dispatchers.IO) { save() }
        Toast.makeText(context, "Rapor kaydedildi.", Toast.LENGTH_SHORT).show()
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Toast.makeText(context, "Rapor kaydedilemedi.", Toast.LENGTH_LONG).show()
    }
}

private fun copyReportFile(context: Context, file: File, uri: Uri) {
    val output = context.contentResolver.openOutputStream(uri)
        ?: throw IOException("Dosya yazmak için açılamadı")
    output.use { destination -> file.inputStream().use { it.copyTo(destination) } }
}

private fun shareReport(context: Context, report: ReportFiles) {
    val uris = ArrayList(report.files.map { file ->
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    })
    val intent = Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
        type = report.mimeType
        if (uris.size == 1) {
            putExtra(Intent.EXTRA_STREAM, uris.single())
        } else {
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        }
        clipData = ClipData.newUri(context.contentResolver, "ResFi raporu", uris.first()).apply {
            uris.drop(1).forEach { addItem(ClipData.Item(it)) }
        }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Raporu paylaş"))
}
