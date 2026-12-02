package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.R
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

object SampleWorkspaceSeeder {

    private const val SEED_MARKER = ".folio_workspace_v1"

    fun seedIfNeeded(context: Context, workspaceRoot: File): List<String> {
        val marker = File(context.filesDir, SEED_MARKER)
        if (marker.exists()) return emptyList()

        workspaceRoot.mkdirs()

        val projectsDir = File(workspaceRoot, "Projects").apply { mkdirs() }
        val documentsDir = File(workspaceRoot, "Documents").apply { mkdirs() }
        val designDir = File(workspaceRoot, "Design Assets").apply { mkdirs() }
        val notesDir = File(workspaceRoot, "Notes").apply { mkdirs() }
        val archiveDir = File(workspaceRoot, "Archive").apply { mkdirs() }

        // 1. Copy generated high-res editorial photography & graphic art into real JPEG files
        copyDrawableToJpg(
            context,
            R.drawable.img_sample_nature_1796180783426,
            File(workspaceRoot, "Alpine_Sunrise_Hero.jpg"),
        )
        copyDrawableToJpg(
            context,
            R.drawable.img_sample_architecture_1796180783080,
            File(designDir, "Pavilion_Study_01.jpg"),
        )
        copyDrawableToJpg(
            context,
            R.drawable.img_sample_poster_1796180783073,
            File(designDir, "Swiss_Grid_Poster.jpg"),
        )

        // 2. Create real multi-page PDF documents via Android PdfDocument
        createProductBriefPdf(File(documentsDir, "Q4_Product_Brief.pdf"))
        createBrandGuidePdf(File(projectsDir, "Studio_Brand_Guide.pdf"))

        // 3. Create real playable PCM WAV chime audio file
        createHarmonicChimeWav(File(designDir, "Studio_Chime_Chord.wav"))

        // 4. Create rich Markdown, CSV, JSON, Code, and Text files
        File(workspaceRoot, "Welcome_Guide.md").writeText(
            """
            # Welcome to Folio

            Folio is a tactile Android file manager with a built-in multi-format viewer and fluid drag-and-drop organization.

            ## Try Drag & Drop Right Now
            - Drag the **6-dot handle** on any row or card (or **long-press** any item).
            - Drop a file onto any **folder** in the list, the **Quick Drop Shelf** at the top, or any **parent breadcrumb** chip.
            - Drop onto the bottom **Star** or **Trash** dock for instant actions with Undo support.
            - Select multiple items to move an entire batch at once.

            ## Built-In File Viewers
            - **Images**: Pinch-to-zoom, double-tap zoom, rotate, and inspect dimensions.
            - **PDFs**: Multi-page native renderer with zoom and page switcher.
            - **Markdown & Code**: Toggle live Markdown preview, syntax-highlighted source, and inline editing.
            - **CSV Spreadsheets**: Structured scrollable table view with column headers.
            - **Audio**: Native playback with seek bar and live equalizer bars.
            """.trimIndent()
        )

        File(workspaceRoot, "Quick_Inbox_Note.txt").writeText(
            """
            Inbox Scratchpad — Drag me into Notes or Projects!

            Action items for this week:
            1. Review Q4_Product_Brief.pdf in Documents
            2. Organize Alpine_Sunrise_Hero.jpg into Design Assets
            3. Verify Q4 budget numbers in Documents/Budget_2026.csv
            4. Check color tokens in Projects/ThemeTokens.kt
            """.trimIndent()
        )

        File(documentsDir, "Budget_2026.csv").writeText(
            """
            Department,Category,Q1_USD,Q2_USD,Q3_USD,Q4_USD,Status
            Design,Typography & Print,4200,3800,4500,5100,Approved
            Design,Photography Shoots,6500,5900,7200,8400,Approved
            Engineering,Build Infrastructure,3100,3400,3600,3900,Active
            Engineering,Test Hardware Lab,4800,2200,3100,4200,Active
            Operations,Studio Workspace,9200,9200,9500,9500,Fixed
            Marketing,Launch Campaign,5400,6800,8900,12400,Review
            Research,Usability Sessions,2600,2900,3300,3700,Approved
            """.trimIndent()
        )

        File(projectsDir, "app_config.json").writeText(
            """
            {
              "workspace": "Folio Studio",
              "version": "2.4.0",
              "features": {
                "dragAndDrop": true,
                "multiSelectBatchMove": true,
                "builtInViewers": ["image", "pdf", "markdown", "code", "csv", "audio"],
                "recycleBinRetentionDays": 30
              },
              "theme": {
                "palette": "Swiss Archival",
                "primaryHex": "#1A3A85",
                "accentHex": "#C26D08"
              }
            }
            """.trimIndent()
        )

        File(projectsDir, "ThemeTokens.kt").writeText(
            """
            package studio.design.tokens

            /**
             * Core archival color & spacing tokens for the Folio workspace.
             */
            object ThemeTokens {
                const val PrimaryCobalt = 0xFF1A3A85
                const val SecondaryAmber = 0xFFC26D08
                const val TertiaryTeal = 0xFF0F766E
                const val CanvasAlabaster = 0xFFF6F5F0

                val GridUnitDp = 8
                val CardCornerRadiusDp = 14
                val MinTouchTargetDp = 48

                fun elevationForDepth(level: Int): Int {
                    return when (level) {
                        0 -> 0
                        1 -> 2
                        2 -> 6
                        else -> 12
                    }
                }
            }
            """.trimIndent()
        )

        File(notesDir, "Sprint_Checklist.md").writeText(
            """
            # Sprint 14 Checklist

            ## Completed
            - [x] Finalize Swiss Archival typography scale
            - [x] Export Pavilion architectural renders
            - [x] Audit PDF export legibility on mobile screens

            ## In Progress
            - [ ] Consolidate legacy v1 release docs into Archive
            - [ ] Import client reference shots via Android Photo Picker
            - [ ] Share Q4 Product Brief with design leads
            """.trimIndent()
        )

        File(notesDir, "Architecture_Log.txt").writeText(
            """
            [2026-11-28] Adopted zero-permission SAF + Photo Picker import pipeline.
            [2026-11-29] Added real-time hit-testing overlay for drag-and-drop folders & breadcrumbs.
            [2026-11-30] Verified PdfRenderer bitmap scaling for sharp pinch-to-zoom inspection.
            [2026-12-01] Added Recycle Bin with metadata recovery and one-tap Undo snackbars.
            """.trimIndent()
        )

        File(archiveDir, "Release_v1_Notes.txt").writeText(
            """
            Folio Archive — Release 1.0 Baseline
            ------------------------------------
            Initial directory browser, text previewer, and storage breakdown diagnostics.
            Kept here for historical reference.
            """.trimIndent()
        )

        marker.writeText("seeded")
        return listOf("Welcome_Guide.md", "Documents/Q4_Product_Brief.pdf", "Design Assets/Pavilion_Study_01.jpg")
    }

