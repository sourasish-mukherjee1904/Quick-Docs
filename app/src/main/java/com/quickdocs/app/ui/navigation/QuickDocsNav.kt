package com.quickdocs.app.ui.navigation

import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.quickdocs.app.QuickDocsApplication
import com.quickdocs.app.data.ai.HybridSearchEngine
import com.quickdocs.app.data.repository.DocumentRepository
import com.quickdocs.app.data.repository.SavedLinkRepository
import com.quickdocs.app.ui.screens.DocumentDetailsScreen
import com.quickdocs.app.ui.screens.DocumentScanScreen
import com.quickdocs.app.ui.screens.HomeScreen
import com.quickdocs.app.ui.screens.LinkDetailsScreen
import com.quickdocs.app.ui.screens.LinksScreen
import com.quickdocs.app.ui.screens.SearchScreen
import com.quickdocs.app.ui.screens.StorageManagementScreen
import com.quickdocs.app.ui.theme.QuickDocsDefaults
import com.quickdocs.app.ui.theme.QuickDocsTheme
import com.quickdocs.app.ui.viewmodel.DocumentDetailsViewModel
import com.quickdocs.app.ui.viewmodel.DocumentScanViewModel
import com.quickdocs.app.ui.viewmodel.HomeViewModel
import com.quickdocs.app.ui.viewmodel.LinkDetailsViewModel
import com.quickdocs.app.ui.viewmodel.LinksViewModel
import com.quickdocs.app.ui.viewmodel.SearchViewModel
import com.quickdocs.app.ui.viewmodel.StorageViewModel

private sealed class TopTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
) {
    data object Home : TopTab("home", "Home", Icons.Default.Home)
    data object Links : TopTab("links", "Links", Icons.Default.Bookmark)
    data object Search : TopTab("search", "Search", Icons.Default.Search)
    data object Storage : TopTab("storage", "Storage", Icons.Default.Folder)
}

