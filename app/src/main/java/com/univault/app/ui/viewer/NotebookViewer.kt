package com.univault.app.ui.viewer

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.univault.app.data.parser.NotebookCell
import com.univault.app.data.parser.NotebookData
import com.univault.app.data.parser.NotebookOutput
import com.univault.app.data.parser.NotebookParser
import com.univault.app.data.parser.SyntaxHighlighter
import java.io.File

@Composable
fun NotebookViewer(file: File, searchQuery: String) {
    val isDark = isSystemInDarkTheme()
    var data by remember(file.absolutePath) { mutableStateOf<NotebookData?>(null) }
    var error by remember(file.absolutePath) { mutableStateOf<String?>(null) }

    LaunchedEffect(file.absolutePath) {
        NotebookParser.parse(file)
            .onSuccess { data = it }
            .onFailure { error = it.message ?: "Unable to parse Jupyter Notebook" }
    }

    if (error != null) {
        ViewerErrorState(error!!)
    } else if (data == null) {
        ViewerLoadingState()
    } else {
        val nb = data!!
        val cells = remember(nb, searchQuery) {
            if (searchQuery.isBlank()) nb.cells
            else nb.cells.filter { it.source.contains(searchQuery, ignoreCase = true) }
        }
        SelectionContainer {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "Kernel: ${nb.kernelName}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        "nbformat ${nb.nbFormat} · ${nb.cells.size} cells",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(cells, key = { it.index }) { cell ->
                when (cell) {
                    is NotebookCell.MarkdownCell -> {
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                                Text(
                                    "MARKDOWN",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                cell.source.lines().forEach { line ->
                                    val trimmed = line.trimStart()
                                    when {
                                        trimmed.startsWith("# ") -> Text(trimmed.removePrefix("# "), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                        trimmed.startsWith("## ") -> Text(trimmed.removePrefix("## "), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        trimmed.startsWith("### ") -> Text(trimmed.removePrefix("### "), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                        else -> Text(line, style = MaterialTheme.typography.bodyLarge)
                                    }
                                }
                            }
                        }
                    }
                    is NotebookCell.CodeCell -> {
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                Text(
                                    "In [${cell.executionCount ?: " "}]:",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surface)
                                        .horizontalScroll(rememberScrollState())
                                        .padding(10.dp)
                                ) {
                                    cell.source.lines().forEach { line ->
                                        Text(
                                            text = SyntaxHighlighter.highlightLine(line, "py", isDark),
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 12.sp,
                                            lineHeight = 17.sp,
                                            softWrap = false
                                        )
                                    }
                                }
                                if (cell.outputs.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    cell.outputs.forEach { out ->
                                        when (out) {
                                            is NotebookOutput.TextOutput -> {
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = if (out.isError) MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
                                                    else MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                                                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                                                ) {
                                                    Text(
                                                        text = out.text,
                                                        fontFamily = FontFamily.Monospace,
                                                        fontSize = 11.sp,
                                                        lineHeight = 15.sp,
                                                        color = if (out.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                                        modifier = Modifier.padding(8.dp)
                                                    )
                                                }
                                            }
                                            is NotebookOutput.ImageOutput -> {
                                                Image(
                                                    bitmap = out.bitmap.asImageBitmap(),
                                                    contentDescription = "Notebook output image",
                                                    contentScale = ContentScale.Fit,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(vertical = 6.dp)
                                                        .clip(RoundedCornerShape(8.dp))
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
}
