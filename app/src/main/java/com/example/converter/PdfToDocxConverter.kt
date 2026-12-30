package com.example.converter

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure on-device PDF → Word (.docx) converter.
 * Extracts text lines with heading/bold heuristics into standards-compliant OOXML paragraphs.
 * Automatically embeds rendered page images inside the .docx for scanned/image-only pages!
 */
class PdfToDocxConverter(private val context: Context) {

    private data class StyledLine(
        val text: String,
        val y: Float,
        val avgFontSize: Float,
        val isBold: Boolean
    )

    private data class EmbeddedMedia(
        val rId: String,
        val entryPath: String,
        val bytes: ByteArray,
        val emuWidth: Long,
        val emuHeight: Long
    )

    suspend fun convert(
        sourceUri: Uri,
        outputDir: File,
        onProgress: (fraction: Float, status: String) -> Unit
    ): ConversionResult = withContext(Dispatchers.IO) {
        val rawName = ConverterIoUtils.queryDisplayName(context, sourceUri, "Document.pdf")
        val baseName = ConverterIoUtils.sanitizeBaseName(rawName, "Document")
        val tempPdf = ConverterIoUtils.copyUriToTempFile(context, sourceUri, "pdf")
        val outFile = ConverterIoUtils.uniqueOutputFile(outputDir, "${baseName}_word", "docx")

        var pdDoc: PDDocument? = null
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null

        try {
            onProgress(0.08f, "Opening PDF…")
            pdDoc = PDDocument.load(tempPdf)
            val totalPages = pdDoc.numberOfPages.coerceAtLeast(1)

            // Collect body font size statistics across document to distinguish headings cleanly
            val allLinesPerPage = ArrayList<List<StyledLine>>(totalPages)
            val fontSizes = ArrayList<Float>(512)

            for (pageIdx in 0 until totalPages) {
                currentCoroutineContext().ensureActive()
                val pageNum = pageIdx + 1
                onProgress(
                    0.10f + 0.50f * (pageNum.toFloat() / totalPages),
                    "Extracting page $pageNum of $totalPages…"
                )
                val stripper = StyledLineStripper().apply {
                    startPage = pageNum
                    endPage = pageNum
                    sortByPosition = true
                }
                stripper.getText(pdDoc)
                val lines = stripper.finalizeLines()
                allLinesPerPage.add(lines)
                lines.forEach { if (it.text.isNotBlank()) fontSizes.add(it.avgFontSize) }
            }

            val medianBodySize = if (fontSizes.isNotEmpty()) {
                fontSizes.sorted()[fontSizes.size / 2]
            } else {
                11f
            }

            val bodyXml = StringBuilder(8192)
            val mediaItems = ArrayList<EmbeddedMedia>()
            var totalParagraphs = 0
            var imageFallbackPages = 0

            for (pageIdx in 0 until totalPages) {
                currentCoroutineContext().ensureActive()
                val lines = allLinesPerPage[pageIdx]
                if (pageIdx > 0) {
                    bodyXml.append("""<w:p><w:r><w:br w:type="page"/></w:r></w:p>""")
                }

                if (lines.any { it.text.isNotBlank() }) {
                    for (line in lines) {
                        val trimmed = line.text.trim()
                        if (trimmed.isEmpty()) continue
                        totalParagraphs++

                        val escaped = ConverterIoUtils.escapeXml(trimmed)
                        val isTitle = line.avgFontSize >= medianBodySize * 1.45f
                        val isHeading = !isTitle &&
                            (line.avgFontSize >= medianBodySize * 1.18f || (line.isBold && trimmed.length <= 72))

                        val pStyle = when {
                            isTitle -> "Heading1"
                            isHeading -> "Heading2"
                            else -> "Normal"
                        }
                        val boldXml = if (line.isBold || isTitle || isHeading) "<w:b/>" else ""
                        val sizeHalfPt = (line.avgFontSize.coerceIn(8f, 32f) * 2f).roundToInt()

                        bodyXml.append("<w:p>")
                        bodyXml.append("""<w:pPr><w:pStyle w:val="$pStyle"/><w:spacing w:after="120" w:line="260" w:lineRule="auto"/></w:pPr>""")
                        bodyXml.append("<w:r>")
                        bodyXml.append("""<w:rPr>$boldXml<w:sz w:val="$sizeHalfPt"/><w:szCs w:val="$sizeHalfPt"/></w:rPr>""")
                        bodyXml.append("""<w:t xml:space="preserve">$escaped</w:t>""")
                        bodyXml.append("</w:r></w:p>")
                    }
                } else {
                    // Scanned / image-only page: embed crisp rendered PNG so nothing is lost
                    if (renderer == null) {
                        pfd = ParcelFileDescriptor.open(tempPdf, ParcelFileDescriptor.MODE_READ_ONLY)
                        renderer = PdfRenderer(pfd)
                    }
                    if (pageIdx < renderer.pageCount) {
                        onProgress(
                            0.65f + 0.25f * ((pageIdx + 1).toFloat() / totalPages),
                            "Embedding scanned page ${pageIdx + 1}…"
                        )
                        val bmp = renderPagePng(renderer, pageIdx, maxWidthPx = 1100)
                        if (bmp != null) {
                            val rId = "rIdImg${pageIdx + 1}"
                            val entryName = "word/media/page_${pageIdx + 1}.png"
                            val outBytes = ByteArrayOutputStream().use { bos ->
                                bmp.compress(Bitmap.CompressFormat.PNG, 90, bos)
                                bos.toByteArray()
                            }
                            // 6 inches wide in English Metric Units (1 inch = 914400 EMU)
                            val emuW = 5486400L
                            val aspect = bmp.height.toFloat() / bmp.width.coerceAtLeast(1).toFloat()
                            val emuH = (emuW * aspect).toLong().coerceAtMost(8229600L)
                            bmp.recycle()

                            mediaItems.add(EmbeddedMedia(rId, entryName, outBytes, emuW, emuH))
                            bodyXml.append(buildInlineImageXml(rId, pageIdx + 1, emuW, emuH))
                            imageFallbackPages++
                        }
                    }
                }
            }

            // Default section properties (A4 portrait with clean 0.8 in margins)
            bodyXml.append(
                """<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1134" w:right="1134" w:bottom="1134" w:left="1134" w:header="708" w:footer="708" w:gutter="0"/></w:sectPr>"""
            )

            onProgress(0.92f, "Packaging .docx file…")
            ZipOutputStream(FileOutputStream(outFile)).use { zip ->
                ConverterIoUtils.writeZipTextEntry(zip, "[Content_Types].xml", buildContentTypesXml(mediaItems.isNotEmpty()))
                ConverterIoUtils.writeZipTextEntry(zip, "_rels/.rels", ROOT_RELS_XML)
                ConverterIoUtils.writeZipTextEntry(zip, "word/_rels/document.xml.rels", buildDocumentRelsXml(mediaItems))
                ConverterIoUtils.writeZipTextEntry(zip, "word/styles.xml", STYLES_XML)
                ConverterIoUtils.writeZipTextEntry(zip, "word/document.xml", buildDocumentXml(bodyXml.toString()))

                for (media in mediaItems) {
                    zip.putNextEntry(ZipEntry(media.entryPath))
                    zip.write(media.bytes)
                    zip.closeEntry()
                }
            }

            onProgress(1f, "Done")
            val summary = buildString {
                append("$totalPages ${if (totalPages == 1) "page" else "pages"} converted")
                if (totalParagraphs > 0) append(" · $totalParagraphs paragraphs")
                if (imageFallbackPages > 0) append(" · $imageFallbackPages image ${if (imageFallbackPages == 1) "page" else "pages"}")
            }

            ConversionResult(
                outputFile = outFile,
                mimeType = ConversionTool.PDF_TO_WORD.outputMimeType,
                summary = summary
            )
        } finally {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
            runCatching { pdDoc?.close() }
            runCatching { tempPdf.delete() }
        }
    }