    private fun copyDrawableToJpg(context: Context, drawableResId: Int, destination: File) {
        runCatching {
            val bitmap = BitmapFactory.decodeResource(context.resources, drawableResId) ?: return
            FileOutputStream(destination).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            bitmap.recycle()
        }
    }

    private fun createProductBriefPdf(destination: File) {
        val doc = PdfDocument()
        try {
            val pageWidth = 595
            val pageHeight = 842

            // Page 1: Cover & Executive Summary
            renderPdfPage(doc, 1, pageWidth, pageHeight) { canvas ->
                val bgPaint = Paint().apply { color = Color.parseColor("#FAF9F6") }
                canvas.drawRect(0f, 0f, pageWidth.toFloat(), pageHeight.toFloat(), bgPaint)

                val headerPaint = Paint().apply { color = Color.parseColor("#1A3A85") }
                canvas.drawRect(0f, 0f, pageWidth.toFloat(), 170f, headerPaint)

                val accentPaint = Paint().apply { color = Color.parseColor("#D97706") }
                canvas.drawRect(48f, 150f, 160f, 158f, accentPaint)

                val whiteTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = 30f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val whiteSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#DCE6FF")
                    textSize = 13f
                }
                canvas.drawText("FOLIO STUDIO  •  Q4 PRODUCT BRIEF", 48f, 54f, whiteSub)
                canvas.drawText("Tactile Mobile File Architecture", 48f, 108f, whiteTitle)

                val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#141821")
                    textSize = 18f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#334155")
                    textSize = 13f
                }

                canvas.drawText("1. Executive Overview", 48f, 224f, headingPaint)
                val lines = listOf(
                    "Modern mobile workflows generate hundreds of visual assets, briefs, tables,",
                    "and quick notes. Folio unifies direct spatial manipulation with zero-latency",
                    "built-in viewers so teams organize documents without context switching.",
                    "",
                    "Key Q4 Deliverables:",
                    "  •  Direct touch drag-and-drop into folders, breadcrumbs, and quick docks",
                    "  •  Multi-select batch relocation with instant Undo recovery",
                    "  •  Native built-in viewers for Images, PDFs, Markdown, Code, CSV, and Audio",
                    "  •  Privacy-first storage architecture using Android Photo Picker & SAF",
                )
                var y = 258f
                lines.forEach { line ->
                    canvas.drawText(line, 48f, y, bodyPaint)
                    y += 22f
                }

                // Visual summary card box
                val cardBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#EEF2FF") }
                val cardRect = RectF(48f, 500f, 547f, 650f)
                canvas.drawRoundRect(cardRect, 14f, 14f, cardBg)

                canvas.drawText("Q4 Performance Targets", 72f, 538f, headingPaint)
                canvas.drawText("•  Drag hit-target recognition latency:  < 16 ms (60+ fps)", 72f, 574f, bodyPaint)
                canvas.drawText("•  PDF first-page render time:  < 120 ms on mid-range hardware", 72f, 600f, bodyPaint)
                canvas.drawText("•  Zero broad external storage permissions required", 72f, 626f, bodyPaint)

                drawPdfFooter(canvas, pageWidth, pageHeight, "Page 1 of 3  •  Confidential Studio Brief")
            }

