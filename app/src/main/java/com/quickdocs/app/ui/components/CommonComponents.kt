package com.quickdocs.app.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.text.format.Formatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.quickdocs.app.data.local.entity.DocumentEntity
import com.quickdocs.app.data.local.entity.DocumentFormat
import com.quickdocs.app.data.local.entity.IndexingStatus
import com.quickdocs.app.data.local.entity.SavedLinkContentType
import com.quickdocs.app.data.local.entity.SavedLinkMetadataStatus
import com.quickdocs.app.ui.theme.QuickDocsDefaults
import com.quickdocs.app.ui.theme.QuickDocsTheme
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun formatFileSize(context: Context, bytes: Long): String {
    return if (bytes <= 0L) "0 B" else Formatter.formatShortFileSize(context, bytes)
}

fun formatTimestamp(millis: Long): String {
    if (millis <= 0L) return "Unknown"
    val formatter = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault())
    return formatter.format(Date(millis))
}

fun openDocumentWithSystemViewer(
    context: Context,
    contentUri: String,
    mimeType: String,
): String? {
    return try {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(contentUri), mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Open document"))
        null
    } catch (_: ActivityNotFoundException) {
        "No app installed on this phone can open $mimeType files."
    } catch (_: SecurityException) {
        "Read permission was revoked for this document."
    } catch (e: Exception) {
        e.message ?: "Unable to open document."
    }
}

fun openUrlInBrowser(context: Context, url: String): String? {
    return try {
        val parsed = Uri.parse(url)
        val scheme = parsed.scheme?.lowercase(Locale.ROOT)
        if (scheme != "http" && scheme != "https") {
            return "Blocked unsupported URL scheme."
        }
        val intent = Intent(Intent.ACTION_VIEW, parsed).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        context.startActivity(intent)
        null
    } catch (_: ActivityNotFoundException) {
        "No browser app installed on this phone can open links."
    } catch (e: Exception) {
        e.message ?: "Unable to open link."
    }
}

fun formatIcon(format: DocumentFormat): ImageVector = when (format) {
    DocumentFormat.PDF -> Icons.Default.PictureAsPdf
    DocumentFormat.IMAGE -> Icons.Default.Image
    DocumentFormat.XLSX -> Icons.Default.TableChart
    DocumentFormat.DOCX, DocumentFormat.TXT -> Icons.Default.Description
}

@Composable
fun DocumentFormatBadge(
    format: DocumentFormat,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier,
) {
    val colors = QuickDocsTheme.colors
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(colors.badgeContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = formatIcon(format),
            contentDescription = format.displayName,
            tint = colors.badgeIcon,
        )
    }
}

fun linkContentIcon(type: SavedLinkContentType): ImageVector = when (type) {
    SavedLinkContentType.YOUTUBE -> Icons.Default.PlayCircle
    SavedLinkContentType.ARTICLE -> Icons.AutoMirrored.Filled.Article
    SavedLinkContentType.WEBSITE -> Icons.Default.Language
}

@Composable
fun LinkThumbnailOrIcon(
    contentType: SavedLinkContentType,
    thumbnailLocalPath: String?,
    width: Dp = 48.dp,
    height: Dp = 48.dp,
    modifier: Modifier = Modifier,
) {
    val bitmap = remember(thumbnailLocalPath) {
        if (!thumbnailLocalPath.isNullOrBlank() && File(thumbnailLocalPath).exists()) {
            runCatching { BitmapFactory.decodeFile(thumbnailLocalPath) }.getOrNull()
        } else {
            null
        }
    }
    val colors = QuickDocsTheme.colors

    Box(
        modifier = modifier
            .size(width = width, height = height)
            .clip(RoundedCornerShape(8.dp))
            .background(colors.badgeContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = contentType.label,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = linkContentIcon(contentType),
                contentDescription = contentType.label,
                tint = colors.badgeIcon,
            )
        }
    }
}

@Composable
fun LinkMetadataStatusBadge(status: SavedLinkMetadataStatus) {
    val colors = QuickDocsTheme.colors
    val (bg, fg) = when (status) {
        SavedLinkMetadataStatus.SUCCESS -> colors.statusSuccess.copy(alpha = 0.14f) to colors.statusSuccess
        SavedLinkMetadataStatus.PARTIAL -> colors.statusNeutral.copy(alpha = 0.14f) to colors.statusNeutral
        SavedLinkMetadataStatus.PENDING -> colors.statusWarning.copy(alpha = 0.16f) to colors.statusWarning
        SavedLinkMetadataStatus.FAILED -> colors.statusError.copy(alpha = 0.14f) to colors.statusError
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(6.dp),
    ) {
        Text(
            text = status.label,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun StatusBadge(status: IndexingStatus) {
    val colors = QuickDocsTheme.colors
    val (bg, fg) = when (status) {
        IndexingStatus.INDEXED -> colors.statusSuccess.copy(alpha = 0.14f) to colors.statusSuccess
        IndexingStatus.DISCOVERED -> colors.statusNeutral.copy(alpha = 0.14f) to colors.statusNeutral
        IndexingStatus.PROCESSING -> colors.statusWarning.copy(alpha = 0.14f) to colors.statusWarning
        IndexingStatus.NEEDS_PERMISSION -> colors.statusWarning.copy(alpha = 0.18f) to colors.statusWarning
        IndexingStatus.FAILED, IndexingStatus.UNAVAILABLE -> colors.statusError.copy(alpha = 0.14f) to colors.statusError
    }

    Surface(
        color = bg,
        shape = RoundedCornerShape(6.dp),
    ) {
        Text(
            text = status.label,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun DocumentRowCard(
    document: DocumentEntity,
    formattedSize: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        colors = QuickDocsDefaults.cardColors(),
        border = QuickDocsDefaults.cardBorder(),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DocumentFormatBadge(format = document.documentFormat, size = 44.dp)

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = document.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${document.extension.uppercase(Locale.ROOT)} • $formattedSize • ${document.relativePath}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!document.userDescription.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = document.userDescription,
                        style = MaterialTheme.typography.bodyMedium,
                        color = QuickDocsTheme.colors.accentText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else if (!document.textPreview.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = document.textPreview,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusBadge(status = document.status)
                    if (document.pageCount != null && document.pageCount > 0) {
                        Text(
                            text = "${document.pageCount} pg",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!document.documentCategory.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(6.dp),
                        ) {
                            Text(
                                text = document.documentCategory,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun InfoBanner(
    text: String,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, QuickDocsTheme.colors.subtleBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = contentColor,
                modifier = Modifier.weight(1f),
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = QuickDocsTheme.colors.accentText,
                    modifier = Modifier.clickable(onClick = onAction),
                )
            }
        }
    }
}
