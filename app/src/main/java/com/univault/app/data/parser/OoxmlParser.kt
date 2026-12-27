package com.univault.app.data.parser

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile

data class DocxRun(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false
)

data class DocxBlock(
    val text: String,
    val isHeading: Boolean = false,
    val headingLevel: Int = 0, // 0=body, 1=title/H1, 2=H2, 3=H3+
    val isBullet: Boolean = false,
    val isTableRow: Boolean = false,
    val isTableHeader: Boolean = false,
    val cells: List<String> = emptyList(),
    val runs: List<DocxRun> = emptyList()
)

data class XlsxSheetData(
    val name: String,
    val rows: List<List<String>>
)

data class PptxSlideData(
    val index: Int,
    val title: String,
    val bullets: List<String>
)

object OoxmlParser {

    private fun newParser(stream: InputStream): XmlPullParser {
        val factory = XmlPullParserFactory.newInstance()
        factory.isNamespaceAware = false
        return factory.newPullParser().apply {
            setInput(stream, "UTF-8")
        }
    }

    suspend fun parseDocx(file: File): Result<List<DocxBlock>> = withContext(Dispatchers.IO) {
        runCatching {
            if (file.extension.equals("doc", ignoreCase = true)) {
                return@runCatching listOf(
                    DocxBlock("Legacy binary .doc preview", isHeading = true, headingLevel = 1),
                    DocxBlock(extractBinaryReadableStrings(file))
                )
            }
            ZipFile(file).use { zip ->
                val entry = zip.getEntry("word/document.xml")
                    ?: throw IllegalArgumentException("Not a valid DOCX file (missing word/document.xml)")
                val blocks = mutableListOf<DocxBlock>()
                zip.getInputStream(entry).use { ins ->
                    val parser = newParser(ins)
                    var event = parser.eventType
                    val paraBuf = StringBuilder()
                    val runs = mutableListOf<DocxRun>()
                    var inParagraph = false
                    var inRun = false
                    var inRunProps = false
                    var runBold = false
                    var runItalic = false
                    var runUnderline = false
                    var headingLevel = 0
                    var isBullet = false
                    var inTable = false
                    var tableRowIndex = 0
                    val rowCells = mutableListOf<String>()
                    val cellBuf = StringBuilder()
                    var inCell = false

                    while (event != XmlPullParser.END_DOCUMENT) {
                        when (event) {
                            XmlPullParser.START_TAG -> {
                                val tag = parser.name.substringAfter(':')
                                when (tag) {
                                    "tbl" -> {
                                        inTable = true
                                        tableRowIndex = 0
                                    }
                                    "tr" -> if (inTable) rowCells.clear()
                                    "tc" -> if (inTable) {
                                        inCell = true
                                        cellBuf.setLength(0)
                                    }
                                    "p" -> {
                                        inParagraph = true
                                        headingLevel = 0
                                        isBullet = false
                                        paraBuf.setLength(0)
                                        runs.clear()
                                    }
                                    "r" -> {
                                        inRun = true
                                        runBold = false
                                        runItalic = false
                                        runUnderline = false
                                    }
                                    "rPr" -> if (inRun) inRunProps = true
                                    "b" -> if (inRunProps) {
                                        val v = parser.getAttributeValue(null, "w:val") ?: parser.getAttributeValue(null, "val")
                                        runBold = v != "0" && v != "false"
                                    }
                                    "i" -> if (inRunProps) {
                                        val v = parser.getAttributeValue(null, "w:val") ?: parser.getAttributeValue(null, "val")
                                        runItalic = v != "0" && v != "false"
                                    }
                                    "u" -> if (inRunProps) {
                                        val v = parser.getAttributeValue(null, "w:val") ?: parser.getAttributeValue(null, "val")
                                        runUnderline = v != "none"
                                    }
                                    "numPr" -> if (inParagraph && !inCell) isBullet = true
                                    "pStyle" -> {
                                        val styleVal = parser.getAttributeValue(null, "w:val")
                                            ?: parser.getAttributeValue(null, "val") ?: ""
                                        headingLevel = when {
                                            styleVal.equals("Title", ignoreCase = true) ||
                                                styleVal.equals("Heading1", ignoreCase = true) -> 1
                                            styleVal.equals("Subtitle", ignoreCase = true) ||
                                                styleVal.equals("Heading2", ignoreCase = true) -> 2
                                            styleVal.startsWith("Heading", ignoreCase = true) -> 3
                                            else -> 0
                                        }
                                    }
                                    "t" -> {
                                        val text = parser.nextText()
                                        if (inCell) {
                                            cellBuf.append(text)
                                        } else if (inParagraph) {
                                            paraBuf.append(text)
                                            if (text.isNotEmpty()) {
                                                runs.add(DocxRun(text, runBold, runItalic, runUnderline))
                                            }
                                        }
                                    }
                                    "br" -> {
                                        if (inCell) cellBuf.append("\n")
                                        else if (inParagraph) {
                                            paraBuf.append("\n")
                                            runs.add(DocxRun("\n"))
                                        }
                                    }
                                    "tab" -> {
                                        if (inCell) cellBuf.append("\t")
                                        else if (inParagraph) {
                                            paraBuf.append("    ")
                                            runs.add(DocxRun("    "))
                                        }
                                    }
                                }
                            }
                            XmlPullParser.END_TAG -> {
                                val tag = parser.name.substringAfter(':')
                                when (tag) {
                                    "rPr" -> inRunProps = false
                                    "r" -> inRun = false
                                    "p" -> {
                                        if (!inCell) {
                                            val t = paraBuf.toString().trim()
                                            if (t.isNotEmpty()) {
                                                blocks.add(
                                                    DocxBlock(
                                                        text = t,
                                                        isHeading = headingLevel > 0,
                                                        headingLevel = headingLevel,
                                                        isBullet = isBullet,
                                                        runs = runs.toList()
                                                    )
                                                )
                                            }
                                        } else if (cellBuf.isNotEmpty()) {
                                            cellBuf.append(" ")
                                        }
                                        inParagraph = false
                                    }
                                    "tc" -> {
                                        if (inTable) {
                                            rowCells.add(cellBuf.toString().trim())
                                            inCell = false
                                        }
                                    }
                                    "tr" -> {
                                        if (inTable && rowCells.any { it.isNotEmpty() }) {
                                            blocks.add(
                                                DocxBlock(
                                                    text = rowCells.joinToString(" | "),
                                                    isTableRow = true,
                                                    isTableHeader = tableRowIndex == 0,
                                                    cells = rowCells.toList()
                                                )
                                            )
                                            tableRowIndex++
                                        }
                                    }
                                    "tbl" -> inTable = false
                                }
                            }
                        }
                        event = parser.next()
                    }
                }
                if (blocks.isEmpty()) listOf(DocxBlock("(Document appears empty)")) else blocks
            }
        }
    }

