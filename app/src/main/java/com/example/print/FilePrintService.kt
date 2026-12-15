package com.example.print

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.print.pdf.PrintedPdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.data.RootShellManager
import com.example.model.FileItem
import com.example.model.FileType
import com.example.model.isPrintableFile
import com.example.ui.viewer.OfficeDocumentParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.min

object FilePrintService {

    // Hold a strong reference to the active WebView while Android Print preview is running
    @Volatile
    private var activePrintWebView: WebView? = null

    suspend fun printFile(
        context: Context,
        item: FileItem,
        rootShell: RootShellManager? = null,
    ): Result<Unit> {
        return runCatching {
            require(isPrintableFile(item)) {
                "This file format (${item.type.label}) cannot be printed directly."
            }
            val file = materializePrintableFile(context, item, rootShell)
            val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                ?: error("Android Print Service is unavailable on this device.")

            val jobName = "Folio — ${item.name}"
            val ext = item.extension

            when {
                item.type == FileType.PDF -> {
                    withContext(Dispatchers.Main) {
                        printManager.print(
                            jobName,
                            PdfFilePrintAdapter(file, item.name),
                            PrintAttributes.Builder().build(),
                        )
                    }
                }
                ext in setOf("html", "htm", "xhtml") -> {
                    val html = readUtf8Capped(file, maxBytes = 1024 * 1024)
                    val printedViaWebView = printHtmlViaWebView(
                        context = context,
                        printManager = printManager,
                        jobName = jobName,
                        html = html,
                    )
                    if (!printedViaWebView) {
                        withContext(Dispatchers.Main) {
                            printManager.print(
                                jobName,
                                TextPrintAdapter(context, item.name, html, monospace = true),
                                PrintAttributes.Builder().build(),
                            )
                        }
                    }
                }
                ext == "svg" -> {
                    val svgContent = readUtf8Capped(file, maxBytes = 1024 * 1024)
                    val wrappedHtml = """
                        <!DOCTYPE html>
                        <html>
                        <head><meta charset="utf-8"><style>
                          html, body { margin: 0; padding: 16px; display: flex; align-items: center; justify-content: center; }
                          svg { max-width: 100%; height: auto; }
                        </style></head>
                        <body>$svgContent</body>
                        </html>
                    """.trimIndent()
                    val printedViaWebView = printHtmlViaWebView(
                        context = context,
                        printManager = printManager,
                        jobName = jobName,
                        html = wrappedHtml,
                    )
                    if (!printedViaWebView) {
                        withContext(Dispatchers.Main) {
                            printManager.print(
                                jobName,
                                TextPrintAdapter(context, item.name, svgContent, monospace = true),
                                PrintAttributes.Builder().build(),
                            )
                        }
                    }
                }
                item.type == FileType.IMAGE -> {
                    withContext(Dispatchers.Main) {
                        printManager.print(
                            jobName,
                            MultiImagePrintAdapter(context, listOf(file), item.name),
                            PrintAttributes.Builder()
                                .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                                .build(),
                        )
                    }
                }
                item.type in setOf(FileType.MARKDOWN, FileType.CODE, FileType.TEXT, FileType.CSV) -> {
                    val content = readUtf8Capped(file, maxBytes = 1024 * 1024)
                    val isMono = item.type == FileType.CODE || item.type == FileType.CSV
                    withContext(Dispatchers.Main) {
                        printManager.print(
                            jobName,
                            TextPrintAdapter(context, item.name, content, isMono),
                            PrintAttributes.Builder().build(),
                        )
                    }
                }
                item.type in setOf(FileType.WORD, FileType.EXCEL, FileType.POWERPOINT) -> {
                    val text = OfficeDocumentParser.extractPlainTextForPrint(file, item.type)
                    val isMono = item.type == FileType.EXCEL
                    withContext(Dispatchers.Main) {
                        printManager.print(
                            jobName,
                            TextPrintAdapter(context, item.name, text, isMono),
                            PrintAttributes.Builder().build(),
                        )
                    }
                }
                else -> error("This file format (${item.type.label}) cannot be printed directly.")
            }
        }
    }

