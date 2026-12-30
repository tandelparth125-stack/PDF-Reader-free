package com.example.pdf

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.File
import java.io.FileOutputStream

/**
 * Generates a crisp, real, multi-page searchable PDF manual ("PR369 Quick Start Guide.pdf")
 * on first launch so users can immediately experience instant rendering, full-text search,
 * highlighting, page navigation, and zooming even before picking a local file.
 */
object SamplePdfGenerator {

    private const val PAGE_W = 595 // Standard A4 width in PostScript points (72 dpi)
    private const val PAGE_H = 842 // Standard A4 height in PostScript points
    private const val MARGIN_X = 48f
    private const val FILE_NAME = "PR369_Quick_Start_Guide.pdf"

    private val VERMILION = Color.rgb(200, 50, 43)
    private val EMERALD = Color.rgb(13, 122, 82)
    private val EMERALD_BG = Color.rgb(226, 245, 236)
    private val PAPER_TINT = Color.rgb(248, 246, 241)
    private val INK = Color.rgb(27, 28, 32)
    private val SLATE = Color.rgb(94, 98, 112)
    private val DIVIDER = Color.rgb(224, 219, 210)
    private val HIGHLIGHT = Color.rgb(254, 240, 138)

    fun getOrCreateSampleFile(context: Context): File {
        val dir = File(context.filesDir, "samples").apply { mkdirs() }
        val file = File(dir, FILE_NAME)
        if (file.exists() && file.length() > 1024L) return file

        val doc = PdfDocument()
        try {
            drawPage1Cover(doc)
            drawPage2SearchGuide(doc)
            drawPage3NavigationGuide(doc)
            drawPage4ZoomGuide(doc)
            drawPage5PrivacyAndSpeed(doc)
            drawPage6LifetimeFree(doc)

            FileOutputStream(file).use { out ->
                doc.writeTo(out)
            }
        } finally {
            doc.close()
        }
        return file
    }

    private fun newPage(doc: PdfDocument, pageNum: Int): PdfDocument.Page {
        val info = PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create()
        return doc.startPage(info)
    }

    private fun drawFooter(canvas: Canvas, pageNum: Int, total: Int = 6) {
        val linePaint = Paint().apply {
            color = DIVIDER
            strokeWidth = 1f
        }
        canvas.drawLine(MARGIN_X, PAGE_H - 56f, PAGE_W - MARGIN_X, PAGE_H - 56f, linePaint)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = SLATE
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        canvas.drawText("PDF Reader Free  ·  PR369", MARGIN_X, PAGE_H - 36f, paint)
        val numText = "Page $pageNum of $total"
        val tw = paint.measureText(numText)
        canvas.drawText(numText, PAGE_W - MARGIN_X - tw, PAGE_H - 36f, paint)
    }

