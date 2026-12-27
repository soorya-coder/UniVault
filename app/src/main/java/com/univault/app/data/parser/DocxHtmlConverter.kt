package com.univault.app.data.parser

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile
import kotlin.math.roundToInt

data class DocxHtmlDocument(
    val html: String,
    val pageCount: Int,
    val wordCount: Int,
    val pageSizeLabel: String,
    val title: String? = null,
    val author: String? = null,
    val hasTables: Boolean = false,
    val hasImages: Boolean = false,
    val hasHeadersOrFooters: Boolean = false
)

/**
 * Offline OOXML (.docx) -> paginated HTML/CSS converter.
 * Preserves Word fonts, colors (including theme1.xml), sizes, bold/italic/underline/strike,
 * highlights, shading, borders, alignment, spacing, indents, tables (with borders, shading,
 * gridSpan/vMerge), lists (bullets/numbering), headers/footers, embedded images, hyperlinks,
 * page size/margins, and page breaks — with zero network access or cloud uploads.
 */
object DocxHtmlConverter {

    private const val MAX_IMAGE_BYTES = 4 * 1024 * 1024 // 4 MB safety cap per embedded image

    suspend fun convert(file: File): Result<DocxHtmlDocument> = withContext(Dispatchers.IO) {
        runCatching {
            ZipFile(file).use { zip ->
                val themeColors = parseThemeColors(zip)
                val styles = parseStyles(zip, themeColors)
                val numbering = parseNumbering(zip)
                val rels = parseRelationships(zip, "word/_rels/document.xml.rels")
                val coreProps = parseCoreProps(zip)
                val mediaCache = HashMap<String, String>()

                val headerHtml = parseHeaderOrFooter(zip, "word/header1.xml", styles, themeColors)
                    .ifBlank { parseHeaderOrFooter(zip, "word/header2.xml", styles, themeColors) }
                val footerHtml = parseHeaderOrFooter(zip, "word/footer1.xml", styles, themeColors)
                    .ifBlank { parseHeaderOrFooter(zip, "word/footer2.xml", styles, themeColors) }

                val docEntry = zip.getEntry("word/document.xml")
                    ?: error("Invalid DOCX file: missing word/document.xml")

                var pageWidthTwips = 11906 // A4 default
                var pageHeightTwips = 16838
                var marginTopTwips = 1440
                var marginRightTwips = 1440
                var marginBottomTwips = 1440
                var marginLeftTwips = 1440

                val pages = mutableListOf<StringBuilder>()
                var currentPage = StringBuilder()
                pages.add(currentPage)

                var wordCount = 0
                var hasTables = false
                var hasImages = false

                fun newPage() {
                    if (currentPage.isNotEmpty()) {
                        currentPage = StringBuilder()
                        pages.add(currentPage)
                    }
                }

                zip.getInputStream(docEntry).use { ins ->
                    val parser = newXmlParser(ins)
                    var event = parser.eventType

                    // Table state
                    var inTable = false
                    var tblBordersCss = ""
                    val tblGridCols = mutableListOf<Int>()
                    var tableRows = mutableListOf<MutableList<TableCellData>>()
                    var currentRow: MutableList<TableCellData>? = null
                    var currentCell: TableCellData? = null
                    var inCellPr = false

                    // Paragraph state
                    var inParagraph = false
                    var pStyleId: String? = null
                    var pAlign: String? = null
                    var pSpaceBeforePt: Double? = null
                    var pSpaceAfterPt: Double? = null
                    var pLineHeight: String? = null
                    var pLeftIndentPt: Double? = null
                    var pRightIndentPt: Double? = null
                    var pFirstLinePt: Double? = null
                    var pShading: String? = null
                    var pBorderCss: String? = null
                    var pBidi = false
                    var pNumId: String? = null
                    var pNumLevel = 0
                    var pPageBreakBefore = false
                    var pHtml = StringBuilder()

                    // Run state
                    var inRun = false
                    var rStyleId: String? = null
                    var rFont: String? = null
                    var rSizePt: Double? = null
                    var rColor: String? = null
                    var rBold: Boolean? = null
                    var rItalic: Boolean? = null
                    var rUnderline = false
                    var rStrike = false
                    var rHighlight: String? = null
                    var rShading: String? = null
                    var rVertAlign: String? = null
                    var rRtl = false
                    var rText = StringBuilder()

                    // Hyperlink state
                    var activeHyperlinkUrl: String? = null

                    val listCounters = HashMap<String, Int>()

                    fun resetRunState() {
                        rStyleId = null
                        rFont = null
                        rSizePt = null
                        rColor = null
                        rBold = null
                        rItalic = null
                        rUnderline = false
                        rStrike = false
                        rHighlight = null
                        rShading = null
                        rVertAlign = null
                        rRtl = false
                        rText = StringBuilder()
                    }

                    fun resetParagraphState() {
                        pStyleId = null
                        pAlign = null
                        pSpaceBeforePt = null
                        pSpaceAfterPt = null
                        pLineHeight = null
                        pLeftIndentPt = null
                        pRightIndentPt = null
                        pFirstLinePt = null
                        pShading = null
                        pBorderCss = null
                        pBidi = false
                        pNumId = null
                        pNumLevel = 0
                        pPageBreakBefore = false
                        pHtml = StringBuilder()
                    }

                    fun flushRun() {
                        val content = rText.toString()
                        if (content.isEmpty()) return
                        wordCount += content.split(Regex("\\s+")).count { it.isNotBlank() }

                        val pDef = pStyleId?.let { styles[it] }
                        val rDef = rStyleId?.let { styles[it] }

                        val font = rFont ?: rDef?.fontFamily ?: pDef?.fontFamily
                        val sizePt = rSizePt ?: rDef?.fontSizePt ?: pDef?.fontSizePt
                        val color = rColor ?: rDef?.color ?: pDef?.color
                        val bold = rBold ?: rDef?.bold ?: pDef?.bold ?: false
                        val italic = rItalic ?: rDef?.italic ?: pDef?.italic ?: false
                        val underline = rUnderline || (rDef?.underline == true)
                        val strike = rStrike || (rDef?.strike == true)
                        val bg = rHighlight ?: rShading ?: rDef?.shading

                        val css = StringBuilder()
                        if (!font.isNullOrBlank()) css.append("font-family:'${escapeAttr(font)}',sans-serif;")
                        if (sizePt != null && sizePt > 0) css.append("font-size:${fmt(sizePt)}pt;")
                        if (!color.isNullOrBlank()) css.append("color:$color;")
                        if (bold) css.append("font-weight:700;")
                        if (italic) css.append("font-style:italic;")
                        val deco = buildList {
                            if (underline) add("underline")
                            if (strike) add("line-through")
                        }
                        if (deco.isNotEmpty()) css.append("text-decoration:${deco.joinToString(" ")};")
                        if (!bg.isNullOrBlank()) css.append("background-color:$bg;padding:0 1px;border-radius:2px;")
                        if (rRtl) css.append("direction:rtl;unicode-bidi:embed;")

                        var inner = escapeHtml(content)
                        when (rVertAlign) {
                            "superscript" -> inner = "<sup>$inner</sup>"
                            "subscript" -> inner = "<sub>$inner</sub>"
                        }
                        val styled = if (css.isNotEmpty()) "<span style=\"$css\">$inner</span>" else inner
                        if (activeHyperlinkUrl != null) {
                            pHtml.append("<a class=\"doc-link\" href=\"${escapeAttr(activeHyperlinkUrl!!)}\" title=\"${escapeAttr(activeHyperlinkUrl!!)}\">$styled</a>")
                        } else {
                            pHtml.append(styled)
                        }
                        rText = StringBuilder()
                    }

                    fun flushParagraph(): String {
                        val def = pStyleId?.let { styles[it] }
                        val css = StringBuilder()
                        val align = pAlign ?: def?.align
                        if (!align.isNullOrBlank()) css.append("text-align:$align;")
                        val sb = pSpaceBeforePt ?: def?.spaceBeforePt
                        val sa = pSpaceAfterPt ?: def?.spaceAfterPt
                        if (sb != null) css.append("margin-top:${fmt(sb)}pt;")
                        if (sa != null) css.append("margin-bottom:${fmt(sa)}pt;")
                        val lh = pLineHeight ?: def?.lineHeight
                        if (!lh.isNullOrBlank()) css.append("line-height:$lh;")
                        val li = pLeftIndentPt ?: def?.leftIndentPt
                        val ri = pRightIndentPt ?: def?.rightIndentPt
                        val fi = pFirstLinePt ?: def?.firstLinePt
                        if (li != null) css.append("margin-left:${fmt(li)}pt;")
                        if (ri != null) css.append("margin-right:${fmt(ri)}pt;")
                        if (fi != null) css.append("text-indent:${fmt(fi)}pt;")
                        if (!pShading.isNullOrBlank()) css.append("background-color:$pShading;padding:4pt 6pt;border-radius:2px;")
                        if (!pBorderCss.isNullOrBlank()) css.append(pBorderCss)
                        if (pBidi) css.append("direction:rtl;")

                        // Heading font/size fallback if not specified on runs
                        if (def?.fontFamily != null) css.append("font-family:'${escapeAttr(def.fontFamily)}',sans-serif;")
                        if (def?.fontSizePt != null) css.append("font-size:${fmt(def.fontSizePt)}pt;")
                        if (def?.color != null) css.append("color:${def.color};")
                        if (def?.bold == true) css.append("font-weight:700;")
                        if (def?.italic == true) css.append("font-style:italic;")

                        var prefix = ""
                        if (pNumId != null) {
                            val lvlKey = "$pNumId:$pNumLevel"
                            val fmtInfo = numbering[lvlKey]
                            val numLeft = (pNumLevel * 18) + 18
                            css.append("margin-left:${numLeft}pt;text-indent:-14pt;")
                            prefix = if (fmtInfo == null || fmtInfo.numFmt == "bullet") {
                                val bullet = when (pNumLevel % 3) {
                                    0 -> "•"
                                    1 -> "◦"
                                    else -> "▪"
                                }
                                "<span class=\"doc-marker\">$bullet</span> "
                            } else {
                                val next = (listCounters[lvlKey] ?: (fmtInfo.start - 1)) + 1
                                listCounters[lvlKey] = next
                                val formatted = formatListNumber(next, fmtInfo.numFmt, fmtInfo.lvlText)
                                "<span class=\"doc-marker\">${escapeHtml(formatted)}</span> "
                            }
                        }

                        val bodyContent = if (pHtml.isEmpty()) "&nbsp;" else pHtml.toString()
                        val tag = when {
                            pStyleId?.equals("Heading1", true) == true || pStyleId?.equals("Title", true) == true -> "h1"
                            pStyleId?.equals("Heading2", true) == true -> "h2"
                            pStyleId?.equals("Heading3", true) == true -> "h3"
                            else -> "p"
                        }
                        return "<$tag class=\"doc-p\" style=\"$css\">$prefix$bodyContent</$tag>"
                    }

                    fun flushTable(): String {
                        if (tableRows.isEmpty()) return ""
                        hasTables = true
                        val totalGrid = tblGridCols.sum().takeIf { it > 0 } ?: 0
                        val sb = StringBuilder()
                        sb.append("<table class=\"doc-table\" style=\"$tblBordersCss\">")
                        if (totalGrid > 0) {
                            sb.append("<colgroup>")
                            tblGridCols.forEach { w ->
                                val pct = (w * 100.0) / totalGrid
                                sb.append("<col style=\"width:${fmt(pct)}%\"/>")
                            }
                            sb.append("</colgroup>")
                        }
                        // Compute vMerge rowspans
                        val colCount = tableRows.maxOfOrNull { row -> row.sumOf { it.gridSpan } } ?: 0
                        val rowCount = tableRows.size
                        for (r in 0 until rowCount) {
                            val row = tableRows[r]
                            sb.append("<tr>")
                            var visualCol = 0
                            for (cell in row) {
                                if (cell.vMerge == "continue") {
                                    visualCol += cell.gridSpan
                                    continue
                                }
                                var rowspan = 1
                                if (cell.vMerge == "restart") {
                                    var rr = r + 1
                                    while (rr < rowCount) {
                                        val match = findCellAtVisualCol(tableRows[rr], visualCol)
                                        if (match != null && match.vMerge == "continue") {
                                            rowspan++
                                            rr++
                                        } else break
                                    }
                                }
                                val cellCss = StringBuilder()
                                if (!cell.shading.isNullOrBlank()) cellCss.append("background-color:${cell.shading};")
                                if (!cell.bordersCss.isNullOrBlank()) cellCss.append(cell.bordersCss)
                                if (!cell.vAlign.isNullOrBlank()) cellCss.append("vertical-align:${cell.vAlign};")
                                sb.append("<td")
                                if (cell.gridSpan > 1) sb.append(" colspan=\"${cell.gridSpan}\"")
                                if (rowspan > 1) sb.append(" rowspan=\"$rowspan\"")
                                if (cellCss.isNotEmpty()) sb.append(" style=\"$cellCss\"")
                                sb.append(">")
                                sb.append(cell.html.ifEmpty { "&nbsp;" })
                                sb.append("</td>")
                                visualCol += cell.gridSpan
                            }
                            sb.append("</tr>")
                        }
                        sb.append("</table>")
                        return sb.toString()
                    }

                    while (event != XmlPullParser.END_DOCUMENT) {
                        val tag = localName(parser.name)
                        when (event) {
                            XmlPullParser.START_TAG -> {
                                when (tag) {
                                    "tbl" -> {
                                        inTable = true
                                        tblBordersCss = ""
                                        tblGridCols.clear()
                                        tableRows = mutableListOf()
                                    }
                                    "tblBorders" -> if (inTable && currentCell == null) {
                                        tblBordersCss = parseBordersBlock(parser, "tblBorders", themeColors)
                                    }
                                    "gridCol" -> if (inTable) {
                                        attr(parser, "w")?.toIntOrNull()?.let { tblGridCols.add(it) }
                                    }
                                    "tr" -> if (inTable) {
                                        currentRow = mutableListOf()
                                    }
                                    "tc" -> if (inTable && currentRow != null) {
                                        currentCell = TableCellData()
                                    }
                                    "tcPr" -> if (currentCell != null) inCellPr = true
                                    "gridSpan" -> if (inCellPr && currentCell != null) {
                                        currentCell.gridSpan = attr(parser, "val")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                                    }
                                    "vMerge" -> if (inCellPr && currentCell != null) {
                                        val v = attr(parser, "val")
                                        currentCell.vMerge = if (v == "restart") "restart" else "continue"
                                    }
                                    "vAlign" -> if (inCellPr && currentCell != null) {
                                        currentCell.vAlign = when (attr(parser, "val")) {
                                            "center" -> "middle"
                                            "bottom" -> "bottom"
                                            else -> "top"
                                        }
                                    }
                                    "tcBorders" -> if (inCellPr && currentCell != null) {
                                        currentCell.bordersCss = parseBordersBlock(parser, "tcBorders", themeColors)
                                    }
                                    "p" -> {
                                        inParagraph = true
                                        resetParagraphState()
                                    }
                                    "pStyle" -> if (inParagraph) pStyleId = attr(parser, "val")
                                    "jc" -> if (inParagraph) {
                                        pAlign = when (attr(parser, "val")) {
                                            "center" -> "center"
                                            "right", "end" -> "right"
                                            "both", "distribute" -> "justify"
                                            else -> "left"
                                        }
                                    }
                                    "spacing" -> if (inParagraph && !inRun) {
                                        attr(parser, "before")?.toDoubleOrNull()?.let { pSpaceBeforePt = it / 20.0 }
                                        attr(parser, "after")?.toDoubleOrNull()?.let { pSpaceAfterPt = it / 20.0 }
                                        val line = attr(parser, "line")?.toDoubleOrNull()
                                        val lineRule = attr(parser, "lineRule") ?: "auto"
                                        if (line != null && line > 0) {
                                            pLineHeight = if (lineRule == "exact" || lineRule == "atLeast") {
                                                "${fmt(line / 20.0)}pt"
                                            } else {
                                                fmt((line / 240.0).coerceIn(0.9, 3.0))
                                            }
                                        }
                                    }
                                    "ind" -> if (inParagraph && !inRun) {
                                        (attr(parser, "left") ?: attr(parser, "start"))?.toDoubleOrNull()?.let {
                                            pLeftIndentPt = it / 20.0
                                        }
                                        (attr(parser, "right") ?: attr(parser, "end"))?.toDoubleOrNull()?.let {
                                            pRightIndentPt = it / 20.0
                                        }
                                        attr(parser, "firstLine")?.toDoubleOrNull()?.let { pFirstLinePt = it / 20.0 }
                                        attr(parser, "hanging")?.toDoubleOrNull()?.let { pFirstLinePt = -(it / 20.0) }
                                    }
                                    "bidi" -> if (inParagraph) {
                                        val v = attr(parser, "val")
                                        pBidi = v == null || v != "0" && v != "false"
                                    }
                                    "pageBreakBefore" -> if (inParagraph && !inTable) {
                                        val v = attr(parser, "val")
                                        if (v == null || v != "0" && v != "false") pPageBreakBefore = true
                                    }
                                    "numId" -> if (inParagraph) pNumId = attr(parser, "val")?.takeIf { it != "0" }
                                    "ilvl" -> if (inParagraph) pNumLevel = attr(parser, "val")?.toIntOrNull() ?: 0
                                    "pBdr" -> if (inParagraph && !inRun) {
                                        pBorderCss = parseBordersBlock(parser, "pBdr", themeColors)
                                    }
                                    "shd" -> {
                                        val fill = resolveShading(attr(parser, "fill"), attr(parser, "themeFill"), themeColors)
                                        if (fill != null) {
                                            when {
                                                inRun -> rShading = fill
                                                inCellPr && currentCell != null -> currentCell.shading = fill
                                                inParagraph -> pShading = fill
                                            }
                                        }
                                    }
                                    "hyperlink" -> if (inParagraph) {
                                        val rid = attr(parser, "id")
                                        activeHyperlinkUrl = rid?.let { rels[it] }
                                    }
                                    "r" -> if (inParagraph) {
                                        inRun = true
                                        resetRunState()
                                    }
                                    "rStyle" -> if (inRun) rStyleId = attr(parser, "val")
                                    "rFonts" -> if (inRun) {
                                        rFont = attr(parser, "ascii") ?: attr(parser, "hAnsi") ?: attr(parser, "cs")
                                    }
                                    "sz" -> if (inRun) {
                                        attr(parser, "val")?.toDoubleOrNull()?.let { rSizePt = it / 2.0 }
                                    }
                                    "color" -> if (inRun) {
                                        rColor = resolveColor(attr(parser, "val"), attr(parser, "themeColor"), themeColors)
                                    }
                                    "b" -> if (inRun) {
                                        val v = attr(parser, "val")
                                        rBold = v == null || (v != "0" && v != "false")
                                    }
                                    "i" -> if (inRun) {
                                        val v = attr(parser, "val")
                                        rItalic = v == null || (v != "0" && v != "false")
                                    }
                                    "u" -> if (inRun) {
                                        val v = attr(parser, "val")
                                        rUnderline = v != "none" && v != "0"
                                    }
                                    "strike", "dstrike" -> if (inRun) {
                                        val v = attr(parser, "val")
                                        rStrike = v == null || (v != "0" && v != "false")
                                    }
                                    "highlight" -> if (inRun) {
                                        rHighlight = mapHighlightColor(attr(parser, "val"))
                                    }
                                    "vertAlign" -> if (inRun) {
                                        rVertAlign = attr(parser, "val")
                                    }
                                    "rtl" -> if (inRun) {
                                        val v = attr(parser, "val")
                                        rRtl = v == null || (v != "0" && v != "false")
                                    }
                                    "t" -> if (inRun) {
                                        rText.append(parser.nextText())
                                        // nextText() already advanced to END_TAG of "t"
                                    }
                                    "tab" -> if (inRun) {
                                        rText.append("    ")
                                    }
                                    "br" -> if (inRun) {
                                        val brType = attr(parser, "type")
                                        if (brType == "page" && !inTable) {
                                            flushRun()
                                            if (pHtml.isNotEmpty()) {
                                                currentPage.append(flushParagraph())
                                                pHtml = StringBuilder()
                                            }
                                            newPage()
                                        } else {
                                            flushRun()
                                            pHtml.append("<br/>")
                                        }
                                    }
                                    "lastRenderedPageBreak" -> if (!inTable && currentPage.length > 80) {
                                        flushRun()
                                        if (pHtml.isNotEmpty()) {
                                            currentPage.append(flushParagraph())
                                            pHtml = StringBuilder()
                                        }
                                        newPage()
                                    }
                                    "blip" -> if (inParagraph) {
                                        val rid = attr(parser, "embed") ?: attr(parser, "link")
                                        val target = rid?.let { rels[it] }
                                        if (target != null && !target.startsWith("http", true)) {
                                            val dataUri = mediaCache.getOrPut(target) {
                                                loadEmbeddedImageDataUri(zip, target) ?: ""
                                            }
                                            if (dataUri.isNotEmpty()) {
                                                flushRun()
                                                pHtml.append("<img class=\"doc-img\" src=\"$dataUri\" alt=\"image\"/>")
                                                hasImages = true
                                            }
                                        }
                                    }
                                    "pgSz" -> {
                                        attr(parser, "w")?.toIntOrNull()?.let { pageWidthTwips = it }
                                        attr(parser, "h")?.toIntOrNull()?.let { pageHeightTwips = it }
                                    }
                                    "pgMar" -> {
                                        attr(parser, "top")?.toIntOrNull()?.let { marginTopTwips = it }
                                        attr(parser, "right")?.toIntOrNull()?.let { marginRightTwips = it }
                                        attr(parser, "bottom")?.toIntOrNull()?.let { marginBottomTwips = it }
                                        attr(parser, "left")?.toIntOrNull()?.let { marginLeftTwips = it }
                                    }
                                }
                            }
                            XmlPullParser.END_TAG -> {
                                when (tag) {
                                    "r" -> if (inRun) {
                                        flushRun()
                                        inRun = false
                                    }
                                    "hyperlink" -> activeHyperlinkUrl = null
                                    "p" -> if (inParagraph) {
                                        flushRun()
                                        if (pPageBreakBefore && !inTable) newPage()
                                        val htmlP = flushParagraph()
                                        if (currentCell != null) {
                                            currentCell.html.append(htmlP)
                                        } else {
                                            currentPage.append(htmlP)
                                        }
                                        inParagraph = false
                                    }
                                    "tcPr" -> inCellPr = false
                                    "tc" -> if (currentCell != null && currentRow != null) {
                                        currentRow.add(currentCell)
                                        currentCell = null
                                    }
                                    "tr" -> if (currentRow != null) {
                                        tableRows.add(currentRow)
                                        currentRow = null
                                    }
                                    "tbl" -> if (inTable) {
                                        currentPage.append(flushTable())
                                        inTable = false
                                        tableRows.clear()
                                    }
                                }
                            }
                        }
                        event = parser.next()
                    }
                }

                // Clean trailing empty page if multiple pages exist
                if (pages.size > 1 && pages.last().isEmpty()) {
                    pages.removeAt(pages.lastIndex)
                }

                val pageWidthMm = twipsToMm(pageWidthTwips).coerceIn(100.0, 450.0)
                val pageHeightMm = twipsToMm(pageHeightTwips).coerceIn(100.0, 600.0)
                val mTopMm = twipsToMm(marginTopTwips).coerceIn(6.0, 50.0)
                val mRightMm = twipsToMm(marginRightTwips).coerceIn(6.0, 50.0)
                val mBottomMm = twipsToMm(marginBottomTwips).coerceIn(6.0, 50.0)
                val mLeftMm = twipsToMm(marginLeftTwips).coerceIn(6.0, 50.0)

                val sizeLabel = detectPageSizeLabel(pageWidthMm, pageHeightMm)
                val finalHtml = buildFullHtml(
                    pages = pages,
                    pageWidthMm = pageWidthMm,
                    pageHeightMm = pageHeightMm,
                    marginTopMm = mTopMm,
                    marginRightMm = mRightMm,
                    marginBottomMm = mBottomMm,
                    marginLeftMm = mLeftMm,
                    headerHtml = headerHtml,
                    footerHtml = footerHtml
                )

                DocxHtmlDocument(
                    html = finalHtml,
                    pageCount = pages.size,
                    wordCount = wordCount,
                    pageSizeLabel = sizeLabel,
                    title = coreProps.first,
                    author = coreProps.second,
                    hasTables = hasTables,
                    hasImages = hasImages,
                    hasHeadersOrFooters = headerHtml.isNotBlank() || footerHtml.isNotBlank()
                )
            }
        }
    }

