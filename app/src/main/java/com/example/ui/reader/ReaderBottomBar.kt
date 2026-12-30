package com.example.ui.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import kotlin.math.roundToInt

/**
 * Clean floating bottom dock providing instant Up/Down page navigation,
 * tap-to-jump page indicator, and Zoom Out / % / Zoom In controls.
 * Every control strictly honors 48.dp minimum interactive touch targets.
 */
@Composable
fun ReaderBottomBar(
    currentPage: Int,
    pageCount: Int,
    zoomScale: Float,
    canGoPrevious: Boolean,
    canGoNext: Boolean,
    canZoomOut: Boolean,
    canZoomIn: Boolean,
    onPreviousPage: () -> Unit,
    onNextPage: () -> Unit,
    onJumpToPageClick: () -> Unit,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    onResetZoom: () -> Unit,
    modifier: Modifier = Modifier
) {
    val zoomPercent = (zoomScale * 100f).roundToInt()

    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 6.dp,
            tonalElevation = 3.dp,
            modifier = Modifier.widthIn(max = 460.dp)
        ) {
            Row(
                modifier = Modifier
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                // --- UP / DOWN PAGE NAVIGATION ---
                IconButton(
                    onClick = onPreviousPage,
                    enabled = canGoPrevious,
                    modifier = Modifier.testTag("nav_page_up_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowUp,
                        contentDescription = stringResource(R.string.cd_prev_page),
                        tint = if (canGoPrevious) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f)
                        },
                        modifier = Modifier.size(24.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onJumpToPageClick)
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .testTag("page_indicator_pill"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (pageCount > 0) "${currentPage + 1} / $pageCount" else "—",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }

                IconButton(
                    onClick = onNextPage,
                    enabled = canGoNext,
                    modifier = Modifier.testTag("nav_page_down_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.cd_next_page),
                        tint = if (canGoNext) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f)
                        },
                        modifier = Modifier.size(24.dp)
                    )
                }

                // Hairline divider separating navigation and zoom groups
                VerticalDivider(
                    modifier = Modifier
                        .height(24.dp)
                        .padding(horizontal = 2.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                // --- ZOOM OUT / % / ZOOM IN ---
                IconButton(
                    onClick = onZoomOut,
                    enabled = canZoomOut,
                    modifier = Modifier.testTag("zoom_out_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Remove,
                        contentDescription = stringResource(R.string.cd_zoom_out),
                        tint = if (canZoomOut) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f)
                        },
                        modifier = Modifier.size(22.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onResetZoom)
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                        .testTag("zoom_reset_pill"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "$zoomPercent%",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = if (zoomPercent != 100) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1
                    )
                }

                IconButton(
                    onClick = onZoomIn,
                    enabled = canZoomIn,
                    modifier = Modifier.testTag("zoom_in_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.cd_zoom_in),
                        tint = if (canZoomIn) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.30f)
                        },
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}