            // Page 2: Workflow Milestones
            renderPdfPage(doc, 2, pageWidth, pageHeight) { canvas ->
                canvas.drawColor(Color.parseColor("#FAF9F6"))
                val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#1A3A85")
                    textSize = 22f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val subHeading = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#141821")
                    textSize = 15f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#334155")
                    textSize = 13f
                }

                canvas.drawText("2. Drag & Drop Interaction Matrix", 48f, 84f, headingPaint)

                val targets = listOf(
                    "Folder Cards & Rows" to "Hovering highlights the folder in Cobalt Blue with a drop badge.",
                    "Path Breadcrumbs" to "Drag upward onto any ancestor folder chip to promote files.",
                    "Quick Drop Shelf" to "Pinned workspace folders stay accessible across subdirectories.",
                    "Bottom Action Dock" to "Instant Star/Unstar or Trash drop zones appear during drag.",
                )
                var y = 140f
                targets.forEachIndexed { index, (title, desc) ->
                    val box = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
                    val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.parseColor("#D5D2C9")
                        style = Paint.Style.STROKE
                        strokeWidth = 1.5f
                    }
                    val rect = RectF(48f, y, 547f, y + 86f)
                    canvas.drawRoundRect(rect, 12f, 12f, box)
                    canvas.drawRoundRect(rect, 12f, 12f, stroke)

