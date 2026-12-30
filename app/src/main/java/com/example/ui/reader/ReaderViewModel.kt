package com.example.ui.reader

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.ReaderPreferences
import com.example.data.RecentPdfEntity
import com.example.data.RecentPdfRepository
import com.example.pdf.DocumentMetadata
import com.example.pdf.PageDimensions
import com.example.pdf.PdfDocumentEngine
import com.example.pdf.PdfTextSearchEngine
import com.example.pdf.SearchIndexState
import com.example.pdf.SearchMatch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.abs

data class ScrollRequest(
    val id: Long,
    val pageIndex: Int,
    val topFraction: Float = 0f
)

data class ReaderUiState(
    val isOpening: Boolean = true,
    val errorMessage: String? = null,
    val metadata: DocumentMetadata? = null,
    val pageDimensions: List<PageDimensions> = emptyList(),
    val currentPage: Int = 0,
    val zoomScale: Float = 1.0f,
    val controlsVisible: Boolean = true,
    val nightInvertEnabled: Boolean = false,
    // Search & finder state
    val isSearchActive: Boolean = false,
    val searchQuery: String = "",
    val searchIndexState: SearchIndexState = SearchIndexState.Idle,
    val isSearching: Boolean = false,
    val searchMatches: List<SearchMatch> = emptyList(),
    val activeMatchIndex: Int = -1,
    val showSearchResultsSheet: Boolean = false,
    // Dialog states
    val showGoToPageDialog: Boolean = false,
    val showDetailsDialog: Boolean = false,
    val showLifetimeDialog: Boolean = false,
    // One-shot scroll trigger
    val scrollRequest: ScrollRequest? = null
) {
    val pageCount: Int
        get() = pageDimensions.size

    val activeMatch: SearchMatch?
        get() = searchMatches.getOrNull(activeMatchIndex)

    val canGoPreviousPage: Boolean
        get() = currentPage > 0

    val canGoNextPage: Boolean
        get() = currentPage < pageCount - 1

    val canZoomIn: Boolean
        get() = zoomScale < ReaderViewModel.MAX_ZOOM - 0.01f

    val canZoomOut: Boolean
        get() = zoomScale > ReaderViewModel.MIN_ZOOM + 0.01f
}

