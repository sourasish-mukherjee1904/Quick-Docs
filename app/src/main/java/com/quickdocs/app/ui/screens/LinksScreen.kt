package com.quickdocs.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.quickdocs.app.data.local.entity.LinkMetadataLimits
import com.quickdocs.app.data.local.entity.SavedLinkEntity
import com.quickdocs.app.data.local.entity.SavedLinkMetadataStatus
import com.quickdocs.app.ui.components.InfoBanner
import com.quickdocs.app.ui.components.LinkMetadataStatusBadge
import com.quickdocs.app.ui.components.LinkThumbnailOrIcon
import com.quickdocs.app.ui.components.formatTimestamp
import com.quickdocs.app.ui.components.openUrlInBrowser
import com.quickdocs.app.ui.state.AddLinkDraftState
import com.quickdocs.app.ui.state.LinksUiState
import com.quickdocs.app.ui.theme.QuickDocsDefaults
import com.quickdocs.app.ui.theme.QuickDocsTheme

@Composable
fun LinksScreen(
    state: LinksUiState,
    onAddLinkClick: () -> Unit,
    onLinkClick: (Long) -> Unit,
    onDismissStatus: () -> Unit,
    onDismissAddDialog: () -> Unit,
    onUrlChange: (String) -> Unit,
    onTitleChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onFetchMetadata: () -> Unit,
    onSaveDraft: () -> Unit,
    onOpenExistingDuplicate: (Long) -> Unit,
) {
    val context = LocalContext.current
    var openError by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Saved Links",
                        style = MaterialTheme.typography.headlineSmall,
                        color = QuickDocsTheme.colors.brandText,
                    )
                    Text(
                        text = "Offline-searchable articles, videos & docs (${state.links.size})",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Button(
                    onClick = onAddLinkClick,
                    colors = QuickDocsDefaults.primaryButtonColors(),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Icon(Icons.Default.AddLink, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Link")
                }
            }
        }

        if (!state.statusMessage.isNullOrBlank()) {
            item {
                InfoBanner(
                    text = state.statusMessage,
                    actionLabel = "Dismiss",
                    onAction = onDismissStatus,
                )
            }
        }

        if (!openError.isNullOrBlank()) {
            item {
                InfoBanner(
                    text = openError!!,
                    actionLabel = "Dismiss",
                    onAction = { openError = null },
                )
            }
        }

        if (state.links.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(10.dp),
                    colors = QuickDocsDefaults.cardColors(),
                    border = QuickDocsDefaults.cardBorder(),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = Icons.Default.BookmarkBorder,
                            contentDescription = null,
                            tint = QuickDocsTheme.colors.accent,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "No saved links yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Save YouTube videos, articles, or docs via Add Link or Android Share. Quick-Docs indexes them for offline search.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            items(state.links, key = { it.id }) { link ->
                SavedLinkCard(
                    link = link,
                    onClick = { onLinkClick(link.id) },
                    onOpenBrowser = {
                        openError = openUrlInBrowser(context, link.originalUrl)
                    },
                )
            }
        }
    }

    if (state.addDraft.isOpen) {
        AddLinkDialog(
            draft = state.addDraft,
            onDismiss = onDismissAddDialog,
            onUrlChange = onUrlChange,
            onTitleChange = onTitleChange,
            onDescriptionChange = onDescriptionChange,
            onFetchMetadata = onFetchMetadata,
            onSaveDraft = onSaveDraft,
            onOpenDuplicate = onOpenExistingDuplicate,
        )
    }
}

