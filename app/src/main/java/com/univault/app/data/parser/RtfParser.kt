package com.univault.app.data.parser

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object RtfParser {
    suspend fun toPlainText(file: File): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = file.readText(Charsets.ISO_8859_1)
            val sb = StringBuilder()
            var i = 0
            var skipGroupDepth = 0
            var depth = 0
            val len = raw.length

            while (i < len) {
                val c = raw[i]
                when {
                    c == '{' -> {
                        depth++
                        val peek = raw.substring(i + 1, minOf(i + 12, len))
                        if (peek.startsWith("\\fonttbl") || peek.startsWith("\\colortbl") ||
                            peek.startsWith("\\stylesheet") || peek.startsWith("\\info") ||
                            peek.startsWith("\\*")
                        ) {
                            skipGroupDepth = depth
                        }
                        i++
                    }
                    c == '}' -> {
                        if (depth == skipGroupDepth) skipGroupDepth = 0
                        depth = (depth - 1).coerceAtLeast(0)
                        i++
                    }
                    skipGroupDepth > 0 -> i++
                    c == '\\' && i + 1 < len -> {
                        val next = raw[i + 1]
                        when {
                            next == '\\' || next == '{' || next == '}' -> {
                                sb.append(next)
                                i += 2
                            }
                            next == '\'' && i + 3 < len -> {
                                val hex = raw.substring(i + 2, i + 4)
                                hex.toIntOrNull(16)?.let { sb.append(it.toChar()) }
                                i += 4
                            }
                            next == '\n' || next == '\r' -> {
                                sb.append('\n')
                                i += 2
                            }
                            else -> {
                                var j = i + 1
                                while (j < len && raw[j].isLetter()) j++
                                val word = raw.substring(i + 1, j)
                                while (j < len && (raw[j].isDigit() || raw[j] == '-')) j++
                                if (j < len && raw[j] == ' ') j++
                                when (word) {
                                    "par", "line" -> sb.append('\n')
                                    "tab" -> sb.append('\t')
                                    "emdash" -> sb.append('—')
                                    "endash" -> sb.append('–')
                                }
                                i = j
                            }
                        }
                    }
                    c == '\r' || c == '\n' -> i++
                    else -> {
                        sb.append(c)
                        i++
                    }
                }
            }
            sb.toString().trim()
        }
    }
}
