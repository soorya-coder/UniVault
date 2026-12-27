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
    val context = androidx.compose.ui.platform.LocalContext.current
    var doc by remember(file.absolutePath) { mutableStateOf<com.univault.app.data.parser.DocxHtmlDocument?>(null) }
    var error by remember(file.absolutePath) { mutableStateOf<String?>(null) }
    var webViewRef by remember(file.absolutePath) { mutableStateOf<android.webkit.WebView?>(null) }
    var zoomPct by remember { mutableIntStateOf(100) }
    var zoomScale by remember { mutableStateOf(1.0f) }
    var showInfoDialog by remember { mutableStateOf(false) }
    var showJumpDialog by remember { mutableStateOf(false) }
    var jumpInput by remember { mutableStateOf("1") }
    var matchInfo by remember { mutableStateOf("") }

    LaunchedEffect(file.absolutePath) {
        com.univault.app.data.parser.DocxHtmlConverter.convert(file)
            .onSuccess { doc = it }
            .onFailure { error = it.message ?: "Unable to preview document" }
    }

    LaunchedEffect(searchQuery, webViewRef, doc) {
        val wv = webViewRef ?: return@LaunchedEffect
        if (searchQuery.isBlank()) {
            wv.clearMatches()
            matchInfo = ""
        } else {
            wv.findAllAsync(searchQuery)
        }
    }

    if (error != null) {
        ViewerErrorState(error!!)
    } else if (doc == null) {
        ViewerLoadingState()
    } else {
        val loaded = doc!!
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(androidx.compose.ui.graphics.Color(0xFFE5E7EB))
        ) {
            // Word-like compact document toolbar
            androidx.compose.material3.Surface(
                tonalElevation = 0.dp,
                shadowElevation = 2.dp,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    androidx.compose.material3.TextButton(
                        onClick = {
                            jumpInput = "1"
                            showJumpDialog = true
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text(
                            "${loaded.pageCount} pg${if (loaded.pageCount > 1) "s" else ""}",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (matchInfo.isNotBlank()) {
                        Text(
                            matchInfo,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        androidx.compose.material3.TextButton(
                            onClick = { webViewRef?.findNext(false) },
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) { Text("Prev") }
                        androidx.compose.material3.TextButton(
                            onClick = { webViewRef?.findNext(true) },
                            contentPadding = PaddingValues(horizontal = 6.dp)
                        ) { Text("Next") }
                    }
                    androidx.compose.material3.TextButton(
                        onClick = {
                            val next = (zoomScale - 0.15f).coerceAtLeast(0.35f)
                            zoomScale = next
                            zoomPct = (next * 100).toInt()
                            webViewRef?.evaluateJavascript("setZoom($next);", null)
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) { Text("−", fontWeight = FontWeight.Bold) }
                    Text("$zoomPct%", style = MaterialTheme.typography.labelSmall)
                    androidx.compose.material3.TextButton(
                        onClick = {
                            val next = (zoomScale + 0.15f).coerceAtMost(2.5f)
                            zoomScale = next
                            zoomPct = (next * 100).toInt()
                            webViewRef?.evaluateJavascript("setZoom($next);", null)
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) { Text("+", fontWeight = FontWeight.Bold) }
                    androidx.compose.material3.TextButton(
                        onClick = {
                            webViewRef?.evaluateJavascript("fitWidth();") { res ->
                                res?.toFloatOrNull()?.let {
                                    zoomScale = it
                                    zoomPct = (it * 100).toInt()
                                }
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) { Text("Fit W", style = MaterialTheme.typography.labelSmall) }
                    androidx.compose.material3.TextButton(
                        onClick = {
                            webViewRef?.evaluateJavascript("fitPage();") { res ->
                                res?.toFloatOrNull()?.let {
                                    zoomScale = it
                                    zoomPct = (it * 100).toInt()
                                }
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) { Text("Fit Pg", style = MaterialTheme.typography.labelSmall) }
                    androidx.compose.material3.TextButton(
                        onClick = {
                            val wv = webViewRef ?: return@TextButton
                            val pm = context.getSystemService(android.content.Context.PRINT_SERVICE) as? android.print.PrintManager
                            pm?.print(
                                file.nameWithoutExtension,
                                wv.createPrintDocumentAdapter(file.nameWithoutExtension),
                                android.print.PrintAttributes.Builder().build()
                            )
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) { Text("Print", style = MaterialTheme.typography.labelSmall) }
                    androidx.compose.material3.TextButton(
                        onClick = { showInfoDialog = true },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) { Text("Info", style = MaterialTheme.typography.labelSmall) }
                }
            }

            // Sandboxed strictly-offline paginated WebView (white pages on neutral grey canvas)
            androidx.compose.ui.viewinterop.AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    android.webkit.WebView(ctx).apply {
                        setBackgroundColor(android.graphics.Color.parseColor("#E5E7EB"))
                        settings.javaScriptEnabled = true
                        settings.blockNetworkLoads = true
                        settings.blockNetworkImage = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.setSupportZoom(true)
                        setFindListener { activeOrdinal, numberOfMatches, _ ->
                            matchInfo = if (numberOfMatches > 0) "${activeOrdinal + 1}/$numberOfMatches" else "0/0"
                        }
                        webViewClient = object : android.webkit.WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: android.webkit.WebView?,
                                request: android.webkit.WebResourceRequest?
                            ): Boolean = true // keep offline, never navigate externally

                            override fun onPageFinished(view: android.webkit.WebView?, url: String?) {
                                view?.evaluateJavascript("fitWidth();") { res ->
                                    res?.toFloatOrNull()?.let {
                                        zoomScale = it
                                        zoomPct = (it * 100).toInt()
                                    }
                                }
                            }
                        }
                        loadDataWithBaseURL(null, loaded.html, "text/html", "UTF-8", null)
                        webViewRef = this
                    }
                },
                onRelease = { wv ->
                    wv.stopLoading()
                    wv.destroy()
                    if (webViewRef == wv) webViewRef = null
                }
            )
        }

        if (showInfoDialog) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { showInfoDialog = false },
                title = { Text("Document Info") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("File: ${file.name}", style = MaterialTheme.typography.bodyMedium)
                        Text("Size: ${com.univault.app.domain.util.FileTypeResolver.formatSize(file.length())}", style = MaterialTheme.typography.bodyMedium)
                        Text("Pages: ${loaded.pageCount}", style = MaterialTheme.typography.bodyMedium)
                        Text("Words: ${loaded.wordCount}", style = MaterialTheme.typography.bodyMedium)
                        Text("Page Layout: ${loaded.pageSizeLabel}", style = MaterialTheme.typography.bodyMedium)
                        loaded.title?.let { Text("Title: $it", style = MaterialTheme.typography.bodyMedium) }
                        loaded.author?.let { Text("Author: $it", style = MaterialTheme.typography.bodyMedium) }
                        Text(
                            "Detected: " + listOfNotNull(
                                if (loaded.hasTables) "Tables" else null,
                                if (loaded.hasImages) "Images" else null,
                                if (loaded.hasHeadersOrFooters) "Headers/Footers" else null
                            ).ifEmpty { listOf("Formatted text") }.joinToString(", "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = { showInfoDialog = false }) { Text("Close") }
                }
            )
        }

        if (showJumpDialog) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { showJumpDialog = false },
                title = { Text("Go to Page (1–${loaded.pageCount})") },
                text = {
                    androidx.compose.material3.OutlinedTextField(
                        value = jumpInput,
                        onValueChange = { jumpInput = it.filter(Char::isDigit) },
                        singleLine = true,
                        label = { Text("Page number") }
                    )
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = {
                        val p = jumpInput.toIntOrNull()?.coerceIn(1, loaded.pageCount) ?: 1
                        webViewRef?.evaluateJavascript("scrollToPage($p);", null)
                        showJumpDialog = false
                    }) { Text("Go") }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = { showJumpDialog = false }) { Text("Cancel") }
                }
            )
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
