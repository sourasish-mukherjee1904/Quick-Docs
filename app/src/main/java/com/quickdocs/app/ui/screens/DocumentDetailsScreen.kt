package com.quickdocs.app.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.quickdocs.app.data.extraction.TextLimits
import com.quickdocs.app.data.local.entity.DocumentPageEntity
import com.quickdocs.app.ui.components.InfoBanner
import com.quickdocs.app.ui.components.StatusBadge
import com.quickdocs.app.ui.components.formatFileSize
import com.quickdocs.app.ui.components.formatTimestamp
import com.quickdocs.app.ui.components.openDocumentWithSystemViewer
import com.quickdocs.app.ui.state.DocumentDetailsUiState
import com.quickdocs.app.ui.theme.QuickDocsDefaults
import com.quickdocs.app.ui.theme.QuickDocsTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun DocumentDetailsScreen(
    state: DocumentDetailsUiState,
    highlightPage: Int? = null,
    onBackClick: () -> Unit,
    onSaveDescription: (String) -> Unit,
    onReindexClick: () -> Unit,
    onVerifyAndOpen: (() -> Unit) -> Unit,
    onClearAccessMessage: () -> Unit,
    onResetSavedFlag: () -> Unit,
) {
    val context = LocalContext.current
    val doc = state.document
    var descriptionDraft by remember(doc?.id) {
        mutableStateOf(doc?.userDescription.orEmpty().take(TextLimits.MAX_USER_DESCRIPTION_CHARS))
    }
    var openError by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val descriptionBringIntoView = remember { BringIntoViewRequester() }
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(doc?.userDescription) {
        if (doc != null && descriptionDraft.isEmpty() && !doc.userDescription.isNullOrEmpty()) {
            descriptionDraft = doc.userDescription.take(TextLimits.MAX_USER_DESCRIPTION_CHARS)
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
                    title = { Text("Document Details") },
                    navigationIcon = {
                        IconButton(onClick = onBackClick) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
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
        if (doc == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
            ) {
                Text(
                    text = "Document record not found.",
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            return@Scaffold
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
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
                            text = doc.displayName,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        StatusBadge(status = doc.status)
                        Spacer(modifier = Modifier.height(10.dp))
                        MetaLine("Format", "${doc.documentFormat.displayName} (${doc.mimeType})")
                        MetaLine("Size", formatFileSize(context, doc.sizeBytes))
                        MetaLine("Modified", formatTimestamp(doc.lastModified))
                        MetaLine("Location", doc.relativePath)
                        if (doc.documentCategory != null) {
                            MetaLine("Category", doc.documentCategory)
                        }
                        if (doc.extractionMethod != null) {
                            MetaLine(
                                "Extraction",
                                "${doc.extractionMethod} • ${doc.pageCount ?: 0} page(s)/sheet(s) • ${doc.textLength} / ${TextLimits.MAX_EXTRACTED_TEXT_CHARS} chars stored",
                            )
                        }
                        MetaLine("Content URI", doc.contentUri)
                        if (!doc.errorMessage.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = doc.errorMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = QuickDocsTheme.colors.statusError,
                            )
                        }
                    }
                }
            }

            if (highlightPage != null) {
                item {
                    InfoBanner(
                        text = "Search matched Page $highlightPage (highlighted below).",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }

            if (doc.isRepresentativeSample) {
                item {
                    InfoBanner(
                        text = "Representative excerpt stored (${doc.textLength} / ${TextLimits.MAX_EXTRACTED_TEXT_CHARS} chars). Full contents of large documents are not stored or searched.",
                    )
                }
            }

            if (!state.accessMessage.isNullOrBlank()) {
                item {
                    InfoBanner(
                        text = state.accessMessage,
                        actionLabel = "Dismiss",
                        onAction = onClearAccessMessage,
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = {
                            onVerifyAndOpen {
                                openError = openDocumentWithSystemViewer(
                                    context = context,
                                    contentUri = doc.contentUri,
                                    mimeType = doc.mimeType,
                                )
                            }
                        },
                        colors = QuickDocsDefaults.primaryButtonColors(),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Open Original")
                    }
                    OutlinedButton(
                        onClick = onReindexClick,
                        colors = QuickDocsDefaults.secondaryButtonColors(),
                        border = QuickDocsDefaults.secondaryButtonBorder(),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Re-index")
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
                        .bringIntoViewRequester(descriptionBringIntoView),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "Optional Description",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Optional note (up to ${TextLimits.MAX_USER_DESCRIPTION_CHARS} chars) included in semantic & keyword search. Skipping never blocks indexing.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = descriptionDraft,
                            onValueChange = { incoming ->
                                descriptionDraft = if (incoming.length <= TextLimits.MAX_USER_DESCRIPTION_CHARS) {
                                    incoming
                                } else {
                                    incoming.take(TextLimits.MAX_USER_DESCRIPTION_CHARS)
                                }
                                if (state.descriptionSaved) onResetSavedFlag()
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = QuickDocsDefaults.inputFieldColors(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusEvent { focusState ->
                                    if (focusState.isFocused) {
                                        coroutineScope.launch {
                                            delay(250)
                                            descriptionBringIntoView.bringIntoView()
                                        }
                                    }
                                },
                            minLines = 2,
                            maxLines = 4,
                            placeholder = { Text("e.g., Warranty certificate for my laptop") },
                            supportingText = {
                                Text("${descriptionDraft.length} / ${TextLimits.MAX_USER_DESCRIPTION_CHARS}")
                            },
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { onSaveDescription(descriptionDraft) },
                                colors = QuickDocsDefaults.secondaryButtonColors(),
                                border = QuickDocsDefaults.secondaryButtonBorder(),
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Icon(Icons.Default.Save, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (state.descriptionSaved) "Saved" else "Save Description")
                            }
                            if (descriptionDraft.isNotEmpty()) {
                                TextButton(
                                    onClick = {
                                        descriptionDraft = ""
                                        onSaveDescription("")
                                    },
                                    colors = QuickDocsDefaults.textButtonColors(),
                                ) {
                                    Text("Clear")
                                }
                            }
                        }
                    }
                }
            }

            val metadata = state.metadata
            if (metadata != null) {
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
                                text = "Extracted Metadata",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            metadata.category?.let { MetaLine("Category", it) }
                            metadata.datesJoined?.let { MetaLine("Dates", it) }
                            metadata.amountsJoined?.let { MetaLine("Amounts", it) }
                            metadata.invoiceNumbersJoined?.let { MetaLine("Invoice / Order No.", it) }
                            metadata.policyNumbersJoined?.let { MetaLine("Policy / Ref No.", it) }
                            metadata.organisationsJoined?.let { MetaLine("Organisations", it) }
                            metadata.personNamesJoined?.let { MetaLine("Names", it) }
                            metadata.productNamesJoined?.let { MetaLine("Products", it) }
                            metadata.keywordsJoined?.let { MetaLine("Keywords", it) }
                            if (
                                metadata.category == null &&
                                metadata.datesJoined == null &&
                                metadata.amountsJoined == null &&
                                metadata.invoiceNumbersJoined == null &&
                                metadata.policyNumbersJoined == null &&
                                metadata.organisationsJoined == null &&
                                metadata.personNamesJoined == null &&
                                metadata.productNamesJoined == null &&
                                metadata.keywordsJoined == null
                            ) {
                                Text(
                                    text = "No structured metadata fields matched in this document.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            item {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Stored Extracted Text (${doc.textLength} / ${TextLimits.MAX_EXTRACTED_TEXT_CHARS} chars)",
                        style = MaterialTheme.typography.titleMedium,
                        color = QuickDocsTheme.colors.brandText,
                    )
                    if (state.pages.isEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Card(
                            shape = RoundedCornerShape(10.dp),
                            colors = QuickDocsDefaults.cardColors(),
                            border = QuickDocsDefaults.cardBorder(),
                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = when (doc.status.name) {
                                    "DISCOVERED", "PROCESSING" -> "Text extraction is queued or running in the background."
                                    "INDEXED" -> "No readable text was found inside this document."
                                    else -> "Document text has not been extracted (${doc.status.label})."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(14.dp),
                            )
                        }
                    }
                }
            }

            items(state.pages, key = { it.id }) { page ->
                ExtractedPageCard(
                    page = page,
                    isHighlighted = highlightPage != null && page.pageNumber == highlightPage,
                )
            }
        }
    }
}

@Composable
private fun ExtractedPageCard(
    page: DocumentPageEntity,
    isHighlighted: Boolean = false,
) {
    Card(
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isHighlighted) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            },
        ),
        border = if (isHighlighted) {
            BorderStroke(1.dp, QuickDocsTheme.colors.accent)
        } else {
            QuickDocsDefaults.cardBorder()
        },
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = page.sectionLabel ?: "Page ${page.pageNumber}",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isHighlighted) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
                if (page.usedOcr) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = "OCR",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = page.textContent,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isHighlighted) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
        }
    }
}

@Composable
private fun MetaLine(label: String, value: String) {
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