    private fun drawPageHeaderBadge(canvas: Canvas, label: String, y: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = VERMILION
            textSize = 10f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = 0.08f
        }
        canvas.drawText(label.uppercase(), MARGIN_X, y, paint)
    }

    private fun drawWrappedParagraph(
        canvas: Canvas,
        text: String,
        startX: Float,
        startY: Float,
        maxWidth: Float,
        paint: Paint,
        lineHeight: Float
    ): Float {
        val words = text.split(" ")
        val line = StringBuilder()
        var y = startY
        for (word in words) {
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (paint.measureText(candidate) > maxWidth && line.isNotEmpty()) {
                canvas.drawText(line.toString(), startX, y, paint)
                y += lineHeight
                line.clear()
                line.append(word)
            } else {
                line.clear()
                line.append(candidate)
            }
        }
        if (line.isNotEmpty()) {
            canvas.drawText(line.toString(), startX, y, paint)
            y += lineHeight
        }
        return y
    }

    private fun bodyPaint(size: Float = 12f, color: Int = INK): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

    private fun headingPaint(size: Float = 24f, color: Int = INK): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

    private fun drawPage1Cover(doc: PdfDocument) {
        val page = newPage(doc, 1)
        val c = page.canvas

        // Subtle warm top editorial band
        val bandPaint = Paint().apply { color = VERMILION }
        c.drawRect(0f, 0f, PAGE_W.toFloat(), 14f, bandPaint)

        // Company label
        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = VERMILION
            textSize = 12f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = 0.14f
        }
        c.drawText("PR369  ·  OFFICIAL USER MANUAL", MARGIN_X, 96f, brandPaint)

        // Title
        val title = headingPaint(38f)
        c.drawText("PDF Reader Free", MARGIN_X, 152f, title)

        val subtitle = bodyPaint(16f, SLATE)
        drawWrappedParagraph(
            c,
            "Lightweight, super-fast document reading engineered for everyday speed, instant search, and zero clutter.",
            MARGIN_X,
            190f,
            PAGE_W - MARGIN_X * 2,
            subtitle,
            24f
        )

        // Lifetime Free Card
        val cardRect = RectF(MARGIN_X, 268f, PAGE_W - MARGIN_X, 344f)
        c.drawRoundRect(cardRect, 12f, 12f, Paint().apply { color = EMERALD_BG })
        c.drawText("LIFETIME FREE GUARANTEE", MARGIN_X + 22f, 298f, headingPaint(12f, EMERALD))
        c.drawText(
            "Every feature in this app is unlocked forever. No subscriptions, no ads, no accounts.",
            MARGIN_X + 22f,
            322f,
            bodyPaint(11.5f, INK)
        )

        // Table of Contents box
        val tocPaint = Paint().apply { color = PAPER_TINT }
        c.drawRoundRect(RectF(MARGIN_X, 392f, PAGE_W - MARGIN_X, 650f), 12f, 12f, tocPaint)
        c.drawText("Inside This Quick Guide", MARGIN_X + 24f, 430f, headingPaint(16f))

        val items = listOf(
            "01  Instant Search & Finder" to "Page 2",
            "02  Up & Down Page Navigation" to "Page 3",
            "03  Precision Zoom Controls" to "Page 4",
            "04  Privacy, Speed & Night Mode" to "Page 5",
            "05  PR369 Lifetime Free Promise" to "Page 6"
        )
        var y = 472f
        val linePaint = Paint().apply { color = DIVIDER; strokeWidth = 0.8f }
        items.forEachIndexed { idx, (label, pg) ->
            c.drawText(label, MARGIN_X + 24f, y, bodyPaint(13f, INK))
            val pgPaint = bodyPaint(12f, VERMILION)
            c.drawText(pg, PAGE_W - MARGIN_X - 24f - pgPaint.measureText(pg), y, pgPaint)
            if (idx < items.lastIndex) {
                c.drawLine(MARGIN_X + 24f, y + 14f, PAGE_W - MARGIN_X - 24f, y + 14f, linePaint)
            }
            y += 38f
        }

        // Tip callout
        val tipY = 708f
        c.drawText(
            "Try it now: Tap the Search icon above and search for \"zoom\" or \"PR369\".",
            MARGIN_X,
            tipY,
            bodyPaint(12f, SLATE)
        )

        drawFooter(c, 1)
        doc.finishPage(page)
    }

    private fun drawPage2SearchGuide(doc: PdfDocument) {
        val page = newPage(doc, 2)
        val c = page.canvas
        drawPageHeaderBadge(c, "Chapter 01  ·  Finder", 74f)
        c.drawText("Instant Search & Finder", MARGIN_X, 112f, headingPaint(26f))

        var y = 152f
        val bp = bodyPaint(12.5f)
        y = drawWrappedParagraph(
            c,
            "Finding a quote, invoice number, or keyword inside a long contract takes milliseconds. Tap the Search magnifying glass in the top bar to open the inline Finder bar.",
            MARGIN_X, y, PAGE_W - MARGIN_X * 2, bp, 20f
        )

        // Highlight illustration box
        y += 22f
        val boxRect = RectF(MARGIN_X, y, PAGE_W - MARGIN_X, y + 112f)
        c.drawRoundRect(boxRect, 10f, 10f, Paint().apply { color = PAPER_TINT })
        c.drawText("Sample Highlighted Match Preview:", MARGIN_X + 20f, y + 32f, headingPaint(12f, SLATE))
        // Highlight bar behind word "search"
        c.drawRoundRect(RectF(MARGIN_X + 124f, y + 54f, MARGIN_X + 178f, y + 76f), 4f, 4f, Paint().apply { color = HIGHLIGHT })
        c.drawText("Fast on-device  search  highlights every match across pages.", MARGIN_X + 20f, y + 70f, bodyPaint(13f, INK))
        c.drawText("Use the Up and Down finder arrows to jump match by match.", MARGIN_X + 20f, y + 96f, bodyPaint(11f, SLATE))

        y += 146f
        c.drawText("Key Search Capabilities", MARGIN_X, y, headingPaint(16f))
        y += 28f

        val bullets = listOf(
            "Case-insensitive full-text search across every page of your PDF document.",
            "Live match counter displays your exact position such as 1 / 8 while you type.",
            "Previous and Next finder buttons scroll straight to the highlighted match.",
            "Tap \"View all matches\" to inspect context snippets grouped by page number.",
            "All search indexing stays 100% private on your device with zero cloud uploads."
        )
        for (b in bullets) {
            c.drawCircle(MARGIN_X + 6f, y - 4f, 3f, Paint().apply { color = VERMILION })
            y = drawWrappedParagraph(c, b, MARGIN_X + 20f, y, PAGE_W - MARGIN_X * 2 - 20f, bp, 19f)
            y += 10f
        }

        drawFooter(c, 2)
        doc.finishPage(page)
    }

    private fun drawPage3NavigationGuide(doc: PdfDocument) {
        val page = newPage(doc, 3)
        val c = page.canvas
        drawPageHeaderBadge(c, "Chapter 02  ·  Navigation", 74f)
        c.drawText("Up & Down Page Navigation", MARGIN_X, 112f, headingPaint(26f))

        var y = 152f
        val bp = bodyPaint(12.5f)
        y = drawWrappedParagraph(
            c,
            "Whether you prefer smooth vertical scrolling or crisp one-tap page stepping, PDF Reader Free keeps page navigation effortless and thumb-friendly.",
            MARGIN_X, y, PAGE_W - MARGIN_X * 2, bp, 20f
        )

        y += 24f
        val cards = listOf(
            "Previous Page (Up Arrow)" to "Step cleanly to the top of the preceding page. Ideal for re-reading diagrams, clauses, or study notes without losing focus.",
            "Next Page (Down Arrow)" to "Advance instantaneously to the next page. Combined with background bitmap caching, pages appear with zero stutter.",
            "Jump to Page Pill" to "Tap the page indicator (for example, 3 / 6) centered in the bottom control bar to enter any exact page number and leap directly there.",
            "Reading Progress Memory" to "Every document automatically remembers the last page you were reading so you can pick up right where you left off."
        )
        for ((title, desc) in cards) {
            c.drawRoundRect(RectF(MARGIN_X, y, PAGE_W - MARGIN_X, y + 86f), 10f, 10f, Paint().apply { color = PAPER_TINT })
            c.drawText(title, MARGIN_X + 20f, y + 30f, headingPaint(14f, VERMILION))
            drawWrappedParagraph(c, desc, MARGIN_X + 20f, y + 52f, PAGE_W - MARGIN_X * 2 - 40f, bodyPaint(11.5f, INK), 17f)
            y += 104f
        }

        drawFooter(c, 3)
        doc.finishPage(page)
    }

    private fun drawPage4ZoomGuide(doc: PdfDocument) {
        val page = newPage(doc, 4)
        val c = page.canvas
        drawPageHeaderBadge(c, "Chapter 03  ·  Zoom", 74f)
        c.drawText("Precision Zoom Controls", MARGIN_X, 112f, headingPaint(26f))

        var y = 152f
        val bp = bodyPaint(12.5f)
        y = drawWrappedParagraph(
            c,
            "Inspect fine print, architectural drawings, spreadsheets, or textbook footnotes with razor-sharp zoom rendering. As soon as you zoom in, pages re-render at higher resolution so text remains crisp.",
            MARGIN_X, y, PAGE_W - MARGIN_X * 2, bp, 20f
        )

        y += 28f
        c.drawText("Zoom Shortcuts & Gestures", MARGIN_X, y, headingPaint(16f))
        y += 28f

        val rows = listOf(
            "Zoom In (+)" to "Increases magnification smoothly in 25% steps up to 400%.",
            "Zoom Out (-)" to "Decreases magnification down to 75% to preview layout density.",
            "Tap Zoom % Pill" to "Resets immediately back to 100% Fit Width mode.",
            "Pinch Gesture" to "Use two fingers anywhere on the document for fluid continuous zoom.",
            "Double-Tap Page" to "Quickly toggles between 100% overview and 220% close-up reading."
        )
        val divPaint = Paint().apply { color = DIVIDER; strokeWidth = 0.8f }
        for ((k, v) in rows) {
            c.drawText(k, MARGIN_X, y, headingPaint(12.5f, INK))
            y = drawWrappedParagraph(c, v, MARGIN_X + 150f, y, PAGE_W - MARGIN_X * 2 - 150f, bodyPaint(12f, SLATE), 18f)
            c.drawLine(MARGIN_X, y + 6f, PAGE_W - MARGIN_X, y + 6f, divPaint)
            y += 24f
        }

        y += 28f
        c.drawRoundRect(RectF(MARGIN_X, y, PAGE_W - MARGIN_X, y + 84f), 10f, 10f, Paint().apply { color = PAPER_TINT })
        c.drawText("Pro Tip: Distraction-Free Mode", MARGIN_X + 20f, y + 30f, headingPaint(13f, INK))
        drawWrappedParagraph(
            c,
            "Single-tap anywhere on a page to hide the top and bottom toolbars for an uninterrupted edge-to-edge reading experience. Tap again to bring controls back.",
            MARGIN_X + 20f, y + 52f, PAGE_W - MARGIN_X * 2 - 40f, bodyPaint(11.5f, SLATE), 17f
        )

        drawFooter(c, 4)
        doc.finishPage(page)
    }

    private fun drawPage5PrivacyAndSpeed(doc: PdfDocument) {
        val page = newPage(doc, 5)
        val c = page.canvas
        drawPageHeaderBadge(c, "Chapter 04  ·  Performance", 74f)
        c.drawText("Privacy, Speed & Night Mode", MARGIN_X, 112f, headingPaint(26f))

        var y = 152f
        val bp = bodyPaint(12.5f)
        y = drawWrappedParagraph(
            c,
            "PDF Reader Free by PR369 is built on Android's native PDF rendering engine with a lean memory-managed LRU bitmap cache. That means instant startup, tiny footprint, and silky scrolling even on older devices.",
            MARGIN_X, y, PAGE_W - MARGIN_X * 2, bp, 20f
        )

        y += 28f
        c.drawText("Zero Broad Storage Permissions", MARGIN_X, y, headingPaint(16f, INK))
        y += 22f
        y = drawWrappedParagraph(
            c,
            "We use Android's modern Storage Access Framework. You choose exactly which PDF files to open — the app never scans your private photos, downloads, or personal folders.",
            MARGIN_X, y, PAGE_W - MARGIN_X * 2, bp, 19f
        )

        y += 28f
        c.drawText("Offline & Private by Design", MARGIN_X, y, headingPaint(16f, INK))
        y += 22f
        y = drawWrappedParagraph(
            c,
            "Your documents stay on your phone at all times. There are no analytics trackers, no background telemetry services, and no cloud uploads required to open, zoom, or search any file.",
            MARGIN_X, y, PAGE_W - MARGIN_X * 2, bp, 19f
        )

        y += 28f
        c.drawText("Comfortable Night Invert Mode", MARGIN_X, y, headingPaint(16f, INK))
        y += 22f
        y = drawWrappedParagraph(
            c,
            "Reading late at night? Tap the Contrast / Night icon in the reader toolbar to softly invert bright white pages into soothing dark charcoal ink for reduced eye strain.",
            MARGIN_X, y, PAGE_W - MARGIN_X * 2, bp, 19f
        )

        drawFooter(c, 5)
        doc.finishPage(page)
    }

    private fun drawPage6LifetimeFree(doc: PdfDocument) {
        val page = newPage(doc, 6)
        val c = page.canvas
        drawPageHeaderBadge(c, "Chapter 05  ·  PR369", 74f)
        c.drawText("Lifetime Free Promise", MARGIN_X, 112f, headingPaint(26f))

        val card = RectF(MARGIN_X, 148f, PAGE_W - MARGIN_X, 340f)
        c.drawRoundRect(card, 14f, 14f, Paint().apply { color = EMERALD_BG })
        c.drawText("VERIFIED LIFETIME FREE", MARGIN_X + 28f, 190f, headingPaint(15f, EMERALD))

        val pledges = listOf(
            "1.  Forever Free — zero monthly fees, zero annual renewals, zero surprise upgrades.",
            "2.  No Ads — clean reading surfaces without banners or pop-up interruptions.",
            "3.  Full Feature Access — instant search, zoom, navigation, and night invert included.",
            "4.  Built by PR369 — crafted for clarity, reliability, and lasting simplicity."
        )
        var py = 228f
        for (p in pledges) {
            c.drawText(p, MARGIN_X + 28f, py, bodyPaint(12f, INK))
            py += 26f
        }

        var y = 390f
        c.drawText("Opening Your Own PDFs", MARGIN_X, y, headingPaint(16f))
        y += 24f
        y = drawWrappedParagraph(
            c,
            "Return to your library screen and tap the \"Open PDF\" button to browse documents from internal storage, SD cards, or cloud providers linked to your Android file picker. You can also tap any PDF file in your file manager or email app and choose PDF Reader Free.",
            MARGIN_X, y, PAGE_W - MARGIN_X * 2, bodyPaint(12.5f), 20f
        )

        y += 38f
        c.drawText("Thank you for choosing PDF Reader Free by PR369.", MARGIN_X, y, headingPaint(15f, VERMILION))

        drawFooter(c, 6)
        doc.finishPage(page)
    }
}
