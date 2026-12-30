package com.example.pdf

data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

data class PageDimensions(
    val width: Int,
    val height: Int
) {
    val aspectRatio: Float
        get() = if (height > 0) width.toFloat() / height.toFloat() else 0.707f
}

data class SearchMatch(
    val globalIndex: Int,
    val pageIndex: Int,
    val matchRects: List<NormalizedRect>,
    val snippetPrefix: String,
    val matchedText: String,
    val snippetSuffix: String
) {
    val primaryTop: Float
        get() = matchRects.minOfOrNull { it.top } ?: 0f
}

sealed interface SearchIndexState {
    data object Idle : SearchIndexState
    data class Indexing(val indexedPages: Int, val totalPages: Int) : SearchIndexState
    data class Ready(val totalPages: Int, val hasExtractableText: Boolean) : SearchIndexState
    data object Unavailable : SearchIndexState
}

data class DocumentMetadata(
    val uriString: String,
    val displayName: String,
    val pageCount: Int,
    val fileSizeBytes: Long,
    val lastOpenedAt: Long = System.currentTimeMillis()
)