    private fun renderPagePng(renderer: PdfRenderer, pageIndex: Int, maxWidthPx: Int): Bitmap? {
        var page: PdfRenderer.Page? = null
        return try {
            page = renderer.openPage(pageIndex)
            val aspect = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
            val w = maxWidthPx.coerceIn(400, 1400)
            val h = (w * aspect).roundToInt().coerceIn(400, 2000)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(bmp).drawColor(Color.WHITE)
            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bmp
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { page?.close() }
        }
    }

    private fun buildContentTypesXml(hasPng: Boolean): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        if (hasPng) {
            append("""<Default Extension="png" ContentType="image/png"/>""")
        }
        append("""<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>""")
        append("""<Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>""")
        append("""</Types>""")
    }

    private fun buildDocumentRelsXml(media: List<EmbeddedMedia>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        append("""<Relationship Id="rIdStyles" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        for (m in media) {
            val target = m.entryPath.removePrefix("word/")
            append("""<Relationship Id="${m.rId}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="$target"/>""")
        }
        append("""</Relationships>""")
    }

    private fun buildDocumentXml(bodyContent: String): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" """ +
            """xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" """ +
            """xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing" """ +
            """xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" """ +
            """xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">""" +
            """<w:body>$bodyContent</w:body></w:document>"""

    private fun buildInlineImageXml(rId: String, docPrId: Int, emuW: Long, emuH: Long): String =
        """<w:p><w:r><w:drawing><wp:inline distT="0" distB="0" distL="0" distR="0">""" +
            """<wp:extent cx="$emuW" cy="$emuH"/>""" +
            """<wp:docPr id="$docPrId" name="Page $docPrId"/>""" +
            """<a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">""" +
            """<pic:pic><pic:nvPicPr><pic:cNvPr id="$docPrId" name="page_$docPrId.png"/><pic:cNvPicPr/></pic:nvPicPr>""" +
            """<pic:blipFill><a:blip r:embed="$rId"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>""" +
            """<pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="$emuW" cy="$emuH"/></a:xfrm>""" +
            """<a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr>""" +
            """</pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>"""

    private class StyledLineStripper : PDFTextStripper() {
        private val lines = ArrayList<StyledLine>()
        private val curText = StringBuilder()
        private var curY = -1f
        private var fontSum = 0f
        private var fontCount = 0
        private var boldCount = 0
        private var glyphCount = 0

        @Throws(IOException::class)
        override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
            for (tp in textPositions) {
                val y = tp.yDirAdj
                val size = tp.fontSizeInPt.takeIf { it in 4f..72f } ?: 11f
                val fontName = tp.font?.name?.lowercase().orEmpty()
                val isBold = fontName.contains("bold") || fontName.contains("black") || fontName.contains("heavy")

                if (curY >= 0f && abs(y - curY) > size * 0.48f) {
                    flushLine()
                }
                if (curY < 0f) curY = y
                curText.append(tp.unicode)
                fontSum += size
                fontCount++
                glyphCount++
                if (isBold) boldCount++
            }
        }

        @Throws(IOException::class)
        override fun writeWordSeparator() {
            if (curText.isNotEmpty() && !curText.endsWith(' ')) {
                curText.append(' ')
            }
        }

        @Throws(IOException::class)
        override fun writeLineSeparator() {
            flushLine()
        }

        private fun flushLine() {
            val cleaned = curText.toString().replace(Regex("\\s+"), " ").trim()
            if (cleaned.isNotEmpty()) {
                lines.add(
                    StyledLine(
                        text = cleaned,
                        y = curY.coerceAtLeast(0f),
                        avgFontSize = if (fontCount > 0) fontSum / fontCount else 11f,
                        isBold = glyphCount > 0 && boldCount.toFloat() / glyphCount.toFloat() >= 0.55f
                    )
                )
            }
            curText.clear()
            curY = -1f
            fontSum = 0f
            fontCount = 0
            boldCount = 0
            glyphCount = 0
        }

        fun finalizeLines(): List<StyledLine> {
            flushLine()
            return lines
        }
    }

    companion object {
        private const val ROOT_RELS_XML =
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
                """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
                """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>""" +
                """</Relationships>"""

        private const val STYLES_XML =
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
                """<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">""" +
                """<w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/>""" +
                """<w:rPr><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:cs="Calibri"/><w:sz w:val="22"/><w:color w:val="1B1C20"/></w:rPr></w:style>""" +
                """<w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/><w:basedOn w:val="Normal"/>""" +
                """<w:pPr><w:spacing w:before="200" w:after="120"/></w:pPr>""" +
                """<w:rPr><w:b/><w:sz w:val="36"/><w:color w:val="C8322B"/></w:rPr></w:style>""" +
                """<w:style w:type="paragraph" w:styleId="Heading2"><w:name w:val="heading 2"/><w:basedOn w:val="Normal"/>""" +
                """<w:pPr><w:spacing w:before="160" w:after="80"/></w:pPr>""" +
                """<w:rPr><w:b/><w:sz w:val="26"/><w:color w:val="1B1C20"/></w:rPr></w:style>""" +
                """</w:styles>"""
    }
}
