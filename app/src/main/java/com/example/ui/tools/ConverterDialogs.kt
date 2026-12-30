package com.example.ui.tools

import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.SaveAlt
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.converter.ConversionResult
import com.example.converter.ConversionTool
import com.example.converter.ExportImageFormat
import com.example.converter.ExportImageQuality
import com.example.ui.components.formatFileSize
import com.example.ui.theme.LocalPdfExtraColors
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConvertOptionsSheet(
    tool: ConversionTool,
    selectedFileName: String?,
    imageFormat: ExportImageFormat,
    imageQuality: ExportImageQuality,
    imagePageRange: String,
    excelCombineSheets: Boolean,
    onPickFile: () -> Unit,
    onUseSampleGuide: () -> Unit,
    onImageFormatChange: (ExportImageFormat) -> Unit,
    onImageQualityChange: (ExportImageQuality) -> Unit,
    onImagePageRangeChange: (String) -> Unit,
    onExcelCombineSheetsChange: (Boolean) -> Unit,
    onStartConvert: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val acceptsPdf = tool == ConversionTool.PDF_TO_WORD ||
        tool == ConversionTool.PDF_TO_EXCEL ||
        tool == ConversionTool.PDF_TO_IMAGE

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = toolTitle(tool),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = toolDescription(tool),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Source file selector card
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (selectedFileName != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = selectedFileName,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = onPickFile,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("converter_pick_file_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (selectedFileName == null) {
                                    stringResource(R.string.select_file)
                                } else {
                                    "Change File"
                                },
                                maxLines = 1
                            )
                        }
                        if (acceptsPdf && selectedFileName == null) {
                            OutlinedButton(
                                onClick = onUseSampleGuide,
                                modifier = Modifier.testTag("converter_use_sample_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MenuBook,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(text = "Sample", maxLines = 1)
                            }
                        }
                    }
                }
            }

            // Tool-specific options
            if (tool == ConversionTool.PDF_TO_EXCEL) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = if (excelCombineSheets) {
                                stringResource(R.string.excel_combine_sheets)
                            } else {
                                stringResource(R.string.excel_separate_sheets)
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Switch(
                        checked = excelCombineSheets,
                        onCheckedChange = onExcelCombineSheetsChange,
                        modifier = Modifier.testTag("excel_combine_switch")
                    )
                }
            }

            if (tool == ConversionTool.PDF_TO_IMAGE) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.image_format_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExportImageFormat.entries.forEach { fmt ->
                            FilterChip(
                                selected = imageFormat == fmt,
                                onClick = { onImageFormatChange(fmt) },
                                label = { Text(fmt.label) },
                                modifier = Modifier.testTag("image_format_${fmt.extension}")
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.image_quality_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExportImageQuality.entries.forEach { q ->
                            FilterChip(
                                selected = imageQuality == q,
                                onClick = { onImageQualityChange(q) },
                                label = { Text(q.label) },
                                modifier = Modifier.testTag("image_quality_${q.dpi}")
                            )
                        }
                    }

                    OutlinedTextField(
                        value = imagePageRange,
                        onValueChange = onImagePageRangeChange,
                        label = { Text(stringResource(R.string.page_range_label)) },
                        placeholder = { Text(stringResource(R.string.page_range_placeholder)) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("image_page_range_input")
                    )
                }
            }

            Button(
                onClick = onStartConvert,
                enabled = selectedFileName != null,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("start_convert_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.start_convert),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
fun ConvertingProgressDialog(
    tool: ConversionTool?,
    progressFraction: Float,
    statusMessage: String,
    onCancel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = { /* Keep modal while actively converting */ },
        shape = RoundedCornerShape(22.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = tool?.let { "Converting · ${toolTitle(it)}" }
                    ?: stringResource(R.string.converting_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                LinearProgressIndicator(
                    progress = { progressFraction.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(50)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.primaryContainer
                )
                Text(
                    text = statusMessage.ifBlank { stringResource(R.string.converting_title) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onCancel,
                modifier = Modifier.testTag("cancel_conversion_button")
            ) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
fun ConversionSuccessDialog(
    result: ConversionResult,
    onOpen: () -> Unit,
    onSaveAs: () -> Unit,
    onSaveToGallery: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit
) {
    val extraColors = LocalPdfExtraColors.current
    val hasImages = result.imageFiles.isNotEmpty()
    val canSaveGallery = hasImages && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        icon = {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .background(extraColors.badgeContainer, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = extraColors.badgeColor,
                    modifier = Modifier.size(30.dp)
                )
            }
        },
        title = {
            Text(
                text = stringResource(R.string.conversion_complete),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = result.outputFile.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${result.summary} · ${formatFileSize(result.outputFile.length())}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Horizontal thumbnail preview strip when PDF pages were exported to images
                if (hasImages) {
                    val previewFiles = remember(result.imageFiles) { result.imageFiles.take(8) }
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items(previewFiles, key = { it.absolutePath }) { imgFile ->
                            ConvertedImageMiniThumb(imgFile)
                        }
                    }
                }

                // Quick actions grid
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onSaveAs,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("result_save_as_button")
                    ) {
                        Icon(Icons.Outlined.SaveAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.save_as), maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onShare,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("result_share_button")
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.share), maxLines = 1)
                    }
                }

                if (canSaveGallery) {
                    OutlinedButton(
                        onClick = onSaveToGallery,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("result_save_gallery_button")
                    ) {
                        Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.save_to_photos))
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.close))
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    onOpen()
                },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier.testTag("result_open_button")
            ) {
                Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.open_file))
            }
        }
    )
}