    private fun buildFullHtml(
        pages: List<StringBuilder>,
        pageWidthMm: Double,
        pageHeightMm: Double,
        marginTopMm: Double,
        marginRightMm: Double,
        marginBottomMm: Double,
        marginLeftMm: Double,
        headerHtml: String,
        footerHtml: String
    ): String {
        val sb = StringBuilder()
        val pageWidthPx = (pageWidthMm * 3.7795).roundToInt().coerceIn(480, 1200)
        val pageHeightPx = (pageHeightMm * 3.7795).roundToInt().coerceIn(640, 1600)
        val mTopPx = (marginTopMm * 3.7795).roundToInt()
        val mRightPx = (marginRightMm * 3.7795).roundToInt()
        val mBottomPx = (marginBottomMm * 3.7795).roundToInt()
        val mLeftPx = (marginLeftMm * 3.7795).roundToInt()

        sb.append(
            """
            <!DOCTYPE html>
            <html>
            <head>
            <meta charset="utf-8"/>
            <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=5.0, user-scalable=yes"/>
            <style>
              * { box-sizing: border-box; }
              html, body {
                margin: 0;
                padding: 0;
                background: #E5E7EB;
                color: #111827;
                font-family: 'Calibri', 'Arial', 'Roboto', sans-serif;
                font-size: 11pt;
                line-height: 1.35;
                -webkit-text-size-adjust: 100%;
              }
              #desk {
                padding: 16px 12px 32px 12px;
                display: flex;
                flex-direction: column;
                align-items: center;
                gap: 18px;
                transform-origin: top center;
              }
              .doc-page {
                width: ${pageWidthPx}px;
                min-height: ${pageHeightPx}px;
                background: #FFFFFF;
                color: #111827;
                padding: ${mTopPx}px ${mRightPx}px ${mBottomPx}px ${mLeftPx}px;
                box-shadow: 0 3px 14px rgba(15, 23, 42, 0.14), 0 1px 3px rgba(15, 23, 42, 0.08);
                border-radius: 2px;
                position: relative;
                display: flex;
                flex-direction: column;
                overflow-wrap: break-word;
                word-break: break-word;
              }
              .doc-header {
                font-size: 9pt;
                color: #6B7280;
                border-bottom: 0.5pt solid #E5E7EB;
                padding-bottom: 6pt;
                margin-bottom: 12pt;
              }
              .doc-body {
                flex: 1 1 auto;
              }
              .doc-footer {
                font-size: 9pt;
                color: #6B7280;
                border-top: 0.5pt solid #E5E7EB;
                padding-top: 6pt;
                margin-top: 14pt;
                display: flex;
                justify-content: space-between;
                align-items: center;
              }
              .doc-p { margin: 0 0 6pt 0; }
              h1.doc-p { font-size: 18pt; font-weight: 700; margin: 10pt 0 6pt 0; color: #1E3A8A; }
              h2.doc-p { font-size: 14pt; font-weight: 700; margin: 8pt 0 4pt 0; color: #1F2937; }
              h3.doc-p { font-size: 12pt; font-weight: 700; margin: 6pt 0 3pt 0; color: #374151; }
              .doc-marker { font-weight: 600; display: inline-block; min-width: 10pt; }
              .doc-table {
                width: 100%;
                border-collapse: collapse;
                margin: 8pt 0 10pt 0;
                table-layout: fixed;
              }
              .doc-table td {
                border: 0.5pt solid #9CA3AF;
                padding: 4pt 6pt;
                vertical-align: top;
                overflow-wrap: break-word;
              }
              .doc-table td .doc-p:last-child { margin-bottom: 0; }
              .doc-img {
                max-width: 100%;
                height: auto;
                display: inline-block;
                margin: 4pt 0;
              }
              a.doc-link {
                color: #2563EB;
                text-decoration: underline;
                pointer-events: none;
              }
              @media print {
                html, body { background: #FFFFFF; }
                #desk { padding: 0; gap: 0; }
                .doc-page {
                  box-shadow: none;
                  border-radius: 0;
                  page-break-after: always;
                  width: 100%;
                  min-height: auto;
                }
              }
            </style>
            </head>
            <body>
            <div id="desk">
            """.trimIndent()
        )

        val total = pages.size
        pages.forEachIndexed { idx, content ->
            sb.append("<section class=\"doc-page\" data-page=\"${idx + 1}\">")
            if (headerHtml.isNotBlank()) {
                sb.append("<div class=\"doc-header\">$headerHtml</div>")
            }
            sb.append("<div class=\"doc-body\">")
            sb.append(content)
            sb.append("</div>")
            sb.append("<div class=\"doc-footer\"><span>$footerHtml</span><span>Page ${idx + 1} of $total</span></div>")
            sb.append("</section>")
        }

        sb.append(
            """
            </div>
            <script>
              window.__docPageWidth = $pageWidthPx;
              window.__docPageHeight = $pageHeightPx;
              window.__docTotalPages = $total;
              function setZoom(scale) {
                var desk = document.getElementById('desk');
                desk.style.zoom = scale;
              }
              function fitWidth() {
                var vw = window.innerWidth || document.documentElement.clientWidth || 360;
                var target = Math.max(0.35, Math.min(2.0, (vw - 20) / window.__docPageWidth));
                setZoom(target);
                return target;
              }
              function fitPage() {
                var vw = window.innerWidth || document.documentElement.clientWidth || 360;
                var vh = window.innerHeight || document.documentElement.clientHeight || 640;
                var sx = (vw - 20) / window.__docPageWidth;
                var sy = (vh - 28) / window.__docPageHeight;
                var target = Math.max(0.3, Math.min(2.0, Math.min(sx, sy)));
                setZoom(target);
                return target;
              }
              function scrollToPage(pageNum) {
                var el = document.querySelector('.doc-page[data-page="' + pageNum + '"]');
                if (el) el.scrollIntoView({ behavior: 'smooth', block: 'start' });
              }
              window.addEventListener('load', function() { fitWidth(); });
            </script>
            </body>
            </html>
            """.trimIndent()
        )
        return sb.toString()
    }

