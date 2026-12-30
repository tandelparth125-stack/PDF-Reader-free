package com.example.converter

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal object ConverterIoUtils {

    fun escapeXml(input: String): String {
        val sb = StringBuilder(input.length + 16)
        for (ch in input) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                '\t', '\n', '\r' -> sb.append(ch)
                else -> {
                    // Strip characters illegal in XML 1.0
                    if (ch.code >= 0x20 || ch.code == 0x09 || ch.code == 0x0A || ch.code == 0x0D) {
                        sb.append(ch)
                    }
                }
            }
        }
        return sb.toString()
    }

    fun colIndexToExcelName(index: Int): String {
        var col = index
        val sb = StringBuilder()
        while (col >= 0) {
            sb.append(('A'.code + (col % 26)).toChar())
            col = col / 26 - 1
        }
        return sb.reverse().toString()
    }

    fun excelColNameToIndex(ref: String): Int {
        var result = 0
        for (ch in ref) {
            if (ch.isLetter()) {
                result = result * 26 + (ch.uppercaseChar() - 'A' + 1)
            } else {
                break
            }
        }
        return (result - 1).coerceAtLeast(0)
    }

    fun sanitizeBaseName(rawName: String, fallback: String = "Document"): String {
        val withoutExt = rawName.substringBeforeLast('.', rawName)
        val cleaned = withoutExt
            .replace(Regex("[^a-zA-Z0-9._\\- ]"), "_")
            .trim()
            .take(60)
        return cleaned.ifEmpty { fallback }
    }

    fun uniqueOutputFile(dir: File, baseName: String, extension: String): File {
        dir.mkdirs()
        var candidate = File(dir, "$baseName.$extension")
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "${baseName}_$counter.$extension")
            counter++
        }
        return candidate
    }

    fun queryDisplayName(context: Context, uri: Uri, fallback: String = "Document"): String {
        if (uri.scheme == "file") {
            return uri.path?.let { File(it).name } ?: fallback
        }
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: fallback
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && !cursor.isNull(idx)) {
                        name = cursor.getString(idx)
                    }
                }
            }
        }
        return name
    }

    fun copyUriToTempFile(context: Context, uri: Uri, suffix: String): File {
        val tempDir = File(context.cacheDir, "converter_tmp").apply { mkdirs() }
        val file = File(tempDir, "input_${System.currentTimeMillis()}.$suffix")
        if (uri.scheme == "file" && uri.path != null) {
            val src = File(uri.path!!)
            if (src.exists()) {
                src.copyTo(file, overwrite = true)
                return file
            }
        }
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Unable to read selected file.")
        input.use { stream ->
            FileOutputStream(file).use { out ->
                stream.copyTo(out, bufferSize = 64 * 1024)
            }
        }
        return file
    }

    fun writeZipTextEntry(zip: ZipOutputStream, entryName: String, content: String) {
        zip.putNextEntry(ZipEntry(entryName))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    fun parsePageRange(input: String, totalPages: Int): List<Int> {
        if (totalPages <= 0) return emptyList()
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return (0 until totalPages).toList()

        val result = sortedSetOf<Int>()
        val parts = trimmed.split(',')
        for (part in parts) {
            val token = part.trim()
            if (token.isEmpty()) continue
            if (token.contains('-')) {
                val bounds = token.split('-')
                if (bounds.size == 2) {
                    val start = bounds[0].trim().toIntOrNull()
                    val end = bounds[1].trim().toIntOrNull()
                    if (start != null && end != null) {
                        val lo = minOf(start, end).coerceIn(1, totalPages)
                        val hi = maxOf(start, end).coerceIn(1, totalPages)
                        for (p in lo..hi) result.add(p - 1)
                    }
                }
            } else {
                token.toIntOrNull()?.let { p ->
                    if (p in 1..totalPages) result.add(p - 1)
                }
            }
        }
        return if (result.isEmpty()) (0 until totalPages).toList() else result.toList()
    }

    fun isZipSignature(file: File): Boolean {
        if (!file.exists() || file.length() < 4) return false
        return runCatching {
            file.inputStream().use { stream ->
                val b0 = stream.read()
                val b1 = stream.read()
                b0 == 0x50 && b1 == 0x4B // 'P', 'K'
            }
        }.getOrDefault(false)
    }

    fun guessMimeType(file: File): String = when (file.extension.lowercase()) {
        "pdf" -> "application/pdf"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "zip" -> "application/zip"
        else -> "application/octet-stream"
    }
}
