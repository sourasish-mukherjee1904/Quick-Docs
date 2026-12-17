package com.quickdocs.app.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp
import com.quickdocs.app.data.local.dao.FolderWithStats
import com.quickdocs.app.ui.components.InfoBanner
import com.quickdocs.app.ui.components.formatFileSize
import com.quickdocs.app.ui.components.formatTimestamp
import com.quickdocs.app.ui.state.StorageUiState
import com.quickdocs.app.ui.theme.QuickDocsDefaults
import com.quickdocs.app.ui.theme.QuickDocsTheme

@Composable
fun StorageManagementScreen(
    state: StorageUiState,
    onAddFolderClick: () -> Unit,
    onAddFilesClick: () -> Unit,
    onRescanAllClick: () -> Unit,
    onRescanFolderClick: (String) -> Unit,
    onRemoveFolderConfirm: (String) -> Unit,
    onDismissMessage: () -> Unit,
) {
    val context = LocalContext.current
    var pendingRemoval by remember { mutableStateOf<FolderWithStats?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                text = "Storage Management",
                style = MaterialTheme.typography.headlineSmall,
                color = QuickDocsTheme.colors.brandText,
            )
            Text(
                text = "Original documents stay in their phone folders. Only indexes live in Quick-Docs private storage.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (state.isScanning || state.indexingProgress.isRunning) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val label = if (state.isScanning) {
                        "Scanning folder structure..."
                    } else {
                        state.indexingProgress.statusText ?: "Indexing documents..."
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = QuickDocsTheme.colors.brandText,
                    )
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = QuickDocsTheme.colors.accent,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                }
            }
        }

        if (!state.statusMessage.isNullOrBlank()) {
            item {
                InfoBanner(
                    text = state.statusMessage,
                    actionLabel = "Dismiss",
                    onAction = onDismissMessage,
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
                    Text(
                        text = "Quick-Docs Private Index Storage",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = formatFileSize(context, state.privateStorageBytes),
                        style = MaterialTheme.typography.headlineSmall,
                        color = QuickDocsTheme.colors.brandText,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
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
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add Folder")
                        }
                        Button(
                            onClick = onAddFilesClick,
                            colors = QuickDocsDefaults.primaryButtonColors(),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.NoteAdd, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add Files")
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    val rescanEnabled = state.folders.isNotEmpty() && !state.isScanning
                    OutlinedButton(
                        onClick = onRescanAllClick,
                        enabled = rescanEnabled,
                        colors = QuickDocsDefaults.secondaryButtonColors(),
                        border = QuickDocsDefaults.secondaryButtonBorder(enabled = rescanEnabled),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Re-scan All")
                    }
                }
            }
        }

        item {
            Text(
                text = "Authorized Folders (${state.folders.size})",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        if (state.folders.isEmpty()) {
            item {
                InfoBanner(
                    text = "No folders added yet. Tap Add Folder and select Downloads, Documents, or Pictures.",
                )
            }
        } else {
            items(state.folders, key = { it.folder.treeUri }) { item ->
                FolderCard(
                    item = item,
                    onRescan = { onRescanFolderClick(item.folder.treeUri) },
                    onRequestRemove = { pendingRemoval = item },
                )
            }
        }
    }

    pendingRemoval?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingRemoval = null },
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            shape = RoundedCornerShape(12.dp),
            title = { Text("Remove folder from Quick-Docs?") },
            text = {
                Text(
                    "Quick-Docs will stop tracking \"${target.folder.displayName}\" and remove its index entries. Your original files in phone storage will NOT be deleted.",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRemoveFolderConfirm(target.folder.treeUri)
                        pendingRemoval = null
                    },
                    colors = QuickDocsDefaults.primaryButtonColors(),
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingRemoval = null },
                    colors = QuickDocsDefaults.textButtonColors(),
                ) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun FolderCard(
    item: FolderWithStats,
    onRescan: () -> Unit,
    onRequestRemove: () -> Unit,
) {
    val folder = item.folder
    val colors = QuickDocsTheme.colors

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
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = folder.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (folder.permissionGranted) "Permission: Granted" else "Permission: Needs re-authorization",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (folder.permissionGranted) colors.statusSuccess else colors.statusError,
                    )
                }
                Row {
                    IconButton(onClick = onRescan) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Re-scan folder",
                            tint = colors.brandText,
                        )
                    }
                    IconButton(onClick = onRequestRemove) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = "Remove folder",
                            tint = colors.statusError,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Files: ${item.totalCount} • Indexed: ${item.indexedCount} • Failed: ${item.failedCount} • Attention: ${item.attentionCount}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Last scanned: ${folder.lastScannedAt?.let(::formatTimestamp) ?: "Never"}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!folder.lastError.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = folder.lastError,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.statusError,
                )
            }
        }
    }
}
