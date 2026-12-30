package com.example

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Transform
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.converter.ConversionTool
import com.example.data.RecentPdfEntity
import com.example.ui.components.LifetimeFreeDialog
import com.example.ui.library.LibraryScreen
import com.example.ui.library.LibraryViewModel
import com.example.ui.reader.ReaderScreen
import com.example.ui.reader.ReaderViewModel
import com.example.ui.theme.PdfReaderTheme
import com.example.ui.tools.ConversionErrorDialog
import com.example.ui.tools.ConversionSuccessDialog
import com.example.ui.tools.ConvertOptionsSheet
import com.example.ui.tools.ConvertingProgressDialog
import com.example.ui.tools.ReaderConvertSheet
import com.example.ui.tools.ToolsScreen
import com.example.ui.tools.ToolsViewModel
import java.io.File

private enum class HomeTab { LIBRARY, CONVERT }

class MainActivity : ComponentActivity() {

    private val appContainer by lazy { (application as PdfReaderApp).container }

    private val libraryViewModel: LibraryViewModel by viewModels {
        LibraryViewModel.Factory(appContainer.recentPdfRepository)
    }

    private val readerViewModel: ReaderViewModel by viewModels {
        ReaderViewModel.Factory(
            context = applicationContext,
            repository = appContainer.recentPdfRepository,
            preferences = appContainer.readerPreferences
        )
    }

    private val toolsViewModel: ToolsViewModel by viewModels {
        ToolsViewModel.Factory(
            context = applicationContext,
            converterManager = appContainer.converterManager,
            recentPdfRepository = appContainer.recentPdfRepository
        )
    }

