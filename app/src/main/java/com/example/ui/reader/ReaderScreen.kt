package com.example.ui.reader

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.pdf.PageDimensions
import com.example.pdf.SearchMatch
import com.example.ui.components.DocumentDetailsDialog
import com.example.ui.components.GoToPageDialog
import com.example.ui.components.LifetimeFreeDialog
import com.example.ui.theme.LocalPdfExtraColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs
import kotlin.math.roundToInt

// Soft dark-reading inversion matrix that reduces harsh white glare while keeping legibility crisp
private val NightInvertColorFilter = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            -0.88f, 0f, 0f, 0f, 232f,
            0f, -0.88f, 0f, 0f, 230f,
            0f, 0f, -0.88f, 0f, 224f,
            0f, 0f, 0f, 1f, 0f
        )
    )
)

@Composable
fun ReaderScreen(
    uiState: ReaderUiState,
    getCachedPage: (pageIndex: Int, targetWidthPx: Int) -> Bitmap?,
    getBestCachedFallback: (pageIndex: Int) -> Bitmap?,
    renderPage: suspend (pageIndex: Int, targetWidthPx: Int) -> Bitmap?,
    onBack: () -> Unit,
    onToggleControls: () -> Unit,
    onVisiblePageChanged: (Int) -> Unit,
    onGoToPage: (Int) -> Unit,
    onPreviousPage: () -> Unit,
    onNextPage: () -> Unit,
    onConsumeScrollRequest: (Long) -> Unit,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onResetZoom: () -> Unit,
    onZoomScaleChange: (Float) -> Unit,
    onToggleNightInvert: () -> Unit,
    onOpenConvertSheet: () -> Unit,
    onOpenSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onPreviousMatch: () -> Unit,
    onNextMatch: () -> Unit,
    onSelectMatch: (Int) -> Unit,
    onSetSearchResultsSheetVisible: (Boolean) -> Unit,
    onSetGoToPageDialogVisible: (Boolean) -> Unit,
    onSetDetailsDialogVisible: (Boolean) -> Unit,
    onSetLifetimeDialogVisible: (Boolean) -> Unit
) {
    // Handle system back gesture: close search bar first before leaving reader
    BackHandler {
        when {
            uiState.showSearchResultsSheet -> onSetSearchResultsSheetVisible(false)
            uiState.isSearchActive -> onCloseSearch()
            else -> onBack()
        }
    }

    val extraColors = LocalPdfExtraColors.current
    val listState = rememberLazyListState()
    val density = LocalDensity.current

    // Horizontal pan offset when zoomed in beyond Fit Width (1.0x)
    var panOffsetX by remember { mutableFloatStateOf(0f) }

    // Group matches by page for O(1) lookup during page recomposition
    val matchesByPage = remember(uiState.searchMatches) {
        uiState.searchMatches.groupBy { it.pageIndex }
    }
    val activeMatchGlobalIndex = uiState.activeMatch?.globalIndex ?: -1

    // Reset horizontal pan when zoom returns to fit-width
    LaunchedEffect(uiState.zoomScale) {
        if (uiState.zoomScale <= 1.02f) {
            panOffsetX = 0f
        }
    }

    // Track most prominent visible page as user scrolls
    LaunchedEffect(listState) {
        snapshotFlow {
            val layoutInfo = listState.layoutInfo
            val visible = layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) return@snapshotFlow 0
            val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
            visible.minByOrNull { abs((it.offset + it.size / 2) - viewportCenter) }?.index ?: 0
        }
            .distinctUntilChanged()
            .collect { index -> onVisiblePageChanged(index) }
    }

    // Execute one-shot jump requests from Up/Down buttons, Go-to-Page dialog, or Search hits
    LaunchedEffect(uiState.scrollRequest) {
        val req = uiState.scrollRequest ?: return@LaunchedEffect
        val targetIndex = req.pageIndex.coerceIn(0, (uiState.pageCount - 1).coerceAtLeast(0))
        if (uiState.pageCount > 0) {
            val estimatedItemHeightPx = with(density) { 520.dp.toPx() * uiState.zoomScale }
            val scrollOffset = if (req.topFraction > 0.08f) {
                ((req.topFraction - 0.18f).coerceAtLeast(0f) * estimatedItemHeightPx).roundToInt()
            } else {
                0
            }
            listState.scrollToItem(targetIndex, scrollOffset)
        }
        onConsumeScrollRequest(req.id)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(extraColors.readerCanvas)
    ) {
        when {
            uiState.isOpening -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = uiState.metadata?.displayName ?: stringResource(R.string.app_name),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }

            uiState.errorMessage != null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(48.dp)
                        )
                        Text(
                            text = if (uiState.errorMessage == "PASSWORD_PROTECTED") {
                                stringResource(R.string.error_password_protected)
                            } else {
                                stringResource(R.string.error_open_pdf)
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center
                        )
                        Button(onClick = onBack) {
                            Text(stringResource(R.string.cd_back))
                        }
                    }
                }
            }

            else -> {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val containerWidthPx = with(density) { maxWidth.toPx() }
                    val horizontalPaddingDp = 10.dp
                    val basePageWidthDp = (maxWidth - horizontalPaddingDp * 2).coerceAtLeast(180.dp)
                    val basePageWidthPx = with(density) { basePageWidthDp.toPx() }

                    // Clamp horizontal pan so page never disappears offscreen
                    val currentZoomState by rememberUpdatedState(uiState.zoomScale)
                    val maxPanPx = ((basePageWidthPx * uiState.zoomScale) - containerWidthPx)
                        .coerceAtLeast(0f) / 2f

                    // Debounced target render width for crisp zoomed re-rendering without lag
                    var renderScale by remember { mutableFloatStateOf(1.0f) }
                    LaunchedEffect(uiState.zoomScale) {
                        if (abs(uiState.zoomScale - renderScale) > 0.08f) {
                            delay(200L)
                            renderScale = uiState.zoomScale
                        }
                    }

                    val targetRenderWidthPx by remember(basePageWidthPx, renderScale) {
                        derivedStateOf {
                            val qualityMultiplier = 1.35f
                            (basePageWidthPx * renderScale * qualityMultiplier)
                                .roundToInt()
                                .coerceIn(480, 2400)
                        }
                    }

                    // Keep vertical scrolling fluid while supporting 2-finger pinch-zoom + 1-finger pan when zoomed
                    val gestureModifier = Modifier
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = { onToggleControls() },
                                onDoubleTap = {
                                    if (currentZoomState > 1.25f) {
                                        onResetZoom()
                                        panOffsetX = 0f
                                    } else {
                                        onZoomScaleChange(2.2f)
                                    }
                                }
                            )
                        }
                        .pointerInput(maxPanPx) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                do {
                                    val event = awaitPointerEvent()
                                    val pointerCount = event.changes.count { it.pressed }
                                    if (pointerCount >= 2) {
                                        val zoomChange = event.calculateZoom()
                                        val panChange = event.calculatePan()
                                        val centroidSize = event.calculateCentroidSize(useCurrent = false)
                                        if (centroidSize > 0f && abs(zoomChange - 1f) > 0.005f) {
                                            val newScale = (currentZoomState * zoomChange)
                                                .coerceIn(ReaderViewModel.MIN_ZOOM, ReaderViewModel.MAX_ZOOM)
                                            onZoomScaleChange(newScale)
                                            val dynamicMaxPan = ((basePageWidthPx * newScale) - containerWidthPx)
                                                .coerceAtLeast(0f) / 2f
                                            panOffsetX = (panOffsetX + panChange.x)
                                                .coerceIn(-dynamicMaxPan, dynamicMaxPan)
                                            event.changes.forEach { it.consume() }
                                        }
                                    } else if (pointerCount == 1 && currentZoomState > 1.03f) {
                                        val panChange = event.calculatePan()
                                        // Only intercept strongly horizontal drags so vertical scrolling stays effortless
                                        if (abs(panChange.x) > abs(panChange.y) * 1.15f && abs(panChange.x) > 1.5f) {
                                            panOffsetX = (panOffsetX + panChange.x)
                                                .coerceIn(-maxPanPx, maxPanPx)
                                            event.changes.forEach { it.consume() }
                                        }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }

                    val topPadding = when {
                        uiState.isSearchActive && uiState.searchQuery.isNotBlank() -> 152.dp
                        uiState.isSearchActive -> 108.dp
                        else -> 98.dp
                    }

                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(
                            top = topPadding,
                            bottom = 112.dp,
                            start = horizontalPaddingDp,
                            end = horizontalPaddingDp
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxSize()
                            .then(gestureModifier)
                            .testTag("pdf_page_list")
                    ) {
                        itemsIndexed(
                            items = uiState.pageDimensions,
                            key = { index, _ -> index }
                        ) { pageIndex, dims ->
                            val scaledWidthDp = basePageWidthDp * uiState.zoomScale
                            val pageMatches = matchesByPage[pageIndex].orEmpty()

                            PdfPageItem(
                                pageIndex = pageIndex,
                                totalPages = uiState.pageCount,
                                dimensions = dims,
                                displayWidthDp = scaledWidthDp,
                                targetRenderWidthPx = targetRenderWidthPx,
                                panOffsetX = panOffsetX,
                                nightInvertEnabled = uiState.nightInvertEnabled,
                                pageMatches = pageMatches,
                                activeMatchGlobalIndex = activeMatchGlobalIndex,
                                getCachedPage = getCachedPage,
                                getBestCachedFallback = getBestCachedFallback,
                                renderPage = renderPage
                            )
                        }
                    }
                }
            }
        }

        // Top Bar overlay (slides away cleanly in distraction-free mode)
        AnimatedVisibility(
            visible = uiState.controlsVisible || uiState.isSearchActive,
            enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            ReaderTopBar(
                uiState = uiState,
                onBack = onBack,
                onOpenSearch = onOpenSearch,
                onCloseSearch = onCloseSearch,
                onSearchQueryChange = onSearchQueryChange,
                onSubmitSearch = onSubmitSearch,
                onPreviousMatch = onPreviousMatch,
                onNextMatch = onNextMatch,
                onShowAllMatches = { onSetSearchResultsSheetVisible(true) },
                onToggleNightInvert = onToggleNightInvert,
                onConvertClick = onOpenConvertSheet,
                onShowDetails = { onSetDetailsDialogVisible(true) },
                onShowLifetimeInfo = { onSetLifetimeDialogVisible(true) }
            )
        }

        // Bottom Floating Control Dock: Up/Down Page Nav + Zoom In/Out
        AnimatedVisibility(
            visible = uiState.controlsVisible && !uiState.isOpening && uiState.errorMessage == null,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            ReaderBottomBar(
                currentPage = uiState.currentPage,
                pageCount = uiState.pageCount,
                zoomScale = uiState.zoomScale,
                canGoPrevious = uiState.canGoPreviousPage,
                canGoNext = uiState.canGoNextPage,
                canZoomOut = uiState.canZoomOut,
                canZoomIn = uiState.canZoomIn,
                onPreviousPage = onPreviousPage,
                onNextPage = onNextPage,
                onJumpToPageClick = { onSetGoToPageDialogVisible(true) },
                onZoomOut = onZoomOut,
                onZoomIn = onZoomIn,
                onResetZoom = onResetZoom
            )
        }
    }

    // Dialogs & Bottom Sheet
    if (uiState.showGoToPageDialog && uiState.pageCount > 0) {
        GoToPageDialog(
            currentPage = uiState.currentPage,
            pageCount = uiState.pageCount,
            onDismiss = { onSetGoToPageDialogVisible(false) },
            onGoToPage = onGoToPage
        )
    }

    if (uiState.showDetailsDialog) {
        uiState.metadata?.let { meta ->
            DocumentDetailsDialog(
                metadata = meta,
                currentPage = uiState.currentPage,
                onDismiss = { onSetDetailsDialogVisible(false) },
                onShowLifetimeInfo = { onSetLifetimeDialogVisible(true) }
            )
        }
    }

    if (uiState.showLifetimeDialog) {
        LifetimeFreeDialog(onDismiss = { onSetLifetimeDialogVisible(false) })
    }

    if (uiState.showSearchResultsSheet) {
        SearchResultsSheet(
            matches = uiState.searchMatches,
            activeMatchIndex = uiState.activeMatchIndex,
            onSelectMatch = onSelectMatch,
            onDismiss = { onSetSearchResultsSheetVisible(false) }
        )
    }
}

