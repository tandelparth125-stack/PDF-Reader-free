package com.example.converter

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipFile
import kotlin.math.max

/**
 * Pure on-device Word (.docx) → PDF converter.
 * Parses OOXML paragraphs, headings, bold/italic styling, font sizes, lists, page breaks,
 * and tables via Android's built-in XmlPullParser and renders crisp searchable A4 PDF pages.
 */
class DocxToPdfConverter(private val context: Context) {

    private sealed interface DocBlock {
        data class Paragraph(
            val text: String,
            val fontSizePt: Float,
            val isBold: Boolean,
            val isItalic: Boolean,
            val isHeading: Boolean,
            val isBullet: Boolean,
            val align: String,
            val pageBreakBefore: Boolean
        ) : DocBlock

        data class Table(
            val rows: List<List<String>>
        ) : DocBlock
    }

    suspend fun convert(
        sourceUri: Uri,
        outputDir: File,
        onProgress: (fraction: Float, status: String) -> Unit
    ): ConversionResult = withContext(Dispatchers.IO) {
        val rawName = ConverterIoUtils.queryDisplayName(context, sourceUri, "Document.docx")
        if (rawName.endsWith(".doc", ignoreCase = true) && !rawName.endsWith(".docx", ignoreCase = true)) {
            throw IllegalArgumentException("LEGACY_DOC")
        }

        val baseName = ConverterIoUtils.sanitizeBaseName(rawName, "Document")
        val tempDocx = ConverterIoUtils.copyUriToTempFile(context, sourceUri, "docx")
        if (!ConverterIoUtils.isZipSignature(tempDocx)) {
            tempDocx.delete()
            throw IllegalArgumentException("LEGACY_DOC")
        }

        val outFile = ConverterIoUtils.uniqueOutputFile(outputDir, "${baseName}_pdf", "pdf")

        try {
            onProgress(0.15f, "Reading Word document…")
            val blocks = parseDocx(tempDocx)
            if (blocks.isEmpty()) {
                throw IllegalStateException("This Word document appears to be empty.")
            }

            onProgress(0.45f, "Rendering PDF pages…")
            val pdfDoc = PdfDocument()
            var pageCount = 0
            try {
                pageCount = renderBlocksToPdf(pdfDoc, blocks, baseName) { done, total ->
                    onProgress(
                        0.45f + 0.45f * (done.toFloat() / total.coerceAtLeast(1)),
                        "Formatting block $done of $total…"
                    )
                }

                onProgress(0.92f, "Saving PDF…")
                FileOutputStream(outFile).use { out ->
                    pdfDoc.writeTo(out)
                }
            } finally {
                pdfDoc.close()
            }

            onProgress(1f, "Done")
            ConversionResult(
                outputFile = outFile,
                mimeType = ConversionTool.WORD_TO_PDF.outputMimeType,
                summary = "$pageCount ${if (pageCount == 1) "page" else "pages"} created"
            )
        } finally {
            runCatching { tempDocx.delete() }
        }
    }

