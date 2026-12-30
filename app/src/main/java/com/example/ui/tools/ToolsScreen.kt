package com.example.ui.tools

import android.os.Build
import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.converter.ConversionTool
import com.example.converter.ConvertedFileItem
import com.example.ui.components.LifetimeFreeBadge
import com.example.ui.components.formatFileSize

private data class ToolCardSpec(
    val tool: ConversionTool,
    val fromLabel: String,
    val toLabel: String,
    val accentColor: Color,
    val accentBg: Color,
    val icon: ImageVector
)

@Composable
fun ToolsScreen(
    uiState: ToolsUiState,
    onToolClick: (ConversionTool) -> Unit,
    onOpenConvertedFile: (ConvertedFileItem) -> Unit,
    onSaveConvertedFile: (ConvertedFileItem) -> Unit,
    onSaveImagesToGallery: (ConvertedFileItem) -> Unit,
    onShareConvertedFile: (ConvertedFileItem) -> Unit,
    onDeleteConvertedFile: (ConvertedFileItem) -> Unit,
    onBadgeClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val toolSpecs = remember {
        listOf(
            ToolCardSpec(
                tool = ConversionTool.PDF_TO_WORD,
                fromLabel = "PDF",
                toLabel = "DOCX",
                accentColor = Color(0xFF1D4ED8),
                accentBg = Color(0xFFDBEAFE),
                icon = Icons.Outlined.Description
            ),
            ToolCardSpec(
                tool = ConversionTool.WORD_TO_PDF,
                fromLabel = "DOCX",
                toLabel = "PDF",
                accentColor = Color(0xFFC8322B),
                accentBg = Color(0xFFFDECEB),
                icon = Icons.Outlined.PictureAsPdf
            ),
            ToolCardSpec(
                tool = ConversionTool.PDF_TO_EXCEL,
                fromLabel = "PDF",
                toLabel = "XLSX",
                accentColor = Color(0xFF0D7A52),
                accentBg = Color(0xFFE2F5EC),
                icon = Icons.Outlined.GridOn
            ),
            ToolCardSpec(
                tool = ConversionTool.EXCEL_TO_PDF,
                fromLabel = "XLSX",
                toLabel = "PDF",
                accentColor = Color(0xFFC8322B),
                accentBg = Color(0xFFFDECEB),
                icon = Icons.Outlined.PictureAsPdf
            ),
            ToolCardSpec(
                tool = ConversionTool.PDF_TO_IMAGE,
                fromLabel = "PDF",
                toLabel = "PNG / JPG",
                accentColor = Color(0xFFB45309),
                accentBg = Color(0xFFFEF3C7),
                icon = Icons.Outlined.Image
            )
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .testTag("tools_screen_list"),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Editorial header
            item(key = "tools_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.tools_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = stringResource(R.string.tools_subtitle),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LifetimeFreeBadge(
                        onClick = onBadgeClick,
                        compact = true
                    )
                }
            }

            // Two-column rows for the first 4 tools
            item(key = "tools_row_1") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ToolGridCard(
                        spec = toolSpecs[0],
                        onClick = { onToolClick(toolSpecs[0].tool) },
                        modifier = Modifier.weight(1f)
                    )
                    ToolGridCard(
                        spec = toolSpecs[1],
                        onClick = { onToolClick(toolSpecs[1].tool) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item(key = "tools_row_2") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ToolGridCard(
                        spec = toolSpecs[2],
                        onClick = { onToolClick(toolSpecs[2].tool) },
                        modifier = Modifier.weight(1f)
                    )
                    ToolGridCard(
                        spec = toolSpecs[3],
                        onClick = { onToolClick(toolSpecs[3].tool) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Featured full-width card for PDF to Image converter
            item(key = "tools_image_card") {
                FeaturedToolCard(
                    spec = toolSpecs[4],
                    onClick = { onToolClick(toolSpecs[4].tool) }
                )
            }

            // Converted Files section header
            item(key = "converted_header") {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.converted_files_header).uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 2.dp)
                )
            }

            if (uiState.convertedFiles.isEmpty()) {
                item(key = "converted_empty") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.no_converted_files),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                }
            } else {
                items(uiState.convertedFiles, key = { it.file.absolutePath }) { item ->
                    ConvertedFileCard(
                        item = item,
                        onOpen = { onOpenConvertedFile(item) },
                        onSaveAs = { onSaveConvertedFile(item) },
                        onSaveGallery = { onSaveImagesToGallery(item) },
                        onShare = { onShareConvertedFile(item) },
                        onDelete = { onDeleteConvertedFile(item) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ToolGridCard(
    spec: ToolCardSpec,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 1.dp,
        modifier = modifier.testTag("tool_card_${spec.tool.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(spec.accentBg, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = spec.icon,
                        contentDescription = null,
                        tint = spec.accentColor,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = spec.fromLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = spec.toLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = spec.accentColor
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = toolTitle(spec.tool),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = toolDescription(spec.tool),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun FeaturedToolCard(
    spec: ToolCardSpec,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("tool_card_${spec.tool.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .background(spec.accentBg, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = spec.icon,
                    contentDescription = null,
                    tint = spec.accentColor,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = toolTitle(spec.tool),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${toolDescription(spec.tool)} · Custom DPI & page ranges",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = spec.accentBg
            ) {
                Text(
                    text = spec.toLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = spec.accentColor,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun ConvertedFileCard(
    item: ConvertedFileItem,
    onOpen: () -> Unit,
    onSaveAs: () -> Unit,
    onSaveGallery: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val (badgeColor, badgeBg, icon) = when (item.extension) {
        "pdf" -> Triple(Color(0xFFC8322B), Color(0xFFFDECEB), Icons.Outlined.PictureAsPdf)
        "docx" -> Triple(Color(0xFF1D4ED8), Color(0xFFDBEAFE), Icons.Outlined.Description)
        "xlsx" -> Triple(Color(0xFF0D7A52), Color(0xFFE2F5EC), Icons.Outlined.GridOn)
        "zip" -> Triple(Color(0xFFB45309), Color(0xFFFEF3C7), Icons.Outlined.FolderZip)
        else -> Triple(Color(0xFFB45309), Color(0xFFFEF3C7), Icons.Outlined.Image)
    }

    val relTime = remember(item.createdAt) {
        DateUtils.getRelativeTimeSpanString(
            item.createdAt,
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS,
            DateUtils.FORMAT_ABBREV_RELATIVE
        ).toString()
    }

    val canSaveGallery = item.isImageBundle && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    Surface(
        onClick = onOpen,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("converted_item_${item.displayName}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 6.dp, top = 12.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .background(badgeBg, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = badgeColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val extraMeta = if (item.extension == "zip" && item.imageFiles.isNotEmpty()) {
                        " · ${stringResource(R.string.images_exported_zip, item.imageFiles.size)}"
                    } else {
                        ""
                    }
                    Text(
                        text = "${item.extension.uppercase()} · ${formatFileSize(item.sizeBytes)}$extraMeta · $relTime",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = stringResource(R.string.delete),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Clean compact action bar (all full 48dp touch targets)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 6.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (canSaveGallery) {
                    IconButton(onClick = onSaveGallery) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = stringResource(R.string.save_to_photos),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                IconButton(onClick = onSaveAs) {
                    Icon(
                        imageVector = Icons.Outlined.SaveAlt,
                        contentDescription = stringResource(R.string.save_as),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = onShare) {
                    Icon(
                        imageVector = Icons.Outlined.Share,
                        contentDescription = stringResource(R.string.share),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