@Composable
fun QuickDocsAppRoot(
    repository: DocumentRepository,
    savedLinkRepository: SavedLinkRepository,
    hybridSearchEngine: HybridSearchEngine,
    sharedIncomingText: String?,
    onConsumeSharedText: () -> Unit,
    onPickFolder: ((Uri) -> Unit) -> Unit,
    onPickFiles: ((List<Uri>) -> Unit) -> Unit,
) {
    val navController = rememberNavController()
    val tabs = listOf(TopTab.Home, TopTab.Links, TopTab.Search, TopTab.Storage)
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showBottomBar = currentRoute in tabs.map { it.route }

    val homeViewModel: HomeViewModel = viewModel(factory = HomeViewModel.factory(repository))
    val linksViewModel: LinksViewModel = viewModel(factory = LinksViewModel.factory(savedLinkRepository))
    val searchViewModel: SearchViewModel = viewModel(
        factory = SearchViewModel.factory(repository, savedLinkRepository, hybridSearchEngine),
    )
    val storageViewModel: StorageViewModel = viewModel(factory = StorageViewModel.factory(repository))

    LaunchedEffect(sharedIncomingText) {
        if (!sharedIncomingText.isNullOrBlank()) {
            linksViewModel.openAddLinkDialog(sharedIncomingText)
            navController.navigate(TopTab.Links.route) {
                popUpTo(TopTab.Home.route) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
            onConsumeSharedText()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBottomBar) {
                Column {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = QuickDocsTheme.colors.subtleBorder,
                    )
                    NavigationBar(
                        containerColor = QuickDocsTheme.colors.navContainer,
                        tonalElevation = 0.dp,
                    ) {
                        tabs.forEach { tab ->
                            NavigationBarItem(
                                selected = currentRoute == tab.route,
                                onClick = {
                                    navController.navigate(tab.route) {
                                        popUpTo(TopTab.Home.route) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                colors = QuickDocsDefaults.navigationBarItemColors(),
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = TopTab.Home.route,
            modifier = Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            composable(TopTab.Home.route) {
                val state by homeViewModel.uiState.collectAsStateWithLifecycle()
                HomeScreen(
                    state = state,
                    onSearchBarClick = {
                        navController.navigate(TopTab.Search.route) {
                            popUpTo(TopTab.Home.route) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onAddFolderClick = {
                        onPickFolder { uri -> homeViewModel.onFolderSelected(uri) }
                    },
                    onAddFilesClick = {
                        onPickFiles { uris -> homeViewModel.onFilesSelected(uris) }
                    },
                    onScanDocumentClick = {
                        navController.navigate("scan")
                    },
                    onManageStorageClick = {
                        navController.navigate(TopTab.Storage.route) {
                            popUpTo(TopTab.Home.route) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    onIndexPendingClick = homeViewModel::indexPendingNow,
                    onSelectFormat = homeViewModel::selectFormatFilter,
                    onSelectCategory = homeViewModel::selectCategory,
                    onDocumentClick = { docId ->
                        navController.navigate("details/$docId")
                    },
                    onDismissBanner = homeViewModel::dismissBanner,
                )
            }

            composable(TopTab.Links.route) {
                val state by linksViewModel.uiState.collectAsStateWithLifecycle()
                LinksScreen(
                    state = state,
                    onAddLinkClick = { linksViewModel.openAddLinkDialog() },
                    onLinkClick = { linkId -> navController.navigate("link_details/$linkId") },
                    onDismissStatus = linksViewModel::clearStatusMessage,
                    onDismissAddDialog = linksViewModel::dismissAddLinkDialog,
                    onUrlChange = linksViewModel::onUrlInputChange,
                    onTitleChange = linksViewModel::onTitleInputChange,
                    onDescriptionChange = linksViewModel::onDescriptionInputChange,
                    onFetchMetadata = linksViewModel::fetchMetadataForDraft,
                    onSaveDraft = { linksViewModel.saveDraft() },
                    onOpenExistingDuplicate = { existingId ->
                        linksViewModel.dismissAddLinkDialog()
                        navController.navigate("link_details/$existingId")
                    },
                )
            }

            composable(TopTab.Search.route) {
                val state by searchViewModel.uiState.collectAsStateWithLifecycle()
                SearchScreen(
                    state = state,
                    onQueryChange = searchViewModel::onQueryChange,
                    onSensitivityChange = searchViewModel::onSensitivityChange,
                    onContentFilterChange = searchViewModel::onContentFilterChange,
                    onDocumentClick = { docId, matchedPage ->
                        val suffix = if (matchedPage != null) "?page=$matchedPage" else ""
                        navController.navigate("details/$docId$suffix")
                    },
                    onLinkClick = { linkId ->
                        navController.navigate("link_details/$linkId")
                    },
                )
            }

            composable(TopTab.Storage.route) {
                val state by storageViewModel.uiState.collectAsStateWithLifecycle()
                StorageManagementScreen(
                    state = state,
                    onAddFolderClick = {
                        onPickFolder { uri -> storageViewModel.onAddFolder(uri) }
                    },
                    onAddFilesClick = {
                        onPickFiles { uris -> storageViewModel.onAddFiles(uris) }
                    },
                    onRescanAllClick = storageViewModel::rescanAll,
                    onRescanFolderClick = storageViewModel::rescanFolder,
                    onRemoveFolderConfirm = storageViewModel::removeFolder,
                    onDismissMessage = storageViewModel::clearMessage,
                )
            }

            composable(
                route = "details/{docId}?page={page}",
                arguments = listOf(
                    navArgument("docId") { type = NavType.LongType },
                    navArgument("page") {
                        type = NavType.IntType
                        defaultValue = -1
                    },
                ),
            ) { entry ->
                val docId = entry.arguments?.getLong("docId") ?: 0L
                val rawPage = entry.arguments?.getInt("page") ?: -1
                val highlightPage = if (rawPage > 0) rawPage else null
                val detailsViewModel: DocumentDetailsViewModel = viewModel(
                    key = "details_$docId",
                    factory = DocumentDetailsViewModel.factory(docId, repository),
                )
                val state by detailsViewModel.uiState.collectAsStateWithLifecycle()
                DocumentDetailsScreen(
                    state = state,
                    highlightPage = highlightPage,
                    onBackClick = { navController.popBackStack() },
                    onSaveDescription = detailsViewModel::saveDescription,
                    onReindexClick = detailsViewModel::reindexDocument,
                    onVerifyAndOpen = detailsViewModel::verifyBeforeOpen,
                    onClearAccessMessage = detailsViewModel::clearAccessMessage,
                    onResetSavedFlag = detailsViewModel::resetSavedFlag,
                )
            }

            composable(
                route = "link_details/{linkId}",
                arguments = listOf(
                    navArgument("linkId") { type = NavType.LongType },
                ),
            ) { entry ->
                val linkId = entry.arguments?.getLong("linkId") ?: 0L
                val linkDetailsViewModel: LinkDetailsViewModel = viewModel(
                    key = "link_details_$linkId",
                    factory = LinkDetailsViewModel.factory(linkId, savedLinkRepository),
                )
                val state by linkDetailsViewModel.uiState.collectAsStateWithLifecycle()
                LinkDetailsScreen(
                    state = state,
                    onBackClick = { navController.popBackStack() },
                    onSaveEdits = linkDetailsViewModel::saveEdits,
                    onRefreshMetadata = linkDetailsViewModel::refreshMetadata,
                    onDeleteConfirm = linkDetailsViewModel::deleteLink,
                    onResetSavedFlag = linkDetailsViewModel::resetSavedFlag,
                    onClearStatusMessage = linkDetailsViewModel::clearStatusMessage,
                )
            }

            composable("scan") {
                val app = LocalContext.current.applicationContext as QuickDocsApplication
                val scanViewModel: DocumentScanViewModel = viewModel(
                    factory = DocumentScanViewModel.factory(
                        writer = app.container.scannedDocumentWriter,
                        repository = repository,
                    ),
                )
                val state by scanViewModel.uiState.collectAsStateWithLifecycle()
                DocumentScanScreen(
                    state = state,
                    viewModel = scanViewModel,
                    onBackClick = { navController.popBackStack() },
                    onSavedDocument = { docId ->
                        navController.navigate("details/$docId") {
                            popUpTo("scan") { inclusive = true }
                        }
                    },
                )
            }
        }
    }
}
