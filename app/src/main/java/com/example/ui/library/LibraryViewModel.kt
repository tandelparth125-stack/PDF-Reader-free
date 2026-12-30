package com.example.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.RecentPdfEntity
import com.example.data.RecentPdfRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LibraryUiState(
    val documents: List<RecentPdfEntity> = emptyList(),
    val filterQuery: String = "",
    val isLoading: Boolean = true,
    val missingFileCandidate: RecentPdfEntity? = null,
    val showLifetimeDialog: Boolean = false
)

class LibraryViewModel(
    private val repository: RecentPdfRepository
) : ViewModel() {

    private val filterQuery = MutableStateFlow("")
    private val isSeeded = MutableStateFlow(false)
    private val missingFileCandidate = MutableStateFlow<RecentPdfEntity?>(null)
    private val showLifetimeDialog = MutableStateFlow(false)

    val uiState: StateFlow<LibraryUiState> = combine(
        repository.recentDocuments,
        filterQuery,
        isSeeded,
        missingFileCandidate,
        showLifetimeDialog
    ) { docs, query, seeded, missing, showDialog ->
        val filtered = if (query.isBlank()) {
            docs
        } else {
            val needle = query.trim().lowercase()
            docs.filter { it.displayName.lowercase().contains(needle) }
        }
        LibraryUiState(
            documents = filtered,
            filterQuery = query,
            isLoading = !seeded && docs.isEmpty(),
            missingFileCandidate = missing,
            showLifetimeDialog = showDialog
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = LibraryUiState()
    )

    init {
        viewModelScope.launch {
            repository.ensureSampleGuideSeeded()
            isSeeded.value = true
        }
    }

    fun updateFilterQuery(query: String) {
        filterQuery.value = query
    }

    fun togglePin(entity: RecentPdfEntity) {
        viewModelScope.launch {
            repository.togglePin(entity)
        }
    }

    fun removeRecent(entity: RecentPdfEntity) {
        viewModelScope.launch {
            repository.deleteRecent(entity.uriString)
        }
    }

    fun checkAndOpenRecent(entity: RecentPdfEntity, onValid: (RecentPdfEntity) -> Unit) {
        viewModelScope.launch {
            if (entity.isBundledSample) {
                val sample = repository.getOrCreateSampleGuideEntity()
                onValid(sample)
                return@launch
            }
            if (repository.isUriAccessible(entity.uriString)) {
                onValid(entity)
            } else {
                missingFileCandidate.value = entity
            }
        }
    }

    fun openSampleGuide(onReady: (RecentPdfEntity) -> Unit) {
        viewModelScope.launch {
            val entity = repository.getOrCreateSampleGuideEntity()
            onReady(entity)
        }
    }

    fun registerPickedPdf(uri: Uri, onReady: (RecentPdfEntity) -> Unit) {
        viewModelScope.launch {
            val entity = repository.registerOpenedDocument(uri, takePersistablePermission = true)
            if (entity != null) {
                onReady(entity)
            }
        }
    }

    fun dismissMissingFileDialog() {
        missingFileCandidate.value = null
    }

    fun setLifetimeDialogVisible(visible: Boolean) {
        showLifetimeDialog.value = visible
    }

    class Factory(private val repository: RecentPdfRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LibraryViewModel(repository) as T
        }
    }
}
