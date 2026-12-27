package com.univault.app.ui.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.univault.app.data.parser.SyntaxHighlighter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.FileReader

@Composable
fun CodeTextViewer(
    file: File,
    extension: String,
    searchQuery: String,
    showLineNumbers: Boolean,
    wordWrap: Boolean,
    fontSizeSp: Int,
    initialScrollOffset: Int,
    onScrollChanged: (Int) -> Unit,
    onSaveContent: (String) -> Unit,
    onMessage: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val isDark = isSystemInDarkTheme()
    val maxPreviewLines = 4000
    val editableSizeLimit = 512 * 1024L // 512 KB for full in-memory edit safety

    var lines by remember(file.absolutePath) { mutableStateOf<List<String>>(emptyList()) }
    var truncated by remember(file.absolutePath) { mutableStateOf(false) }
    var isLoading by remember(file.absolutePath) { mutableStateOf(true) }
    var isEditing by remember(file.absolutePath) { mutableStateOf(false) }
    var editBuffer by remember(file.absolutePath) { mutableStateOf("") }

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialScrollOffset.coerceAtLeast(0))

    LaunchedEffect(file.absolutePath) {
        isLoading = true
        withContext(Dispatchers.IO) {
            val loaded = mutableListOf<String>()
            var wasTruncated = false
            runCatching {
                BufferedReader(FileReader(file, Charsets.UTF_8)).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        loaded.add(line ?: "")
                        if (loaded.size >= maxPreviewLines) {
                            wasTruncated = reader.readLine() != null
                            break
                        }
                    }
                }
            }.onFailure {
                loaded.add("Unable to read file as UTF-8 text: ${it.message}")
            }
            lines = loaded
            truncated = wasTruncated
            isLoading = false
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex }.collect { onScrollChanged(it) }
    }

    val matchCount = remember(lines, searchQuery) {
        if (searchQuery.isBlank()) 0
        else lines.count { it.contains(searchQuery, ignoreCase = true) }
    }

    val canEdit = file.length() <= editableSizeLimit && !truncated

    if (isLoading) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Sub-toolbar for code actions
        Surface(tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${lines.size} lines${if (truncated) " (preview)" else ""}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (searchQuery.isNotBlank()) {
                        Spacer(modifier = Modifier.width(8.dp))
                        AssistChip(onClick = {}, label = { Text("$matchCount matches") })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        val allText = if (isEditing) editBuffer else lines.joinToString("\n")
                        clipboard.setText(AnnotatedString(allText))
                        onMessage("Copied to clipboard")
                    }) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy code")
                    }
                    if (isEditing) {
                        IconButton(onClick = {
                            onSaveContent(editBuffer)
                            lines = editBuffer.split("\n")
                            isEditing = false
                        }) {
                            Icon(Icons.Rounded.Save, contentDescription = "Save file", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = { isEditing = false }) {
                            Icon(Icons.Rounded.Visibility, contentDescription = "Preview mode")
                        }
                    } else if (canEdit) {
                        IconButton(onClick = {
                            editBuffer = lines.joinToString("\n")
                            isEditing = true
                        }) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Edit file")
                        }
                    }
                }
            }
        }

        if (isEditing) {
            OutlinedTextField(
                value = editBuffer,
                onValueChange = { editBuffer = it },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(8.dp),
                textStyle = TextStyle(
                    fontFamily = FontFamily.Monospace,
                    fontSize = fontSizeSp.sp,
                    lineHeight = (fontSizeSp + 6).sp
                )
            )
        } else {
            val hScroll = rememberScrollState()
            val bodyModifier = if (wordWrap) Modifier.fillMaxSize()
            else Modifier.fillMaxSize().horizontalScroll(hScroll)

            LazyColumn(
                state = listState,
                modifier = bodyModifier
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(vertical = 8.dp)
            ) {
                itemsIndexed(lines) { idx, line ->
                    val isMatch = searchQuery.isNotBlank() && line.contains(searchQuery, ignoreCase = true)
                    val highlighted = remember(line, extension, isDark) {
                        SyntaxHighlighter.highlightLine(line, extension, isDark)
                    }
                    Row(
                        modifier = Modifier
                            .then(if (wordWrap) Modifier.fillMaxWidth() else Modifier)
                            .background(
                                if (isMatch) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                                else MaterialTheme.colorScheme.surface
                            )
                            .padding(horizontal = 8.dp, vertical = 1.dp)
                    ) {
                        if (showLineNumbers) {
                            Text(
                                text = (idx + 1).toString().padStart(4, ' '),
                                fontFamily = FontFamily.Monospace,
                                fontSize = (fontSizeSp - 1).sp,
                                lineHeight = (fontSizeSp + 5).sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.padding(end = 12.dp)
                            )
                        }
                        SelectionContainer {
                            Text(
                                text = highlighted,
                                fontFamily = FontFamily.Monospace,
                                fontSize = fontSizeSp.sp,
                                lineHeight = (fontSizeSp + 5).sp,
                                softWrap = wordWrap
                            )
                        }
                    }
                }
            }
        }
    }
}
