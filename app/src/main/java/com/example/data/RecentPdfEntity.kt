package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "recent_pdfs")
data class RecentPdfEntity(
    @PrimaryKey
    val uriString: String,
    val displayName: String,
    val pageCount: Int,
    val lastPage: Int = 0,
    val fileSizeBytes: Long = 0L,
    val lastOpenedAt: Long = System.currentTimeMillis(),
    val isPinned: Boolean = false,
    val isBundledSample: Boolean = false
)