    suspend fun printImages(
        context: Context,
        items: List<FileItem>,
        rootShell: RootShellManager? = null,
    ): Result<Unit> {
        return runCatching {
            val imageItems = items.filter { !it.isDirectory && it.type == FileType.IMAGE && it.extension != "svg" }
            require(imageItems.isNotEmpty()) { "No printable images selected." }
            if (imageItems.size == 1 && items.size == 1) {
                return printFile(context, items.first(), rootShell)
            }
            val resolvedFiles = imageItems.map { materializePrintableFile(context, it, rootShell) }
            val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                ?: error("Android Print Service is unavailable on this device.")
            val jobName = "Folio — ${resolvedFiles.size} Photos"
            withContext(Dispatchers.Main) {
                printManager.print(
                    jobName,
                    MultiImagePrintAdapter(context, resolvedFiles, "${resolvedFiles.size} Photos"),
                    PrintAttributes.Builder()
                        .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                        .build(),
                )
            }
        }
    }

    private suspend fun materializePrintableFile(
        context: Context,
        item: FileItem,
        rootShell: RootShellManager?,
    ): File = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        when {
            item.isSafUri -> {
                val stageDir = File(appContext.cacheDir, "print_stage").apply { mkdirs() }
                pruneOldPrintCache(stageDir)
                val safeExt = item.extension.takeIf { it.isNotBlank() }?.let { ".$it" }.orEmpty()
                val dest = File(stageDir, "print_${System.currentTimeMillis()}$safeExt")
                val copied = runCatching {
                    appContext.contentResolver.openInputStream(Uri.parse(item.path))?.use { input ->
                        dest.outputStream().use { output -> input.copyTo(output, 128 * 1024) }
                        true
                    } ?: false
                }.getOrDefault(false)
                require(copied && dest.exists() && dest.length() > 0L) {
                    "Unable to read \"${item.name}\" from external storage for printing."
                }
                dest
            }
            item.isRootItem -> {
                val shell = rootShell ?: RootShellManager(appContext)
                shell.materializeToCache(item).getOrElse { err ->
                    error(err.message ?: "Unable to read \"${item.name}\" from root storage for printing.")
                }
            }
            else -> {
                val file = item.file
                require(file.exists() && file.isFile) { "File is not available for printing." }
                file
            }
        }
    }

    private fun pruneOldPrintCache(stageDir: File) {
        runCatching {
            val cutoff = System.currentTimeMillis() - 15 * 60 * 1000L
            stageDir.listFiles()?.forEach { f ->
                if (f.lastModified() < cutoff) f.delete()
            }
        }
    }

    private suspend fun readUtf8Capped(file: File, maxBytes: Int): String = withContext(Dispatchers.IO) {
        if (file.length() > maxBytes) {
            FileInputStream(file).use { input ->
                val buf = ByteArray(maxBytes)
                val n = input.read(buf).coerceAtLeast(0)
                String(buf, 0, n, Charsets.UTF_8)
            }
        } else {
            file.readText(Charsets.UTF_8)
        }
    }

    private suspend fun printHtmlViaWebView(
        context: Context,
        printManager: PrintManager,
        jobName: String,
        html: String,
    ): Boolean = withContext(Dispatchers.Main) {
        runCatching {
            suspendCancellableCoroutine { cont ->
                val webView = WebView(context).apply {
                    settings.javaScriptEnabled = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                }
                activePrintWebView = webView
                webView.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        view: WebView?,
                        request: WebResourceRequest?,
                    ): Boolean = true

                    override fun onPageFinished(view: WebView, url: String?) {
                        if (!cont.isActive) return
                        val adapter = view.createPrintDocumentAdapter(jobName)
                        printManager.print(
                            jobName,
                            adapter,
                            PrintAttributes.Builder()
                                .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                                .build(),
                        )
                        cont.resume(true)
                    }
                }
                webView.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
            }
        }.getOrDefault(false)
    }
}