    private fun parseDocx(file: File): List<DocBlock> {
        val blocks = ArrayList<DocBlock>()
        ZipFile(file).use { zip ->
            val docEntry = zip.getEntry("word/document.xml")
                ?: throw IllegalStateException("Invalid .docx file: missing document.xml")

            zip.getInputStream(docEntry).use { input ->
                val parser = Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(input, "UTF-8")

                var inTable = false
                var inRow = false
                var inCell = false
                var inParagraph = false
                var inRun = false
                var inRunProps = false
                var inParaProps = false
                var inText = false

                val currentTableRows = ArrayList<List<String>>()
                val currentRow = ArrayList<String>()
                val currentCellText = StringBuilder()

                val paraText = StringBuilder()
                var paraSizePt = 11f
                var paraBold = false
                var paraItalic = false
                var paraHeading = false
                var paraBullet = false
                var paraAlign = "left"
                var paraPageBreak = false

                var runBold = false
                var runItalic = false
                var runSizePt: Float? = null

                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    val tag = parser.name?.substringAfter(':') ?: ""
                    when (event) {
                        XmlPullParser.START_TAG -> {
                            when (tag) {
                                "tbl" -> {
                                    inTable = true
                                    currentTableRows.clear()
                                }
                                "tr" -> if (inTable) {
                                    inRow = true
                                    currentRow.clear()
                                }
                                "tc" -> if (inRow) {
                                    inCell = true
                                    currentCellText.clear()
                                }
                                "p" -> {
                                    inParagraph = true
                                    paraText.clear()
                                    paraSizePt = 11f
                                    paraBold = false
                                    paraItalic = false
                                    paraHeading = false
                                    paraBullet = false
                                    paraAlign = "left"
                                    paraPageBreak = false
                                }
                                "pPr" -> if (inParagraph) inParaProps = true
                                "pStyle" -> if (inParaProps) {
                                    val styleVal = attrVal(parser, "val").lowercase()
                                    when {
                                        styleVal.contains("title") -> {
                                            paraHeading = true
                                            paraBold = true
                                            paraSizePt = 20f
                                        }
                                        styleVal.contains("heading1") || styleVal == "h1" -> {
                                            paraHeading = true
                                            paraBold = true
                                            paraSizePt = 17f
                                        }
                                        styleVal.contains("heading2") || styleVal == "h2" -> {
                                            paraHeading = true
                                            paraBold = true
                                            paraSizePt = 14f
                                        }
                                        styleVal.contains("heading") || styleVal.contains("h3") -> {
                                            paraHeading = true
                                            paraBold = true
                                            paraSizePt = 12.5f
                                        }
                                    }
                                }
                                "numPr" -> if (inParaProps) paraBullet = true
                                "jc" -> if (inParaProps) {
                                    val v = attrVal(parser, "val").lowercase()
                                    if (v in setOf("center", "right", "both", "left")) {
                                        paraAlign = v
                                    }
                                }
                                "r" -> if (inParagraph) {
                                    inRun = true
                                    runBold = false
                                    runItalic = false
                                    runSizePt = null
                                }
                                "rPr" -> if (inRun) inRunProps = true
                                "b" -> if (inRunProps || inParaProps) {
                                    val v = attrVal(parser, "val")
                                    if (v != "0" && v != "false") {
                                        if (inRunProps) runBold = true else paraBold = true
                                    }
                                }
                                "i" -> if (inRunProps || inParaProps) {
                                    val v = attrVal(parser, "val")
                                    if (v != "0" && v != "false") {
                                        if (inRunProps) runItalic = true else paraItalic = true
                                    }
                                }
                                "sz" -> if (inRunProps || inParaProps) {
                                    val halfPt = attrVal(parser, "val").toFloatOrNull()
                                    if (halfPt != null && halfPt > 0f) {
                                        val pt = (halfPt / 2f).coerceIn(7f, 40f)
                                        if (inRunProps) runSizePt = pt else paraSizePt = pt
                                    }
                                }
                                "t" -> if (inParagraph) inText = true
                                "tab" -> if (inParagraph) paraText.append("    ")
                                "br" -> if (inParagraph) {
                                    val type = attrVal(parser, "type")
                                    if (type == "page") {
                                        paraPageBreak = true
                                    } else {
                                        paraText.append("\n")
                                    }
                                }
                            }
                        }

                        XmlPullParser.TEXT -> {
                            if (inText && inParagraph) {
                                paraText.append(parser.text.orEmpty())
                            }
                        }

                        XmlPullParser.END_TAG -> {
                            when (tag) {
                                "t" -> inText = false
                                "rPr" -> inRunProps = false
                                "r" -> {
                                    if (runBold && paraText.isNotEmpty()) paraBold = true
                                    if (runItalic && paraText.isNotEmpty()) paraItalic = true
                                    if (runSizePt != null) paraSizePt = max(paraSizePt, runSizePt!!)
                                    inRun = false
                                }
                                "pPr" -> inParaProps = false
                                "p" -> {
                                    val text = paraText.toString().replace("\r", "")
                                    if (inCell) {
                                        if (text.isNotBlank()) {
                                            if (currentCellText.isNotEmpty()) currentCellText.append(' ')
                                            currentCellText.append(text.trim())
                                        }
                                    } else {
                                        if (text.isNotBlank() || paraPageBreak) {
                                            blocks.add(
                                                DocBlock.Paragraph(
                                                    text = text,
                                                    fontSizePt = paraSizePt,
                                                    isBold = paraBold,
                                                    isItalic = paraItalic,
                                                    isHeading = paraHeading,
                                                    isBullet = paraBullet,
                                                    align = paraAlign,
                                                    pageBreakBefore = paraPageBreak
                                                )
                                            )
                                        }
                                    }
                                    inParagraph = false
                                }
                                "tc" -> if (inCell) {
                                    currentRow.add(currentCellText.toString().trim())
                                    inCell = false
                                }
                                "tr" -> if (inRow) {
                                    if (currentRow.isNotEmpty()) {
                                        currentTableRows.add(currentRow.toList())
                                    }
                                    inRow = false
                                }
                                "tbl" -> if (inTable) {
                                    if (currentTableRows.isNotEmpty()) {
                                        blocks.add(DocBlock.Table(currentTableRows.toList()))
                                    }
                                    inTable = false
                                }
                            }
                        }
                    }
                    event = parser.next()
                }
            }
        }
        return blocks
    }

    private suspend fun renderBlocksToPdf(
        pdfDoc: PdfDocument,
        blocks: List<DocBlock>,
        title: String,
        onBlock: (Int, Int) -> Unit
    ): Int {
        val pageW = 595
        val pageH = 842
        val marginX = 46f
        val marginTop = 52f
        val marginBottom = 54f
        val contentW = pageW - marginX * 2

        var pageNum = 1
        var currentPage = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
        var canvas = currentPage.canvas
        var y = marginTop

        fun finishAndStartNewPage() {
            drawPageFooter(canvas, pageW, pageH, marginX, title, pageNum)
            pdfDoc.finishPage(currentPage)
            pageNum++
            currentPage = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
            canvas = currentPage.canvas
            y = marginTop
        }

        blocks.forEachIndexed { idx, block ->
            currentCoroutineContext().ensureActive()
            if (idx % 10 == 0 || idx == blocks.lastIndex) {
                onBlock(idx + 1, blocks.size)
            }

            when (block) {
                is DocBlock.Paragraph -> {
                    if (block.pageBreakBefore && y > marginTop + 20f) {
                        finishAndStartNewPage()
                    }
                    if (block.text.isBlank()) return@forEachIndexed

                    val style = when {
                        block.isBold && block.isItalic -> Typeface.BOLD_ITALIC
                        block.isBold -> Typeface.BOLD
                        block.isItalic -> Typeface.ITALIC
                        else -> Typeface.NORMAL
                    }
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = if (block.isHeading && block.fontSizePt >= 16f) {
                            Color.rgb(200, 50, 43)
                        } else {
                            Color.rgb(27, 28, 32)
                        }
                        textSize = block.fontSizePt
                        typeface = Typeface.create(Typeface.SANS_SERIF, style)
                    }
                    val lineHeight = block.fontSizePt * 1.42f
                    if (block.isHeading && y > marginTop + 10f) {
                        y += 8f
                    }

                    val indent = if (block.isBullet) 16f else 0f
                    val availableW = (contentW - indent).coerceAtLeast(100f)

                    val rawLines = block.text.split('\n')
                    var isFirstLineOfParagraph = true
                    for (rawLine in rawLines) {
                        val wrapped = wrapLine(rawLine, paint, availableW)
                        for (line in wrapped) {
                            if (y + lineHeight > pageH - marginBottom) {
                                finishAndStartNewPage()
                            }
                            if (block.isBullet && isFirstLineOfParagraph) {
                                canvas.drawCircle(marginX + 6f, y - block.fontSizePt * 0.32f, 2.2f, paint)
                            }
                            val drawX = when (block.align) {
                                "center" -> marginX + (contentW - paint.measureText(line)) / 2f
                                "right" -> pageW - marginX - paint.measureText(line)
                                else -> marginX + indent
                            }
                            canvas.drawText(line, drawX, y, paint)
                            y += lineHeight
                            isFirstLineOfParagraph = false
                        }
                    }
                    y += if (block.isHeading) 6f else 4f
                }

                is DocBlock.Table -> {
                    if (y > marginTop + 8f) y += 6f
                    val colCount = block.rows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
                    val colW = contentW / colCount
                    val cellPadding = 6f
                    val borderPaint = Paint().apply {
                        color = Color.rgb(200, 194, 184)
                        strokeWidth = 0.8f
                        this.style = Paint.Style.STROKE
                    }
                    val headerBg = Paint().apply {
                        color = Color.rgb(241, 237, 230)
                        this.style = Paint.Style.FILL
                    }
                    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.rgb(27, 28, 32)
                        textSize = 9.5f
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
                    }
                    val headerTextPaint = Paint(textPaint).apply {
                        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    }

                    block.rows.forEachIndexed { rIdx, row ->
                        val p = if (rIdx == 0) headerTextPaint else textPaint
                        val wrappedCells = (0 until colCount).map { cIdx ->
                            val cellStr = row.getOrNull(cIdx).orEmpty()
                            wrapLine(cellStr, p, (colW - cellPadding * 2).coerceAtLeast(24f))
                        }
                        val maxLines = wrappedCells.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
                        val rowH = maxLines * 13f + cellPadding * 2

                        if (y + rowH > pageH - marginBottom) {
                            finishAndStartNewPage()
                        }
                        if (rIdx == 0) {
                            canvas.drawRect(marginX, y, marginX + contentW, y + rowH, headerBg)
                        }
                        for (cIdx in 0 until colCount) {
                            val left = marginX + cIdx * colW
                            canvas.drawRect(left, y, left + colW, y + rowH, borderPaint)
                            var ty = y + cellPadding + 9.5f
                            for (ln in wrappedCells[cIdx]) {
                                canvas.drawText(ln, left + cellPadding, ty, p)
                                ty += 13f
                            }
                        }
                        y += rowH
                    }
                    y += 10f
                }
            }
        }

        drawPageFooter(canvas, pageW, pageH, marginX, title, pageNum)
        pdfDoc.finishPage(currentPage)
        return pageNum
    }

    private fun drawPageFooter(
        canvas: Canvas,
        pageW: Int,
        pageH: Int,
        marginX: Float,
        title: String,
        pageNum: Int
    ) {
        val linePaint = Paint().apply {
            color = Color.rgb(224, 219, 210)
            strokeWidth = 0.8f
        }
        canvas.drawLine(marginX, pageH - 42f, pageW - marginX, pageH - 42f, linePaint)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(110, 114, 126)
            textSize = 8.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val shortTitle = title.take(44)
        canvas.drawText(shortTitle, marginX, pageH - 27f, paint)
        val label = "Page $pageNum"
        canvas.drawText(label, pageW - marginX - paint.measureText(label), pageH - 27f, paint)
    }

    private fun wrapLine(text: String, paint: Paint, maxWidth: Float): List<String> {
        if (text.isBlank()) return listOf("")
        val words = text.split(' ')
        val result = ArrayList<String>()
        val line = StringBuilder()

        for (word in words) {
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (paint.measureText(candidate) <= maxWidth) {
                line.clear()
                line.append(candidate)
            } else {
                if (line.isNotEmpty()) {
                    result.add(line.toString())
                    line.clear()
                }
                if (paint.measureText(word) <= maxWidth) {
                    line.append(word)
                } else {
                    // Break extra-long word/URL safely
                    var chunk = StringBuilder()
                    for (ch in word) {
                        if (paint.measureText(chunk.toString() + ch) > maxWidth && chunk.isNotEmpty()) {
                            result.add(chunk.toString())
                            chunk = StringBuilder()
                        }
                        chunk.append(ch)
                    }
                    line.append(chunk)
                }
            }
        }
        if (line.isNotEmpty()) result.add(line.toString())
        return result
    }

    private fun attrVal(parser: XmlPullParser, localName: String): String {
        for (i in 0 until parser.attributeCount) {
            val name = parser.getAttributeName(i)
            if (name == localName || name.endsWith(":$localName")) {
                return parser.getAttributeValue(i).orEmpty()
            }
        }
        return ""
    }
}