    private var activeDocument by mutableStateOf<RecentPdfEntity?>(null)
    private var pendingExternalPdfUri by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            PdfReaderTheme {
                PdfReaderHost(
                    libraryViewModel = libraryViewModel,
                    readerViewModel = readerViewModel,
                    toolsViewModel = toolsViewModel,
                    activeDocument = activeDocument,
                    pendingExternalPdfUri = pendingExternalPdfUri,
                    onConsumeExternalUri = { pendingExternalPdfUri = null },
                    onOpenDocument = { entity ->
                        activeDocument = entity
                        readerViewModel.openDocument(entity)
                    },
                    onCloseDocument = {
                        readerViewModel.closeDocument()
                        activeDocument = null
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            intent.data?.let { uri ->
                pendingExternalPdfUri = uri
            }
        }
    }
}

@Composable
private fun PdfReaderHost(
    libraryViewModel: LibraryViewModel,
    readerViewModel: ReaderViewModel,
    toolsViewModel: ToolsViewModel,
    activeDocument: RecentPdfEntity?,
    pendingExternalPdfUri: Uri?,
    onConsumeExternalUri: () -> Unit,
    onOpenDocument: (RecentPdfEntity) -> Unit,
    onCloseDocument: () -> Unit
) {
    val context = LocalContext.current
    val libraryState by libraryViewModel.uiState.collectAsStateWithLifecycle()
    val readerState by readerViewModel.uiState.collectAsStateWithLifecycle()
    val toolsState by toolsViewModel.uiState.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(HomeTab.LIBRARY) }
    var showReaderConvertSheet by remember { mutableStateOf(false) }
    var pendingSaveFile by remember { mutableStateOf<Pair<File, String>?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    val noAppMsg = stringResource(R.string.error_no_app_to_open)

    // Display transient toast/snackbar messages from conversion or save actions
    LaunchedEffect(toolsState.toastMessage) {
        val msg = toolsState.toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        toolsViewModel.consumeToastMessage()
    }

    // Handle external PDF opened via ACTION_VIEW from email/file manager/browser
    LaunchedEffect(pendingExternalPdfUri) {
        val uri = pendingExternalPdfUri ?: return@LaunchedEffect
        libraryViewModel.registerPickedPdf(uri) { entity ->
            onOpenDocument(entity)
        }
        onConsumeExternalUri()
    }

    // Zero-permission Android Storage Access Framework PDF picker for Library
    val openPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            libraryViewModel.registerPickedPdf(uri) { entity ->
                onOpenDocument(entity)
            }
        }
    }

    // Dynamic SAF source picker for whichever conversion tool is currently open
    val converterSourcePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            toolsViewModel.onSourceFilePicked(uri)
        }
    }

    // SAF "Save As" document creator (works across API 24-37 with zero storage permissions!)
    val saveAsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { activityResult ->
        val destUri = activityResult.data?.data
        val source = pendingSaveFile
        pendingSaveFile = null
        if (destUri != null && source != null) {
            toolsViewModel.saveFileToSafUri(source.first, destUri)
        }
    }

    fun launchSaveAs(file: File, mimeType: String) {
        pendingSaveFile = file to mimeType
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = mimeType
            putExtra(Intent.EXTRA_TITLE, file.name)
        }
        saveAsLauncher.launch(intent)
    }

    fun openFileSmart(file: File, mimeType: String) {
        if (file.extension.equals("pdf", ignoreCase = true)) {
            libraryViewModel.registerPickedPdf(Uri.fromFile(file)) { entity ->
                onOpenDocument(entity)
            }
        } else {
            try {
                val viewIntent = toolsViewModel.createOpenIntent(file, mimeType)
                context.startActivity(Intent.createChooser(viewIntent, file.name))
            } catch (_: ActivityNotFoundException) {
                toolsViewModel.showToast(noAppMsg)
            } catch (_: Throwable) {
                toolsViewModel.showToast(noAppMsg)
            }
        }
    }

    fun shareFile(file: File, mimeType: String) {
        runCatching {
            val intent = toolsViewModel.createShareIntent(file, mimeType)
            context.startActivity(Intent.createChooser(intent, file.name))
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Crossfade(
            targetState = activeDocument != null,
            animationSpec = tween(durationMillis = 220),
            label = "screen_crossfade"
        ) { isReading ->
            if (isReading) {
                ReaderScreen(
                    uiState = readerState,
                    getCachedPage = readerViewModel::getCachedPage,
                    getBestCachedFallback = readerViewModel::getBestCachedFallback,
                    renderPage = readerViewModel::renderPage,
                    onBack = onCloseDocument,
                    onToggleControls = readerViewModel::toggleControlsVisible,
                    onVisiblePageChanged = readerViewModel::onVisiblePageChanged,
                    onGoToPage = readerViewModel::goToPage,
                    onPreviousPage = readerViewModel::previousPage,
                    onNextPage = readerViewModel::nextPage,
                    onConsumeScrollRequest = readerViewModel::consumeScrollRequest,
                    onZoomIn = readerViewModel::zoomIn,
                    onZoomOut = readerViewModel::zoomOut,
                    onResetZoom = readerViewModel::resetZoom,
                    onZoomScaleChange = readerViewModel::setZoomScale,
                    onToggleNightInvert = readerViewModel::toggleNightInvert,
                    onOpenConvertSheet = { showReaderConvertSheet = true },
                    onOpenSearch = readerViewModel::openSearch,
                    onCloseSearch = readerViewModel::closeSearch,
                    onSearchQueryChange = readerViewModel::updateSearchQuery,
                    onSubmitSearch = readerViewModel::submitSearchNow,
                    onPreviousMatch = readerViewModel::previousMatch,
                    onNextMatch = readerViewModel::nextMatch,
                    onSelectMatch = readerViewModel::selectMatch,
                    onSetSearchResultsSheetVisible = readerViewModel::setSearchResultsSheetVisible,
                    onSetGoToPageDialogVisible = readerViewModel::setGoToPageDialogVisible,
                    onSetDetailsDialogVisible = readerViewModel::setDetailsDialogVisible,
                    onSetLifetimeDialogVisible = readerViewModel::setLifetimeDialogVisible
                )
            } else {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                    bottomBar = {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 2.dp
                        ) {
                            NavigationBarItem(
                                selected = currentTab == HomeTab.LIBRARY,
                                onClick = { currentTab = HomeTab.LIBRARY },
                                icon = {
                                    Icon(
                                        imageVector = if (currentTab == HomeTab.LIBRARY) {
                                            Icons.Rounded.Description
                                        } else {
                                            Icons.Outlined.Description
                                        },
                                        contentDescription = stringResource(R.string.nav_library)
                                    )
                                },
                                label = { Text(stringResource(R.string.nav_library)) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                ),
                                modifier = Modifier.testTag("nav_tab_library")
                            )
                            NavigationBarItem(
                                selected = currentTab == HomeTab.CONVERT,
                                onClick = {
                                    toolsViewModel.refreshConvertedFiles()
                                    currentTab = HomeTab.CONVERT
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (currentTab == HomeTab.CONVERT) {
                                            Icons.Rounded.Transform
                                        } else {
                                            Icons.Outlined.Transform
                                        },
                                        contentDescription = stringResource(R.string.nav_tools)
                                    )
                                },
                                label = { Text(stringResource(R.string.nav_tools)) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                ),
                                modifier = Modifier.testTag("nav_tab_convert")
                            )
                        }
                    }
                ) { innerPadding ->
                    Crossfade(
                        targetState = currentTab,
                        animationSpec = tween(durationMillis = 180),
                        label = "home_tab_crossfade",
                        modifier = Modifier.padding(innerPadding)
                    ) { tab ->
                        when (tab) {
                            HomeTab.LIBRARY -> LibraryScreen(
                                uiState = libraryState,
                                onOpenPdfPicker = {
                                    openPdfLauncher.launch(arrayOf("application/pdf"))
                                },
                                onDocumentClick = { entity ->
                                    libraryViewModel.checkAndOpenRecent(entity) { validEntity ->
                                        onOpenDocument(validEntity)
                                    }
                                },
                                onFilterQueryChange = libraryViewModel::updateFilterQuery,
                                onTogglePin = libraryViewModel::togglePin,
                                onRemoveRecent = libraryViewModel::removeRecent,
                                onOpenSampleGuide = {
                                    libraryViewModel.openSampleGuide { entity ->
                                        onOpenDocument(entity)
                                    }
                                },
                                onDismissMissingFile = libraryViewModel::dismissMissingFileDialog,
                                onShowLifetimeDialog = libraryViewModel::setLifetimeDialogVisible
                            )

                            HomeTab.CONVERT -> ToolsScreen(
                                uiState = toolsState,
                                onToolClick = { tool ->
                                    toolsViewModel.openToolConfigurator(tool)
                                },
                                onOpenConvertedFile = { item ->
                                    openFileSmart(item.file, item.mimeType)
                                },
                                onSaveConvertedFile = { item ->
                                    launchSaveAs(item.file, item.mimeType)
                                },
                                onSaveImagesToGallery = { item ->
                                    toolsViewModel.saveImagesToGallery(item.imageFiles)
                                },
                                onShareConvertedFile = { item ->
                                    shareFile(item.file, item.mimeType)
                                },
                                onDeleteConvertedFile = toolsViewModel::deleteConvertedFile,
                                onBadgeClick = { toolsViewModel.setLifetimeDialogVisible(true) }
                            )
                        }
                    }
                }
            }
        }
    }

    // --- Shared Converter Sheets & Dialogs (accessible from BOTH Tools tab AND Reader screen!) ---

    if (showReaderConvertSheet) {
        val currentMeta = readerState.metadata
        if (currentMeta != null) {
            ReaderConvertSheet(
                documentName = currentMeta.displayName,
                onSelectTool = { tool: ConversionTool ->
                    toolsViewModel.openToolConfigurator(
                        tool = tool,
                        preselectedUri = Uri.parse(currentMeta.uriString),
                        preselectedName = currentMeta.displayName
                    )
                },
                onDismiss = { showReaderConvertSheet = false }
            )
        }
    }

    toolsState.configuringTool?.let { tool ->
        ConvertOptionsSheet(
            tool = tool,
            selectedFileName = toolsState.selectedSourceName,
            imageFormat = toolsState.imageFormat,
            imageQuality = toolsState.imageQuality,
            imagePageRange = toolsState.imagePageRange,
            excelCombineSheets = toolsState.excelCombineSheets,
            onPickFile = {
                converterSourcePicker.launch(tool.inputMimeTypes)
            },
            onUseSampleGuide = toolsViewModel::useSampleGuideForTool,
            onImageFormatChange = toolsViewModel::setImageFormat,
            onImageQualityChange = toolsViewModel::setImageQuality,
            onImagePageRangeChange = toolsViewModel::setImagePageRange,
            onExcelCombineSheetsChange = toolsViewModel::setExcelCombineSheets,
            onStartConvert = toolsViewModel::startConfiguredConversion,
            onDismiss = toolsViewModel::dismissToolConfigurator
        )
    }

    if (toolsState.isConverting) {
        ConvertingProgressDialog(
            tool = toolsState.convertingTool,
            progressFraction = toolsState.progressFraction,
            statusMessage = toolsState.statusMessage,
            onCancel = toolsViewModel::cancelConversion
        )
    }

    toolsState.latestResult?.let { result ->
        ConversionSuccessDialog(
            result = result,
            onOpen = { openFileSmart(result.outputFile, result.mimeType) },
            onSaveAs = { launchSaveAs(result.outputFile, result.mimeType) },
            onSaveToGallery = { toolsViewModel.saveImagesToGallery(result.imageFiles) },
            onShare = { shareFile(result.outputFile, result.mimeType) },
            onDismiss = toolsViewModel::dismissResultDialog
        )
    }

    toolsState.errorMessage?.let { err ->
        ConversionErrorDialog(
            rawError = err,
            onDismiss = toolsViewModel::dismissErrorDialog
        )
    }

    if (toolsState.showLifetimeDialog) {
        LifetimeFreeDialog(onDismiss = { toolsViewModel.setLifetimeDialogVisible(false) })
    }
}
