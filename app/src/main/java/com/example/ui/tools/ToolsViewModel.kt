package com.example.ui.tools

import android.net.Uri
import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.converter.ConversionResult
import com.example.converter.ConversionTool
import com.example.converter.ConvertedFileItem
import com.example.converter.ConverterIoUtils
import com.example.converter.ConverterManager
import com.example.converter.ExportImageFormat
import com.example.converter.ExportImageQuality
import com.example.data.RecentPdfRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class ToolsUiState(
    val convertedFiles: List<ConvertedFileItem> = emptyList(),
    // Tool configuration sheet
    val configuringTool: ConversionTool? = null,
    val selectedSourceUri: Uri? = null,
    val selectedSourceName: String? = null,
    // Tool-specific options
    val imageFormat: ExportImageFormat = ExportImageFormat.PNG,
    val imageQuality: ExportImageQuality = ExportImageQuality.HIGH,
    val imagePageRange: String = "",
    val excelCombineSheets: Boolean = false,
    // Active conversion progress
    val isConverting: Boolean = false,
    val convertingTool: ConversionTool? = null,
    val progressFraction: Float = 0f,
    val statusMessage: String = "",
    // Results & feedback
    val latestResult: ConversionResult? = null,
    val errorMessage: String? = null,
    val toastMessage: String? = null,
    val showLifetimeDialog: Boolean = false
)

