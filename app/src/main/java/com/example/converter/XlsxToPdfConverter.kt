package com.example.converter

import android.content.Context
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
 * Pure on-device Excel (.xlsx) → PDF converter.
 * Parses OOXML workbook metadata, shared strings, inline strings, numeric/formula values,
 * and renders every worksheet cleanly onto landscape A4 PDF pages with headers, borders,
 * zebra striping, and repeated header rows across multi-page tables.
 */
class XlsxToPdfConverter(private val context: Context) {

    private data class ParsedSheet(
        val name: String,
        val rows: List<List<String>>
    )

    suspend fun convert(
        sourceUri: Uri,
        outputDir: File,
        onProgress: (fraction: Float, status: String) -> Unit
    ): ConversionResult = withContext(Dispatchers.IO) {
        val rawName = ConverterIoUtils.queryDisplayName(context, sourceUri, "Workbook.xlsx")
        if (rawName.endsWith(".xls", ignoreCase = true) && !rawName.endsWith(".xlsx", ignoreCase = true)) {
            throw IllegalArgumentException("LEGACY_XLS")
        }

        val baseName = ConverterIoUtils.sanitizeBaseName(rawName, "Workbook")
        val tempXlsx = ConverterIoUtils.copyUriToTempFile(context, sourceUri, "xlsx")
        if (!ConverterIoUtils.isZipSignature(tempXlsx)) {
            tempXlsx.delete()
            throw IllegalArgumentException("LEGACY_XLS")
        }

        val outFile = ConverterIoUtils.uniqueOutputFile(outputDir, "${baseName}_pdf", "pdf")

        try {
            onProgress(0.15f, "Reading Excel workbook…")
            val sheets = parseXlsx(tempXlsx)
            if (sheets.isEmpty()) {
                throw IllegalStateException("No readable worksheets found in this Excel file.")
            }

            onProgress(0.45f, "Rendering PDF tables…")
            val pdfDoc = PdfDocument()
            var pageCount = 0
            try {
                pageCount = renderSheetsToPdf(pdfDoc, sheets) { idx, total ->
                    onProgress(
                        0.45f + 0.45f * (idx.toFloat() / total.coerceAtLeast(1)),
                        "Rendering sheet $idx of $total…"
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
                mimeType = ConversionTool.EXCEL_TO_PDF.outputMimeType,
                summary = "${sheets.size} ${if (sheets.size == 1) "sheet" else "sheets"} → $pageCount ${if (pageCount == 1) "page" else "pages"}"
            )
        } finally {
            runCatching { tempXlsx.delete() }
        }
    }

    private fun parseXlsx(file: File): List<ParsedSheet> {
        val result = ArrayList<ParsedSheet>()
        ZipFile(file).use { zip ->
            val sharedStrings = readSharedStrings(zip)
            val sheetDefs = readWorkbookSheetPaths(zip)

            val entriesToRead = if (sheetDefs.isNotEmpty()) {
                sheetDefs
            } else {
                // Fallback: scan xl/worksheets/sheet*.xml directly
                zip.entries().asSequence()
                    .map { it.name }
                    .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
                    .sorted()
                    .mapIndexed { idx, path -> "Sheet ${idx + 1}" to path }
                    .toList()
            }

            for ((sheetName, path) in entriesToRead) {
                val entry = zip.getEntry(path)
                    ?: zip.getEntry(path.removePrefix("/"))
                    ?: continue
                val rows = zip.getInputStream(entry).use { input ->
                    parseWorksheet(input, sharedStrings)
                }
                result.add(ParsedSheet(sheetName, rows))
            }
        }
        return result
    }

    private fun readSharedStrings(zip: ZipFile): List<String> {
        val entry = zip.getEntry("xl/sharedStrings.xml") ?: return emptyList()
        val list = ArrayList<String>()
        zip.getInputStream(entry).use { input ->
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(input, "UTF-8")

            var inSi = false
            var inT = false
            val buf = StringBuilder()

            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                val tag = parser.name?.substringAfter(':') ?: ""
                when (event) {
                    XmlPullParser.START_TAG -> when (tag) {
                        "si" -> {
                            inSi = true
                            buf.clear()
                        }
                        "t" -> if (inSi) inT = true
                    }
                    XmlPullParser.TEXT -> if (inT) buf.append(parser.text.orEmpty())
                    XmlPullParser.END_TAG -> when (tag) {
                        "t" -> inT = false
                        "si" -> {
                            list.add(buf.toString())
                            inSi = false
                        }
                    }
                }
                event = parser.next()
            }
        }
        return list
    }

    private fun readWorkbookSheetPaths(zip: ZipFile): List<Pair<String, String>> {
        val wbEntry = zip.getEntry("xl/workbook.xml") ?: return emptyList()
        val relsEntry = zip.getEntry("xl/_rels/workbook.xml.rels") ?: return emptyList()

        val relMap = HashMap<String, String>()
        zip.getInputStream(relsEntry).use { input ->
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(input, "UTF-8")
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && (parser.name?.substringAfter(':') == "Relationship")) {
                    val id = attrVal(parser, "Id")
                    var target = attrVal(parser, "Target")
                    if (id.isNotEmpty() && target.isNotEmpty()) {
                        target = target.removePrefix("/")
                        if (!target.startsWith("xl/")) target = "xl/$target"
                        relMap[id] = target
                    }
                }
                event = parser.next()
            }
        }