    suspend fun parseXlsx(file: File, maxRowsPerSheet: Int = 500): Result<List<XlsxSheetData>> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (file.extension.equals("xls", ignoreCase = true)) {
                    return@runCatching listOf(
                        XlsxSheetData(
                            name = "Preview (.xls)",
                            rows = listOf(
                                listOf("Legacy binary .xls file"),
                                listOf("Open with an external spreadsheet app for full formatting.")
                            )
                        )
                    )
                }
                ZipFile(file).use { zip ->
                    val sharedStrings = readSharedStrings(zip)
                    val sheetInfos = readSheetNames(zip)
                    if (sheetInfos.isEmpty()) {
                        throw IllegalArgumentException("No worksheets found in XLSX")
                    }
                    sheetInfos.map { (name, path) ->
                        val entry = zip.getEntry(path)
                            ?: zip.getEntry("xl/worksheets/$path")
                        val rows = if (entry != null) {
                            zip.getInputStream(entry).use { ins ->
                                parseWorksheet(ins, sharedStrings, maxRowsPerSheet)
                            }
                        } else emptyList()
                        XlsxSheetData(name, rows)
                    }
                }
            }
        }

    private fun readSharedStrings(zip: ZipFile): List<String> {
        val entry = zip.getEntry("xl/sharedStrings.xml") ?: return emptyList()
        val list = mutableListOf<String>()
        zip.getInputStream(entry).use { ins ->
            val p = newParser(ins)
            var ev = p.eventType
            val buf = StringBuilder()
            var inSi = false
            while (ev != XmlPullParser.END_DOCUMENT) {
                when (ev) {
                    XmlPullParser.START_TAG -> {
                        val tag = p.name.substringAfter(':')
                        if (tag == "si") {
                            inSi = true
                            buf.setLength(0)
                        } else if (tag == "t" && inSi) {
                            buf.append(p.nextText())
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (p.name.substringAfter(':') == "si") {
                            list.add(buf.toString())
                            inSi = false
                        }
                    }
                }
                ev = p.next()
            }
        }
        return list
    }

    private fun readSheetNames(zip: ZipFile): List<Pair<String, String>> {
        val wbEntry = zip.getEntry("xl/workbook.xml") ?: return emptyList()
        val names = mutableListOf<String>()
        zip.getInputStream(wbEntry).use { ins ->
            val p = newParser(ins)
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && p.name.substringAfter(':') == "sheet") {
                    val name = p.getAttributeValue(null, "name") ?: "Sheet${names.size + 1}"
                    names.add(name)
                }
                ev = p.next()
            }
        }
        return names.mapIndexed { idx, name -> name to "xl/worksheets/sheet${idx + 1}.xml" }
    }

    private fun parseWorksheet(ins: InputStream, sharedStrings: List<String>, maxRows: Int): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val p = newParser(ins)
        var ev = p.eventType
        var currentRow = mutableListOf<Pair<Int, String>>()
        var cellType = ""
        var cellRef = ""
        var valueBuf = StringBuilder()
        var inVal = false

        while (ev != XmlPullParser.END_DOCUMENT && rows.size < maxRows) {
            when (ev) {
                XmlPullParser.START_TAG -> {
                    when (p.name.substringAfter(':')) {
                        "row" -> currentRow = mutableListOf()
                        "c" -> {
                            cellRef = p.getAttributeValue(null, "r") ?: ""
                            cellType = p.getAttributeValue(null, "t") ?: ""
                            valueBuf.setLength(0)
                        }
                        "v", "t" -> inVal = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inVal) valueBuf.append(p.text)
                }
                XmlPullParser.END_TAG -> {
                    when (p.name.substringAfter(':')) {
                        "v", "t" -> inVal = false
                        "c" -> {
                            val raw = valueBuf.toString()
                            val resolved = if (cellType == "s") {
                                raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: raw
                            } else raw
                            val colIdx = columnRefToIndex(cellRef)
                            currentRow.add(colIdx to resolved)
                        }
                        "row" -> {
                            if (currentRow.isNotEmpty()) {
                                val maxCol = (currentRow.maxOfOrNull { it.first } ?: 0).coerceAtMost(60)
                                val arr = MutableList(maxCol + 1) { "" }
                                for ((col, v) in currentRow) {
                                    if (col in arr.indices) arr[col] = v
                                }
                                rows.add(arr)
                            }
                        }
                    }
                }
            }
            ev = p.next()
        }
        return rows
    }

    private fun columnRefToIndex(ref: String): Int {
        val letters = ref.takeWhile { it.isLetter() }.uppercase()
        if (letters.isEmpty()) return 0
        var idx = 0
        for (ch in letters) {
            idx = idx * 26 + (ch - 'A' + 1)
        }
        return (idx - 1).coerceAtLeast(0)
    }

    suspend fun parsePptx(file: File): Result<List<PptxSlideData>> = withContext(Dispatchers.IO) {
        runCatching {
            if (file.extension.equals("ppt", ignoreCase = true)) {
                return@runCatching listOf(
                    PptxSlideData(
                        index = 1,
                        title = "Legacy binary .ppt preview",
                        bullets = listOf(extractBinaryReadableStrings(file))
                    )
                )
            }
            ZipFile(file).use { zip ->
                val slideEntries = zip.entries().asSequence()
                    .filter { it.name.matches(Regex("ppt/slides/slide\\d+\\.xml")) }
                    .sortedBy {
                        Regex("\\d+").find(it.name)?.value?.toIntOrNull() ?: 0
                    }
                    .toList()

                if (slideEntries.isEmpty()) {
                    throw IllegalArgumentException("No slides found in PPTX")
                }

                slideEntries.mapIndexed { idx, entry ->
                    val texts = mutableListOf<String>()
                    zip.getInputStream(entry).use { ins ->
                        val p = newParser(ins)
                        var ev = p.eventType
                        val paraBuf = StringBuilder()
                        var inP = false
                        while (ev != XmlPullParser.END_DOCUMENT) {
                            when (ev) {
                                XmlPullParser.START_TAG -> {
                                    val tag = p.name.substringAfter(':')
                                    if (tag == "p") {
                                        inP = true
                                        paraBuf.setLength(0)
                                    } else if (tag == "t" && inP) {
                                        paraBuf.append(p.nextText())
                                    }
                                }
                                XmlPullParser.END_TAG -> {
                                    if (p.name.substringAfter(':') == "p") {
                                        val s = paraBuf.toString().trim()
                                        if (s.isNotEmpty()) texts.add(s)
                                        inP = false
                                    }
                                }
                            }
                            ev = p.next()
                        }
                    }
                    val title = texts.firstOrNull() ?: "Slide ${idx + 1}"
                    val bullets = if (texts.size > 1) texts.drop(1) else emptyList()
                    PptxSlideData(idx + 1, title, bullets)
                }
            }
        }
    }

    private fun extractBinaryReadableStrings(file: File, maxChars: Int = 8000): String {
        val bytes = file.inputStream().use { ins ->
            val cap = minOf(file.length(), 256_000L).toInt()
            val buf = ByteArray(cap)
            val read = ins.read(buf)
            if (read > 0) buf.copyOf(read) else ByteArray(0)
        }
        val sb = StringBuilder()
        val current = StringBuilder()
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            if (c in 32..126 || c == 10 || c == 13) {
                current.append(c.toChar())
            } else {
                if (current.length >= 6) {
                    sb.append(current).append("\n")
                    if (sb.length >= maxChars) break
                }
                current.setLength(0)
            }
        }
        return sb.toString().ifBlank { "No readable text could be extracted from this binary Office file. Use Open With for full viewing." }
    }
}
