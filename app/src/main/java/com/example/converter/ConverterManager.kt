package com.example.converter

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Coordinates all 5 on-device converters, manages the persistent converted-files vault
 * under filesDir/converted/, and provides safe zero-permission Share, Open, Save As, and
 * Gallery export helpers.
 */
class ConverterManager(private val context: Context) {

    private val convertedDir: File
        get() = File(context.filesDir, "converted").apply { mkdirs() }

    private val pdfToDocx = PdfToDocxConverter(context)
    private val docxToPdf = DocxToPdfConverter(context)
    private val pdfToXlsx = PdfToXlsxConverter(context)
    private val xlsxToPdf = XlsxToPdfConverter(context)
    private val pdfToImage = PdfToImageConverter(context)

    suspend fun convertPdfToWord(
        uri: Uri,
        onProgress: (Float, String) -> Unit
    ): ConversionResult = pdfToDocx.convert(uri, convertedDir, onProgress)

    suspend fun convertWordToPdf(
        uri: Uri,
        onProgress: (Float, String) -> Unit
    ): ConversionResult = docxToPdf.convert(uri, convertedDir, onProgress)

    suspend fun convertPdfToExcel(
        uri: Uri,
        combineSheets: Boolean,
        onProgress: (Float, String) -> Unit
    ): ConversionResult = pdfToXlsx.convert(uri, convertedDir, combineSheets, onProgress)

    suspend fun convertExcelToPdf(
        uri: Uri,
        onProgress: (Float, String) -> Unit
    ): ConversionResult = xlsxToPdf.convert(uri, convertedDir, onProgress)

    suspend fun convertPdfToImages(
        uri: Uri,
        format: ExportImageFormat,
        quality: ExportImageQuality,
        pageRange: String,
        onProgress: (Float, String) -> Unit
    ): ConversionResult = pdfToImage.convert(uri, convertedDir, format, quality, pageRange, onProgress)

    suspend fun listConvertedFiles(): List<ConvertedFileItem> = withContext(Dispatchers.IO) {
        val dir = convertedDir
        val files = dir.listFiles()?.filter { it.isFile } ?: return@withContext emptyList()
        files.sortedByDescending { it.lastModified() }.map { file ->
            val ext = file.extension.lowercase()
            val companionImages = if (ext == "zip") {
                val folder = File(dir, file.nameWithoutExtension)
                folder.listFiles()?.filter {
                    it.isFile && it.extension.lowercase() in setOf("png", "jpg", "jpeg")
                }?.sortedBy { it.name }.orEmpty()
            } else if (ext in setOf("png", "jpg", "jpeg")) {
                listOf(file)
            } else {
                emptyList()
            }

            ConvertedFileItem(
                file = file,
                displayName = file.name,
                extension = ext,
                mimeType = ConverterIoUtils.guessMimeType(file),
                sizeBytes = file.length(),
                createdAt = file.lastModified(),
                isImageBundle = companionImages.isNotEmpty(),
                imageFiles = companionImages
            )
        }
    }

    suspend fun deleteConvertedFile(item: ConvertedFileItem) = withContext(Dispatchers.IO) {
        runCatching { item.file.delete() }
        if (item.extension == "zip") {
            val folder = File(convertedDir, item.file.nameWithoutExtension)
            if (folder.exists() && folder.isDirectory) {
                runCatching { folder.deleteRecursively() }
            }
        }
    }

    suspend fun copyFileToSafUri(sourceFile: File, destUri: Uri): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val out = context.contentResolver.openOutputStream(destUri)
                    ?: throw IllegalStateException("Cannot write to selected location.")
                out.use { stream ->
                    sourceFile.inputStream().use { input ->
                        input.copyTo(stream, bufferSize = 64 * 1024)
                    }
                }
                Unit
            }
        }

    /**
     * Saves PNG/JPG image files directly into Pictures/PDF Reader Free via MediaStore
     * on Android 10+ (API 29+) with zero storage permissions!
     */
    suspend fun saveImagesToGallery(imageFiles: List<File>): Result<Int> =
        withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                return@withContext Result.failure(UnsupportedOperationException("Use Save As on Android 9 or older."))
            }
            runCatching {
                var savedCount = 0
                val resolver = context.contentResolver
                for (img in imageFiles) {
                    val mime = ConverterIoUtils.guessMimeType(img)
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, img.name)
                        put(MediaStore.Images.Media.MIME_TYPE, mime)
                        put(
                            MediaStore.Images.Media.RELATIVE_PATH,
                            "${Environment.DIRECTORY_PICTURES}/PDF Reader Free"
                        )
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        ?: continue
                    resolver.openOutputStream(uri)?.use { out ->
                        img.inputStream().use { input -> input.copyTo(out) }
                    }
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    savedCount++
                }
                savedCount
            }
        }

    fun getShareableUri(file: File): Uri {
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    fun createShareIntent(file: File, mimeType: String): Intent {
        val uri = getShareableUri(file)
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun createOpenIntent(file: File, mimeType: String): Intent {
        val uri = getShareableUri(file)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