private class PdfFilePrintAdapter(
    private val file: File,
    private val displayName: String = file.name,
) : PrintDocumentAdapter() {
    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?,
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        val info = PrintDocumentInfo.Builder(displayName)
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
            .build()
        callback.onLayoutFinished(info, true)
    }

    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback,
    ) {
        runCatching {
            FileInputStream(file).use { input ->
                FileOutputStream(destination.fileDescriptor).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        if (cancellationSignal?.isCanceled == true) {
                            callback.onWriteCancelled()
                            return
                        }
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                    }
                }
            }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        }.onFailure { err ->
            callback.onWriteFailed(err.message ?: "Failed to write PDF to print spooler.")
        }
    }
}

private class MultiImagePrintAdapter(
    private val context: Context,
    private val files: List<File>,
    private val documentTitle: String,
) : PrintDocumentAdapter() {

    private var printAttributes: PrintAttributes = PrintAttributes.Builder().build()

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?,
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        printAttributes = newAttributes
        val info = PrintDocumentInfo.Builder(documentTitle)
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_PHOTO)
            .setPageCount(files.size.coerceAtLeast(1))
            .build()
        callback.onLayoutFinished(info, newAttributes != oldAttributes)
    }

    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback,
    ) {
        val pdfDocument = PrintedPdfDocument(context, printAttributes)
        try {
            val writtenPages = mutableListOf<PageRange>()
            for (index in files.indices) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onWriteCancelled()
                    return
                }
                if (!pages.any { index in it.start..it.end }) continue

                val bitmap = decodeOrientedBitmap(files[index])
                    ?: error("Could not decode image \"${files[index].name}\" for printing.")

                val page = pdfDocument.startPage(index)
                try {
                    val canvas = page.canvas
                    val margin = 24f
                    val availW = (canvas.width - margin * 2).coerceAtLeast(1f)
                    val availH = (canvas.height - margin * 2).coerceAtLeast(1f)
                    val scale = min(availW / bitmap.width.toFloat(), availH / bitmap.height.toFloat())
                    val drawW = bitmap.width * scale
                    val drawH = bitmap.height * scale
                    val left = (canvas.width - drawW) / 2f
                    val top = (canvas.height - drawH) / 2f
                    canvas.drawBitmap(
                        bitmap,
                        null,
                        RectF(left, top, left + drawW, top + drawH),
                        Paint(Paint.FILTER_BITMAP_FLAG),
                    )
                } finally {
                    bitmap.recycle()
                    pdfDocument.finishPage(page)
                }
                writtenPages.add(PageRange(index, index))
            }

            FileOutputStream(destination.fileDescriptor).use { out ->
                pdfDocument.writeTo(out)
            }
            callback.onWriteFinished(
                if (writtenPages.isEmpty()) arrayOf(PageRange.ALL_PAGES) else writtenPages.toTypedArray(),
            )
        } catch (err: Throwable) {
            callback.onWriteFailed(err.message ?: "Failed to print image.")
        } finally {
            pdfDocument.close()
        }
    }

    private fun decodeOrientedBitmap(file: File): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val decoded = runCatching {
                val source = ImageDecoder.createSource(file)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val maxDim = max(info.size.width, info.size.height).coerceAtLeast(1)
                    if (maxDim > 2400) {
                        val ratio = 2400f / maxDim.toFloat()
                        decoder.setTargetSize(
                            (info.size.width * ratio).toInt().coerceAtLeast(1),
                            (info.size.height * ratio).toInt().coerceAtLeast(1),
                        )
                    }
                }
            }.getOrNull()
            if (decoded != null) return decoded
        }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val maxDim = max(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        var sampleSize = 1
        while (maxDim / sampleSize > 2400) sampleSize *= 2
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
    }
}

