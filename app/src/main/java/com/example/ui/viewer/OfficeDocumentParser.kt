package com.example.ui.viewer

import android.util.Xml
import com.example.model.FileType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipFile

data class StyledRun(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
)

sealed interface WordBlock {
    data class Heading(val level: Int, val text: String) : WordBlock
    data class Paragraph(val runs: List<StyledRun>, val isBullet: Boolean = false) : WordBlock
    data class Table(val rows: List<List<String>>) : WordBlock
}

data class ParsedWordDocument(
    val blocks: List<WordBlock>,
    val wordCount: Int,
    val isLegacyFallback: Boolean = false,
)

data class ExcelSheet(
    val name: String,
    val rows: List<List<String>>,
)

data class ParsedExcelWorkbook(
    val sheets: List<ExcelSheet>,
    val isLegacyFallback: Boolean = false,
)

data class PresentationSlide(
    val number: Int,
    val title: String,
    val bullets: List<String>,
    val notes: String = "",
)

data class ParsedPresentation(
    val slides: List<PresentationSlide>,
    val isLegacyFallback: Boolean = false,
)

object OfficeDocumentParser {

    suspend fun parseWord(file: File): Result<ParsedWordDocument> = withContext(Dispatchers.IO) {
        runCatching {
            val ext = file.extension.lowercase(Locale.ROOT)
            when (ext) {
                "docx" -> parseDocx(file)
                "odt" -> parseOdt(file)
                "rtf" -> parseRtf(file)
                else -> parseLegacyBinaryDoc(file)
            }
        }
    }

    suspend fun parseExcel(file: File): Result<ParsedExcelWorkbook> = withContext(Dispatchers.IO) {
        runCatching {
            val ext = file.extension.lowercase(Locale.ROOT)
            when (ext) {
                "xlsx" -> parseXlsx(file)
                "ods" -> parseOds(file)
                else -> parseLegacyBinaryExcel(file)
            }
        }
    }

    suspend fun parsePowerPoint(file: File): Result<ParsedPresentation> = withContext(Dispatchers.IO) {
        runCatching {
            val ext = file.extension.lowercase(Locale.ROOT)
            when (ext) {
                "pptx" -> parsePptx(file)
                "odp" -> parseOdp(file)
                else -> parseLegacyBinaryPpt(file)
            }
        }
    }

    suspend fun extractPlainTextForPrint(file: File, type: FileType): String = withContext(Dispatchers.IO) {
        when (type) {
            FileType.WORD -> parseWord(file).getOrNull()?.let { doc ->
                buildString {
                    doc.blocks.forEach { block ->
                        when (block) {
                            is WordBlock.Heading -> appendLine(block.text.uppercase(Locale.ROOT)).appendLine()
                            is WordBlock.Paragraph -> {
                                val prefix = if (block.isBullet) "• " else ""
                                appendLine(prefix + block.runs.joinToString("") { it.text })
                                appendLine()
                            }
                            is WordBlock.Table -> {
                                block.rows.forEach { row ->
                                    appendLine(row.joinToString(" | "))
                                }
                                appendLine()
                            }
                        }
                    }
                }.ifBlank { "Empty Word document." }
            } ?: "Unable to read Word document."

            FileType.EXCEL -> parseExcel(file).getOrNull()?.let { wb ->
                buildString {
                    wb.sheets.forEach { sheet ->
                        appendLine("=== ${sheet.name} ===")
                        sheet.rows.take(250).forEach { row ->
                            appendLine(row.joinToString("  |  "))
                        }
                        appendLine()
                    }
                }.ifBlank { "Empty Excel workbook." }
            } ?: "Unable to read Excel workbook."

            FileType.POWERPOINT -> parsePowerPoint(file).getOrNull()?.let { pres ->
                buildString {
                    pres.slides.forEach { slide ->
                        appendLine("Slide ${slide.number}: ${slide.title.ifBlank { "(Untitled)" }}")
                        slide.bullets.forEach { appendLine("  • $it") }
                        if (slide.notes.isNotBlank()) {
                            appendLine("  Notes: ${slide.notes}")
                        }
                        appendLine()
                    }
                }.ifBlank { "Empty presentation." }
            } ?: "Unable to read presentation."

            else -> ""
        }
    }

