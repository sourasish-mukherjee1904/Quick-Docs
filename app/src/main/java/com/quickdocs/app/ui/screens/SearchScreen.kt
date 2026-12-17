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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.quickdocs.app.data.ai.HybridSearchResult
import com.quickdocs.app.data.ai.RelevanceBand
import com.quickdocs.app.data.ai.UnifiedSearchResult
import com.quickdocs.app.ui.components.DocumentFormatBadge
import com.quickdocs.app.ui.components.InfoBanner
import com.quickdocs.app.ui.components.LinkThumbnailOrIcon
import com.quickdocs.app.ui.components.formatFileSize
import com.quickdocs.app.ui.components.openDocumentWithSystemViewer
import com.quickdocs.app.ui.components.openUrlInBrowser
import com.quickdocs.app.ui.state.SearchContentFilter
import com.quickdocs.app.ui.state.SearchSensitivity
import com.quickdocs.app.ui.state.SearchUiState
import com.quickdocs.app.ui.theme.QuickDocsDefaults
import com.quickdocs.app.ui.theme.QuickDocsTheme
import java.util.Locale

@Composable
fun SearchScreen(
    state: SearchUiState,
    onQueryChange: (String) -> Unit,
    onSensitivityChange: (SearchSensitivity) -> Unit,
    onContentFilterChange: (SearchContentFilter) -> Unit,
    onDocumentClick: (Long, Int?) -> Unit,
    onLinkClick: (Long) -> Unit,
) {
    val context = LocalContext.current
    var openError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            text = "Search",
            style = MaterialTheme.typography.headlineSmall,
            color = QuickDocsTheme.colors.brandText,
        )
        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            colors = QuickDocsDefaults.inputFieldColors(),
            placeholder = { Text("Search documents & saved links naturally...") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = QuickDocsTheme.colors.brandText,
                )
            },
            trailingIcon = {
                if (state.query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Clear search",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            },
        )

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SearchContentFilter.entries.forEach { filter ->
                val isSelected = state.contentFilter == filter
                FilterChip(
                    selected = isSelected,
                    onClick = { onContentFilterChange(filter) },
                    label = { Text(filter.label) },
                    colors = QuickDocsDefaults.filterChipColors(),
                    border = QuickDocsDefaults.filterChipBorder(isSelected),
                )
            }
            SearchSensitivity.entries.forEach { mode ->
                val isSelected = state.sensitivity == mode
                FilterChip(
                    selected = isSelected,
                    onClick = { onSensitivityChange(mode) },
                    label = { Text(mode.label) },
                    colors = QuickDocsDefaults.filterChipColors(),
                    border = QuickDocsDefaults.filterChipBorder(isSelected),
                )
            }
        }

        if (state.isSearching) {
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = QuickDocsTheme.colors.accent,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        InfoBanner(
            text = "Offline hybrid search across documents & saved links via all-MiniLM-L6-v2 + SQLite FTS5.",
        )

        if (!openError.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            InfoBanner(
                text = openError!!,
                actionLabel = "Dismiss",
                onAction = { openError = null },
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "${state.results.size} matching result(s)",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(6.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(
                items = state.results,
                key = { item ->
                    when (item) {
                        is UnifiedSearchResult.DocumentResult -> "doc_${item.result.document.id}"
                        is UnifiedSearchResult.LinkResult -> "link_${item.link.id}"
                    }
                },
            ) { item ->
                when (item) {
                    is UnifiedSearchResult.DocumentResult -> {
                        val docResult = item.result
                        HybridSearchResultCard(
                            result = docResult,
                            formattedSize = formatFileSize(context, docResult.document.sizeBytes),
                            hasActiveQuery = state.query.isNotBlank(),
                            onClick = { onDocumentClick(docResult.document.id, docResult.matchedPage) },
                            onOpenOriginal = {
                                openError = openDocumentWithSystemViewer(
                                    context = context,
                                    contentUri = docResult.document.contentUri,
                                    mimeType = docResult.document.mimeType,
                                )
                            },
                        )
                    }
                    is UnifiedSearchResult.LinkResult -> {
                        SavedLinkSearchResultCard(
                            item = item,
                            hasActiveQuery = state.query.isNotBlank(),
                            onClick = { onLinkClick(item.link.id) },
                            onOpenBrowser = {
                                openError = openUrlInBrowser(context, item.link.originalUrl)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HybridSearchResultCard(
    result: HybridSearchResult,
    formattedSize: String,
    hasActiveQuery: Boolean,
    onClick: () -> Unit,
    onOpenOriginal: () -> Unit,
) {
    val doc = result.document
    val colors = QuickDocsTheme.colors

    Card(
        modifier = Modifier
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
                DocumentFormatBadge(format = doc.documentFormat, size = 40.dp)
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = doc.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${doc.extension.uppercase(Locale.ROOT)} • $formattedSize • ${doc.relativePath}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onOpenOriginal) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = "Open original file",
                        tint = colors.brandText,
                    )
                }
            }

            if (!result.matchedSnippet.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = result.matchedSnippet,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (hasActiveQuery || !doc.documentCategory.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (hasActiveQuery) {
                        RelevanceBandChip(result.relevanceBand)
                    }

                    result.matchedPage?.let { page ->
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(6.dp),
                        ) {
                            Text(
                                text = "Page $page",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }

                    if (!doc.documentCategory.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(6.dp),
                        ) {
                            Text(
                                text = doc.documentCategory,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }

                    result.matchSignals.forEach { signal ->
                        SignalChip(signal)
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedLinkSearchResultCard(
    item: UnifiedSearchResult.LinkResult,
    hasActiveQuery: Boolean,
    onClick: () -> Unit,
    onOpenBrowser: () -> Unit,
) {
    val link = item.link
    val colors = QuickDocsTheme.colors

    Card(
        modifier = Modifier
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
                    width = 44.dp,
                    height = 44.dp,
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = link.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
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
                        contentDescription = "Open link in browser",
                        tint = colors.brandText,
                    )
                }
            }

            if (!item.matchedSnippet.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = item.matchedSnippet,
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
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (hasActiveQuery) {
                    RelevanceBandChip(item.relevanceBand)
                }
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(6.dp),
                ) {
                    Text(
                        text = "Link • ${link.contentType.label}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                item.matchSignals.forEach { signal ->
                    SignalChip(signal)
                }
            }
        }
    }
}

@Composable
private fun RelevanceBandChip(band: RelevanceBand) {
    val colors = QuickDocsTheme.colors
    val (bg, fg) = when (band) {
        RelevanceBand.STRONG -> colors.statusSuccess.copy(alpha = 0.14f) to colors.statusSuccess
        RelevanceBand.GOOD -> colors.statusNeutral.copy(alpha = 0.14f) to colors.statusNeutral
        RelevanceBand.RELATED -> colors.statusWarning.copy(alpha = 0.14f) to colors.statusWarning
    }
    Surface(color = bg, shape = RoundedCornerShape(6.dp)) {
        Text(
            text = band.label,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun SignalChip(signal: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(6.dp),
    ) {
        Text(
            text = signal,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}
