package com.univault.app.data.parser

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.FileReader

data class CsvTableData(
    val headers: List<String>,
    val rows: List<List<String>>,
    val truncated: Boolean
)

object CsvParser {

    suspend fun parse(
        file: File,
        delimiter: Char = if (file.extension.equals("tsv", true)) '\t' else ',',
        maxRows: Int = 2000
    ): Result<CsvTableData> = withContext(Dispatchers.IO) {
        runCatching {
            val allRows = mutableListOf<List<String>>()
            var truncated = false
            BufferedReader(FileReader(file, Charsets.UTF_8)).use { reader ->
                val rawBuf = StringBuilder()
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    if (rawBuf.isNotEmpty()) rawBuf.append("\n")
                    rawBuf.append(line)
                    val quoteCount = rawBuf.count { it == '"' }
                    if (quoteCount % 2 == 0) {
                        allRows.add(parseRow(rawBuf.toString(), delimiter))
                        rawBuf.setLength(0)
                        if (allRows.size >= maxRows + 1) {
                            truncated = reader.readLine() != null
                            break
                        }
                    }
                }
                if (rawBuf.isNotEmpty()) {
                    allRows.add(parseRow(rawBuf.toString(), delimiter))
                }
            }
            if (allRows.isEmpty()) {
                CsvTableData(emptyList(), emptyList(), false)
            } else {
                val headers = allRows.first()
                val colCount = headers.size
                val body = allRows.drop(1).map { row ->
                    if (row.size >= colCount) row else row + List(colCount - row.size) { "" }
                }
                CsvTableData(headers, body, truncated)
            }
        }
    }

    private fun parseRow(line: String, delimiter: Char): List<String> {
        val result = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        cur.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == delimiter && !inQuotes -> {
                    result.add(cur.toString().trim())
                    cur.setLength(0)
                }
                else -> cur.append(ch)
            }
            i++
        }
        result.add(cur.toString().trim())
        return result
    }
}