class ToolsViewModel(
    private val context: android.content.Context,
    private val converterManager: ConverterManager,
    private val recentPdfRepository: RecentPdfRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ToolsUiState())
    val uiState: StateFlow<ToolsUiState> = _uiState.asStateFlow()

    private var activeJob: Job? = null

    init {
        refreshConvertedFiles()
    }

    fun refreshConvertedFiles() {
        viewModelScope.launch {
            val items = converterManager.listConvertedFiles()
            _uiState.update { it.copy(convertedFiles = items) }
        }
    }

    fun openToolConfigurator(
        tool: ConversionTool,
        preselectedUri: Uri? = null,
        preselectedName: String? = null
    ) {
        val resolvedName = when {
            preselectedName != null -> preselectedName
            preselectedUri != null -> ConverterIoUtils.queryDisplayName(context, preselectedUri)
            else -> null
        }
        _uiState.update {
            it.copy(
                configuringTool = tool,
                selectedSourceUri = preselectedUri,
                selectedSourceName = resolvedName,
                imagePageRange = "",
                errorMessage = null
            )
        }
    }

    fun dismissToolConfigurator() {
        _uiState.update {
            it.copy(
                configuringTool = null,
                selectedSourceUri = null,
                selectedSourceName = null
            )
        }
    }

    fun onSourceFilePicked(uri: Uri) {
        val name = ConverterIoUtils.queryDisplayName(context, uri)
        _uiState.update {
            it.copy(
                selectedSourceUri = uri,
                selectedSourceName = name
            )
        }
    }

    fun useSampleGuideForTool() {
        viewModelScope.launch {
            val sample = recentPdfRepository.getOrCreateSampleGuideEntity()
            _uiState.update {
                it.copy(
                    selectedSourceUri = Uri.parse(sample.uriString),
                    selectedSourceName = sample.displayName
                )
            }
        }
    }

    fun setImageFormat(format: ExportImageFormat) {
        _uiState.update { it.copy(imageFormat = format) }
    }

    fun setImageQuality(quality: ExportImageQuality) {
        _uiState.update { it.copy(imageQuality = quality) }
    }

    fun setImagePageRange(range: String) {
        _uiState.update { it.copy(imagePageRange = range) }
    }

    fun setExcelCombineSheets(combine: Boolean) {
        _uiState.update { it.copy(excelCombineSheets = combine) }
    }

    fun startConfiguredConversion() {
        val state = _uiState.value
        val tool = state.configuringTool ?: return
        val sourceUri = state.selectedSourceUri ?: return

        activeJob?.cancel()
        _uiState.update {
            it.copy(
                configuringTool = null,
                isConverting = true,
                convertingTool = tool,
                progressFraction = 0.05f,
                statusMessage = "Starting…",
                latestResult = null,
                errorMessage = null
            )
        }

        activeJob = viewModelScope.launch {
            try {
                val onProgress: (Float, String) -> Unit = { frac, msg ->
                    _uiState.update { current ->
                        current.copy(progressFraction = frac, statusMessage = msg)
                    }
                }

                val result = when (tool) {
                    ConversionTool.PDF_TO_WORD ->
                        converterManager.convertPdfToWord(sourceUri, onProgress)
                    ConversionTool.WORD_TO_PDF ->
                        converterManager.convertWordToPdf(sourceUri, onProgress)
                    ConversionTool.PDF_TO_EXCEL ->
                        converterManager.convertPdfToExcel(sourceUri, state.excelCombineSheets, onProgress)
                    ConversionTool.EXCEL_TO_PDF ->
                        converterManager.convertExcelToPdf(sourceUri, onProgress)
                    ConversionTool.PDF_TO_IMAGE ->
                        converterManager.convertPdfToImages(
                            uri = sourceUri,
                            format = state.imageFormat,
                            quality = state.imageQuality,
                            pageRange = state.imagePageRange,
                            onProgress = onProgress
                        )
                }

                // If output is a PDF, register it in Recent Documents so it appears right in Library!
                if (result.outputFile.extension.equals("pdf", ignoreCase = true)) {
                    recentPdfRepository.registerOpenedDocument(
                        Uri.fromFile(result.outputFile),
                        takePersistablePermission = false
                    )
                }

                refreshConvertedFiles()
                _uiState.update {
                    it.copy(
                        isConverting = false,
                        convertingTool = null,
                        latestResult = result,
                        selectedSourceUri = null,
                        selectedSourceName = null
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isConverting = false,
                        convertingTool = null,
                        progressFraction = 0f,
                        statusMessage = ""
                    )
                }
            } catch (e: Throwable) {
                val msg = when (e.message) {
                    "LEGACY_DOC" -> "LEGACY_DOC"
                    "LEGACY_XLS" -> "LEGACY_XLS"
                    else -> e.message ?: "Unable to convert this file."
                }
                _uiState.update {
                    it.copy(
                        isConverting = false,
                        convertingTool = null,
                        errorMessage = msg
                    )
                }
            }
        }
    }

    fun cancelConversion() {
        activeJob?.cancel()
        activeJob = null
    }

    fun dismissResultDialog() {
        _uiState.update { it.copy(latestResult = null) }
    }

    fun dismissErrorDialog() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun deleteConvertedFile(item: ConvertedFileItem) {
        viewModelScope.launch {
            converterManager.deleteConvertedFile(item)
            refreshConvertedFiles()
        }
    }

    fun saveFileToSafUri(sourceFile: File, destUri: Uri) {
        viewModelScope.launch {
            val res = converterManager.copyFileToSafUri(sourceFile, destUri)
            _uiState.update {
                it.copy(
                    toastMessage = if (res.isSuccess) "Saved successfully" else "Failed to save file"
                )
            }
        }
    }

    fun saveImagesToGallery(imageFiles: List<File>) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            _uiState.update { it.copy(toastMessage = "Use Save As to export images on this Android version.") }
            return
        }
        viewModelScope.launch {
            val res = converterManager.saveImagesToGallery(imageFiles)
            res.fold(
                onSuccess = { count ->
                    _uiState.update {
                        it.copy(toastMessage = "$count ${if (count == 1) "image" else "images"} saved to Gallery")
                    }
                },
                onFailure = {
                    _uiState.update { it.copy(toastMessage = "Unable to save images to Gallery.") }
                }
            )
        }
    }

    fun consumeToastMessage() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun showToast(message: String) {
        _uiState.update { it.copy(toastMessage = message) }
    }

    fun setLifetimeDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showLifetimeDialog = visible) }
    }

    fun createShareIntent(file: File, mimeType: String) =
        converterManager.createShareIntent(file, mimeType)

    fun createOpenIntent(file: File, mimeType: String) =
        converterManager.createOpenIntent(file, mimeType)

    class Factory(
        private val context: android.content.Context,
        private val converterManager: ConverterManager,
        private val recentPdfRepository: RecentPdfRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ToolsViewModel(context.applicationContext, converterManager, recentPdfRepository) as T
        }
    }
}
