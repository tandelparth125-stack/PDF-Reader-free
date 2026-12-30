package com.example.pdf

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Extracts normalized per-character text positions across every page using PDFBox-Android
 * so full-text search, snippet previews, and exact on-page highlight boxes work on API 24–37.
 */
class PdfTextSearchEngine {

    private data class CharBox(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float
    )

    private class IndexedPage(
        val pageIndex: Int,
        val text: String,
        val lowerText: String,
        val boxes: List<CharBox?>
    )

    @Volatile
    private var indexedPages: List<IndexedPage> = emptyList()

    fun clear() {
        indexedPages = emptyList()
    }

    suspend fun indexDocument(
        pdfFile: File,
        onProgress: (indexed: Int, total: Int) -> Unit
    ): SearchIndexState = withContext(Dispatchers.IO) {
        if (!pdfFile.exists()) return@withContext SearchIndexState.Unavailable

        var document: PDDocument? = null
        try {
            document = PDDocument.load(pdfFile)
            val totalPages = document.numberOfPages
            val results = ArrayList<IndexedPage>(totalPages)
            var foundAnyText = false

            for (pageIdx in 0 until totalPages) {
                currentCoroutineContext().ensureActive()
                val pageNumber = pageIdx + 1
                val stripper = PositionCapturingStripper()
                stripper.startPage = pageNumber
                stripper.endPage = pageNumber
                stripper.sortByPosition = true

                // Calling getText drives writeString() to collect synchronized chars & boxes
                stripper.getText(document)

                val pageText = stripper.builder.toString()
                if (pageText.isNotBlank()) foundAnyText = true
                results.add(
                    IndexedPage(
                        pageIndex = pageIdx,
                        text = pageText,
                        lowerText = pageText.lowercase(),
                        boxes = stripper.charBoxes
                    )
                )

                if (pageNumber == 1 || pageNumber % 2 == 0 || pageNumber == totalPages) {
                    onProgress(pageNumber, totalPages)
                }
            }

            indexedPages = results
            SearchIndexState.Ready(
                totalPages = totalPages,
                hasExtractableText = foundAnyText
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            indexedPages = emptyList()
            SearchIndexState.Unavailable
        } finally {
            runCatching { document?.close() }
        }
    }

    suspend fun search(query: String, maxMatches: Int = 500): List<SearchMatch> =
        withContext(Dispatchers.Default) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return@withContext emptyList()
            val needle = trimmed.lowercase()
            val snapshot = indexedPages
            if (snapshot.isEmpty()) return@withContext emptyList()

            val matches = ArrayList<SearchMatch>()
            var globalIdx = 0

            for (page in snapshot) {
                currentCoroutineContext().ensureActive()
                var startIdx = 0
                while (startIdx < page.lowerText.length && matches.size < maxMatches) {
                    val found = page.lowerText.indexOf(needle, startIdx)
                    if (found < 0) break

                    val end = found + needle.length
                    val mergedRects = mergeCharBoxes(page.boxes, found, end)
                    val (prefix, matched, suffix) = buildSnippet(page.text, found, end)

                    matches.add(
                        SearchMatch(
                            globalIndex = globalIdx++,
                            pageIndex = page.pageIndex,
                            matchRects = mergedRects,
                            snippetPrefix = prefix,
                            matchedText = matched,
                            snippetSuffix = suffix
                        )
                    )
                    startIdx = found + max(1, needle.length)
                }
                if (matches.size >= maxMatches) break
            }
            matches
        }

    private fun mergeCharBoxes(
        boxes: List<CharBox?>,
        startIndex: Int,
        endIndex: Int
    ): List<NormalizedRect> {
        val raw = ArrayList<CharBox>(endIndex - startIndex)
        for (i in startIndex until min(endIndex, boxes.size)) {
            val b = boxes[i] ?: continue
            raw.add(b)
        }
        if (raw.isEmpty()) return emptyList()

        // Group consecutive character boxes that belong on the same visual text line
        val merged = ArrayList<NormalizedRect>()
        var curLeft = raw[0].left
        var curTop = raw[0].top
        var curRight = raw[0].right
        var curBottom = raw[0].bottom

        for (i in 1 until raw.size) {
            val next = raw[i]
            val lineHeight = max(curBottom - curTop, next.bottom - next.top).coerceAtLeast(0.008f)
            val sameLine = abs(next.top - curTop) < lineHeight * 0.65f &&
                next.left >= curLeft - 0.02f &&
                next.left <= curRight + 0.08f
            if (sameLine) {
                curLeft = min(curLeft, next.left)
                curTop = min(curTop, next.top)
                curRight = max(curRight, next.right)
                curBottom = max(curBottom, next.bottom)
            } else {
                merged.add(NormalizedRect(curLeft, curTop, curRight, curBottom))
                curLeft = next.left
                curTop = next.top
                curRight = next.right
                curBottom = next.bottom
            }
        }
        merged.add(NormalizedRect(curLeft, curTop, curRight, curBottom))
        return merged
    }

    private fun buildSnippet(
        text: String,
        start: Int,
        end: Int,
        radius: Int = 34
    ): Triple<String, String, String> {
        val snippetStart = (start - radius).coerceAtLeast(0)
        val snippetEnd = (end + radius).coerceAtMost(text.length)

        val rawPrefix = text.substring(snippetStart, start)
            .replace(Regex("\\s+"), " ")
        val matched = text.substring(start, end)
            .replace(Regex("\\s+"), " ")
        val rawSuffix = text.substring(end, snippetEnd)
            .replace(Regex("\\s+"), " ")

        val prefix = if (snippetStart > 0) "…" + rawPrefix.trimStart() else rawPrefix.trimStart()
        val suffix = if (snippetEnd < text.length) rawSuffix.trimEnd() + "…" else rawSuffix.trimEnd()
        return Triple(prefix, matched, suffix)
    }

    private class PositionCapturingStripper : PDFTextStripper() {
        val builder = StringBuilder(2048)
        val charBoxes = ArrayList<CharBox?>(2048)

        @Throws(IOException::class)
        override fun writeString(string: String, textPositions: MutableList<TextPosition>) {
            var posIdx = 0
            for (ch in string) {
                builder.append(ch)
                if (posIdx < textPositions.size) {
                    val tp = textPositions[posIdx]
                    val pageW = tp.pageWidth.takeIf { it > 0f } ?: 1f
                    val pageH = tp.pageHeight.takeIf { it > 0f } ?: 1f
                    val h = tp.heightDir.coerceAtLeast(6f)
                    val w = tp.widthDirAdj.coerceAtLeast(1f)
                    val left = (tp.xDirAdj / pageW).coerceIn(0f, 1f)
                    val right = ((tp.xDirAdj + w) / pageW).coerceIn(left, 1f)
                    val top = ((tp.yDirAdj - h * 1.05f) / pageH).coerceIn(0f, 1f)
                    val bottom = ((tp.yDirAdj + h * 0.25f) / pageH).coerceIn(top, 1f)
                    charBoxes.add(CharBox(left, top, right, bottom))
                    posIdx++
                } else {
                    charBoxes.add(null)
                }
            }
        }

        @Throws(IOException::class)
        override fun writeWordSeparator() {
            builder.append(' ')
            charBoxes.add(null)
        }

        @Throws(IOException::class)
        override fun writeLineSeparator() {
            builder.append('\n')
            charBoxes.add(null)
        }
    }
}
