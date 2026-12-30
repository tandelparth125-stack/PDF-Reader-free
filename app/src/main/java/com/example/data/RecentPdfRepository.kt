package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.net.toUri
import com.example.pdf.PdfDocumentEngine
import com.example.pdf.SamplePdfGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File

class RecentPdfRepository(
    private val context: Context,
    private val dao: RecentPdfDao,
    private val preferences: ReaderPreferences
) {
    val recentDocuments: Flow<List<RecentPdfEntity>> = dao.observeAll()

    suspend fun ensureSampleGuideSeeded() = withContext(Dispatchers.IO) {
        val alreadySeeded = preferences.sampleSeededFlow.first()
        val sampleFile = SamplePdfGenerator.getOrCreateSampleFile(context)
        if (!alreadySeeded) {
            val sampleUri = Uri.fromFile(sampleFile).toString()
            val pageCount = PdfDocumentEngine.inspectPageCount(context, Uri.fromFile(sampleFile))
                .coerceAtLeast(1)
            dao.upsert(
                RecentPdfEntity(
                    uriString = sampleUri,
                    displayName = "PR369 Quick Start Guide.pdf",
                    pageCount = pageCount,
                    lastPage = 0,
                    fileSizeBytes = sampleFile.length(),
                    lastOpenedAt = System.currentTimeMillis(),
                    isPinned = false,
                    isBundledSample = true
                )
            )
            preferences.markSampleSeeded()
        }
    }

    suspend fun getOrCreateSampleGuideEntity(): RecentPdfEntity = withContext(Dispatchers.IO) {
        val sampleFile = SamplePdfGenerator.getOrCreateSampleFile(context)
        val sampleUri = Uri.fromFile(sampleFile).toString()
        val existing = dao.getByUri(sampleUri)
        if (existing != null) return@withContext existing

        val pageCount = PdfDocumentEngine.inspectPageCount(context, Uri.fromFile(sampleFile))
            .coerceAtLeast(1)
        val entity = RecentPdfEntity(
            uriString = sampleUri,
            displayName = "PR369 Quick Start Guide.pdf",
            pageCount = pageCount,
            lastPage = 0,
            fileSizeBytes = sampleFile.length(),
            lastOpenedAt = System.currentTimeMillis(),
            isPinned = false,
            isBundledSample = true
        )
        dao.upsert(entity)
        entity
    }

    suspend fun registerOpenedDocument(
        uri: Uri,
        takePersistablePermission: Boolean = true
    ): RecentPdfEntity? = withContext(Dispatchers.IO) {
        if (takePersistablePermission && uri.scheme == "content") {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
        }

        val (name, size) = queryDisplayNameAndSize(uri)
        val existing = dao.getByUri(uri.toString())
        val pageCount = PdfDocumentEngine.inspectPageCount(context, uri)
            .takeIf { it > 0 } ?: existing?.pageCount ?: 1

        val entity = RecentPdfEntity(
            uriString = uri.toString(),
            displayName = name,
            pageCount = pageCount,
            lastPage = existing?.lastPage ?: 0,
            fileSizeBytes = if (size > 0L) size else existing?.fileSizeBytes ?: 0L,
            lastOpenedAt = System.currentTimeMillis(),
            isPinned = existing?.isPinned ?: false,
            isBundledSample = existing?.isBundledSample ?: false
        )
        dao.upsert(entity)
        entity
    }

    suspend fun getByUri(uriString: String): RecentPdfEntity? = dao.getByUri(uriString)

    suspend fun updatePageCount(uriString: String, pageCount: Int) {
        val existing = dao.getByUri(uriString) ?: return
        if (existing.pageCount != pageCount && pageCount > 0) {
            dao.upsert(existing.copy(pageCount = pageCount, lastOpenedAt = System.currentTimeMillis()))
        }
    }

    suspend fun updateProgress(uriString: String, pageIndex: Int) {
        dao.updateProgress(uriString, pageIndex, System.currentTimeMillis())
    }

    suspend fun togglePin(entity: RecentPdfEntity) {
        dao.updatePinned(entity.uriString, !entity.isPinned)
    }

    suspend fun deleteRecent(uriString: String) {
        dao.deleteByUri(uriString)
    }

    fun isUriAccessible(uriString: String): Boolean {
        val uri = uriString.toUri()
        return if (uri.scheme == "file") {
            uri.path?.let { File(it).exists() } ?: false
        } else {
            runCatching {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
            }.getOrDefault(false)
        }
    }

    private fun queryDisplayNameAndSize(uri: Uri): Pair<String, Long> {
        if (uri.scheme == "file") {
            val file = uri.path?.let { File(it) }
            return Pair(file?.name ?: "Document.pdf", file?.length() ?: 0L)
        }
        var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "Document.pdf"
        var fileSize = 0L
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx)
                    }
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        fileSize = cursor.getLong(sizeIdx)
                    }
                }
            }
        }
        if (!displayName.endsWith(".pdf", ignoreCase = true)) {
            displayName = "$displayName.pdf"
        }
        return Pair(displayName, fileSize)
    }
}
