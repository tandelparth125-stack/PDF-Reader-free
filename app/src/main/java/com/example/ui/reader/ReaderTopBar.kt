package com.example.ui.reader

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.pdf.SearchIndexState
import com.example.ui.components.LifetimeFreeBadge

@Composable
fun ReaderTopBar(
    uiState: ReaderUiState,
    onBack: () -> Unit,
    onOpenSearch: () -> Unit,
    onCloseSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onPreviousMatch: () -> Unit,
    onNextMatch: () -> Unit,
    onShowAllMatches: () -> Unit,
    onToggleNightInvert: () -> Unit,
    onConvertClick: () -> Unit,
    onShowDetails: () -> Unit,
    onShowLifetimeInfo: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars)) {
            AnimatedContent(
                targetState = uiState.isSearchActive,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "reader_topbar_mode"
            ) { searchActive ->
                if (searchActive) {
                    FinderBarContent(
                        uiState = uiState,
                        onCloseSearch = onCloseSearch,
                        onSearchQueryChange = onSearchQueryChange,
                        onSubmitSearch = onSubmitSearch,
                        onPreviousMatch = onPreviousMatch,
                        onNextMatch = onNextMatch,
                        onShowAllMatches = onShowAllMatches
                    )
                } else {
                    DefaultBarContent(
                        uiState = uiState,
                        onBack = onBack,
                        onOpenSearch = onOpenSearch,
                        onToggleNightInvert = onToggleNightInvert,
                        onConvertClick = onConvertClick,
                        onShowDetails = onShowDetails,
                        onShowLifetimeInfo = onShowLifetimeInfo
                    )
                }
            }

            // Subtle indexing progress line when background text indexing is running during search
            val idxState = uiState.searchIndexState
            if (uiState.isSearchActive && idxState is SearchIndexState.Indexing && idxState.totalPages > 0) {
                val progress = (idxState.indexedPages.toFloat() / idxState.totalPages.toFloat())
                    .coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { progress },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                )
            } else {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }
    }
}

@Composable
private fun DefaultBarContent(
    uiState: ReaderUiState,
    onBack: () -> Unit,
    onOpenSearch: () -> Unit,
    onToggleNightInvert: () -> Unit,
    onConvertClick: () -> Unit,
    onShowDetails: () -> Unit,
    onShowLifetimeInfo: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.testTag("reader_back_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.cd_back),
                tint = MaterialTheme.colorScheme.onSurface
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onShowLifetimeInfo)
                .padding(horizontal = 6.dp, vertical = 8.dp)
                .testTag("reader_lifetime_badge")
        ) {
            Text(
                text = uiState.metadata?.displayName ?: stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.company_name),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "·",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.lifetime_free_badge),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }

        IconButton(
            onClick = onOpenSearch,
            modifier = Modifier.testTag("reader_search_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = stringResource(R.string.cd_search),
                tint = MaterialTheme.colorScheme.onSurface
            )
        }

        IconButton(
            onClick = onConvertClick,
            modifier = Modifier.testTag("reader_convert_button")
        ) {
            Icon(
                imageVector = Icons.Rounded.Transform,
                contentDescription = stringResource(R.string.cd_convert),
                tint = MaterialTheme.colorScheme.onSurface
            )
        }

        IconButton(
            onClick = onToggleNightInvert,
            modifier = Modifier.testTag("reader_night_invert_button")
        ) {
            Icon(
                imageVector = Icons.Outlined.Contrast,
                contentDescription = stringResource(R.string.cd_rotate_theme),
                tint = if (uiState.nightInvertEnabled) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
        }

        IconButton(
            onClick = onShowDetails,
            modifier = Modifier.testTag("reader_info_button")
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = stringResource(R.string.cd_document_info),
                tint = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun FinderBarContent(
    uiState: ReaderUiState,
    onCloseSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onPreviousMatch: () -> Unit,
    onNextMatch: () -> Unit,
    onShowAllMatches: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onCloseSearch,
                modifier = Modifier.testTag("finder_close_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.cd_close_search),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }

            // Clean search input pill
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .background(
                        MaterialTheme.colorScheme.surfaceVariant,
                        RoundedCornerShape(12.dp)
                    )
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (uiState.searchQuery.isEmpty()) {
                        Text(
                            text = stringResource(R.string.search_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                    BasicTextField(
                        value = uiState.searchQuery,
                        onValueChange = onSearchQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onSubmitSearch() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .testTag("finder_query_input")
                    )
                }

                if (uiState.searchQuery.isNotEmpty()) {
                    val counterText = when {
                        uiState.searchIndexState is SearchIndexState.Indexing -> "…"
                        uiState.isSearching -> "…"
                        uiState.searchMatches.isEmpty() -> "0/0"
                        else -> "${uiState.activeMatchIndex + 1}/${uiState.searchMatches.size}"
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = counterText,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (uiState.searchMatches.isEmpty() && !uiState.isSearching) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                    )
                }
            }

            if (uiState.searchQuery.isNotEmpty()) {
                IconButton(
                    onClick = { onSearchQueryChange("") },
                    modifier = Modifier.testTag("finder_clear_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_clear_search),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Secondary finder control strip: Previous / Next match + View All Matches
        if (uiState.searchQuery.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val statusLabel = when {
                    uiState.searchIndexState is SearchIndexState.Indexing ->
                        stringResource(R.string.indexing_text)
                    uiState.isSearching ->
                        stringResource(R.string.searching_text)
                    uiState.searchMatches.isEmpty() ->
                        stringResource(R.string.search_no_matches)
                    else ->
                        stringResource(R.string.search_results_title, uiState.searchMatches.size)
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (uiState.searchMatches.isNotEmpty()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        IconButton(
                            onClick = onShowAllMatches,
                            modifier = Modifier.testTag("finder_show_all_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.FormatListBulleted,
                                contentDescription = stringResource(R.string.view_all_matches),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    val hasMatches = uiState.searchMatches.isNotEmpty()
                    IconButton(
                        onClick = onPreviousMatch,
                        enabled = hasMatches,
                        modifier = Modifier.testTag("finder_prev_match_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowUp,
                            contentDescription = stringResource(R.string.cd_prev_match),
                            tint = if (hasMatches) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                            }
                        )
                    }
                    IconButton(
                        onClick = onNextMatch,
                        enabled = hasMatches,
                        modifier = Modifier.testTag("finder_next_match_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = stringResource(R.string.cd_next_match),
                            tint = if (hasMatches) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
                            }
                        )
                    }
                }
            }
        }
    }
}