                    canvas.drawText("0${index + 1}  $title", 70f, y + 34f, subHeading)
                    canvas.drawText(desc, 70f, y + 60f, bodyPaint)
                    y += 106f
                }

                drawPdfFooter(canvas, pageWidth, pageHeight, "Page 2 of 3  •  Interaction Design")
            }

            // Page 3: Sign-off & Metrics
            renderPdfPage(doc, 3, pageWidth, pageHeight) { canvas ->
                canvas.drawColor(Color.parseColor("#FAF9F6"))
                val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#1A3A85")
                    textSize = 22f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#334155")
                    textSize = 13f
                }
                canvas.drawText("3. Quality & Storage Readiness", 48f, 84f, headingPaint)

                val bars = listOf(
                    Triple("Images & Art", 0.78f, "#7C3AED"),
                    Triple("PDF Briefs", 0.62f, "#DC2626"),
                    Triple("Markdown & Code", 0.45f, "#059669"),
                    Triple("Tables & Audio", 0.34f, "#0D9488"),
                )
                var y = 148f
                bars.forEach { (label, frac, hex) ->
                    canvas.drawText(label, 48f, y, bodyPaint)
                    val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E5E2DA") }
                    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor(hex) }
                    canvas.drawRoundRect(RectF(48f, y + 12f, 547f, y + 32f), 8f, 8f, track)
                    canvas.drawRoundRect(RectF(48f, y + 12f, 48f + 499f * frac, y + 32f), 8f, 8f, fill)
                    y += 66f
                }

                canvas.drawText(
                    "Prepared for internal studio review. Pinch to zoom or flip pages using controls below.",
                    48f,
                    480f,
                    bodyPaint,
                )
                drawPdfFooter(canvas, pageWidth, pageHeight, "Page 3 of 3  •  Studio Sign-off")
            }

            FileOutputStream(destination).use { doc.writeTo(it) }
        } finally {
            doc.close()
        }
    }

    private fun createBrandGuidePdf(destination: File) {
        val doc = PdfDocument()
        try {
            val w = 595
            val h = 842
            renderPdfPage(doc, 1, w, h) { canvas ->
                canvas.drawColor(Color.parseColor("#141821"))
                val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    textSize = 34f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#FBBF24")
                    textSize = 14f
                    typeface = Typeface.MONOSPACE
                }
                canvas.drawText("SWISS ARCHIVAL IDENTITY", 56f, 110f, labelPaint)
                canvas.drawText("Studio Brand Guide", 56f, 162f, titlePaint)

                val swatches = listOf(
                    Triple("#1A3A85", "Cobalt Ink", "Primary Actions & Focus"),
                    Triple("#D97706", "Archival Amber", "Folders & Highlights"),
                    Triple("#0F766E", "Editorial Teal", "Structured Data & Tables"),
                    Triple("#F6F5F0", "Warm Alabaster", "Light Paper Canvas"),
                )
                var y = 240f
                swatches.forEach { (hex, name, role) ->
                    val swatchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor(hex) }
                    canvas.drawRoundRect(RectF(56f, y, 146f, y + 72f), 12f, 12f, swatchPaint)
                    val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.WHITE
                        textSize = 17f
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    }
                    val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.parseColor("#9BA5B8")
                        textSize = 13f
                    }
                    canvas.drawText("$name  ($hex)", 168f, y + 30f, namePaint)
                    canvas.drawText(role, 168f, y + 54f, subPaint)
                    y += 100f
                }
                drawPdfFooter(canvas, w, h, "Page 1 of 2  •  Color System", dark = true)
            }

            renderPdfPage(doc, 2, w, h) { canvas ->
                canvas.drawColor(Color.parseColor("#FAF9F6"))
                val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#141821")
                    textSize = 24f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                }
                val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#334155")
                    textSize = 14f
                }
                canvas.drawText("Typography & Spatial Grid", 56f, 96f, titlePaint)
                canvas.drawText("Display: Plus Jakarta Sans — crisp geometric headlines", 56f, 152f, bodyPaint)
                canvas.drawText("Interface: Inter — legible file labels and controls", 56f, 184f, bodyPaint)
                canvas.drawText("Technical: JetBrains Mono — byte sizes, paths & source code", 56f, 216f, bodyPaint)
                drawPdfFooter(canvas, w, h, "Page 2 of 2  •  Typography System")
            }

            FileOutputStream(destination).use { doc.writeTo(it) }
        } finally {
            doc.close()
        }
    }

    private fun renderPdfPage(
        doc: PdfDocument,
        pageNumber: Int,
        width: Int,
        height: Int,
        draw: (Canvas) -> Unit,
    ) {
        val pageInfo = PdfDocument.PageInfo.Builder(width, height, pageNumber).create()
        val page = doc.startPage(pageInfo)
        draw(page.canvas)
        doc.finishPage(page)
    }

    private fun drawPdfFooter(canvas: Canvas, width: Int, height: Int, text: String, dark: Boolean = false) {
        val linePaint = Paint().apply {
            color = if (dark) Color.parseColor("#253042") else Color.parseColor("#D5D2C9")
            strokeWidth = 1f
        }
        canvas.drawLine(48f, height - 56f, width - 48f, height - 56f, linePaint)
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (dark) Color.parseColor("#9BA5B8") else Color.parseColor("#64748B")
            textSize = 11f
            typeface = Typeface.MONOSPACE
        }
        canvas.drawText(text, 48f, height - 34f, footerPaint)
    }

    /**
     * Synthesizes a clean 3.2-second warm ambient major-9th arpeggio chime as a standard 16-bit PCM WAV file.
     */
    private fun createHarmonicChimeWav(destination: File) {
        val sampleRate = 22050
        val durationSec = 3.2
        val totalSamples = (sampleRate * durationSec).toInt()
        val pcmData = ByteArray(totalSamples * 2)

        val notes = listOf(
            0.0 to 523.25,  // C5
            0.35 to 659.25, // E5
            0.70 to 783.99, // G5
            1.05 to 987.77, // B5
            1.45 to 1174.66 // D6
        )

        val bb = ByteBuffer.wrap(pcmData).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until totalSamples) {
            val t = i.toDouble() / sampleRate
            var sample = 0.0
            for ((start, freq) in notes) {
                if (t >= start) {
                    val localT = t - start
                    val envelope = exp(-2.4 * localT) * (1.0 - exp(-90.0 * localT))
                    sample += 0.22 * envelope * (
                        sin(2.0 * PI * freq * localT) +
                            0.35 * sin(4.0 * PI * freq * localT)
                        )
                }
            }
            val clamped = (sample.coerceIn(-0.95, 0.95) * Short.MAX_VALUE).toInt().toShort()
            bb.putShort(clamped)
        }

        val header = ByteArrayOutputStream().apply {
            fun writeIntLE(v: Int) {
                write(v and 0xFF)
                write((v shr 8) and 0xFF)
                write((v shr 16) and 0xFF)
                write((v shr 24) and 0xFF)
            }
            fun writeShortLE(v: Int) {
                write(v and 0xFF)
                write((v shr 8) and 0xFF)
            }
            val dataSize = pcmData.size
            write("RIFF".toByteArray(Charsets.US_ASCII))
            writeIntLE(36 + dataSize)
            write("WAVE".toByteArray(Charsets.US_ASCII))
            write("fmt ".toByteArray(Charsets.US_ASCII))
            writeIntLE(16)
            writeShortLE(1) // PCM
            writeShortLE(1) // Mono
            writeIntLE(sampleRate)
            writeIntLE(sampleRate * 2)
            writeShortLE(2)
            writeShortLE(16)
            write("data".toByteArray(Charsets.US_ASCII))
            writeIntLE(dataSize)
        }.toByteArray()

        FileOutputStream(destination).use { out ->
            out.write(header)
            out.write(pcmData)
        }
    }
}