@Composable
private fun ConvertedImageMiniThumb(file: File) {
    val bmp = remember(file.absolutePath) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val sample = (bounds.outWidth / 160).coerceAtLeast(1)
        BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample }
        )
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.size(width = 60.dp, height = 80.dp)
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = file.name,
                contentScale = ContentScale.Crop
            )
        }
    }
}

@Composable
fun ConversionErrorDialog(
    rawError: String,
    onDismiss: () -> Unit
) {
    val displayMsg = when (rawError) {
        "LEGACY_DOC" -> stringResource(R.string.error_unsupported_legacy_doc)
        "LEGACY_XLS" -> stringResource(R.string.error_unsupported_legacy_xls)
        else -> rawError
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(22.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        icon = {
            Icon(
                imageVector = Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(32.dp)
            )
        },
        title = { Text(stringResource(R.string.conversion_failed)) },
        text = {
            Text(
                text = displayMsg,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            Button(onClick = onDismiss) {
                Text(stringResource(R.string.ok))
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderConvertSheet(
    documentName: String,
    onSelectTool: (ConversionTool) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.convert_current_pdf),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = documentName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))

            val pdfExportTools = listOf(
                Triple(ConversionTool.PDF_TO_WORD, Icons.Outlined.Description, "DOCX"),
                Triple(ConversionTool.PDF_TO_EXCEL, Icons.Outlined.GridOn, "XLSX"),
                Triple(ConversionTool.PDF_TO_IMAGE, Icons.Outlined.Image, "PNG / JPG")
            )
            for ((tool, icon, badge) in pdfExportTools) {
                Surface(
                    onClick = {
                        onDismiss()
                        onSelectTool(tool)
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reader_convert_${tool.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = toolTitle(tool),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = toolDescription(tool),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = badge,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun toolTitle(tool: ConversionTool): String = when (tool) {
    ConversionTool.PDF_TO_WORD -> stringResource(R.string.tool_pdf_to_word)
    ConversionTool.WORD_TO_PDF -> stringResource(R.string.tool_word_to_pdf)
    ConversionTool.PDF_TO_EXCEL -> stringResource(R.string.tool_pdf_to_excel)
    ConversionTool.EXCEL_TO_PDF -> stringResource(R.string.tool_excel_to_pdf)
    ConversionTool.PDF_TO_IMAGE -> stringResource(R.string.tool_pdf_to_image)
}

@Composable
fun toolDescription(tool: ConversionTool): String = when (tool) {
    ConversionTool.PDF_TO_WORD -> stringResource(R.string.tool_pdf_to_word_desc)
    ConversionTool.WORD_TO_PDF -> stringResource(R.string.tool_word_to_pdf_desc)
    ConversionTool.PDF_TO_EXCEL -> stringResource(R.string.tool_pdf_to_excel_desc)
    ConversionTool.EXCEL_TO_PDF -> stringResource(R.string.tool_excel_to_pdf_desc)
    ConversionTool.PDF_TO_IMAGE -> stringResource(R.string.tool_pdf_to_image_desc)
}
