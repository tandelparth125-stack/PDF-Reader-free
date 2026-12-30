package com.example.converter

import java.io.File

enum class ConversionTool(
    val id: String,
    val outputExtension: String,
    val outputMimeType: String,
    val inputMimeTypes: Array<String>
) {
    PDF_TO_WORD(
        id = "pdf_to_word",
        outputExtension = "docx",
        outputMimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        inputMimeTypes = arrayOf("application/pdf")
    ),
    WORD_TO_PDF(
        id = "word_to_pdf",
        outputExtension = "pdf",
        outputMimeType = "application/pdf",
        inputMimeTypes = arrayOf(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/msword",
            "application/octet-stream"
        )
    ),
    PDF_TO_EXCEL(
        id = "pdf_to_excel",
        outputExtension = "xlsx",
        outputMimeType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        inputMimeTypes = arrayOf("application/pdf")
    ),
    EXCEL_TO_PDF(
        id = "excel_to_pdf",
        outputExtension = "pdf",
        outputMimeType = "application/pdf",
        inputMimeTypes = arrayOf(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.ms-excel",
            "application/octet-stream"
        )
    ),
    PDF_TO_IMAGE(
        id = "pdf_to_image",
        outputExtension = "zip",
        outputMimeType = "application/zip",
        inputMimeTypes = arrayOf("application/pdf")
    )
}

enum class ExportImageFormat(val extension: String, val mimeType: String, val label: String) {
    PNG("png", "image/png", "PNG"),
    JPG("jpg", "image/jpeg", "JPG")
}

enum class ExportImageQuality(val dpi: Int, val targetWidthPx: Int, val label: String) {
    STANDARD(150, 1240, "150 DPI"),
    HIGH(220, 1820, "220 DPI"),
    ULTRA(300, 2480, "300 DPI")
}

data class ConvertedFileItem(
    val file: File,
    val displayName: String,
    val extension: String,
    val mimeType: String,
    val sizeBytes: Long,
    val createdAt: Long,
    val isImageBundle: Boolean = false,
    val imageFiles: List<File> = emptyList()
)

data class ConversionResult(
    val outputFile: File,
    val mimeType: String,
    val summary: String,
    val imageFiles: List<File> = emptyList()
)