        val sheets = ArrayList<Pair<String, String>>()
        zip.getInputStream(wbEntry).use { input ->
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(input, "UTF-8")
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && (parser.name?.substringAfter(':') == "sheet")) {
                    val name = attrVal(parser, "name").ifEmpty { "Sheet ${sheets.size + 1}" }
                    val rId = attrVal(parser, "id")
                    val path = relMap[rId]
                    if (path != null) sheets.add(name to path)
                }
                event = parser.next()
            }
        }
        return sheets
    }

    private fun parseWorksheet(input: java.io.InputStream, sharedStrings: List<String>): List<List<String>> {
        val rawRows = ArrayList<Map<Int, String>>()
        var maxCol = 0

        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, "UTF-8")

        var inRow = false
        var inCell = false
        var inValue = false
        var inInlineText = false
        var cellCol = 0
        var cellType = ""
        val valueBuf = StringBuilder()
        var currentRow = LinkedHashMap<Int, String>()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            val tag = parser.name?.substringAfter(':') ?: ""
            when (event) {
                XmlPullParser.START_TAG -> when (tag) {
                    "row" -> {
                        inRow = true
                        currentRow = LinkedHashMap()
                    }
                    "c" -> if (inRow) {
                        inCell = true
                        val ref = attrVal(parser, "r")
                        cellCol = if (ref.isNotEmpty()) ConverterIoUtils.excelColNameToIndex(ref) else currentRow.size
                        cellType = attrVal(parser, "t")
                        valueBuf.clear()
                    }
                    "v" -> if (inCell) inValue = true
                    "t" -> if (inCell && cellType == "inlineStr") inInlineText = true
                }
                XmlPullParser.TEXT -> {
                    if (inValue || inInlineText) valueBuf.append(parser.text.orEmpty())
                }
                XmlPullParser.END_TAG -> when (tag) {
                    "v" -> inValue = false
                    "t" -> inInlineText = false
                    "c" -> if (inCell) {
                        val raw = valueBuf.toString()
                        val resolved = when (cellType) {
                            "s" -> raw.toIntOrNull()?.let { sharedStrings.getOrNull(it) } ?: ""
                            "b" -> if (raw == "1") "TRUE" else "FALSE"
                            else -> raw
                        }
                        if (resolved.isNotEmpty()) {
                            currentRow[cellCol] = resolved
                            if (cellCol + 1 > maxCol) maxCol = cellCol + 1
                        }
                        inCell = false
                    }
                    "row" -> if (inRow) {
                        if (currentRow.isNotEmpty()) rawRows.add(currentRow)
                        inRow = false
                    }
                }
            }
            event = parser.next()
        }

        if (rawRows.isEmpty() || maxCol == 0) return emptyList()
        return rawRows.map { rowMap ->
            List(maxCol) { colIdx -> rowMap[colIdx].orEmpty() }
        }
    }

    private suspend fun renderSheetsToPdf(
        pdfDoc: PdfDocument,
        sheets: List<ParsedSheet>,
        onSheet: (Int, Int) -> Unit
    ): Int {
        // Landscape A4 fits spreadsheet columns comfortably
        val pageW = 842
        val pageH = 595
        val marginX = 34f
        val marginTop = 44f
        val marginBottom = 40f
        val usableW = pageW - marginX * 2

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(200, 50, 43)
            textSize = 14f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val headerBg = Paint().apply {
            color = Color.rgb(241, 237, 230)
            style = Paint.Style.FILL
        }
        val zebraBg = Paint().apply {
            color = Color.rgb(250, 248, 245)
            style = Paint.Style.FILL
        }
        val borderPaint = Paint().apply {
            color = Color.rgb(212, 206, 196)
            strokeWidth = 0.6f
            style = Paint.Style.STROKE
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(110, 114, 126)
            textSize = 8f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

        var pageNum = 0

        sheets.forEachIndexed { sIdx, sheet ->
            currentCoroutineContext().ensureActive()
            onSheet(sIdx + 1, sheets.size)

            val rows = sheet.rows
            val colCount = rows.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1
            // Cap rendered columns per sheet so text remains readable on A4 landscape
            val visibleCols = colCount.coerceAtMost(14)

            val fontSize = when {
                visibleCols >= 11 -> 7f
                visibleCols >= 8 -> 8f
                else -> 9f
            }
            val rowH = fontSize * 2.2f

            val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(27, 28, 32)
                textSize = fontSize
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val headerTextPaint = Paint(cellPaint).apply {
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }

            // Proportional column widths based on content length
            val rawWeights = FloatArray(visibleCols) { c ->
                val maxLen = rows.take(60).maxOfOrNull { it.getOrNull(c)?.length ?: 0 } ?: 6
                maxLen.coerceIn(5, 28).toFloat()
            }
            val weightSum = rawWeights.sum().coerceAtLeast(1f)
            val colWidths = FloatArray(visibleCols) { c -> (rawWeights[c] / weightSum) * usableW }

            var currentPage = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, ++pageNum).create())
            var canvas = currentPage.canvas
            var y = marginTop

            fun drawSheetBanner(isContinuation: Boolean) {
                val label = if (isContinuation) "${sheet.name} (cont.)" else sheet.name
                canvas.drawText(label, marginX, y, titlePaint)
                y += 14f
            }

            fun drawRow(row: List<String>, rowY: Float, isHeader: Boolean, isZebra: Boolean) {
                if (isHeader) {
                    canvas.drawRect(marginX, rowY, marginX + usableW, rowY + rowH, headerBg)
                } else if (isZebra) {
                    canvas.drawRect(marginX, rowY, marginX + usableW, rowY + rowH, zebraBg)
                }
                val p = if (isHeader) headerTextPaint else cellPaint
                var x = marginX
                for (c in 0 until visibleCols) {
                    val w = colWidths[c]
                    canvas.drawRect(x, rowY, x + w, rowY + rowH, borderPaint)
                    val rawText = row.getOrNull(c).orEmpty().replace('\n', ' ')
                    if (rawText.isNotEmpty()) {
                        val fitted = ellipsize(rawText, p, (w - 8f).coerceAtLeast(10f))
                        val isNum = !isHeader && rawText.replace(",", "").toDoubleOrNull() != null
                        val tx = if (isNum) {
                            x + w - 4f - p.measureText(fitted)
                        } else {
                            x + 4f
                        }
                        val ty = rowY + (rowH + fontSize * 0.72f) / 2f
                        canvas.drawText(fitted, tx, ty, p)
                    }
                    x += w
                }
            }

            fun finishPage() {
                canvas.drawText("PDF Reader Free · PR369", marginX, pageH - 20f, footerPaint)
                val pLabel = "Page $pageNum"
                canvas.drawText(pLabel, pageW - marginX - footerPaint.measureText(pLabel), pageH - 20f, footerPaint)
                pdfDoc.finishPage(currentPage)
            }

            drawSheetBanner(isContinuation = false)
            if (rows.isEmpty()) {
                canvas.drawText("(Empty worksheet)", marginX, y + 20f, cellPaint)
            } else {
                val headerRow = rows[0]
                rows.forEachIndexed { rIdx, row ->
                    if (y + rowH > pageH - marginBottom) {
                        finishPage()
                        currentPage = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, ++pageNum).create())
                        canvas = currentPage.canvas
                        y = marginTop
                        drawSheetBanner(isContinuation = true)
                        drawRow(headerRow, y, isHeader = true, isZebra = false)
                        y += rowH
                    }
                    drawRow(row, y, isHeader = rIdx == 0, isZebra = rIdx % 2 == 0)
                    y += rowH
                }
                if (colCount > visibleCols) {
                    y += 14f
                    canvas.drawText(
                        "Note: Showing first $visibleCols of $colCount columns to keep text legible.",
                        marginX,
                        y,
                        footerPaint
                    )
                }
            }
            finishPage()
        }

        return pageNum
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        val suffix = "…"
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + suffix) > maxWidth) {
            end--
        }
        return text.substring(0, end) + suffix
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