@Composable
fun SavedLinkCard(
    link: SavedLinkEntity,
    onClick: () -> Unit,
    onOpenBrowser: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = QuickDocsTheme.colors
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        colors = QuickDocsDefaults.cardColors(),
        border = QuickDocsDefaults.cardBorder(),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LinkThumbnailOrIcon(
                    contentType = link.contentType,
                    thumbnailLocalPath = link.thumbnailLocalPath,
                    width = 52.dp,
                    height = 52.dp,
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = link.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    val subtitle = buildList {
                        add(link.siteName)
                        link.creatorName?.takeIf { it.isNotBlank() }?.let { add(it) }
                    }.joinToString(" • ")
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onOpenBrowser) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = "Open in browser",
                        tint = colors.brandText,
                    )
                }
            }

            if (!link.userDescription.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = link.userDescription,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.accentText,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            } else if (!link.extractedDescription.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = link.extractedDescription,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(6.dp),
                ) {
                    Text(
                        text = link.contentType.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                if (link.metadataStatus != SavedLinkMetadataStatus.SUCCESS) {
                    LinkMetadataStatusBadge(status = link.metadataStatus)
                }
                Text(
                    text = formatTimestamp(link.createdAt),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AddLinkDialog(
    draft: AddLinkDraftState,
    onDismiss: () -> Unit,
    onUrlChange: (String) -> Unit,
    onTitleChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onFetchMetadata: () -> Unit,
    onSaveDraft: () -> Unit,
    onOpenDuplicate: (Long) -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            border = QuickDocsDefaults.cardBorder(),
            modifier = Modifier
                .fillMaxWidth()
                .imePadding(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Save Link",
                    style = MaterialTheme.typography.headlineSmall,
                    color = QuickDocsTheme.colors.brandText,
                )

                OutlinedTextField(
                    value = draft.urlInput,
                    onValueChange = onUrlChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = QuickDocsDefaults.inputFieldColors(),
                    label = { Text("Website or YouTube URL") },
                    placeholder = { Text("https://...") },
                    trailingIcon = {
                        if (draft.urlInput.isNotEmpty()) {
                            IconButton(onClick = { onUrlChange("") }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear URL")
                            }
                        }
                    },
                )

                OutlinedButton(
                    onClick = onFetchMetadata,
                    enabled = draft.urlInput.isNotBlank() && !draft.isFetchingMetadata,
                    colors = QuickDocsDefaults.secondaryButtonColors(),
                    border = QuickDocsDefaults.secondaryButtonBorder(
                        enabled = draft.urlInput.isNotBlank() && !draft.isFetchingMetadata,
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (draft.isFetchingMetadata) "Fetching Metadata..." else "Fetch Metadata")
                }

                if (draft.isFetchingMetadata) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = QuickDocsTheme.colors.accent,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                }

                if (draft.duplicateLink != null) {
                    InfoBanner(
                        text = "Already saved: \"${draft.duplicateLink.title}\"",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        actionLabel = "Open Existing",
                        onAction = { onOpenDuplicate(draft.duplicateLink.id) },
                    )
                } else if (!draft.errorMessage.isNullOrBlank()) {
                    InfoBanner(text = draft.errorMessage)
                }

                val meta = draft.extractedMetadata
                if (meta != null) {
                    HorizontalDivider(color = QuickDocsTheme.colors.subtleBorder)
                    val metaHeader = buildList {
                        add(meta.siteName)
                        meta.creatorName?.let { add(it) }
                    }.joinToString(" • ")
                    if (metaHeader.isNotBlank()) {
                        Text(
                            text = metaHeader,
                            style = MaterialTheme.typography.labelMedium,
                            color = QuickDocsTheme.colors.accentText,
                        )
                    }
                    if (!meta.extractedDescription.isNullOrBlank()) {
                        Text(
                            text = meta.extractedDescription,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                OutlinedTextField(
                    value = draft.titleInput,
                    onValueChange = onTitleChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = QuickDocsDefaults.inputFieldColors(),
                    label = { Text("Title (optional / editable)") },
                    placeholder = { Text("Uses webpage title or domain") },
                    supportingText = {
                        Text("${draft.titleInput.length} / ${LinkMetadataLimits.MAX_TITLE_CHARS}")
                    },
                )

                OutlinedTextField(
                    value = draft.descriptionInput,
                    onValueChange = onDescriptionChange,
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(10.dp),
                    colors = QuickDocsDefaults.inputFieldColors(),
                    label = { Text("Personal note (optional)") },
                    placeholder = { Text("e.g., Great DP tutorial for contest prep") },
                    supportingText = {
                        Text("${draft.descriptionInput.length} / ${LinkMetadataLimits.MAX_USER_DESCRIPTION_CHARS}")
                    },
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TextButton(
                        onClick = onDismiss,
                        colors = QuickDocsDefaults.textButtonColors(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = onSaveDraft,
                        enabled = draft.urlInput.isNotBlank() && draft.duplicateLink == null && !draft.isSaving,
                        colors = QuickDocsDefaults.primaryButtonColors(),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(if (draft.isSaving) "Saving..." else "Save Link")
                    }
                }
            }
        }
    }
}
