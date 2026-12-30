package com.example.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

/**
 * Thread-safe wrapper around Android's native PdfRenderer with an adaptive LRU bitmap cache.
 * Supports super-fast page previews, crisp zoom re-rendering, and zero-leak cleanup.
 */
class PdfDocumentEngine(private val context: Context) : Closeable {

    private val mutex = Mutex()
    private var fileDescriptor: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null
    private var cachedFileForSearch: File? = null
    private var pageDims: List<PageDimensions> = emptyList()
    private var currentUriKey: String = ""

    // Allocate 1/8 of available VM heap (capped at 48 MB) for crisp, fast page scrolling
    private val maxCacheKb = ((Runtime.getRuntime().maxMemory() / 1024L) / 8L)
        .toInt()
        .coerceIn(12 * 1024, 48 * 1024)

    private val bitmapCache = object : LruCache<String, Bitmap>(maxCacheKb) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.byteCount / 1024).coerceAtLeast(1)
        }
    }

    val pageCount: Int
        get() = pageDims.size

    val pageDimensions: List<PageDimensions>
        get() = pageDims

    val searchableFile: File?
        get() = cachedFileForSearch

    suspend fun open(uri: Uri): Result<Int> = withContext(Dispatchers.IO) {
        mutex.withLock {
            closeInternal()
            runCatching {
                val pfd = when (uri.scheme) {
                    "file" -> {
                        val path = uri.path ?: throw IllegalArgumentException("Invalid file path")
                        val file = File(path)
                        cachedFileForSearch = file
                        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                    }
                    else -> {
                        // Copy content stream to a small temp cache file only for PDFBox text search
                        // while opening a direct PFD if possible (fallback to temp file for reliability).
                        val tempFile = copyUriToTempFile(uri)
                        cachedFileForSearch = tempFile
                        ParcelFileDescriptor.open(tempFile, ParcelFileDescriptor.MODE_READ_ONLY)
                    }
                }

                val newRenderer = PdfRenderer(pfd)
                val dims = ArrayList<PageDimensions>(newRenderer.pageCount)
                for (i in 0 until newRenderer.pageCount) {
                    val page = newRenderer.openPage(i)
                    dims.add(PageDimensions(page.width.coerceAtLeast(1), page.height.coerceAtLeast(1)))
                    page.close()
                }

                fileDescriptor = pfd
                renderer = newRenderer
                pageDims = dims
                currentUriKey = uri.toString()
                bitmapCache.evictAll()
                newRenderer.pageCount
            }.onFailure {
                closeInternal()
            }
        }
    }

    private fun copyUriToTempFile(uri: Uri): File {
        val dir = File(context.cacheDir, "active_pdf").apply { mkdirs() }
        // Clean up stale cached files from previously opened documents
        dir.listFiles()?.forEach { file ->
            runCatching { file.delete() }
        }
        val dest = File(dir, "current_document.pdf")
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Cannot read selected PDF stream")
        input.use { stream ->
            FileOutputStream(dest).use { out ->
                stream.copyTo(out, bufferSize = 64 * 1024)
            }
        }
        return dest
    }

    fun getCachedPage(pageIndex: Int, targetWidthPx: Int): Bitmap? {
        val key = cacheKey(pageIndex, targetWidthPx)
        return bitmapCache.get(key)?.takeIf { !it.isRecycled }
    }

    /**
     * Returns the best available cached bitmap for immediate display while a higher-res
     * bitmap renders after pinch/zoom gestures.
     */
    fun getBestCachedFallback(pageIndex: Int): Bitmap? {
        val prefix = "${currentUriKey}#${pageIndex}@"
        var best: Bitmap? = null
        var bestWidth = 0
        for ((key, bmp) in bitmapCache.snapshot()) {
            if (key.startsWith(prefix) && !bmp.isRecycled && bmp.width > bestWidth) {
                best = bmp
                bestWidth = bmp.width
            }
        }
        return best
    }

    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Bitmap? = withContext(Dispatchers.Default) {
        val safeWidth = targetWidthPx.coerceIn(180, 2600)
        val key = cacheKey(pageIndex, safeWidth)
        bitmapCache.get(key)?.let { cached ->
            if (!cached.isRecycled) return@withContext cached
        }

        mutex.withLock {
            bitmapCache.get(key)?.let { cached ->
                if (!cached.isRecycled) return@withLock cached
            }
            val currentRenderer = renderer ?: return@withLock null
            if (pageIndex !in 0 until currentRenderer.pageCount) return@withLock null

            var page: PdfRenderer.Page? = null
            try {
                page = currentRenderer.openPage(pageIndex)
                val aspect = if (page.width > 0) page.height.toFloat() / page.width.toFloat() else 1.414f
                val safeHeight = (safeWidth * aspect).roundToInt().coerceIn(180, 3600)
                val bitmap = Bitmap.createBitmap(safeWidth, safeHeight, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.drawColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmapCache.put(key, bitmap)
                bitmap
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { page?.close() }
            }
        }
    }

    private fun cacheKey(pageIndex: Int, targetWidthPx: Int): String {
        // Bucket widths to multiples of 64px so minor layout jitters hit cache immediately
        val bucket = ((targetWidthPx + 31) / 64) * 64
        return "${currentUriKey}#${pageIndex}@${bucket}"
    }

    private fun closeInternal() {
        runCatching { renderer?.close() }
        renderer = null
        runCatching { fileDescriptor?.close() }
        fileDescriptor = null
        pageDims = emptyList()
        currentUriKey = ""
        cachedFileForSearch = null
        bitmapCache.evictAll()
    }

    override fun close() {
        closeInternal()
    }

    companion object {
        /**
         * Reads page count and optionally renders a tiny crisp cover thumbnail for the library list.
         */
        suspend fun inspectPageCount(context: Context, uri: Uri): Int = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    PdfRenderer(pfd).use { r -> r.pageCount }
                } ?: 0
            }.getOrDefault(0)
        }

        suspend fun renderThumbnail(
            context: Context,
            uri: Uri,
            targetWidthPx: Int = 220
        ): Bitmap? = withContext(Dispatchers.IO) {
            runCatching {
                val pfd = when (uri.scheme) {
                    "file" -> ParcelFileDescriptor.open(File(uri.path!!), ParcelFileDescriptor.MODE_READ_ONLY)
                    else -> context.contentResolver.openFileDescriptor(uri, "r")
                } ?: return@withContext null

                pfd.use { fd ->
                    PdfRenderer(fd).use { renderer ->
                        if (renderer.pageCount <= 0) return@withContext null
                        renderer.openPage(0).use { page ->
                            val aspect = if (page.width > 0) page.height.toFloat() / page.width.toFloat() else 1.414f
                            val w = targetWidthPx.coerceIn(96, 360)
                            val h = (w * aspect).roundToInt().coerceIn(96, 520)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            Canvas(bmp).drawColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            bmp
                        }
                    }
                }
            }.getOrNull()
        }
    }
}
