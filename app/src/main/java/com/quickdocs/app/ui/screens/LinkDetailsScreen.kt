package com.quickdocs.app.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.quickdocs.app.data.local.entity.LinkMetadataLimits
import com.quickdocs.app.ui.components.InfoBanner
import com.quickdocs.app.ui.components.LinkMetadataStatusBadge
import com.quickdocs.app.ui.components.LinkThumbnailOrIcon
import com.quickdocs.app.ui.components.formatTimestamp
import com.quickdocs.app.ui.components.openUrlInBrowser
import com.quickdocs.app.ui.state.LinkDetailsUiState
import com.quickdocs.app.ui.theme.QuickDocsDefaults
import com.quickdocs.app.ui.theme.QuickDocsTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun LinkDetailsScreen(
    state: LinkDetailsUiState,
    onBackClick: () -> Unit,
    onSaveEdits: (String, String) -> Unit,
    onRefreshMetadata: () -> Unit,
    onDeleteConfirm: () -> Unit,
    onResetSavedFlag: () -> Unit,
    onClearStatusMessage: () -> Unit,
) {
    val context = LocalContext.current
    val link = state.link

    var titleDraft by remember(link?.id) {
        mutableStateOf(link?.title.orEmpty().take(LinkMetadataLimits.MAX_TITLE_CHARS))
    }
    var descriptionDraft by remember(link?.id) {
        mutableStateOf(link?.userDescription.orEmpty().take(LinkMetadataLimits.MAX_USER_DESCRIPTION_CHARS))
    }
    var openError by remember { mutableStateOf<String?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val editCardBringIntoView = remember { BringIntoViewRequester() }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(state.isDeleted) {
        if (state.isDeleted) {
            onBackClick()
        }
    }

    LaunchedEffect(link?.title, link?.userDescription) {
        if (link != null && titleDraft.isEmpty()) {
            titleDraft = link.title.take(LinkMetadataLimits.MAX_TITLE_CHARS)
        }
        if (link != null && descriptionDraft.isEmpty() && !link.userDescription.isNullOrEmpty()) {
            descriptionDraft = link.userDescription.take(LinkMetadataLimits.MAX_USER_DESCRIPTION_CHARS)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Column {
                TopAppBar(
                    windowInsets = WindowInsets(0, 0, 0, 0),
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                        navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    title = { Text("Link Details") },
                    navigationIcon = {
                        IconButton(onClick = onBackClick) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        if (link != null) {
                            IconButton(onClick = { showDeleteConfirm = true }) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "Delete link",
                                    tint = QuickDocsTheme.colors.statusError,
                                )
                            }
                        }
                    },
                )
                HorizontalDivider(
                    thickness = 1.dp,
                    color = QuickDocsTheme.colors.subtleBorder,
                )
            }
        },
    ) { padding ->
        if (link == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
            ) {
                Text(
                    text = "Saved link not found.",
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.isRefreshing) {
                item {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = QuickDocsTheme.colors.accent,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                }
            }

            if (!state.statusMessage.isNullOrBlank()) {
                item {
                    InfoBanner(
                        text = state.statusMessage,
                        actionLabel = "Dismiss",
                        onAction = onClearStatusMessage,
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

            item {
                Card(
                    shape = RoundedCornerShape(10.dp),
                    colors = QuickDocsDefaults.cardColors(),
                    border = QuickDocsDefaults.cardBorder(),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            LinkThumbnailOrIcon(
                                contentType = link.contentType,
                                thumbnailLocalPath = link.thumbnailLocalPath,
                                width = 76.dp,
                                height = 56.dp,
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = link.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
                                    LinkMetadataStatusBadge(status = link.metadataStatus)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        LinkMetaRow("Website / Platform", link.siteName)
                        link.creatorName?.let { LinkMetaRow("Creator / Author", it) }
                        LinkMetaRow("Original URL", link.originalUrl)
                        LinkMetaRow("Date Saved", formatTimestamp(link.createdAt))
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = { openError = openUrlInBrowser(context, link.originalUrl) },
                        colors = QuickDocsDefaults.primaryButtonColors(),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Open in Browser")
                    }
                    OutlinedButton(
                        onClick = onRefreshMetadata,
                        enabled = !state.isRefreshing,
                        colors = QuickDocsDefaults.secondaryButtonColors(),
                        border = QuickDocsDefaults.secondaryButtonBorder(enabled = !state.isRefreshing),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Refresh")
                    }
                }
            }

            if (!link.extractedDescription.isNullOrBlank()) {
                item {
                    Card(
                        shape = RoundedCornerShape(10.dp),
                        colors = QuickDocsDefaults.cardColors(),
                        border = QuickDocsDefaults.cardBorder(),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = "Extracted Webpage Description",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = link.extractedDescription,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(10.dp),
                    colors = QuickDocsDefaults.cardColors(),
                    border = QuickDocsDefaults.cardBorder(),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .bringIntoViewRequester(editCardBringIntoView),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "Edit Title & Personal Description",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = titleDraft,
                            onValueChange = { incoming ->
                                titleDraft = incoming.take(LinkMetadataLimits.MAX_TITLE_CHARS)
                                if (state.editsSaved) onResetSavedFlag()
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = QuickDocsDefaults.inputFieldColors(),
                            singleLine = true,
                            label = { Text("Title") },
                            supportingText = {
                                Text("${titleDraft.length} / ${LinkMetadataLimits.MAX_TITLE_CHARS}")
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = descriptionDraft,
                            onValueChange = { incoming ->
                                descriptionDraft = incoming.take(LinkMetadataLimits.MAX_USER_DESCRIPTION_CHARS)
                                if (state.editsSaved) onResetSavedFlag()
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = QuickDocsDefaults.inputFieldColors(),
                            minLines = 2,
                            maxLines = 4,
                            label = { Text("Optional personal description") },
                            placeholder = { Text("e.g., Competitive programming DP lecture") },
                            supportingText = {
                                Text("${descriptionDraft.length} / ${LinkMetadataLimits.MAX_USER_DESCRIPTION_CHARS}")
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusEvent { focusState ->
                                    if (focusState.isFocused) {
                                        coroutineScope.launch {
                                            delay(250)
                                            editCardBringIntoView.bringIntoView()
                                        }
                                    }
                                },
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { onSaveEdits(titleDraft, descriptionDraft) },
                                enabled = !state.isSaving,
                                colors = QuickDocsDefaults.secondaryButtonColors(),
                                border = QuickDocsDefaults.secondaryButtonBorder(enabled = !state.isSaving),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Icon(Icons.Default.Save, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (state.editsSaved) "Saved" else "Save Changes")
                            }
                            if (descriptionDraft.isNotEmpty()) {
                                TextButton(
                                    onClick = {
                                        descriptionDraft = ""
                                        onSaveEdits(titleDraft, "")
                                    },
                                    colors = QuickDocsDefaults.textButtonColors(),
                                ) {
                                    Text("Clear Note")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            shape = RoundedCornerShape(12.dp),
            title = { Text("Delete saved link?") },
            text = {
                Text("This removes the saved link and its local search index from Quick-Docs.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteConfirm()
                    },
                    colors = QuickDocsDefaults.primaryButtonColors(),
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteConfirm = false },
                    colors = QuickDocsDefaults.textButtonColors(),
                ) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun LinkMetaRow(label: String, value: String) {
    Column(modifier = Modifier.padding(vertical = 2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