@Composable
private fun PdfPageItem(
    pageIndex: Int,
    totalPages: Int,
    dimensions: PageDimensions,
    displayWidthDp: androidx.compose.ui.unit.Dp,
    targetRenderWidthPx: Int,
    panOffsetX: Float,
    nightInvertEnabled: Boolean,
    pageMatches: List<SearchMatch>,
    activeMatchGlobalIndex: Int,
    getCachedPage: (pageIndex: Int, targetWidthPx: Int) -> Bitmap?,
    getBestCachedFallback: (pageIndex: Int) -> Bitmap?,
    renderPage: suspend (pageIndex: Int, targetWidthPx: Int) -> Bitmap?
) {
    val extraColors = LocalPdfExtraColors.current
    var bitmap by remember(pageIndex) {
        mutableStateOf(
            getCachedPage(pageIndex, targetRenderWidthPx) ?: getBestCachedFallback(pageIndex)
        )
    }

    LaunchedEffect(pageIndex, targetRenderWidthPx) {
        val exact = getCachedPage(pageIndex, targetRenderWidthPx)
        if (exact != null) {
            bitmap = exact
        } else {
            val rendered = renderPage(pageIndex, targetRenderWidthPx)
            if (rendered != null) bitmap = rendered
        }
    }

    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (nightInvertEnabled) Color(0xFF1A1B1E) else Color.White,
        shadowElevation = 3.dp,
        modifier = Modifier
            .width(displayWidthDp)
            .aspectRatio(dimensions.aspectRatio)
            .graphicsLayer {
                translationX = panOffsetX
            }
            .testTag("pdf_page_$pageIndex")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val bmp = bitmap
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = stringResource(R.string.page_label, pageIndex + 1),
                    contentScale = ContentScale.FillBounds,
                    colorFilter = if (nightInvertEnabled) NightInvertColorFilter else null,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            // Real-time highlight overlay for every search match on this page
            if (pageMatches.isNotEmpty()) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    for (match in pageMatches) {
                        val isActive = match.globalIndex == activeMatchGlobalIndex
                        val fillColor = if (isActive) {
                            extraColors.matchActiveHighlight.copy(alpha = 0.52f)
                        } else {
                            extraColors.matchHighlight.copy(alpha = 0.42f)
                        }
                        for (rect in match.matchRects) {
                            val left = rect.left * w
                            val top = rect.top * h
                            val rectW = ((rect.right - rect.left) * w).coerceAtLeast(6f)
                            val rectH = ((rect.bottom - rect.top) * h).coerceAtLeast(10f)
                            val corner = CornerRadius(4f, 4f)
                            drawRoundRect(
                                color = fillColor,
                                topLeft = Offset(left, top),
                                size = Size(rectW, rectH),
                                cornerRadius = corner
                            )
                            if (isActive) {
                                drawRoundRect(
                                    color = extraColors.matchActiveBorder,
                                    topLeft = Offset(left, top),
                                    size = Size(rectW, rectH),
                                    cornerRadius = corner,
                                    style = Stroke(width = 2.5f)
                                )
                            }
                        }
                    }
                }
            }

            // Subtle corner page badge for effortless scanning
            Surface(
                shape = RoundedCornerShape(topStart = 8.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                modifier = Modifier.align(Alignment.BottomEnd)
            ) {
                Text(
                    text = "${pageIndex + 1}/$totalPages",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
        }
    }
}
