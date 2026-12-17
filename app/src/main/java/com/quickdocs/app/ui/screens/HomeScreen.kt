package com.quickdocs.app.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.quickdocs.app.data.local.entity.DocumentFormat
import com.quickdocs.app.ui.components.DocumentRowCard
import com.quickdocs.app.ui.components.InfoBanner
import com.quickdocs.app.ui.components.formatFileSize
import com.quickdocs.app.ui.state.HomeUiState
import com.quickdocs.app.ui.theme.QuickDocsDefaults
import com.quickdocs.app.ui.theme.QuickDocsTheme

@Composable
fun HomeScreen(
    state: HomeUiState,
    onSearchBarClick: () -> Unit,
    onAddFolderClick: () -> Unit,
    onAddFilesClick: () -> Unit,
    onScanDocumentClick: () -> Unit,
    onManageStorageClick: () -> Unit,
    onIndexPendingClick: () -> Unit,
    onSelectFormat: (DocumentFormat?) -> Unit,
    onSelectCategory: (String?) -> Unit,
    onDocumentClick: (Long) -> Unit,
    onDismissBanner: () -> Unit,
) {
    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column {
                Text(
                    text = "Quick-Docs",
                    style = MaterialTheme.typography.headlineSmall,
                    color = QuickDocsTheme.colors.brandText,
                )
                Text(
                    text = "Offline semantic & keyword document search",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, QuickDocsTheme.colors.subtleBorder),
                shadowElevation = 0.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onSearchBarClick),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Search",
                        tint = QuickDocsTheme.colors.brandText,
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Search your documents (e.g. invoice, marksheet)...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (state.isScanning || state.indexingProgress.isRunning) {
            item {
                Card(
                    shape = RoundedCornerShape(10.dp),
                    colors = QuickDocsDefaults.cardColors(),
                    border = QuickDocsDefaults.cardBorder(),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        val label = if (state.isScanning) {
                            "Scanning folders..."
                        } else {
                            val progress = state.indexingProgress
                            val countSuffix = if (progress.total > 0) " (${progress.processed}/${progress.total})" else ""
                            "${progress.statusText ?: "Indexing documents..."}$countSuffix"
                        }
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = QuickDocsTheme.colors.brandText,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = QuickDocsTheme.colors.accent,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                    }
                }
            }
        }

        if (!state.statusBanner.isNullOrBlank()) {
            item {
                InfoBanner(
                    text = state.statusBanner,
                    actionLabel = "Dismiss",
                    onAction = onDismissBanner,
                )
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onAddFolderClick,
                        colors = QuickDocsDefaults.primaryButtonColors(),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Add Folder")
                    }

                    Button(
                        onClick = onAddFilesClick,
                        colors = QuickDocsDefaults.primaryButtonColors(),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.NoteAdd, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Add Files")
                    }
                }

                OutlinedButton(
                    onClick = onScanDocumentClick,
                    colors = QuickDocsDefaults.secondaryButtonColors(),
                    border = QuickDocsDefaults.secondaryButtonBorder(),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Default.CameraAlt, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Scan Document")
                }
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
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Discovery Status",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Manage storage",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = QuickDocsTheme.colors.accentText,
                            modifier = Modifier.clickable(onClick = onManageStorageClick),
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        StatMetric(label = "Folders", value = state.folderCount.toString())
                        StatMetric(label = "Total", value = state.counts.totalCount.toString())
                        StatMetric(label = "Indexed", value = state.counts.indexedCount.toString())
                        StatMetric(label = "Attention", value = state.counts.attentionCount.toString())
                    }
                    if (state.counts.discoveredCount > 0 && !state.indexingProgress.isRunning) {
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = onIndexPendingClick,
                            colors = QuickDocsDefaults.secondaryButtonColors(),
                            border = QuickDocsDefaults.secondaryButtonBorder(),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Index ${state.counts.discoveredCount} Pending Document(s)")
                        }
                    }
                }
            }
        }

        if (state.availableCategories.isNotEmpty()) {
            item {
                Column {
                    Text(
                        text = "Categories",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = state.selectedCategory == null,
                            onClick = { onSelectCategory(null) },
                            label = { Text("All Categories") },
                            colors = QuickDocsDefaults.filterChipColors(),
                            border = QuickDocsDefaults.filterChipBorder(state.selectedCategory == null),
                        )
                        state.availableCategories.forEach { category ->
                            val isSelected = state.selectedCategory == category
                            FilterChip(
                                selected = isSelected,
                                onClick = { onSelectCategory(category) },
                                label = { Text(category) },
                                colors = QuickDocsDefaults.filterChipColors(),
                                border = QuickDocsDefaults.filterChipBorder(isSelected),
                            )
                        }
                    }
                }
            }
        }

        item {
            Column {
                Text(
                    text = "Filter by Format",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = state.selectedFormat == null,
                        onClick = { onSelectFormat(null) },
                        label = { Text("All") },
                        colors = QuickDocsDefaults.filterChipColors(),
                        border = QuickDocsDefaults.filterChipBorder(state.selectedFormat == null),
                    )
                    DocumentFormat.entries.forEach { format ->
                        val isSelected = state.selectedFormat == format
                        FilterChip(
                            selected = isSelected,
                            onClick = { onSelectFormat(format) },
                            label = { Text(format.displayName) },
                            colors = QuickDocsDefaults.filterChipColors(),
                            border = QuickDocsDefaults.filterChipBorder(isSelected),
                        )
                    }
                }
            }
        }

        item {
            Text(
                text = if (state.selectedFormat == null) "Recent Documents" else "${state.selectedFormat.displayName} Documents",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        if (state.recentDocuments.isEmpty()) {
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
                            imageVector = Icons.Default.FolderOpen,
                            contentDescription = null,
                            tint = QuickDocsTheme.colors.accent,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (state.folderCount == 0) {
                                "No folders selected yet"
                            } else {
                                "No matching documents found"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Tap Add Folder to let Quick-Docs discover PDFs, images, DOCX, XLSX, and TXT files in place without copying them.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            items(state.recentDocuments, key = { it.id }) { doc ->
                DocumentRowCard(
                    document = doc,
                    formattedSize = formatFileSize(context, doc.sizeBytes),
                    onClick = { onDocumentClick(doc.id) },
                )
            }
        }
    }
}

@Composable
private fun StatMetric(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = QuickDocsTheme.colors.brandText,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