class ReaderViewModel(
    appContext: Context,
    private val repository: RecentPdfRepository,
    private val preferences: ReaderPreferences
) : ViewModel() {

    private val engine = PdfDocumentEngine(appContext)
    private val searchEngine = PdfTextSearchEngine()

    private val _uiState = MutableStateFlow(ReaderUiState())
    val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()

    private var openJob: Job? = null
    private var indexJob: Job? = null
    private var searchJob: Job? = null
    private var persistProgressJob: Job? = null
    private var scrollRequestCounter = 0L

    init {
        viewModelScope.launch {
            preferences.nightInvertFlow.collect { enabled ->
                _uiState.update { it.copy(nightInvertEnabled = enabled) }
            }
        }
    }

    fun openDocument(entity: RecentPdfEntity) {
        openJob?.cancel()
        indexJob?.cancel()
        searchJob?.cancel()
        searchEngine.clear()

        _uiState.update {
            ReaderUiState(
                isOpening = true,
                nightInvertEnabled = it.nightInvertEnabled,
                metadata = DocumentMetadata(
                    uriString = entity.uriString,
                    displayName = entity.displayName,
                    pageCount = entity.pageCount,
                    fileSizeBytes = entity.fileSizeBytes,
                    lastOpenedAt = System.currentTimeMillis()
                )
            )
        }

        openJob = viewModelScope.launch {
            val uri: Uri = entity.uriString.toUri()
            val result = engine.open(uri)
            result.fold(
                onSuccess = { count ->
                    val safeInitialPage = entity.lastPage.coerceIn(0, (count - 1).coerceAtLeast(0))
                    val dims = engine.pageDimensions
                    repository.updatePageCount(entity.uriString, count)

                    _uiState.update { state ->
                        state.copy(
                            isOpening = false,
                            errorMessage = null,
                            metadata = state.metadata?.copy(pageCount = count),
                            pageDimensions = dims,
                            currentPage = safeInitialPage,
                            zoomScale = 1.0f,
                            searchIndexState = SearchIndexState.Indexing(0, count),
                            scrollRequest = if (safeInitialPage > 0) {
                                ScrollRequest(++scrollRequestCounter, safeInitialPage, 0f)
                            } else {
                                null
                            }
                        )
                    }

                    // Index document text progressively in background without blocking Page 1 rendering
                    engine.searchableFile?.let { file ->
                        startIndexing(file, count)
                    } ?: run {
                        _uiState.update { it.copy(searchIndexState = SearchIndexState.Unavailable) }
                    }
                },
                onFailure = { error ->
                    val isPassword = error.javaClass.simpleName.contains("Security", ignoreCase = true) ||
                        (error.message?.contains("password", ignoreCase = true) == true)
                    _uiState.update {
                        it.copy(
                            isOpening = false,
                            errorMessage = if (isPassword) "PASSWORD_PROTECTED" else "CORRUPT_OR_UNAVAILABLE",
                            searchIndexState = SearchIndexState.Unavailable
                        )
                    }
                }
            )
        }
    }

    private fun startIndexing(file: java.io.File, totalPages: Int) {
        indexJob?.cancel()
        indexJob = viewModelScope.launch {
            _uiState.update { it.copy(searchIndexState = SearchIndexState.Indexing(0, totalPages)) }
            val state = searchEngine.indexDocument(file) { indexed, total ->
                _uiState.update { current ->
                    current.copy(searchIndexState = SearchIndexState.Indexing(indexed, total))
                }
            }
            _uiState.update { it.copy(searchIndexState = state) }

            // Automatically run any query the user already typed while indexing was in flight
            val pendingQuery = _uiState.value.searchQuery
            if (state is SearchIndexState.Ready && pendingQuery.isNotBlank()) {
                executeSearch(pendingQuery, jumpToFirst = true)
            }
        }
    }

    fun getCachedPage(pageIndex: Int, targetWidthPx: Int): Bitmap? {
        return engine.getCachedPage(pageIndex, targetWidthPx)
    }

    fun getBestCachedFallback(pageIndex: Int): Bitmap? {
        return engine.getBestCachedFallback(pageIndex)
    }

    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int): Bitmap? {
        return engine.renderPage(pageIndex, targetWidthPx)
    }

    fun toggleControlsVisible() {
        _uiState.update { state ->
            if (state.isSearchActive) state else state.copy(controlsVisible = !state.controlsVisible)
        }
    }

    fun onVisiblePageChanged(pageIndex: Int) {
        val state = _uiState.value
        val clamped = pageIndex.coerceIn(0, (state.pageCount - 1).coerceAtLeast(0))
        if (clamped == state.currentPage) return

        _uiState.update { it.copy(currentPage = clamped) }
        val uriString = state.metadata?.uriString ?: return

        persistProgressJob?.cancel()
        persistProgressJob = viewModelScope.launch {
            delay(450L)
            repository.updateProgress(uriString, clamped)
        }
    }

    fun goToPage(pageIndex: Int, topFraction: Float = 0f) {
        val count = _uiState.value.pageCount
        if (count <= 0) return
        val clamped = pageIndex.coerceIn(0, count - 1)
        _uiState.update {
            it.copy(
                currentPage = clamped,
                scrollRequest = ScrollRequest(++scrollRequestCounter, clamped, topFraction)
            )
        }
        val uriString = _uiState.value.metadata?.uriString ?: return
        persistProgressJob?.cancel()
        persistProgressJob = viewModelScope.launch {
            repository.updateProgress(uriString, clamped)
        }
    }

    fun previousPage() {
        val current = _uiState.value.currentPage
        if (current > 0) goToPage(current - 1)
    }

    fun nextPage() {
        val state = _uiState.value
        if (state.currentPage < state.pageCount - 1) goToPage(state.currentPage + 1)
    }

    fun consumeScrollRequest(requestId: Long) {
        _uiState.update { state ->
            if (state.scrollRequest?.id == requestId) state.copy(scrollRequest = null) else state
        }
    }

    fun zoomIn() {
        val current = _uiState.value.zoomScale
        val next = snapZoom((current + ZOOM_STEP).coerceAtMost(MAX_ZOOM))
        _uiState.update { it.copy(zoomScale = next) }
    }

    fun zoomOut() {
        val current = _uiState.value.zoomScale
        val next = snapZoom((current - ZOOM_STEP).coerceAtLeast(MIN_ZOOM))
        _uiState.update { it.copy(zoomScale = next) }
    }

    fun resetZoom() {
        _uiState.update { it.copy(zoomScale = 1.0f) }
    }

    fun setZoomScale(scale: Float) {
        val clamped = scale.coerceIn(MIN_ZOOM, MAX_ZOOM)
        val snapped = if (abs(clamped - 1.0f) < 0.04f) 1.0f else clamped
        _uiState.update { it.copy(zoomScale = snapped) }
    }

    private fun snapZoom(value: Float): Float {
        return (Math.round(value * 20f) / 20f).coerceIn(MIN_ZOOM, MAX_ZOOM)
    }

    fun toggleNightInvert() {
        val next = !_uiState.value.nightInvertEnabled
        viewModelScope.launch {
            preferences.setNightInvert(next)
        }
    }

    // --- Search & Finder ---

    fun openSearch() {
        _uiState.update { it.copy(isSearchActive = true, controlsVisible = true) }
    }

    fun closeSearch() {
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                isSearchActive = false,
                searchQuery = "",
                isSearching = false,
                searchMatches = emptyList(),
                activeMatchIndex = -1,
                showSearchResultsSheet = false
            )
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        searchJob?.cancel()

        if (query.isBlank()) {
            _uiState.update {
                it.copy(
                    isSearching = false,
                    searchMatches = emptyList(),
                    activeMatchIndex = -1
                )
            }
            return
        }

        if (_uiState.value.searchIndexState is SearchIndexState.Ready) {
            searchJob = viewModelScope.launch {
                delay(160L)
                executeSearch(query, jumpToFirst = true)
            }
        }
    }

    fun submitSearchNow() {
        val query = _uiState.value.searchQuery
        if (query.isBlank()) return
        searchJob?.cancel()
        if (_uiState.value.searchIndexState is SearchIndexState.Ready) {
            searchJob = viewModelScope.launch {
                executeSearch(query, jumpToFirst = true)
            }
        }
    }

    private suspend fun executeSearch(query: String, jumpToFirst: Boolean) {
        _uiState.update { it.copy(isSearching = true) }
        val results = searchEngine.search(query)
        val firstIndex = if (results.isNotEmpty()) 0 else -1
        _uiState.update {
            it.copy(
                isSearching = false,
                searchMatches = results,
                activeMatchIndex = firstIndex
            )
        }
        if (jumpToFirst && results.isNotEmpty()) {
            val firstMatch = results[0]
            goToPage(firstMatch.pageIndex, firstMatch.primaryTop)
        }
    }

    fun nextMatch() {
        val matches = _uiState.value.searchMatches
        if (matches.isEmpty()) return
        val next = (_uiState.value.activeMatchIndex + 1) % matches.size
        selectMatch(next)
    }

    fun previousMatch() {
        val matches = _uiState.value.searchMatches
        if (matches.isEmpty()) return
        val prev = if (_uiState.value.activeMatchIndex <= 0) {
            matches.lastIndex
        } else {
            _uiState.value.activeMatchIndex - 1
        }
        selectMatch(prev)
    }

    fun selectMatch(index: Int) {
        val matches = _uiState.value.searchMatches
        if (index !in matches.indices) return
        val match = matches[index]
        _uiState.update {
            it.copy(
                activeMatchIndex = index,
                showSearchResultsSheet = false
            )
        }
        goToPage(match.pageIndex, match.primaryTop)
    }

    fun setSearchResultsSheetVisible(visible: Boolean) {
        _uiState.update { it.copy(showSearchResultsSheet = visible) }
    }

    fun setGoToPageDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showGoToPageDialog = visible) }
    }

    fun setDetailsDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showDetailsDialog = visible) }
    }

    fun setLifetimeDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showLifetimeDialog = visible) }
    }

    fun closeDocument() {
        openJob?.cancel()
        indexJob?.cancel()
        searchJob?.cancel()
        persistProgressJob?.cancel()
        val state = _uiState.value
        val uriString = state.metadata?.uriString
        if (uriString != null && state.pageCount > 0) {
            viewModelScope.launch {
                repository.updateProgress(uriString, state.currentPage)
            }
        }
        searchEngine.clear()
        engine.close()
    }

    override fun onCleared() {
        super.onCleared()
        openJob?.cancel()
        indexJob?.cancel()
        searchJob?.cancel()
        searchEngine.clear()
        engine.close()
    }

    companion object {
        const val MIN_ZOOM = 0.75f
        const val MAX_ZOOM = 4.0f
        const val ZOOM_STEP = 0.25f
    }

    class Factory(
        private val context: Context,
        private val repository: RecentPdfRepository,
        private val preferences: ReaderPreferences
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ReaderViewModel(context.applicationContext, repository, preferences) as T
        }
    }
}
