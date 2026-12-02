package com.example.print

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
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
import com.example.model.FileItem
import com.example.model.FileType
import com.example.ui.viewer.OfficeDocumentParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

object FilePrintService {

    suspend fun printFile(context: Context, item: FileItem): Result<Unit> {
        return runCatching {
            val file = item.file
            require(file.exists() && file.isFile) { "File is not available for printing." }
            val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                ?: error("Android Print Service is unavailable on this device.")

            val jobName = "Folio — ${item.name}"

            when (item.type) {
                FileType.PDF -> {
                    withContext(Dispatchers.Main) {
                        printManager.print(
                            jobName,
                            PdfFilePrintAdapter(file),
                            PrintAttributes.Builder().build(),
                        )
                    }
                }
                FileType.IMAGE -> {
                    withContext(Dispatchers.Main) {
                        printManager.print(
                            jobName,
                            ImagePrintAdapter(context, file),
                            PrintAttributes.Builder()
                                .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                                .build(),
                        )
                    }
                }
                FileType.MARKDOWN, FileType.CODE, FileType.TEXT, FileType.CSV -> {
                    val content = withContext(Dispatchers.IO) {
                        val maxBytes = 1024 * 1024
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
                    val isMono = item.type == FileType.CODE || item.type == FileType.CSV
                    withContext(Dispatchers.Main) {
                        printManager.print(
                            jobName,
                            TextPrintAdapter(context, item.name, content, isMono),
                            PrintAttributes.Builder().build(),
                        )
                    }
                }
                FileType.WORD, FileType.EXCEL, FileType.POWERPOINT -> {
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
}

private class PdfFilePrintAdapter(private val file: File) : PrintDocumentAdapter() {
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
        val info = PrintDocumentInfo.Builder(file.name)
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

private class ImagePrintAdapter(
    private val context: Context,
    private val file: File,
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
        val info = PrintDocumentInfo.Builder(file.name)
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_PHOTO)
            .setPageCount(1)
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
            if (cancellationSignal?.isCanceled == true) {
                callback.onWriteCancelled()
                return
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val maxDim = max(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
            var sampleSize = 1
            while (maxDim / sampleSize > 2400) sampleSize *= 2

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
                ?: error("Could not decode image for printing.")

            val page = pdfDocument.startPage(0)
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
                canvas.drawBitmap(bitmap, null, RectF(left, top, left + drawW, top + drawH), Paint(Paint.FILTER_BITMAP_FLAG))
            } finally {
                bitmap.recycle()
                pdfDocument.finishPage(page)
            }

            FileOutputStream(destination.fileDescriptor).use { out ->
                pdfDocument.writeTo(out)
            }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (err: Throwable) {
            callback.onWriteFailed(err.message ?: "Failed to print image.")
        } finally {
            pdfDocument.close()
        }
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
