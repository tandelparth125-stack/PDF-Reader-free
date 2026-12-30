package com.example.converter

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.roundToInt

/**
 * High-speed on-device PDF → Image converter using Android's native PdfRenderer.
 * Exports selected pages as lossless PNG or compact JPG images, saving individual files
 * inside a companion folder AND bundling a ready-to-share .zip archive (or single image if 1 page).
 */
class PdfToImageConverter(private val context: Context) {

    suspend fun convert(
        sourceUri: Uri,
        outputDir: File,
        format: ExportImageFormat = ExportImageFormat.PNG,
        quality: ExportImageQuality = ExportImageQuality.HIGH,
        pageRangeInput: String = "",
        onProgress: (fraction: Float, status: String) -> Unit
    ): ConversionResult = withContext(Dispatchers.IO) {
        val rawName = ConverterIoUtils.queryDisplayName(context, sourceUri, "Document.pdf")
        val baseName = ConverterIoUtils.sanitizeBaseName(rawName, "Document")
        val tempPdf = ConverterIoUtils.copyUriToTempFile(context, sourceUri, "pdf")

        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null

        try {
            onProgress(0.05f, "Opening PDF…")
            pfd = ParcelFileDescriptor.open(tempPdf, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)

            val totalPages = renderer.pageCount
            if (totalPages <= 0) throw IllegalStateException("PDF has no pages.")

            val targetIndices = ConverterIoUtils.parsePageRange(pageRangeInput, totalPages)
            val compressFormat = when (format) {
                ExportImageFormat.PNG -> Bitmap.CompressFormat.PNG
                ExportImageFormat.JPG -> Bitmap.CompressFormat.JPEG
            }
            val compressQuality = if (format == ExportImageFormat.PNG) 100 else 90

            val generatedImages = ArrayList<File>(targetIndices.size)

            if (targetIndices.size == 1) {
                // Single-page export: produce a clean standalone PNG/JPG image directly!
                val pageIdx = targetIndices[0]
                onProgress(0.45f, "Rendering page ${pageIdx + 1}…")
                val outImg = ConverterIoUtils.uniqueOutputFile(
                    outputDir,
                    "${baseName}_p${pageIdx + 1}",
                    format.extension
                )
                renderPageToFile(renderer, pageIdx, quality.targetWidthPx, compressFormat, compressQuality, outImg)
                generatedImages.add(outImg)
                onProgress(1f, "Done")
                return@withContext ConversionResult(
                    outputFile = outImg,
                    mimeType = format.mimeType,
                    summary = "Page ${pageIdx + 1} exported as ${format.label} (${quality.label})",
                    imageFiles = generatedImages
                )
            }

            // Multi-page export: save individual images in a sibling folder + bundle into a clean ZIP archive
            val bundleBase = "${baseName}_images_${format.extension}"
            val zipFile = ConverterIoUtils.uniqueOutputFile(outputDir, bundleBase, "zip")
            val imageFolder = File(outputDir, zipFile.nameWithoutExtension).apply { mkdirs() }

            ZipOutputStream(FileOutputStream(zipFile)).use { zip ->
                targetIndices.forEachIndexed { step, pageIdx ->
                    currentCoroutineContext().ensureActive()
                    val pageNum = pageIdx + 1
                    onProgress(
                        0.08f + 0.86f * ((step + 1).toFloat() / targetIndices.size),
                        "Rendering page $pageNum (${step + 1}/${targetIndices.size})…"
                    )
                    val imgFile = File(imageFolder, "${baseName}_page_${pageNum}.${format.extension}")
                    renderPageToFile(
                        renderer,
                        pageIdx,
                        quality.targetWidthPx,
                        compressFormat,
                        compressQuality,
                        imgFile
                    )
                    generatedImages.add(imgFile)

                    zip.putNextEntry(ZipEntry(imgFile.name))
                    imgFile.inputStream().use { input -> input.copyTo(zip) }
                    zip.closeEntry()
                }
            }

            onProgress(1f, "Done")
            ConversionResult(
                outputFile = zipFile,
                mimeType = "application/zip",
                summary = "${generatedImages.size} ${format.label} images (${quality.label}) · bundled as ZIP",
                imageFiles = generatedImages
            )
        } finally {
            runCatching { renderer?.close() }
            runCatching { pfd?.close() }
            runCatching { tempPdf.delete() }
        }
    }

    private fun renderPageToFile(
        renderer: PdfRenderer,
        pageIndex: Int,
        targetWidthPx: Int,
        format: Bitmap.CompressFormat,
        compressQuality: Int,
        destFile: File
    ) {
        renderer.openPage(pageIndex).use { page ->
            val aspect = if (page.width > 0) page.height.toFloat() / page.width.toFloat() else 1.414f
            val w = targetWidthPx.coerceIn(480, 2600)
            val h = (w * aspect).roundToInt().coerceIn(480, 3800)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            try {
                Canvas(bmp).drawColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                FileOutputStream(destFile).use { out ->
                    bmp.compress(format, compressQuality, out)
                }
            } finally {
                bmp.recycle()
            }
        }
    }
}