    // --- Helper Data Structures & Parsers ---

    private data class StyleDef(
        val fontFamily: String? = null,
        val fontSizePt: Double? = null,
        val color: String? = null,
        val bold: Boolean? = null,
        val italic: Boolean? = null,
        val underline: Boolean = false,
        val strike: Boolean = false,
        val shading: String? = null,
        val align: String? = null,
        val spaceBeforePt: Double? = null,
        val spaceAfterPt: Double? = null,
        val lineHeight: String? = null,
        val leftIndentPt: Double? = null,
        val rightIndentPt: Double? = null,
        val firstLinePt: Double? = null
    )

    private data class NumberingLevel(
        val numFmt: String,
        val lvlText: String,
        val start: Int
    )

    private class TableCellData(
        var gridSpan: Int = 1,
        var vMerge: String? = null,
        var shading: String? = null,
        var bordersCss: String = "",
        var vAlign: String? = null,
        val html: StringBuilder = StringBuilder()
    )

    private fun findCellAtVisualCol(row: List<TableCellData>, targetCol: Int): TableCellData? {
        var col = 0
        for (c in row) {
            if (targetCol in col until (col + c.gridSpan)) return c
            col += c.gridSpan
        }
        return null
    }

    private fun parseThemeColors(zip: ZipFile): Map<String, String> {
        val entry = zip.getEntry("word/theme/theme1.xml") ?: return emptyMap()
        val colors = HashMap<String, String>()
        runCatching {
            zip.getInputStream(entry).use { ins ->
                val parser = newXmlParser(ins)
                var currentKey: String? = null
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    val tag = localName(parser.name)
                    when (event) {
                        XmlPullParser.START_TAG -> {
                            if (tag in setOf("dk1", "lt1", "dk2", "lt2", "accent1", "accent2", "accent3", "accent4", "accent5", "accent6", "hlink", "folHlink")) {
                                currentKey = tag
                            } else if (currentKey != null && tag == "srgbClr") {
                                attr(parser, "val")?.let { colors[currentKey!!] = "#$it" }
                            } else if (currentKey != null && tag == "sysClr") {
                                attr(parser, "lastClr")?.let { colors[currentKey!!] = "#$it" }
                            }
                        }
                        XmlPullParser.END_TAG -> if (tag == currentKey) currentKey = null
                    }
                    event = parser.next()
                }
            }
        }
        return colors
    }

    private fun parseStyles(zip: ZipFile, themeColors: Map<String, String>): Map<String, StyleDef> {
        val entry = zip.getEntry("word/styles.xml") ?: return emptyMap()
        val map = HashMap<String, StyleDef>()
        runCatching {
            zip.getInputStream(entry).use { ins ->
                val parser = newXmlParser(ins)
                var styleId: String? = null
                var font: String? = null
                var sizePt: Double? = null
                var color: String? = null
                var bold: Boolean? = null
                var italic: Boolean? = null
                var underline = false
                var strike = false
                var shading: String? = null
                var align: String? = null
                var sb: Double? = null
                var sa: Double? = null
                var lh: String? = null
                var li: Double? = null
                var ri: Double? = null
                var fi: Double? = null

                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    val tag = localName(parser.name)
                    when (event) {
                        XmlPullParser.START_TAG -> when (tag) {
                            "style" -> {
                                styleId = attr(parser, "styleId")
                                font = null; sizePt = null; color = null
                                bold = null; italic = null; underline = false; strike = false
                                shading = null; align = null; sb = null; sa = null; lh = null
                                li = null; ri = null; fi = null
                            }
                            "rFonts" -> if (styleId != null) {
                                font = attr(parser, "ascii") ?: attr(parser, "hAnsi") ?: font
                            }
                            "sz" -> if (styleId != null) {
                                attr(parser, "val")?.toDoubleOrNull()?.let { sizePt = it / 2.0 }
                            }
                            "color" -> if (styleId != null) {
                                color = resolveColor(attr(parser, "val"), attr(parser, "themeColor"), themeColors) ?: color
                            }
                            "b" -> if (styleId != null) {
                                val v = attr(parser, "val"); bold = v == null || (v != "0" && v != "false")
                            }
                            "i" -> if (styleId != null) {
                                val v = attr(parser, "val"); italic = v == null || (v != "0" && v != "false")
                            }
                            "u" -> if (styleId != null) underline = attr(parser, "val") != "none"
                            "strike" -> if (styleId != null) {
                                val v = attr(parser, "val"); strike = v == null || (v != "0" && v != "false")
                            }
                            "shd" -> if (styleId != null) {
                                shading = resolveShading(attr(parser, "fill"), attr(parser, "themeFill"), themeColors) ?: shading
                            }
                            "jc" -> if (styleId != null) {
                                align = when (attr(parser, "val")) {
                                    "center" -> "center"
                                    "right", "end" -> "right"
                                    "both" -> "justify"
                                    else -> "left"
                                }
                            }
                            "spacing" -> if (styleId != null) {
                                attr(parser, "before")?.toDoubleOrNull()?.let { sb = it / 20.0 }
                                attr(parser, "after")?.toDoubleOrNull()?.let { sa = it / 20.0 }
                                attr(parser, "line")?.toDoubleOrNull()?.let { line ->
                                    if (line > 0) lh = fmt((line / 240.0).coerceIn(0.9, 3.0))
                                }
                            }
                            "ind" -> if (styleId != null) {
                                attr(parser, "left")?.toDoubleOrNull()?.let { li = it / 20.0 }
                                attr(parser, "right")?.toDoubleOrNull()?.let { ri = it / 20.0 }
                                attr(parser, "firstLine")?.toDoubleOrNull()?.let { fi = it / 20.0 }
                            }
                        }
                        XmlPullParser.END_TAG -> if (tag == "style" && styleId != null) {
                            map[styleId] = StyleDef(
                                fontFamily = font, fontSizePt = sizePt, color = color,
                                bold = bold, italic = italic, underline = underline, strike = strike,
                                shading = shading, align = align, spaceBeforePt = sb, spaceAfterPt = sa,
                                lineHeight = lh, leftIndentPt = li, rightIndentPt = ri, firstLinePt = fi
                            )
                            styleId = null
                        }
                    }
                    event = parser.next()
                }
            }
        }
        return map
    }

    private fun parseNumbering(zip: ZipFile): Map<String, NumberingLevel> {
        val entry = zip.getEntry("word/numbering.xml") ?: return emptyMap()
        val abstractMap = HashMap<String, HashMap<Int, NumberingLevel>>()
        val numToAbstract = HashMap<String, String>()
        runCatching {
            zip.getInputStream(entry).use { ins ->
                val parser = newXmlParser(ins)
                var curAbsId: String? = null
                var curNumId: String? = null
                var curLvl = 0
                var curFmt = "bullet"
                var curTxt = "•"
                var curStart = 1
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    val tag = localName(parser.name)
                    when (event) {
                        XmlPullParser.START_TAG -> when (tag) {
                            "abstractNum" -> curAbsId = attr(parser, "abstractNumId")
                            "lvl" -> if (curAbsId != null) {
                                curLvl = attr(parser, "ilvl")?.toIntOrNull() ?: 0
                                curFmt = "bullet"; curTxt = "•"; curStart = 1
                            }
                            "numFmt" -> if (curAbsId != null) curFmt = attr(parser, "val") ?: "bullet"
                            "lvlText" -> if (curAbsId != null) curTxt = attr(parser, "val") ?: "•"
                            "start" -> if (curAbsId != null) curStart = attr(parser, "val")?.toIntOrNull() ?: 1
                            "num" -> curNumId = attr(parser, "numId")
                            "abstractNumId" -> if (curNumId != null) {
                                attr(parser, "val")?.let { numToAbstract[curNumId!!] = it }
                            }
                        }
                        XmlPullParser.END_TAG -> when (tag) {
                            "lvl" -> if (curAbsId != null) {
                                abstractMap.getOrPut(curAbsId!!) { HashMap() }[curLvl] =
                                    NumberingLevel(curFmt, curTxt, curStart)
                            }
                            "abstractNum" -> curAbsId = null
                            "num" -> curNumId = null
                        }
                    }
                    event = parser.next()
                }
            }
        }
        val out = HashMap<String, NumberingLevel>()
        numToAbstract.forEach { (numId, absId) ->
            abstractMap[absId]?.forEach { (lvl, def) ->
                out["$numId:$lvl"] = def
            }
        }
        return out
    }

    private fun parseRelationships(zip: ZipFile, relPath: String): Map<String, String> {
        val entry = zip.getEntry(relPath) ?: return emptyMap()
        val rels = HashMap<String, String>()
        runCatching {
            zip.getInputStream(entry).use { ins ->
                val parser = newXmlParser(ins)
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG && localName(parser.name) == "Relationship") {
                        val id = attr(parser, "Id")
                        val target = attr(parser, "Target")
                        if (id != null && target != null) rels[id] = target
                    }
                    event = parser.next()
                }
            }
        }
        return rels
    }

    private fun parseCoreProps(zip: ZipFile): Pair<String?, String?> {
        val entry = zip.getEntry("docProps/core.xml") ?: return null to null
        var title: String? = null
        var author: String? = null
        runCatching {
            zip.getInputStream(entry).use { ins ->
                val parser = newXmlParser(ins)
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG) {
                        when (localName(parser.name)) {
                            "title" -> title = parser.nextText().trim().takeIf { it.isNotEmpty() }
                            "creator" -> author = parser.nextText().trim().takeIf { it.isNotEmpty() }
                        }
                    }
                    event = parser.next()
                }
            }
        }
        return title to author
    }

    private fun parseHeaderOrFooter(
        zip: ZipFile,
        entryName: String,
        styles: Map<String, StyleDef>,
        themeColors: Map<String, String>
    ): String {
        val entry = zip.getEntry(entryName) ?: return ""
        val sb = StringBuilder()
        runCatching {
            zip.getInputStream(entry).use { ins ->
                val parser = newXmlParser(ins)
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG && localName(parser.name) == "t") {
                        val t = parser.nextText()
                        if (t.isNotBlank()) {
                            if (sb.isNotEmpty()) sb.append(" ")
                            sb.append(escapeHtml(t))
                        }
                    }
                    event = parser.next()
                }
            }
        }
        return sb.toString().trim()
    }

    private fun parseBordersBlock(
        parser: XmlPullParser,
        endTag: String,
        themeColors: Map<String, String>
    ): String {
        val css = StringBuilder()
        var event = parser.next()
        while (event != XmlPullParser.END_DOCUMENT) {
            val t = localName(parser.name)
            if (event == XmlPullParser.END_TAG && t == endTag) break
            if (event == XmlPullParser.START_TAG && t in setOf("top", "bottom", "left", "right", "insideH", "insideV")) {
                val side = when (t) {
                    "top" -> "border-top"
                    "bottom" -> "border-bottom"
                    "left" -> "border-left"
                    "right" -> "border-right"
                    else -> null
                }
                if (side != null) {
                    val v = attr(parser, "val") ?: "single"
                    if (v == "none" || v == "nil") {
                        css.append("$side:none;")
                    } else {
                        val szEighths = attr(parser, "sz")?.toDoubleOrNull() ?: 4.0
                        val widthPt = (szEighths / 8.0).coerceIn(0.5, 4.0)
                        val color = resolveColor(attr(parser, "color"), attr(parser, "themeColor"), themeColors) ?: "#9CA3AF"
                        val style = when {
                            v.contains("dash", true) -> "dashed"
                            v.contains("dot", true) -> "dotted"
                            v.contains("double", true) -> "double"
                            else -> "solid"
                        }
                        css.append("$side:${fmt(widthPt)}pt $style $color;")
                    }
                }
            }
            event = parser.next()
        }
        return css.toString()
    }

    private fun loadEmbeddedImageDataUri(zip: ZipFile, relTarget: String): String? {
        val normalized = relTarget.removePrefix("/").let {
            if (it.startsWith("word/")) it else "word/$it"
        }
        val entry = zip.getEntry(normalized) ?: return null
        if (entry.size > MAX_IMAGE_BYTES) return null
        val bytes = zip.getInputStream(entry).use { it.readBytes() }
        if (bytes.isEmpty() || bytes.size > MAX_IMAGE_BYTES) return null
        val ext = normalized.substringAfterLast('.', "").lowercase()
        val mime = when (ext) {
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "bmp" -> "image/bmp"
            "svg" -> "image/svg+xml"
            else -> return null
        }
        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        return "data:$mime;base64,$b64"
    }

    private fun resolveColor(hex: String?, themeKey: String?, themeColors: Map<String, String>): String? {
        if (!hex.isNullOrBlank() && !hex.equals("auto", true) && hex.length == 6 && hex.all { it.isLetterOrDigit() }) {
            return "#$hex"
        }
        if (!themeKey.isNullOrBlank()) {
            val mapped = when (themeKey) {
                "text1" -> "dk1"
                "background1" -> "lt1"
                "text2" -> "dk2"
                "background2" -> "lt2"
                else -> themeKey
            }
            return themeColors[mapped]
        }
        return null
    }

    private fun resolveShading(fill: String?, themeFill: String?, themeColors: Map<String, String>): String? {
        if (fill.equals("auto", true) || fill.equals("FFFFFF", true)) return null
        return resolveColor(fill, themeFill, themeColors)
    }

    private fun mapHighlightColor(name: String?): String? = when (name?.lowercase()) {
        "yellow" -> "#FEF08A"
        "green" -> "#BBF7D0"
        "cyan" -> "#A5F3FC"
        "magenta" -> "#FBCFE8"
        "blue" -> "#BFDBFE"
        "red" -> "#FECACA"
        "darkblue" -> "#93C5FD"
        "darkcyan" -> "#67E8F9"
        "darkgreen" -> "#86EFAC"
        "darkmagenta" -> "#F0ABFC"
        "darkred" -> "#FCA5A5"
        "darkyellow" -> "#FDE047"
        "darkgray", "lightgray" -> "#E5E7EB"
        "black" -> "#1F2937"
        else -> null
    }

    private fun formatListNumber(num: Int, fmt: String, lvlText: String): String {
        val token = when (fmt) {
            "lowerLetter" -> ('a' + ((num - 1) % 26)).toString()
            "upperLetter" -> ('A' + ((num - 1) % 26)).toString()
            "lowerRoman" -> toRoman(num).lowercase()
            "upperRoman" -> toRoman(num)
            else -> num.toString()
        }
        return if (lvlText.contains("%1")) lvlText.replace("%1", token) else "$token."
    }

    private fun toRoman(n: Int): String {
        val pairs = listOf(
            1000 to "M", 900 to "CM", 500 to "D", 400 to "CD",
            100 to "C", 90 to "XC", 50 to "L", 40 to "XL",
            10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I"
        )
        var rem = n.coerceIn(1, 3999)
        val sb = StringBuilder()
        for ((v, s) in pairs) {
            while (rem >= v) { sb.append(s); rem -= v }
        }
        return sb.toString()
    }

    private fun detectPageSizeLabel(widthMm: Double, heightMm: Double): String {
        val w = widthMm.roundToInt()
        val h = heightMm.roundToInt()
        return when {
            w in 205..215 && h in 292..302 -> "A4 (${w}×${h} mm)"
            w in 211..221 && h in 274..284 -> "US Letter (${w}×${h} mm)"
            w in 292..302 && h in 205..215 -> "A4 Landscape (${w}×${h} mm)"
            else -> "${w}×${h} mm"
        }
    }

    private fun twipsToMm(twips: Int): Double = (twips / 1440.0) * 25.4
    private fun fmt(v: Double): String = String.format(java.util.Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')

    private fun escapeHtml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")

    private fun escapeAttr(s: String): String = escapeHtml(s).replace("\"", "&quot;").replace("'", "&#39;")

    private fun newXmlParser(ins: InputStream): XmlPullParser {
        val factory = XmlPullParserFactory.newInstance()
        factory.isNamespaceAware = true
        return factory.newPullParser().apply { setInput(ins, "UTF-8") }
    }

    private fun localName(raw: String?): String = raw?.substringAfter(':') ?: ""

    private fun attr(parser: XmlPullParser, local: String): String? {
        for (i in 0 until parser.attributeCount) {
            val n = parser.getAttributeName(i)
            if (n == local || n.substringAfter(':') == local) return parser.getAttributeValue(i)
        }
        return null
    }
}
