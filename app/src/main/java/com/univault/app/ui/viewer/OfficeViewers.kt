package com.univault.app.ui.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.univault.app.data.parser.CsvParser
import com.univault.app.data.parser.CsvTableData
import com.univault.app.data.parser.DocxBlock
import com.univault.app.data.parser.OoxmlParser
import com.univault.app.data.parser.PptxSlideData
import com.univault.app.data.parser.RtfParser
import com.univault.app.data.parser.XlsxSheetData
import java.io.File

@Composable
fun DocxViewer(file: File, searchQuery: String) {
    var blocks by remember(file.absolutePath) { mutableStateOf<List<DocxBlock>?>(null) }
    var error by remember(file.absolutePath) { mutableStateOf<String?>(null) }
    var fontScale by remember { mutableStateOf(1.0f) }

    LaunchedEffect(file.absolutePath) {
        OoxmlParser.parseDocx(file)
            .onSuccess { blocks = it }
            .onFailure { error = it.message ?: "Unable to preview document" }
    }

    if (error != null) {
        ViewerErrorState(error!!)
    } else if (blocks == null) {
        ViewerLoadingState()
    } else {
        val allBlocks = blocks!!
        val wordCount = remember(allBlocks) {
            allBlocks.sumOf { it.text.split(Regex("\\s+")).count { w -> w.isNotBlank() } }
        }
        val readMin = maxOf(1, (wordCount + 199) / 200)
        val visible = remember(allBlocks, searchQuery) {
            if (searchQuery.isBlank()) allBlocks
            else allBlocks.filter { it.text.contains(searchQuery, ignoreCase = true) }
        }

        val isDark = androidx.compose.foundation.isSystemInDarkTheme()
        val pageBg = if (isDark) androidx.compose.ui.graphics.Color(0xFF141B2D) else androidx.compose.ui.graphics.Color(0xFFFFFFFF)
        val deskBg = if (isDark) androidx.compose.ui.graphics.Color(0xFF090D18) else androidx.compose.ui.graphics.Color(0xFFE7ECF3)
        val bodyColor = if (isDark) androidx.compose.ui.graphics.Color(0xFFE2E8F0) else androidx.compose.ui.graphics.Color(0xFF1E293B)
        val tableBorder = if (isDark) androidx.compose.ui.graphics.Color(0xFF334155) else androidx.compose.ui.graphics.Color(0xFFCBD5E1)
        val tableHeaderBg = if (isDark) androidx.compose.ui.graphics.Color(0xFF1E3A5F) else androidx.compose.ui.graphics.Color(0xFFE8F1FD)

        Column(modifier = Modifier.fillMaxSize().background(deskBg)) {
            // Document Stats & Zoom Bar
            androidx.compose.material3.Surface(
                tonalElevation = 1.dp,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$wordCount words · ~${readMin} min read",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        androidx.compose.material3.TextButton(
                            onClick = { fontScale = (fontScale - 0.1f).coerceAtLeast(0.8f) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) { Text("A−", fontWeight = FontWeight.Bold) }
                        Text("${(fontScale * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                        androidx.compose.material3.TextButton(
                            onClick = { fontScale = (fontScale + 0.1f).coerceAtMost(1.8f) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                        ) { Text("A+", fontWeight = FontWeight.Bold) }
                    }
                }
            }

            // Elevated Paper Page Canvas
            SelectionContainer {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp)
                ) {
                    item {
                        androidx.compose.material3.Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = pageBg,
                            shadowElevation = 4.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 22.dp, vertical = 26.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                visible.forEach { block ->
                                    when {
                                        block.isHeading -> {
                                            val sizeSp = when (block.headingLevel) {
                                                1 -> 22f * fontScale
                                                2 -> 18f * fontScale
                                                else -> 15.5f * fontScale
                                            }
                                            Spacer(modifier = Modifier.height(if (block.headingLevel == 1) 6.dp else 4.dp))
                                            Text(
                                                text = block.text,
                                                fontSize = androidx.compose.ui.unit.TextUnit(sizeSp, androidx.compose.ui.unit.TextUnitType.Sp),
                                                lineHeight = androidx.compose.ui.unit.TextUnit(sizeSp * 1.3f, androidx.compose.ui.unit.TextUnitType.Sp),
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            if (block.headingLevel == 1) {
                                                androidx.compose.material3.HorizontalDivider(
                                                    thickness = 1.dp,
                                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                                                )
                                            }
                                        }
                                        block.isTableRow -> {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .border(0.6.dp, tableBorder)
                                                    .background(
                                                        if (block.isTableHeader) tableHeaderBg
                                                        else androidx.compose.ui.graphics.Color.Transparent
                                                    )
                                                    .padding(horizontal = 8.dp, vertical = 7.dp),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                block.cells.forEach { cell ->
                                                    Text(
                                                        text = cell,
                                                        fontSize = androidx.compose.ui.unit.TextUnit(13f * fontScale, androidx.compose.ui.unit.TextUnitType.Sp),
                                                        lineHeight = androidx.compose.ui.unit.TextUnit(18f * fontScale, androidx.compose.ui.unit.TextUnitType.Sp),
                                                        fontWeight = if (block.isTableHeader) FontWeight.Bold else FontWeight.Normal,
                                                        color = bodyColor,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                }
                                            }
                                        }
                                        else -> {
                                            val styledText = androidx.compose.ui.text.buildAnnotatedString {
                                                if (block.runs.isNotEmpty()) {
                                                    block.runs.forEach { r ->
                                                        val style = androidx.compose.ui.text.SpanStyle(
                                                            fontWeight = if (r.bold) FontWeight.Bold else FontWeight.Normal,
                                                            fontStyle = if (r.italic) androidx.compose.ui.text.font.FontStyle.Italic else androidx.compose.ui.text.font.FontStyle.Normal,
                                                            textDecoration = if (r.underline) androidx.compose.ui.text.style.TextDecoration.Underline else androidx.compose.ui.text.style.TextDecoration.None
                                                        )
                                                        pushStyle(style)
                                                        append(r.text)
                                                        pop()
                                                    }
                                                } else {
                                                    append(block.text)
                                                }
                                            }
                                            val isMatch = searchQuery.isNotBlank() && block.text.contains(searchQuery, ignoreCase = true)
                                            val highlightMod = if (isMatch) {
                                                Modifier.background(
                                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                                    RoundedCornerShape(4.dp)
                                                ).padding(horizontal = 4.dp, vertical = 2.dp)
                                            } else Modifier
                                            Row(modifier = Modifier.fillMaxWidth().then(highlightMod)) {
                                                if (block.isBullet) {
                                                    Text(
                                                        "•  ",
                                                        fontSize = androidx.compose.ui.unit.TextUnit(14.5f * fontScale, androidx.compose.ui.unit.TextUnitType.Sp),
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                                Text(
                                                    text = styledText,
                                                    fontSize = androidx.compose.ui.unit.TextUnit(14.5f * fontScale, androidx.compose.ui.unit.TextUnitType.Sp),
                                                    lineHeight = androidx.compose.ui.unit.TextUnit(22f * fontScale, androidx.compose.ui.unit.TextUnitType.Sp),
                                                    color = bodyColor,
                                                    modifier = Modifier.weight(1f)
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
    }
}

@Composable
fun XlsxViewer(file: File, initialSheet: Int, onSheetChanged: (Int) -> Unit) {
    var sheets by remember(file.absolutePath) { mutableStateOf<List<XlsxSheetData>?>(null) }
    var error by remember(file.absolutePath) { mutableStateOf<String?>(null) }
    var selectedSheet by remember(file.absolutePath) { mutableIntStateOf(initialSheet.coerceAtLeast(0)) }

    LaunchedEffect(file.absolutePath) {
        OoxmlParser.parseXlsx(file)
            .onSuccess {
                sheets = it
                if (selectedSheet >= it.size) selectedSheet = 0
            }
            .onFailure { error = it.message ?: "Unable to preview spreadsheet" }
    }

    if (error != null) {
        ViewerErrorState(error!!)
    } else if (sheets == null) {
        ViewerLoadingState()
    } else {
        val list = sheets!!
        val current = list.getOrNull(selectedSheet) ?: list.first()
        Column(modifier = Modifier.fillMaxSize()) {
            if (list.size > 1) {
                ScrollableTabRow(selectedTabIndex = selectedSheet.coerceIn(0, list.lastIndex)) {
                    list.forEachIndexed { idx, s ->
                        Tab(
                            selected = idx == selectedSheet,
                            onClick = {
                                selectedSheet = idx
                                onSheetChanged(idx)
                            },
                            text = { Text(s.name) }
                        )
                    }
                }
            }
            SpreadsheetGrid(rows = current.rows)
        }
    }
}

@Composable
fun CsvViewer(file: File, searchQuery: String) {
    var data by remember(file.absolutePath) { mutableStateOf<CsvTableData?>(null) }
    var error by remember(file.absolutePath) { mutableStateOf<String?>(null) }
    var sortCol by remember { mutableIntStateOf(-1) }
    var sortAsc by remember { mutableStateOf(true) }

    LaunchedEffect(file.absolutePath) {
        CsvParser.parse(file)
            .onSuccess { data = it }
            .onFailure { error = it.message ?: "Unable to parse CSV" }
    }

    if (error != null) {
        ViewerErrorState(error!!)
    } else if (data == null) {
        ViewerLoadingState()
    } else {
        val table = data!!
        val filteredRows = remember(table, searchQuery, sortCol, sortAsc) {
            val base = if (searchQuery.isBlank()) table.rows
            else table.rows.filter { row -> row.any { it.contains(searchQuery, ignoreCase = true) } }
            if (sortCol < 0) base
            else {
                val sorted = base.sortedBy { row -> row.getOrElse(sortCol) { "" }.lowercase() }
                if (sortAsc) sorted else sorted.reversed()
            }
        }
        Column(modifier = Modifier.fillMaxSize()) {
            Text(
                text = "${filteredRows.size} rows · ${table.headers.size} columns${if (table.truncated) " (preview)" else ""} · Tap header to sort",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
            SpreadsheetGrid(
                rows = listOf(table.headers) + filteredRows,
                hasHeaderRow = true,
                sortCol = sortCol,
                sortAsc = sortAsc,
                onHeaderClick = { col ->
                    if (sortCol == col) sortAsc = !sortAsc
                    else { sortCol = col; sortAsc = true }
                }
            )
        }
    }
}

@Composable
private fun SpreadsheetGrid(
    rows: List<List<String>>,
    hasHeaderRow: Boolean = false,
    sortCol: Int = -1,
    sortAsc: Boolean = true,
    onHeaderClick: ((Int) -> Unit)? = null
) {
    val hScroll = rememberScrollState()
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .horizontalScroll(hScroll)
    ) {
        items(rows.size) { rowIdx ->
            val row = rows[rowIdx]
            val isHeader = hasHeaderRow && rowIdx == 0
            Row(
                modifier = Modifier
                    .background(
                        when {
                            isHeader -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                            rowIdx % 2 == 0 -> MaterialTheme.colorScheme.surface
                            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        }
                    )
            ) {
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .border(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Text(
                        if (isHeader) "#" else "${rowIdx + (if (hasHeaderRow) 0 else 1)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                row.forEachIndexed { colIdx, cell ->
                    Box(
                        modifier = Modifier
                            .width(136.dp)
                            .border(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                            .then(
                                if (isHeader && onHeaderClick != null) Modifier.clickable { onHeaderClick(colIdx) }
                                else Modifier
                            )
                            .padding(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        val suffix = if (isHeader && sortCol == colIdx) (if (sortAsc) " ↑" else " ↓") else ""
                        SelectionContainer {
                            Text(
                                text = cell + suffix,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isHeader) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PptxViewer(file: File) {
    var slides by remember(file.absolutePath) { mutableStateOf<List<PptxSlideData>?>(null) }
    var error by remember(file.absolutePath) { mutableStateOf<String?>(null) }

    LaunchedEffect(file.absolutePath) {
        OoxmlParser.parsePptx(file)
            .onSuccess { slides = it }
            .onFailure { error = it.message ?: "Unable to preview presentation" }
    }

    if (error != null) {
        ViewerErrorState(error!!)
    } else if (slides == null) {
        ViewerLoadingState()
    } else {
        SelectionContainer {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(slides!!, key = { it.index }) { slide ->
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Text(
                                "SLIDE ${slide.index}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(slide.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            if (slide.bullets.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                slide.bullets.forEach { b ->
                                    Text("• $b", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(vertical = 2.dp))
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
fun RtfViewer(file: File) {
    var text by remember(file.absolutePath) { mutableStateOf<String?>(null) }
    var error by remember(file.absolutePath) { mutableStateOf<String?>(null) }

    LaunchedEffect(file.absolutePath) {
        RtfParser.toPlainText(file)
            .onSuccess { text = it }
            .onFailure { error = it.message }
    }

    if (error != null) ViewerErrorState(error!!)
    else if (text == null) ViewerLoadingState()
    else {
        SelectionContainer {
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
                item { Text(text!!, style = MaterialTheme.typography.bodyLarge) }
            }
        }
    }
}

@Composable
fun ViewerLoadingState() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
fun ViewerErrorState(message: String) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge)
    }
}
