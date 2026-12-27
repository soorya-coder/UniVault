package com.univault.app.ui.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.univault.app.data.parser.SyntaxHighlighter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.File
import java.io.FileReader

@Composable
fun JsonPrettyViewer(
    file: File,
    searchQuery: String,
    showLineNumbers: Boolean,
    fontSizeSp: Int
) {
    val isDark = isSystemInDarkTheme()
    var lines by remember(file.absolutePath) { mutableStateOf<List<String>?>(null) }
    var parseError by remember(file.absolutePath) { mutableStateOf<String?>(null) }

    LaunchedEffect(file.absolutePath) {
        withContext(Dispatchers.IO) {
            val raw = runCatching {
                if (file.length() > 1_024_000L) file.inputStream().use { it.readNBytes(1_024_000).toString(Charsets.UTF_8) }
                else file.readText(Charsets.UTF_8)
            }.getOrElse {
                parseError = it.message
                return@withContext
            }
            val prettyJson = Json { prettyPrint = true; isLenient = true; ignoreUnknownKeys = true }
            val formatted = runCatching {
                val elem = prettyJson.parseToJsonElement(raw)
                prettyJson.encodeToString(elem)
            }.getOrElse {
                parseError = "Invalid JSON syntax (showing raw text): ${it.message}"
                raw
            }
            lines = formatted.lines().take(5000)
        }
    }

    if (lines == null) {
        ViewerLoadingState()
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        parseError?.let {
            Text(
                text = it,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .horizontalScroll(rememberScrollState()),
            contentPadding = PaddingValues(10.dp)
        ) {
            itemsIndexed(lines!!) { idx, line ->
                val isMatch = searchQuery.isNotBlank() && line.contains(searchQuery, ignoreCase = true)
                Row(
                    modifier = Modifier
                        .background(if (isMatch) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else Color.Transparent)
                        .padding(vertical = 1.dp)
                ) {
                    if (showLineNumbers) {
                        Text(
                            text = (idx + 1).toString().padStart(4, ' '),
                            fontFamily = FontFamily.Monospace,
                            fontSize = (fontSizeSp - 1).sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.padding(end = 10.dp)
                        )
                    }
                    SelectionContainer {
                        Text(
                            text = SyntaxHighlighter.highlightLine(line, "json", isDark),
                            fontFamily = FontFamily.Monospace,
                            fontSize = fontSizeSp.sp,
                            lineHeight = (fontSizeSp + 5).sp,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LogFileViewer(file: File, searchQuery: String) {
    var allLines by remember(file.absolutePath) { mutableStateOf<List<String>?>(null) }
    var levelFilter by remember { mutableStateOf("ALL") }

    LaunchedEffect(file.absolutePath) {
        withContext(Dispatchers.IO) {
            val loaded = mutableListOf<String>()
            runCatching {
                BufferedReader(FileReader(file, Charsets.UTF_8)).use { r ->
                    var l: String?
                    while (r.readLine().also { l = it } != null && loaded.size < 4000) {
                        loaded.add(l ?: "")
                    }
                }
            }
            allLines = loaded
        }
    }

    if (allLines == null) {
        ViewerLoadingState()
        return
    }

    val filtered = remember(allLines, levelFilter, searchQuery) {
        allLines!!.filter { line ->
            val levelOk = when (levelFilter) {
                "ERROR" -> line.contains("ERROR", true) || line.contains(" E/", false) || line.contains("FATAL", true) || line.contains("Exception", false)
                "WARN" -> line.contains("WARN", true) || line.contains(" W/", false)
                "INFO" -> line.contains("INFO", true) || line.contains(" I/", false)
                else -> true
            }
            val searchOk = searchQuery.isBlank() || line.contains(searchQuery, ignoreCase = true)
            levelOk && searchOk
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("ALL", "ERROR", "WARN", "INFO").forEach { lvl ->
                FilterChip(
                    selected = levelFilter == lvl,
                    onClick = { levelFilter = lvl },
                    label = { Text(lvl) }
                )
            }
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .horizontalScroll(rememberScrollState()),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
        ) {
            items(filtered) { line ->
                val color = when {
                    line.contains("ERROR", true) || line.contains("FATAL", true) || line.contains(" E/", false) -> Color(0xFFEF4444)
                    line.contains("WARN", true) || line.contains(" W/", false) -> Color(0xFFF59E0B)
                    line.contains("INFO", true) || line.contains(" I/", false) -> Color(0xFF10B981)
                    else -> MaterialTheme.colorScheme.onSurface
                }
                SelectionContainer {
                    Text(
                        text = line,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = color,
                        softWrap = false,
                        modifier = Modifier.padding(vertical = 1.dp)
                    )
                }
            }
        }
    }
}
