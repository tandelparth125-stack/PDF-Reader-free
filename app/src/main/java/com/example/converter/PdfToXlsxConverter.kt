package com.example.converter

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.max

/**
 * Pure on-device PDF → Excel (.xlsx) converter.
 * Detects rows and column gaps from PDF glyph positions and generates a clean,
 * standards-compliant multi-sheet (or combined single-sheet) OOXML .xlsx workbook.
 */
class PdfToXlsxConverter(private val context: Context) {

    private data class Glyph(
        val text: String,
        val x: Float,
        val endX: Float,
        val y: Float,
        val fontSize: Float
    )

    suspend fun convert(
        sourceUri: Uri,
        outputDir: File,
        combineIntoSingleSheet: Boolean = false,
        onProgress: (fraction: Float, status: String) -> Unit
    ): ConversionResult = withContext(Dispatchers.IO) {
        val rawName = ConverterIoUtils.queryDisplayName(context, sourceUri, "Spreadsheet.pdf")
        val baseName = ConverterIoUtils.sanitizeBaseName(rawName, "Spreadsheet")
        val tempPdf = ConverterIoUtils.copyUriToTempFile(context, sourceUri, "pdf")
        val outFile = ConverterIoUtils.uniqueOutputFile(outputDir, "${baseName}_excel", "xlsx")

        var pdDoc: PDDocument? = null
        try {
            onProgress(0.08f, "Opening PDF…")
            pdDoc = PDDocument.load(tempPdf)
            val totalPages = pdDoc.numberOfPages.coerceAtLeast(1)

            val sheets = ArrayList<Pair<String, List<List<String>>>>()
            val combinedRows = ArrayList<List<String>>()
            var totalRowsExtracted = 0

            for (pageIdx in 0 until totalPages) {
                currentCoroutineContext().ensureActive()
                val pageNum = pageIdx + 1
                onProgress(
                    0.12f + 0.68f * (pageNum.toFloat() / totalPages),
                    "Extracting table rows from page $pageNum of $totalPages…"
                )

                val collector = GlyphCollectorStripper().apply {
                    startPage = pageNum
                    endPage = pageNum
                    sortByPosition = true
                }
                collector.getText(pdDoc)
                val rows = buildTableRows(collector.glyphs)
                totalRowsExtracted += rows.size

                if (combineIntoSingleSheet) {
                    if (combinedRows.isNotEmpty() && rows.isNotEmpty()) {
                        combinedRows.add(emptyList())
                    }
                    combinedRows.addAll(rows)
                } else {
                    val safeRows = if (rows.isEmpty()) listOf(listOf("(No extractable text on page $pageNum)")) else rows
                    sheets.add("Page $pageNum" to safeRows)
                }
            }

            if (combineIntoSingleSheet) {
                val safeRows = if (combinedRows.isEmpty()) listOf(listOf("(No extractable text found)")) else combinedRows
                sheets.add("Extracted Data" to safeRows)
            }

            onProgress(0.88f, "Building .xlsx workbook…")
            ZipOutputStream(FileOutputStream(outFile)).use { zip ->
                ConverterIoUtils.writeZipTextEntry(zip, "[Content_Types].xml", buildContentTypesXml(sheets.size))
                ConverterIoUtils.writeZipTextEntry(zip, "_rels/.rels", ROOT_RELS_XML)
                ConverterIoUtils.writeZipTextEntry(zip, "xl/workbook.xml", buildWorkbookXml(sheets.map { it.first }))
                ConverterIoUtils.writeZipTextEntry(zip, "xl/_rels/workbook.xml.rels", buildWorkbookRelsXml(sheets.size))
                ConverterIoUtils.writeZipTextEntry(zip, "xl/styles.xml", XLSX_STYLES_XML)

                sheets.forEachIndexed { idx, (_, rows) ->
                    ConverterIoUtils.writeZipTextEntry(
                        zip,
                        "xl/worksheets/sheet${idx + 1}.xml",
                        buildSheetXml(rows)
                    )
                }
            }

            onProgress(1f, "Done")
            ConversionResult(
                outputFile = outFile,
                mimeType = ConversionTool.PDF_TO_EXCEL.outputMimeType,
                summary = "${sheets.size} ${if (sheets.size == 1) "sheet" else "sheets"} · $totalRowsExtracted rows extracted"
            )
        } finally {
            runCatching { pdDoc?.close() }
            runCatching { tempPdf.delete() }
        }
    }

    private fun buildTableRows(glyphs: List<Glyph>): List<List<String>> {
        if (glyphs.isEmpty()) return emptyList()

        // Group glyphs into visual horizontal lines by Y proximity
        val sorted = glyphs.sortedWith(compareBy({ it.y }, { it.x }))
        val lines = ArrayList<MutableList<Glyph>>()

        for (g in sorted) {
            val tolerance = max(g.fontSize * 0.45f, 3.5f)
            val targetLine = lines.lastOrNull { line ->
                abs(line[0].y - g.y) <= tolerance
            }
            if (targetLine != null) {
                targetLine.add(g)
            } else {
                lines.add(mutableListOf(g))
            }
        }

        // Convert each line into columns splitting on wide horizontal gaps
        val rows = ArrayList<List<String>>(lines.size)
        for (line in lines) {
            line.sortBy { it.x }
            val cells = ArrayList<String>()
            val cellBuf = StringBuilder()
            var prevEndX = line[0].x
            var prevSize = line[0].fontSize

            for (g in line) {
                val gap = g.x - prevEndX
                val columnGapThreshold = max(prevSize * 1.45f, 11f)
                val wordSpaceThreshold = max(prevSize * 0.22f, 1.8f)

                when {
                    gap > columnGapThreshold && cellBuf.isNotEmpty() -> {
                        cells.add(cellBuf.toString().trim())
                        cellBuf.clear()
                    }
                    gap > wordSpaceThreshold && cellBuf.isNotEmpty() && !cellBuf.endsWith(' ') -> {
                        cellBuf.append(' ')
                    }
                }
                cellBuf.append(g.text)
                prevEndX = max(prevEndX, g.endX)
                prevSize = g.fontSize
            }
            if (cellBuf.isNotEmpty()) {
                cells.add(cellBuf.toString().trim())
            }
            if (cells.any { it.isNotBlank() }) {
                rows.add(cells)
            }
        }
        return rows
    }