private class TextPrintAdapter(
    private val context: Context,
    private val documentTitle: String,
    private val content: String,
    private val monospace: Boolean,
) : PrintDocumentAdapter() {

    private var printAttributes: PrintAttributes = PrintAttributes.Builder().build()
    private var totalPages: Int = 1
    private var cachedLayout: StaticLayout? = null
    private var pageLineRanges: List<IntRange> = emptyList()

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?,
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        printAttributes = newAttributes
        computePagination(newAttributes)

        val info = PrintDocumentInfo.Builder(documentTitle)
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(totalPages)
            .build()
        callback.onLayoutFinished(info, true)
    }

    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback,
    ) {
        val pdfDocument = PrintedPdfDocument(context, printAttributes)
        try {
            val layout = cachedLayout ?: run {
                computePagination(printAttributes)
                cachedLayout!!
            }
            val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.DKGRAY
                textSize = 9.5f
                typeface = Typeface.DEFAULT_BOLD
            }
            val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.GRAY
                textSize = 8.5f
            }
            val rulePaint = Paint().apply {
                color = Color.LTGRAY
                strokeWidth = 0.75f
            }

            val marginX = 36f
            val headerY = 28f
            val contentTop = 44f

            for (pageIndex in pageLineRanges.indices) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onWriteCancelled()
                    return
                }
                if (!isPageInRange(pageIndex, pages)) continue

                val page = pdfDocument.startPage(pageIndex)
                val canvas: Canvas = page.canvas
                canvas.drawText(documentTitle, marginX, headerY, headerPaint)
                canvas.drawLine(marginX, headerY + 6f, canvas.width - marginX, headerY + 6f, rulePaint)

                val range = pageLineRanges[pageIndex]
                val firstLineTop = layout.getLineTop(range.first).toFloat()
                val lastLineBottom = layout.getLineBottom(range.last).toFloat()

                canvas.save()
                canvas.clipRect(
                    marginX,
                    contentTop,
                    canvas.width - marginX,
                    contentTop + (lastLineBottom - firstLineTop) + 4f,
                )
                canvas.translate(marginX, contentTop - firstLineTop)
                layout.draw(canvas)
                canvas.restore()

                val footerText = "Page ${pageIndex + 1} of $totalPages"
                canvas.drawText(
                    footerText,
                    canvas.width - marginX - footerPaint.measureText(footerText),
                    canvas.height - 20f,
                    footerPaint,
                )
                pdfDocument.finishPage(page)
            }

            FileOutputStream(destination.fileDescriptor).use { out ->
                pdfDocument.writeTo(out)
            }
            callback.onWriteFinished(pages)
        } catch (err: Throwable) {
            callback.onWriteFailed(err.message ?: "Failed to print document.")
        } finally {
            pdfDocument.close()
        }
    }

    private fun computePagination(attrs: PrintAttributes) {
        val media = attrs.mediaSize ?: PrintAttributes.MediaSize.NA_LETTER
        // MediaSize dimensions are in mils (1/1000 inch); PDF points are 1/72 inch
        val pageWidthPt = ((media.widthMils / 1000f) * 72f).toInt().coerceAtLeast(300)
        val pageHeightPt = ((media.heightMils / 1000f) * 72f).toInt().coerceAtLeast(400)

        val marginX = 36
        val contentWidth = (pageWidthPt - marginX * 2).coerceAtLeast(200)
        val usableHeight = (pageHeightPt - 44 - 36).coerceAtLeast(200)

        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = if (monospace) 9.5f else 10.5f
            typeface = if (monospace) Typeface.MONOSPACE else Typeface.SANS_SERIF
        }

        val safeText = content.ifEmpty { " " }
        val layout = StaticLayout.Builder
            .obtain(safeText, 0, safeText.length, textPaint, contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(2f, 1.15f)
            .setIncludePad(false)
            .build()

        val ranges = mutableListOf<IntRange>()
        var startLine = 0
        val lineCount = layout.lineCount
        while (startLine < lineCount) {
            val startTop = layout.getLineTop(startLine)
            var endLine = startLine
            while (endLine + 1 < lineCount && (layout.getLineBottom(endLine + 1) - startTop) <= usableHeight) {
                endLine++
            }
            ranges.add(startLine..endLine)
            startLine = endLine + 1
        }
        cachedLayout = layout
        pageLineRanges = ranges.ifEmpty { listOf(0..0) }
        totalPages = pageLineRanges.size
    }

    private fun isPageInRange(pageIndex: Int, ranges: Array<out PageRange>): Boolean {
        return ranges.any { r -> pageIndex in r.start..r.end }
    }
}
