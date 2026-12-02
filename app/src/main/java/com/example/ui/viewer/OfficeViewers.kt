package com.example.ui.viewer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.NavigateBefore
import androidx.compose.material.icons.automirrored.rounded.NavigateNext
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.model.FileItem
import com.example.ui.theme.ExcelGreen
import com.example.ui.theme.PowerPointOrange
import com.example.ui.theme.WordBlue
import kotlinx.coroutines.launch

@Composable
fun WordDocumentViewerPane(
    item: FileItem,
    modifier: Modifier = Modifier,
) {
    var parsed by remember(item.path) { mutableStateOf<ParsedWordDocument?>(null) }
    var errorMsg by remember(item.path) { mutableStateOf<String?>(null) }
    var searchQuery by remember(item.path) { mutableStateOf("") }

    LaunchedEffect(item.path) {
        parsed = null
        errorMsg = null
        OfficeDocumentParser.parseWord(item.file)
            .onSuccess { parsed = it }
            .onFailure { errorMsg = it.message ?: "Unable to read Word document." }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        val doc = parsed
        if (doc != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    placeholder = { Text("Find in document…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("word_search_input"),
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = WordBlue.copy(alpha = 0.12f),
                ) {
                    Text(
                        text = "${doc.wordCount} words",
                        style = MaterialTheme.typography.labelMedium,
                        color = WordBlue,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }

        when {
            errorMsg != null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = errorMsg!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }
            doc == null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            else -> {
                val filteredBlocks = remember(doc.blocks, searchQuery) {
                    val q = searchQuery.trim().lowercase()
                    if (q.isEmpty()) doc.blocks else doc.blocks.filter { block ->
                        when (block) {
                            is WordBlock.Heading -> block.text.lowercase().contains(q)
                            is WordBlock.Paragraph -> block.runs.joinToString("") { it.text }.lowercase().contains(q)
                            is WordBlock.Table -> block.rows.any { row -> row.any { it.lowercase().contains(q) } }
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("viewer_word_content"),
                    contentPadding = PaddingValues(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (doc.isLegacyFallback) {
                        item(key = "legacy_badge") {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier
                                    .widthIn(max = 720.dp)
                                    .fillMaxWidth()
                                    .padding(bottom = 12.dp),
                            ) {
                                Text(
                                    text = "Legacy binary .doc preview — extracted readable text",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                )
                            }
                        }
                    }

                    item(key = "word_sheet") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shadowElevation = 2.dp,
                            modifier = Modifier
                                .widthIn(max = 720.dp)
                                .fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 22.dp, vertical = 22.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                if (filteredBlocks.isEmpty()) {
                                    Text(
                                        text = if (searchQuery.isNotBlank()) "No matching text found." else "This document has no readable text.",
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else {
                                    filteredBlocks.forEach { block ->
                                        when (block) {
                                            is WordBlock.Heading -> {
                                                val headingStyle = when (block.level) {
                                                    1 -> MaterialTheme.typography.headlineMedium
                                                    2 -> MaterialTheme.typography.titleLarge
                                                    else -> MaterialTheme.typography.titleMedium
                                                }
                                                Text(
                                                    text = block.text,
                                                    style = headingStyle,
                                                    color = if (block.level == 1) WordBlue else MaterialTheme.colorScheme.onSurface,
                                                )
                                                if (block.level == 1) {
                                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                                }
                                            }
                                            is WordBlock.Paragraph -> {
                                                val annotated = buildAnnotatedString {
                                                    block.runs.forEach { run ->
                                                        withStyle(
                                                            SpanStyle(
                                                                fontWeight = if (run.bold) FontWeight.Bold else FontWeight.Normal,
                                                                fontStyle = if (run.italic) FontStyle.Italic else FontStyle.Normal,
                                                            )
                                                        ) {
                                                            append(run.text)
                                                        }
                                                    }
                                                }
                                                if (block.isBullet) {
                                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        Text("•", color = WordBlue, fontWeight = FontWeight.Bold)
                                                        Text(
                                                            text = annotated,
                                                            style = MaterialTheme.typography.bodyLarge,
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                        )
                                                    }
                                                } else {
                                                    Text(
                                                        text = annotated,
                                                        style = MaterialTheme.typography.bodyLarge,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                    )
                                                }
                                            }
                                            is WordBlock.Table -> {
                                                Surface(
                                                    shape = RoundedCornerShape(10.dp),
                                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .horizontalScroll(rememberScrollState()),
                                                ) {
                                                    Column {
                                                        block.rows.forEachIndexed { rIdx, row ->
                                                            Row(
                                                                modifier = Modifier
                                                                    .background(
                                                                        if (rIdx == 0) {
                                                                            WordBlue.copy(alpha = 0.08f)
                                                                        } else if (rIdx % 2 == 1) {
                                                                            MaterialTheme.colorScheme.surface
                                                                        } else {
                                                                            MaterialTheme.colorScheme.surfaceContainerLow
                                                                        }
                                                                    )
                                                                    .padding(vertical = 8.dp, horizontal = 6.dp),
                                                            ) {
                                                                row.forEach { cell ->
                                                                    Text(
                                                                        text = cell,
                                                                        style = if (rIdx == 0) {
                                                                            MaterialTheme.typography.labelLarge
                                                                        } else {
                                                                            MaterialTheme.typography.bodySmall
                                                                        },
                                                                        modifier = Modifier
                                                                            .width(136.dp)
                                                                            .padding(horizontal = 6.dp),
                                                                    )
                                                                }
                                                            }
                                                            if (rIdx < block.rows.lastIndex) {
                                                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ExcelWorkbookViewerPane(
    item: FileItem,
    modifier: Modifier = Modifier,
) {
    var workbook by remember(item.path) { mutableStateOf<ParsedExcelWorkbook?>(null) }
    var errorMsg by remember(item.path) { mutableStateOf<String?>(null) }
    var selectedSheetIndex by remember(item.path) { mutableIntStateOf(0) }
    var filterQuery by remember(item.path) { mutableStateOf("") }

    LaunchedEffect(item.path) {
        workbook = null
        errorMsg = null
        selectedSheetIndex = 0
        OfficeDocumentParser.parseExcel(item.file)
            .onSuccess { workbook = it }
            .onFailure { errorMsg = it.message ?: "Unable to read Excel workbook." }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        when {
            errorMsg != null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = errorMsg!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }
            workbook == null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            else -> {
                val wb = workbook!!
                val activeSheet = wb.sheets.getOrNull(selectedSheetIndex)
                val rows = activeSheet?.rows.orEmpty()
                val colCount = rows.maxOfOrNull { it.size } ?: 0
                val filteredRows = remember(rows, filterQuery) {
                    val q = filterQuery.trim().lowercase()
                    if (q.isEmpty()) rows else rows.filter { row -> row.any { it.lowercase().contains(q) } }
                }

                if (wb.sheets.size > 1) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface),
                    ) {
                        itemsIndexed(wb.sheets) { idx, sheet ->
                            FilterChip(
                                selected = idx == selectedSheetIndex,
                                onClick = { selectedSheetIndex = idx },
                                label = { Text(sheet.name) },
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = filterQuery,
                        onValueChange = { filterQuery = it },
                        singleLine = true,
                        placeholder = { Text("Filter ${rows.size} rows…") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("excel_filter_input"),
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ExcelGreen.copy(alpha = 0.13f),
                    ) {
                        Text(
                            text = "${colCount}×${filteredRows.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = ExcelGreen,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                }

                if (filteredRows.isEmpty() || colCount == 0) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No cells to display", style = MaterialTheme.typography.bodyLarge)
                    }
                } else {
                    val hScroll = rememberScrollState()
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .horizontalScroll(hScroll)
                            .testTag("viewer_excel_grid"),
                    ) {
                        // Spreadsheet Column Header Row (A, B, C...)
                        Surface(color = ExcelGreen.copy(alpha = 0.14f)) {
                            Row(modifier = Modifier.padding(vertical = 10.dp)) {
                                Text(
                                    text = "#",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ExcelGreen,
                                    modifier = Modifier
                                        .width(44.dp)
                                        .padding(horizontal = 8.dp),
                                )
                                for (c in 0 until colCount) {
                                    Text(
                                        text = columnLetter(c),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = ExcelGreen,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .width(132.dp)
                                            .padding(horizontal = 8.dp),
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            itemsIndexed(filteredRows) { rowIndex, row ->
                                val bg = when {
                                    rowIndex == 0 -> MaterialTheme.colorScheme.surfaceContainerLow
                                    rowIndex % 2 == 0 -> MaterialTheme.colorScheme.surface
                                    else -> MaterialTheme.colorScheme.surfaceContainerLowest
                                }
                                Row(
                                    modifier = Modifier
                                        .background(bg)
                                        .padding(vertical = 9.dp),
                                ) {
                                    Text(
                                        text = "${rowIndex + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .width(44.dp)
                                            .padding(horizontal = 8.dp),
                                    )
                                    for (c in 0 until colCount) {
                                        val cell = row.getOrElse(c) { "" }
                                        Text(
                                            text = cell,
                                            style = if (rowIndex == 0) {
                                                MaterialTheme.typography.labelLarge
                                            } else {
                                                MaterialTheme.typography.bodySmall
                                            },
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .width(132.dp)
                                                .padding(horizontal = 8.dp),
                                        )
                                    }
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PowerPointViewerPane(
    item: FileItem,
    modifier: Modifier = Modifier,
) {
    var presentation by remember(item.path) { mutableStateOf<ParsedPresentation?>(null) }
    var errorMsg by remember(item.path) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(item.path) {
        presentation = null
        errorMsg = null
        OfficeDocumentParser.parsePowerPoint(item.file)
            .onSuccess { presentation = it }
            .onFailure { errorMsg = it.message ?: "Unable to read PowerPoint deck." }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        when {
            errorMsg != null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = errorMsg!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }
            presentation == null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            presentation!!.slides.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No slides found in this presentation.", style = MaterialTheme.typography.bodyLarge)
                }
            }
            else -> {
                val slides = presentation!!.slides
                val pagerState = rememberPagerState(pageCount = { slides.size })

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("viewer_ppt_pager"),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
                    pageSpacing = 14.dp,
                ) { pageIdx ->
                    val slide = slides[pageIdx]
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.5.dp, PowerPointOrange.copy(alpha = 0.35f)),
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .widthIn(max = 680.dp)
                                .fillMaxWidth()
                                .aspectRatio(16f / 10f, matchHeightConstraintsFirst = false),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = PowerPointOrange.copy(alpha = 0.14f),
                                    ) {
                                        Text(
                                            text = "SLIDE ${slide.number}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = PowerPointOrange,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        )
                                    }
                                    Text(
                                        text = "${pageIdx + 1} / ${slides.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }

                                if (slide.title.isNotBlank()) {
                                    Text(
                                        text = slide.title,
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    HorizontalDivider(color = PowerPointOrange.copy(alpha = 0.25f))
                                }

                                slide.bullets.forEach { bullet ->
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("▸", color = PowerPointOrange, fontWeight = FontWeight.Bold)
                                        Text(
                                            text = bullet,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }
                        }

                        if (slide.notes.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .widthIn(max = 680.dp)
                                    .fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "SPEAKER NOTES",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = slide.notes,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }

                // Slide Navigation Bar
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            FilledTonalIconButton(
                                onClick = {
                                    if (pagerState.currentPage > 0) {
                                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                                    }
                                },
                                enabled = pagerState.currentPage > 0,
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.NavigateBefore, contentDescription = "Previous slide")
                            }
                            Text(
                                text = "Slide ${pagerState.currentPage + 1} of ${slides.size} · Swipe left/right",
                                style = MaterialTheme.typography.labelLarge,
                            )
                            FilledTonalIconButton(
                                onClick = {
                                    if (pagerState.currentPage < slides.lastIndex) {
                                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                                    }
                                },
                                enabled = pagerState.currentPage < slides.lastIndex,
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.NavigateNext, contentDescription = "Next slide")
                            }
                        }

                        if (slides.size > 1) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(slides.size) { idx ->
                                    val selected = idx == pagerState.currentPage
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (selected) PowerPointOrange else MaterialTheme.colorScheme.surfaceContainer,
                                        modifier = Modifier.clickable {
                                            scope.launch { pagerState.animateScrollToPage(idx) }
                                        },
                                    ) {
                                        Text(
                                            text = "S${idx + 1}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun columnLetter(index: Int): String {
    var n = index
    val sb = StringBuilder()
    while (n >= 0) {
        sb.insert(0, ('A'.code + (n % 26)).toChar())
        n = (n / 26) - 1
    }
    return sb.toString()
}