    private fun buildSheetXml(rows: List<List<String>>): String {
        val sb = StringBuilder(4096)
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")

        // Compute generous column widths based on max text length per column
        val maxCols = rows.maxOfOrNull { it.size } ?: 1
        val colWidths = IntArray(maxCols) { 12 }
        for (row in rows) {
            row.forEachIndexed { c, value ->
                colWidths[c] = max(colWidths[c], (value.length + 3).coerceAtMost(56))
            }
        }
        sb.append("<cols>")
        colWidths.forEachIndexed { idx, w ->
            val colNum = idx + 1
            sb.append("""<col min="$colNum" max="$colNum" width="$w" customWidth="1"/>""")
        }
        sb.append("</cols>")

        sb.append("<sheetData>")
        rows.forEachIndexed { rowIdx, row ->
            val excelRow = rowIdx + 1
            val styleAttr = if (rowIdx == 0) """ s="1"""" else """ s="0""""
            sb.append("""<row r="$excelRow">""")
            row.forEachIndexed { colIdx, rawCell ->
                val value = rawCell.trim()
                if (value.isNotEmpty()) {
                    val cellRef = "${ConverterIoUtils.colIndexToExcelName(colIdx)}$excelRow"
                    val numeric = parseCleanNumber(value)
                    if (numeric != null) {
                        sb.append("""<c r="$cellRef"$styleAttr><v>$numeric</v></c>""")
                    } else {
                        val escaped = ConverterIoUtils.escapeXml(value)
                        sb.append("""<c r="$cellRef"$styleAttr t="inlineStr"><is><t xml:space="preserve">$escaped</t></is></c>""")
                    }
                }
            }
            sb.append("</row>")
        }
        sb.append("</sheetData></worksheet>")
        return sb.toString()
    }

    private fun parseCleanNumber(raw: String): Double? {
        if (raw.length > 18) return null
        val normalized = raw.replace(",", "")
        // Only treat pure decimal/integer strings as Excel numbers (preserve IDs with leading zeros like "00123")
        if (!Regex("^-?(0|[1-9]\\d*)(\\.\\d+)?$").matches(normalized)) return null
        return normalized.toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    private fun buildContentTypesXml(sheetCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        for (i in 1..sheetCount) {
            append("""<Override PartName="/xl/worksheets/sheet$i.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        }
        append("""</Types>""")
    }

    private fun buildWorkbookXml(sheetNames: List<String>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        append("<sheets>")
        sheetNames.forEachIndexed { idx, name ->
            val safeName = ConverterIoUtils.escapeXml(name.take(31))
            val sheetNum = idx + 1
            append("""<sheet name="$safeName" sheetId="$sheetNum" r:id="rId$sheetNum"/>""")
        }
        append("</sheets></workbook>")
    }

    private fun buildWorkbookRelsXml(sheetCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        for (i in 1..sheetCount) {
            append("""<Relationship Id="rId$i" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$i.xml"/>""")
        }
        append("""<Relationship Id="rIdStyles" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        append("""</Relationships>""")
    }

    private class GlyphCollectorStripper : PDFTextStripper() {
        val glyphs = ArrayList<Glyph>(1024)

        @Throws(IOException::class)
        override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
            for (tp in textPositions) {
                val u = tp.unicode ?: continue
                if (u.isEmpty() || u.all { it == ' ' }) continue
                val size = tp.fontSizeInPt.takeIf { it in 4f..72f } ?: 10f
                glyphs.add(
                    Glyph(
                        text = u,
                        x = tp.xDirAdj,
                        endX = tp.xDirAdj + tp.widthDirAdj.coerceAtLeast(1f),
                        y = tp.yDirAdj,
                        fontSize = size
                    )
                )
            }
        }
    }

    companion object {
        private const val ROOT_RELS_XML =
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
                """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
                """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>""" +
                """</Relationships>"""

        private const val XLSX_STYLES_XML =
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
                """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
                """<fonts count="2">""" +
                """<font><sz val="11"/><name val="Calibri"/><color rgb="FF1B1C20"/></font>""" +
                """<font><b/><sz val="11"/><name val="Calibri"/><color rgb="FF1B1C20"/></font>""" +
                """</fonts>""" +
                """<fills count="3">""" +
                """<fill><patternFill patternType="none"/></fill>""" +
                """<fill><patternFill patternType="gray125"/></fill>""" +
                """<fill><patternFill patternType="solid"><fgColor rgb="FFF1EDE6"/></patternFill></fill>""" +
                """</fills>""" +
                """<borders count="2">""" +
                """<border><left/><right/><top/><bottom/><diagonal/></border>""" +
                """<border><left style="thin"><color rgb="FFD6D0C7"/></left><right style="thin"><color rgb="FFD6D0C7"/></right><top style="thin"><color rgb="FFD6D0C7"/></top><bottom style="thin"><color rgb="FFD6D0C7"/></bottom><diagonal/></border>""" +
                """</borders>""" +
                """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
                """<cellXfs count="2">""" +
                """<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"/>""" +
                """<xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>""" +
                """</cellXfs>""" +
                """</styleSheet>"""
    }
}