    private fun parseDocx(file: File): ParsedWordDocument {
        ZipFile(file).use { zip ->
            val entry = zip.getEntry("word/document.xml")
                ?: error("Not a valid DOCX archive (missing word/document.xml).")
            val blocks = mutableListOf<WordBlock>()
            zip.getInputStream(entry).use { stream ->
                val parser = newSafeParser(stream)
                var inTable = false
                var currentTableRows = mutableListOf<List<String>>()
                var currentRowCells = mutableListOf<String>()
                var currentCellText = StringBuilder()
                var inCell = false

                var inParagraph = false
                var headingLevel = 0
                var isBullet = false
                var currentRuns = mutableListOf<StyledRun>()

                var inRun = false
                var runBold = false
                var runItalic = false
                var runText = StringBuilder()

                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    val tag = parser.name?.substringAfter(':')
                    when (event) {
                        XmlPullParser.START_TAG -> when (tag) {
                            "tbl" -> {
                                inTable = true
                                currentTableRows = mutableListOf()
                            }
                            "tr" -> if (inTable) currentRowCells = mutableListOf()
                            "tc" -> if (inTable) {
                                inCell = true
                                currentCellText = StringBuilder()
                            }
                            "p" -> if (!inTable) {
                                inParagraph = true
                                headingLevel = 0
                                isBullet = false
                                currentRuns = mutableListOf()
                            } else if (inCell && currentCellText.isNotEmpty()) {
                                currentCellText.append(" ")
                            }
                            "pStyle" -> if (inParagraph) {
                                val styleVal = attrValue(parser, "val").orEmpty()
                                when {
                                    styleVal.contains("Heading1", ignoreCase = true) || styleVal.equals("Title", ignoreCase = true) -> headingLevel = 1
                                    styleVal.contains("Heading2", ignoreCase = true) || styleVal.equals("Subtitle", ignoreCase = true) -> headingLevel = 2
                                    styleVal.contains("Heading3", ignoreCase = true) -> headingLevel = 3
                                    styleVal.contains("List", ignoreCase = true) -> isBullet = true
                                }
                            }
                            "numPr" -> if (inParagraph) isBullet = true
                            "r" -> if (inParagraph && !inTable) {
                                inRun = true
                                runBold = false
                                runItalic = false
                                runText = StringBuilder()
                            }
                            "b" -> if (inRun) {
                                val v = attrValue(parser, "val")
                                runBold = v == null || (v != "0" && !v.equals("false", ignoreCase = true))
                            }
                            "i" -> if (inRun) {
                                val v = attrValue(parser, "val")
                                runItalic = v == null || (v != "0" && !v.equals("false", ignoreCase = true))
                            }
                            "t" -> {
                                val text = parser.nextText()
                                if (inCell) {
                                    currentCellText.append(text)
                                } else if (inRun) {
                                    runText.append(text)
                                }
                            }
                            "tab" -> {
                                if (inCell) currentCellText.append(" ") else if (inRun) runText.append("    ")
                            }
                            "br" -> {
                                if (inCell) currentCellText.append("\n") else if (inRun) runText.append("\n")
                            }
                        }
                        XmlPullParser.END_TAG -> when (tag) {
                            "r" -> if (inRun) {
                                if (runText.isNotEmpty()) {
                                    currentRuns.add(StyledRun(runText.toString(), bold = runBold, italic = runItalic))
                                }
                                inRun = false
                            }
                            "p" -> if (inParagraph && !inTable) {
                                val combined = currentRuns.joinToString("") { it.text }.trim()
                                if (combined.isNotEmpty()) {
                                    if (headingLevel > 0) {
                                        blocks.add(WordBlock.Heading(headingLevel, combined))
                                    } else {
                                        blocks.add(WordBlock.Paragraph(currentRuns.toList(), isBullet = isBullet))
                                    }
                                }
                                inParagraph = false
                            }
                            "tc" -> if (inCell) {
                                currentRowCells.add(currentCellText.toString().trim())
                                inCell = false
                            }
                            "tr" -> if (inTable) {
                                if (currentRowCells.any { it.isNotBlank() }) {
                                    currentTableRows.add(currentRowCells.toList())
                                }
                            }
                            "tbl" -> if (inTable) {
                                if (currentTableRows.isNotEmpty()) {
                                    blocks.add(WordBlock.Table(currentTableRows.toList()))
                                }
                                inTable = false
                            }
                        }
                    }
                    event = parser.next()
                }
            }
            val words = countWords(blocks)
            return ParsedWordDocument(blocks = blocks, wordCount = words)
        }
    }

    private fun parseOdt(file: File): ParsedWordDocument {
        ZipFile(file).use { zip ->
            val entry = zip.getEntry("content.xml") ?: error("Missing content.xml in ODT document.")
            val blocks = mutableListOf<WordBlock>()
            zip.getInputStream(entry).use { stream ->
                val parser = newSafeParser(stream)
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG) {
                        val tag = parser.name?.substringAfter(':')
                        if (tag == "h" || tag == "p") {
                            val level = attrValue(parser, "outline-level")?.toIntOrNull() ?: 1
                            val text = readAllElementText(parser, parser.name).trim()
                            if (text.isNotEmpty()) {
                                if (tag == "h") {
                                    blocks.add(WordBlock.Heading(level.coerceIn(1, 3), text))
                                } else {
                                    blocks.add(WordBlock.Paragraph(listOf(StyledRun(text))))
                                }
                            }
                        }
                    }
                    event = parser.next()
                }
            }
            return ParsedWordDocument(blocks = blocks, wordCount = countWords(blocks))
        }
    }

    private fun parseRtf(file: File): ParsedWordDocument {
        val raw = file.readText(Charsets.ISO_8859_1)
        val cleaned = raw
            .replace(Regex("""\\par[d]?\b"""), "\n")
            .replace(Regex("""\\tab\b"""), "    ")
            .replace(Regex("""\\'([0-9a-fA-F]{2})""")) { m ->
                m.groupValues[1].toInt(16).toChar().toString()
            }
            .replace(Regex("""\\[a-zA-Z]+-?\d* ?"""), "")
            .replace("{", "")
            .replace("}", "")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val blocks = cleaned.map { WordBlock.Paragraph(listOf(StyledRun(it))) }
        return ParsedWordDocument(blocks = blocks, wordCount = countWords(blocks))
    }

    private fun parseLegacyBinaryDoc(file: File): ParsedWordDocument {
        val lines = extractReadableStringsFromBinary(file, maxLines = 220)
        val blocks = lines.map { WordBlock.Paragraph(listOf(StyledRun(it))) }
        return ParsedWordDocument(blocks = blocks, wordCount = countWords(blocks), isLegacyFallback = true)
    }

    private fun parseXlsx(file: File): ParsedExcelWorkbook {
        ZipFile(file).use { zip ->
            val sharedStrings = zip.getEntry("xl/sharedStrings.xml")?.let { entry ->
                zip.getInputStream(entry).use { parseSharedStrings(it) }
            }.orEmpty()

            // Map relationship IDs -> worksheet paths
            val relTargets = mutableMapOf<String, String>()
            zip.getEntry("xl/_rels/workbook.xml.rels")?.let { relsEntry ->
                zip.getInputStream(relsEntry).use { stream ->
                    val parser = newSafeParser(stream)
                    var event = parser.eventType
                    while (event != XmlPullParser.END_DOCUMENT) {
                        if (event == XmlPullParser.START_TAG && parser.name?.substringAfter(':') == "Relationship") {
                            val id = attrValue(parser, "Id")
                            val target = attrValue(parser, "Target")
                            if (id != null && target != null) {
                                val normalized = target.removePrefix("/").let {
                                    if (it.startsWith("xl/")) it else "xl/$it"
                                }
                                relTargets[id] = normalized
                            }
                        }
                        event = parser.next()
                    }
                }
            }

            // Read sheet list from xl/workbook.xml
            val sheetSpecs = mutableListOf<Pair<String, String>>()
            zip.getEntry("xl/workbook.xml")?.let { wbEntry ->
                zip.getInputStream(wbEntry).use { stream ->
                    val parser = newSafeParser(stream)
                    var event = parser.eventType
                    var fallbackIndex = 1
                    while (event != XmlPullParser.END_DOCUMENT) {
                        if (event == XmlPullParser.START_TAG && parser.name?.substringAfter(':') == "sheet") {
                            val name = attrValue(parser, "name") ?: "Sheet $fallbackIndex"
                            val rId = attrValue(parser, "id")
                            val path = rId?.let { relTargets[it] } ?: "xl/worksheets/sheet$fallbackIndex.xml"
                            sheetSpecs.add(name to path)
                            fallbackIndex++
                        }
                        event = parser.next()
                    }
                }
            }

            if (sheetSpecs.isEmpty()) {
                val entries = zip.entries().toList()
                    .filter { it.name.startsWith("xl/worksheets/sheet") && it.name.endsWith(".xml") }
                    .sortedBy { it.name }
                entries.forEachIndexed { idx, e -> sheetSpecs.add("Sheet ${idx + 1}" to e.name) }
            }

            val sheets = sheetSpecs.mapNotNull { (name, path) ->
                val entry = zip.getEntry(path) ?: return@mapNotNull null
                val rows = zip.getInputStream(entry).use { parseWorksheetXml(it, sharedStrings) }
                ExcelSheet(name = name, rows = rows)
            }

            return ParsedExcelWorkbook(sheets = sheets)
        }
    }

    private fun parseSharedStrings(stream: InputStream): List<String> {
        val result = mutableListOf<String>()
        val parser = newSafeParser(stream)
        var inSi = false
        val buffer = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(':')
            when (event) {
                XmlPullParser.START_TAG -> when (tag) {
                    "si" -> {
                        inSi = true
                        buffer.clear()
                    }
                    "t" -> if (inSi) buffer.append(parser.nextText())
                }
                XmlPullParser.END_TAG -> if (tag == "si" && inSi) {
                    result.add(buffer.toString())
                    inSi = false
                }
            }
            event = parser.next()
        }
        return result
    }

    private fun parseWorksheetXml(stream: InputStream, sharedStrings: List<String>): List<List<String>> {
        val rowsMap = mutableListOf<MutableList<String>>()
        val parser = newSafeParser(stream)
        var currentRow: MutableList<String>? = null
        var currentCellType: String? = null
        var currentColIndex = 0
        var maxCols = 0
        var event = parser.eventType

        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(':')
            when (event) {
                XmlPullParser.START_TAG -> when (tag) {
                    "row" -> {
                        if (rowsMap.size < 400) {
                            currentRow = mutableListOf()
                        } else {
                            currentRow = null
                        }
                    }
                    "c" -> if (currentRow != null) {
                        currentCellType = attrValue(parser, "t")
                        val ref = attrValue(parser, "r")
                        currentColIndex = if (ref != null) columnIndexFromRef(ref) else currentRow.size
                    }
                    "v" -> if (currentRow != null) {
                        val rawVal = parser.nextText()
                        val displayVal = when (currentCellType) {
                            "s" -> rawVal.toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: rawVal
                            "b" -> if (rawVal == "1") "TRUE" else "FALSE"
                            else -> rawVal
                        }
                        placeCell(currentRow, currentColIndex, displayVal)
                        if (currentRow.size > maxCols) maxCols = currentRow.size
                    }
                    "is" -> if (currentRow != null) {
                        val inline = readAllElementText(parser, parser.name)
                        placeCell(currentRow, currentColIndex, inline)
                        if (currentRow.size > maxCols) maxCols = currentRow.size
                    }
                }
                XmlPullParser.END_TAG -> if (tag == "row" && currentRow != null) {
                    if (currentRow.any { it.isNotBlank() }) {
                        rowsMap.add(currentRow)
                    }
                    currentRow = null
                }
            }
            event = parser.next()
        }

        val normalizedCols = maxCols.coerceAtMost(40)
        return rowsMap.map { row ->
            List(normalizedCols) { idx -> row.getOrElse(idx) { "" } }
        }
    }

    private fun parseOds(file: File): ParsedExcelWorkbook {
        ZipFile(file).use { zip ->
            val entry = zip.getEntry("content.xml") ?: error("Missing content.xml in ODS workbook.")
            val sheets = mutableListOf<ExcelSheet>()
            zip.getInputStream(entry).use { stream ->
                val parser = newSafeParser(stream)
                var currentSheetName = "Sheet 1"
                var currentRows = mutableListOf<List<String>>()
                var currentRow = mutableListOf<String>()
                var inTable = false
                var inRow = false
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    val tag = parser.name?.substringAfter(':')
                    when (event) {
                        XmlPullParser.START_TAG -> when (tag) {
                            "table" -> {
                                inTable = true
                                currentSheetName = attrValue(parser, "name") ?: "Sheet ${sheets.size + 1}"
                                currentRows = mutableListOf()
                            }
                            "table-row" -> if (inTable && currentRows.size < 300) {
                                inRow = true
                                currentRow = mutableListOf()
                            }
                            "table-cell" -> if (inRow) {
                                val text = readAllElementText(parser, parser.name).trim()
                                val repeat = attrValue(parser, "number-columns-repeated")?.toIntOrNull()?.coerceAtMost(20) ?: 1
                                repeat(repeat) {
                                    if (currentRow.size < 30) currentRow.add(text)
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> when (tag) {
                            "table-row" -> if (inRow) {
                                val trimmedRow = currentRow.dropLastWhile { it.isBlank() }
                                if (trimmedRow.isNotEmpty()) currentRows.add(trimmedRow)
                                inRow = false
                            }
                            "table" -> if (inTable) {
                                sheets.add(ExcelSheet(currentSheetName, currentRows.toList()))
                                inTable = false
                            }
                        }
                    }
                    event = parser.next()
                }
            }
            return ParsedExcelWorkbook(sheets = sheets)
        }
    }

    private fun parseLegacyBinaryExcel(file: File): ParsedExcelWorkbook {
        val lines = extractReadableStringsFromBinary(file, maxLines = 180)
        val rows = lines.map { listOf(it) }
        return ParsedExcelWorkbook(
            sheets = listOf(ExcelSheet(name = "Extracted Preview", rows = rows)),
            isLegacyFallback = true,
        )
    }

    private fun parsePptx(file: File): ParsedPresentation {
        ZipFile(file).use { zip ->
            val slideRegex = Regex("""ppt/slides/slide(\d+)\.xml""")
            val slideEntries = zip.entries().toList()
                .mapNotNull { entry ->
                    val match = slideRegex.matchEntire(entry.name) ?: return@mapNotNull null
                    val num = match.groupValues[1].toIntOrNull() ?: return@mapNotNull null
                    num to entry
                }
                .sortedBy { it.first }

            val slides = slideEntries.map { (slideNum, entry) ->
                val paragraphs = zip.getInputStream(entry).use { extractDrawingMlParagraphs(it) }
                val title = paragraphs.firstOrNull().orEmpty()
                val bullets = if (paragraphs.size > 1) paragraphs.drop(1) else emptyList()
                val notesEntry = zip.getEntry("ppt/notesSlides/notesSlide$slideNum.xml")
                val notes = notesEntry?.let { ne ->
                    zip.getInputStream(ne).use { extractDrawingMlParagraphs(it) }
                        .filterNot { it.all(Char::isDigit) }
                        .joinToString("\n")
                }.orEmpty()

                PresentationSlide(
                    number = slideNum,
                    title = title,
                    bullets = bullets,
                    notes = notes,
                )
            }
            return ParsedPresentation(slides = slides)
        }
    }

    private fun parseOdp(file: File): ParsedPresentation {
        ZipFile(file).use { zip ->
            val entry = zip.getEntry("content.xml") ?: error("Missing content.xml in ODP presentation.")
            val slides = mutableListOf<PresentationSlide>()
            zip.getInputStream(entry).use { stream ->
                val parser = newSafeParser(stream)
                var inPage = false
                var pageLines = mutableListOf<String>()
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    val tag = parser.name?.substringAfter(':')
                    when (event) {
                        XmlPullParser.START_TAG -> when (tag) {
                            "page" -> {
                                inPage = true
                                pageLines = mutableListOf()
                            }
                            "p" -> if (inPage) {
                                val text = readAllElementText(parser, parser.name).trim()
                                if (text.isNotEmpty()) pageLines.add(text)
                            }
                        }
                        XmlPullParser.END_TAG -> if (tag == "page" && inPage) {
                            slides.add(
                                PresentationSlide(
                                    number = slides.size + 1,
                                    title = pageLines.firstOrNull().orEmpty(),
                                    bullets = pageLines.drop(1),
                                )
                            )
                            inPage = false
                        }
                    }
                    event = parser.next()
                }
            }
            return ParsedPresentation(slides = slides)
        }
    }

    private fun parseLegacyBinaryPpt(file: File): ParsedPresentation {
        val lines = extractReadableStringsFromBinary(file, maxLines = 120)
        val chunked = lines.chunked(6).ifEmpty { listOf(emptyList()) }
        val slides = chunked.mapIndexed { idx, group ->
            PresentationSlide(
                number = idx + 1,
                title = group.firstOrNull().orEmpty(),
                bullets = group.drop(1),
            )
        }
        return ParsedPresentation(slides = slides, isLegacyFallback = true)
    }

    private fun extractDrawingMlParagraphs(stream: InputStream): List<String> {
        val paragraphs = mutableListOf<String>()
        val parser = newSafeParser(stream)
        var inParagraph = false
        val buffer = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(':')
            when (event) {
                XmlPullParser.START_TAG -> when (tag) {
                    "p" -> {
                        inParagraph = true
                        buffer.clear()
                    }
                    "t" -> if (inParagraph) buffer.append(parser.nextText())
                    "br" -> if (inParagraph) buffer.append("\n")
                }
                XmlPullParser.END_TAG -> if (tag == "p" && inParagraph) {
                    val text = buffer.toString().trim()
                    if (text.isNotEmpty()) paragraphs.add(text)
                    inParagraph = false
                }
            }
            event = parser.next()
        }
        return paragraphs
    }

    private fun newSafeParser(stream: InputStream): XmlPullParser {
        return Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            setInput(stream, null)
        }
    }

    private fun attrValue(parser: XmlPullParser, localName: String): String? {
        for (i in 0 until parser.attributeCount) {
            val name = parser.getAttributeName(i)
            if (name == localName || name.substringAfter(':') == localName) {
                return parser.getAttributeValue(i)
            }
        }
        return null
    }

    private fun readAllElementText(parser: XmlPullParser, rootTagName: String?): String {
        val sb = StringBuilder()
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> depth++
                XmlPullParser.END_TAG -> depth--
                XmlPullParser.TEXT -> sb.append(parser.text.orEmpty())
                XmlPullParser.END_DOCUMENT -> break
            }
        }
        return sb.toString()
    }

    private fun columnIndexFromRef(ref: String): Int {
        var col = 0
        for (ch in ref) {
            if (ch.isLetter()) {
                col = col * 26 + (ch.uppercaseChar() - 'A' + 1)
            } else {
                break
            }
        }
        return (col - 1).coerceAtLeast(0)
    }

    private fun placeCell(row: MutableList<String>, colIndex: Int, value: String) {
        if (colIndex >= 40) return
        while (row.size <= colIndex) row.add("")
        row[colIndex] = value
    }

    private fun extractReadableStringsFromBinary(file: File, maxLines: Int): List<String> {
        val maxRead = 1024 * 1024
        val bytes = file.inputStream().use { input ->
            val cap = file.length().coerceAtMost(maxRead.toLong()).toInt().coerceAtLeast(0)
            val buf = ByteArray(cap)
            val n = input.read(buf).coerceAtLeast(0)
            buf.copyOf(n)
        }
        val lines = LinkedHashSet<String>()
        // Scan ASCII runs >= 5 chars
        val current = StringBuilder()
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            if (c in 32..126) {
                current.append(c.toChar())
            } else {
                val s = current.toString().trim()
                if (s.length >= 6 && s.any(Char::isLetter)) {
                    lines.add(s)
                    if (lines.size >= maxLines) break
                }
                current.clear()
            }
        }
        return lines.toList()
    }

    private fun countWords(blocks: List<WordBlock>): Int {
        return blocks.sumOf { block ->
            when (block) {
                is WordBlock.Heading -> block.text.split(Regex("\\s+")).count { it.isNotBlank() }
                is WordBlock.Paragraph -> block.runs.joinToString("") { it.text }
                    .split(Regex("\\s+")).count { it.isNotBlank() }
                is WordBlock.Table -> block.rows.sumOf { r ->
                    r.sumOf { c -> c.split(Regex("\\s+")).count { it.isNotBlank() } }
                }
            }
        }
    }
}
