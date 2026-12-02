package com.example.ui.viewer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WrapText
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.FileRepository
import com.example.data.PhoneStorageRepository
import com.example.model.FileItem
import com.example.model.FileType
import com.example.model.formatFileSize
import com.example.model.formatTimestamp
import com.example.model.inferMimeTypeFromName
import com.example.ui.theme.MonoFontFamily
import kotlinx.coroutines.launch

@Composable
fun TextCodeMarkdownViewerPane(
    item: FileItem,
    repository: FileRepository,
    phoneStorage: PhoneStorageRepository,
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var rawText by remember(item.path) { mutableStateOf("") }
    var draftText by remember(item.path) { mutableStateOf("") }
    var isLoading by remember(item.path) { mutableStateOf(true) }
    var isEditing by remember(item.path) { mutableStateOf(false) }
    var showMarkdownPreview by remember(item.path) { mutableStateOf(item.type == FileType.MARKDOWN) }
    var wordWrap by remember { mutableStateOf(true) }
    var savedBanner by remember(item.path) { mutableStateOf(false) }

    LaunchedEffect(item.path) {
        isLoading = true
        val readResult = item.parsedUri?.let { phoneStorage.readText(it) }
            ?: repository.readTextFile(item.file)
        readResult
            .onSuccess {
                rawText = it
                draftText = it
            }
            .onFailure {
                rawText = "Unable to read file: ${it.message}"
                draftText = rawText
            }
        isLoading = false
    }

    val hasUnsaved = isEditing && draftText != rawText

    Column(modifier = modifier.fillMaxSize()) {
        // Sub-toolbar for Markdown preview / Edit / Word Wrap / Save
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (item.type == FileType.MARKDOWN && !isEditing) {
                    FilterChip(
                        selected = showMarkdownPreview,
                        onClick = { showMarkdownPreview = true },
                        label = { Text(stringResource(R.string.action_preview)) },
                        leadingIcon = { Icon(Icons.Rounded.Visibility, null, modifier = Modifier.size(16.dp)) },
                    )
                    FilterChip(
                        selected = !showMarkdownPreview,
                        onClick = { showMarkdownPreview = false },
                        label = { Text(stringResource(R.string.action_source)) },
                        leadingIcon = { Icon(Icons.Rounded.Code, null, modifier = Modifier.size(16.dp)) },
                    )
                }

                if (!showMarkdownPreview || isEditing) {
                    FilterChip(
                        selected = wordWrap,
                        onClick = { wordWrap = !wordWrap },
                        label = { Text("Wrap") },
                        leadingIcon = { Icon(Icons.Rounded.WrapText, null, modifier = Modifier.size(16.dp)) },
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                if (savedBanner) {
                    Text(
                        text = stringResource(R.string.viewer_saved_notice),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }

                if (isEditing) {
                    Button(
                        onClick = {
                            scope.launch {
                                val writeResult = item.parsedUri?.let { phoneStorage.writeText(it, draftText) }
                                    ?: repository.writeTextFile(item.file, draftText)
                                writeResult
                                    .onSuccess {
                                        rawText = draftText
                                        isEditing = false
                                        savedBanner = true
                                        onSaved()
                                    }
                            }
                        },
                        enabled = hasUnsaved || isEditing,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("viewer_save_text"),
                    ) {
                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_save))
                    }
                } else {
                    FilledTonalButton(
                        onClick = {
                            savedBanner = false
                            draftText = rawText
                            isEditing = true
                        },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("viewer_edit_text"),
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_edit))
                    }
                }
            }
        }

        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (isEditing) {
            val vScroll = rememberScrollState()
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface)
                    .verticalScroll(vScroll)
                    .padding(16.dp),
            ) {
                BasicTextField(
                    value = draftText,
                    onValueChange = { draftText = it },
                    textStyle = TextStyle(
                        fontFamily = MonoFontFamily,
                        fontSize = 14.sp,
                        lineHeight = 22.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("viewer_text_editor"),
                )
            }
        } else if (item.type == FileType.MARKDOWN && showMarkdownPreview) {
            MarkdownDocumentView(
                markdown = rawText,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            val lines = remember(rawText) { rawText.split("\n") }
            val isCode = item.type == FileType.CODE
            val hScroll = rememberScrollState()
            val primaryColor = MaterialTheme.colorScheme.primary
            val secondaryColor = MaterialTheme.colorScheme.secondary
            val tertiaryColor = MaterialTheme.colorScheme.tertiary
            val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface)
                    .then(if (!wordWrap) Modifier.horizontalScroll(hScroll) else Modifier),
                contentPadding = PaddingValues(vertical = 12.dp, horizontal = 12.dp),
            ) {
                itemsIndexed(lines) { index, line ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 1.dp),
                    ) {
                        Text(
                            text = "${index + 1}".padStart(3, ' '),
                            style = TextStyle(
                                fontFamily = MonoFontFamily,
                                fontSize = 12.sp,
                                lineHeight = 20.sp,
                                color = mutedColor.copy(alpha = 0.55f),
                            ),
                            modifier = Modifier.width(34.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        val styled = remember(line, isCode) {
                            if (isCode) {
                                highlightCodeLine(line, primaryColor, secondaryColor, tertiaryColor, mutedColor)
                            } else {
                                AnnotatedString(line)
                            }
                        }
                        Text(
                            text = styled,
                            style = TextStyle(
                                fontFamily = MonoFontFamily,
                                fontSize = 13.sp,
                                lineHeight = 20.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            softWrap = wordWrap,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MarkdownDocumentView(
    markdown: String,
    modifier: Modifier = Modifier,
) {
    val lines = remember(markdown) { markdown.split("\n") }
    LazyColumn(
        modifier = modifier.background(MaterialTheme.colorScheme.surface),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(lines) { _, raw ->
            val line = raw.trimEnd()
            when {
                line.isBlank() -> Spacer(modifier = Modifier.height(4.dp))
                line.startsWith("# ") -> {
                    Text(
                        text = line.removePrefix("# "),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                line.startsWith("## ") -> {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = line.removePrefix("## "),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                line.startsWith("### ") -> {
                    Text(
                        text = line.removePrefix("### "),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                line.startsWith("- [x] ") || line.startsWith("- [X] ") -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.CheckBox, null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(18.dp))
                        Text(parseInlineMarkdown(line.drop(6)), style = MaterialTheme.typography.bodyLarge)
                    }
                }
                line.startsWith("- [ ] ") -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.CheckBoxOutlineBlank, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        Text(parseInlineMarkdown(line.drop(6)), style = MaterialTheme.typography.bodyLarge)
                    }
                }
                line.startsWith("- ") || line.startsWith("* ") -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("•", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Text(parseInlineMarkdown(line.drop(2)), style = MaterialTheme.typography.bodyLarge)
                    }
                }
                else -> {
                    Text(
                        text = parseInlineMarkdown(line),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

private fun parseInlineMarkdown(text: String): AnnotatedString {
    return buildAnnotatedString {
        var i = 0
        while (i < text.length) {
            if (text.startsWith("**", i)) {
                val end = text.indexOf("**", i + 2)
                if (end > i + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(text.substring(i + 2, end))
                    }
                    i = end + 2
                    continue
                }
            }
            if (text[i] == '`') {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    withStyle(SpanStyle(fontFamily = MonoFontFamily, fontWeight = FontWeight.Medium)) {
                        append(text.substring(i + 1, end))
                    }
                    i = end + 1
                    continue
                }
            }
            append(text[i])
            i++
        }
    }
}

private fun highlightCodeLine(
    line: String,
    keywordColor: Color,
    stringColor: Color,
    numberColor: Color,
    commentColor: Color,
): AnnotatedString {
    val trimmed = line.trimStart()
    if (trimmed.startsWith("//") || trimmed.startsWith("/*") || trimmed.startsWith("*")) {
        return buildAnnotatedString {
            withStyle(SpanStyle(color = commentColor, fontStyle = FontStyle.Italic)) { append(line) }
        }
    }
    val keywords = setOf(
        "package", "import", "object", "class", "val", "var", "const", "fun",
        "return", "when", "if", "else", "true", "false", "null", "for", "while",
    )
    return buildAnnotatedString {
        var i = 0
        while (i < line.length) {
            when {
                line[i] == '"' -> {
                    var end = i + 1
                    while (end < line.length && line[end] != '"') {
                        if (line[end] == '\\') end++
                        end++
                    }
                    val sliceEnd = (end + 1).coerceAtMost(line.length)
                    withStyle(SpanStyle(color = stringColor)) {
                        append(line.substring(i, sliceEnd))
                    }
                    i = sliceEnd
                }
                line[i].isDigit() -> {
                    var end = i
                    while (end < line.length && (line[end].isLetterOrDigit() || line[end] == '.' || line[end] == 'x')) end++
                    withStyle(SpanStyle(color = numberColor)) {
                        append(line.substring(i, end))
                    }
                    i = end
                }
                line[i].isLetter() || line[i] == '_' -> {
                    var end = i
                    while (end < line.length && (line[end].isLetterOrDigit() || line[end] == '_')) end++
                    val token = line.substring(i, end)
                    if (token in keywords) {
                        withStyle(SpanStyle(color = keywordColor, fontWeight = FontWeight.SemiBold)) {
                            append(token)
                        }
                    } else {
                        append(token)
                    }
                    i = end
                }
                else -> {
                    append(line[i])
                    i++
                }
            }
        }
    }
}

@Composable
fun CsvTableViewerPane(
    item: FileItem,
    repository: FileRepository,
    phoneStorage: PhoneStorageRepository,
    modifier: Modifier = Modifier,
) {
    var rows by remember(item.path) { mutableStateOf<List<List<String>>>(emptyList()) }
    var filterQuery by remember(item.path) { mutableStateOf("") }
    var isLoading by remember(item.path) { mutableStateOf(true) }

    LaunchedEffect(item.path) {
        isLoading = true
        val readResult = item.parsedUri?.let { phoneStorage.readText(it) }
            ?: repository.readTextFile(item.file)
        readResult.onSuccess { text ->
            rows = parseCsv(text)
        }
        isLoading = false
    }

    val headers = rows.firstOrNull().orEmpty()
    val dataRows = remember(rows, filterQuery) {
        val body = if (rows.size > 1) rows.drop(1) else emptyList()
        if (filterQuery.isBlank()) {
            body
        } else {
            val q = filterQuery.trim().lowercase()
            body.filter { row -> row.any { cell -> cell.lowercase().contains(q) } }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = filterQuery,
                onValueChange = { filterQuery = it },
                singleLine = true,
                placeholder = { Text("Filter ${dataRows.size} rows…") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("csv_filter_input"),
            )
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer,
            ) {
                Text(
                    text = "${headers.size} cols × ${dataRows.size} rows",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
        }

        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (headers.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Empty table", style = MaterialTheme.typography.bodyLarge)
            }
        } else {
            val hScroll = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .horizontalScroll(hScroll),
            ) {
                // Sticky header row
                Surface(color = MaterialTheme.colorScheme.primaryContainer) {
                    Row(modifier = Modifier.padding(vertical = 11.dp, horizontal = 8.dp)) {
                        headers.forEach { header ->
                            Text(
                                text = header,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier
                                    .width(142.dp)
                                    .padding(horizontal = 8.dp),
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    itemsIndexed(dataRows) { rowIndex, row ->
                        val rowBg = if (rowIndex % 2 == 0) {
                            MaterialTheme.colorScheme.surface
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        }
                        Row(
                            modifier = Modifier
                                .background(rowBg)
                                .padding(vertical = 10.dp, horizontal = 8.dp),
                        ) {
                            headers.indices.forEach { colIdx ->
                                val cell = row.getOrElse(colIdx) { "" }
                                Text(
                                    text = cell,
                                    style = if (cell.all { it.isDigit() || it == '.' || it == ',' || it == '$' }) {
                                        MaterialTheme.typography.labelMedium
                                    } else {
                                        MaterialTheme.typography.bodyMedium
                                    },
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier
                                        .width(142.dp)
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

private fun parseCsv(raw: String): List<List<String>> {
    return raw.lines()
        .filter { it.isNotBlank() }
        .map { line ->
            val cells = mutableListOf<String>()
            val current = StringBuilder()
            var inQuotes = false
            for (ch in line) {
                when {
                    ch == '"' -> inQuotes = !inQuotes
                    ch == ',' && !inQuotes -> {
                        cells.add(current.toString().trim())
                        current.clear()
                    }
                    else -> current.append(ch)
                }
            }
            cells.add(current.toString().trim())
            cells
        }
}

@Composable
fun BinaryInspectorPane(
    item: FileItem,
    repository: FileRepository,
    phoneStorage: PhoneStorageRepository,
    modifier: Modifier = Modifier,
) {
    var hexPreview by remember(item.path) { mutableStateOf("") }

    LaunchedEffect(item.path) {
        val hexRes = item.parsedUri?.let { phoneStorage.readHexPreview(it) }
            ?: repository.readHexPreview(item.file)
        hexPreview = hexRes.getOrDefault("Unable to inspect binary bytes.")
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("File Properties", style = MaterialTheme.typography.titleMedium)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                PropertyRow("File Name", item.name)
                PropertyRow("Location", if (item.isPhoneStorage) "Phone Storage" else item.relativePath.ifBlank { "Home" })
                PropertyRow("MIME Type", item.mimeType ?: inferMimeTypeFromName(item.name))
                PropertyRow("Size", "${formatFileSize(item.sizeBytes)} (${item.sizeBytes} bytes)")
                PropertyRow("Modified", formatTimestamp(item.lastModified))
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Hex Preview (First 256 Bytes)", style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = hexPreview,
                    style = TextStyle(
                        fontFamily = MonoFontFamily,
                        fontSize = 11.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                )
            }
        }
    }
}

@Composable
private fun PropertyRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.width(12.dp))
        Text(value, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}
