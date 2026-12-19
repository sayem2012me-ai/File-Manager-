package com.example

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.core.FormatUtils.toFileItem
import com.example.core.StoragePermissionHelper
import com.example.data.model.AppTab
import com.example.data.model.FullScreenOverlay
import com.example.ui.components.ApkActionSheet
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.DeleteProgressModalDialog
import com.example.ui.components.ImageViewerScreen
import com.example.ui.components.PdfViewerScreen
import com.example.ui.components.ProgressModalDialog
import com.example.ui.components.TextViewerScreen
import com.example.ui.components.ZipInspectSheet
import com.example.ui.screens.CameraScanScreen
import com.example.ui.screens.CleanerScreen
import com.example.ui.screens.DocCropEnhanceScreen
import com.example.ui.screens.FilesBrowserScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.PdfStudioScreen
import com.example.ui.screens.PermissionScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.theme.FileManagerTheme
import com.example.viewmodel.CleanerViewModel
import com.example.viewmodel.FileManagerViewModel
import com.example.viewmodel.PdfStudioViewModel
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FileManagerApp()
        }
    }
}

@Composable
private fun FileManagerApp(
    mainVm: FileManagerViewModel = viewModel(),
    cleanerVm: CleanerViewModel = viewModel(),
    pdfVm: PdfStudioViewModel = viewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val prefs by mainVm.prefs.collectAsStateWithLifecycle()
    val hasAccess by mainVm.hasAccess.collectAsStateWithLifecycle()
    val activeTab by mainVm.activeTab.collectAsStateWithLifecycle()
    val overlay by mainVm.overlay.collectAsStateWithLifecycle()
    val storage by mainVm.storageBreakdown.collectAsStateWithLifecycle()
    val browser by mainVm.browser.collectAsStateWithLifecycle()
    val searchState by mainVm.searchState.collectAsStateWithLifecycle()
    val searchHistory by mainVm.searchHistory.collectAsStateWithLifecycle()
    val favorites by mainVm.favoritesList.collectAsStateWithLifecycle()
    val favoritePaths by mainVm.favoritePaths.collectAsStateWithLifecycle()
    val recents by mainVm.recentFiles.collectAsStateWithLifecycle()
    val progress by mainVm.progress.collectAsStateWithLifecycle()
    val deleteProgress by mainVm.deleteProgress.collectAsStateWithLifecycle()
    val zipInspect by mainVm.zipInspect.collectAsStateWithLifecycle()
    val apkInspect by mainVm.apkInspect.collectAsStateWithLifecycle()

    val junkState by cleanerVm.state.collectAsStateWithLifecycle()
    val isCleaning by cleanerVm.isCleaning.collectAsStateWithLifecycle()
    val cleanerDeleteProgress by cleanerVm.deleteProgress.collectAsStateWithLifecycle()

    val pdfState by pdfVm.state.collectAsStateWithLifecycle()
    val savedPdfs by pdfVm.savedPdfRecords.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var pendingOverlayDelete by remember { mutableStateOf<String?>(null) }

    // Re-check All Files Access every time user returns from Android Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                mainVm.checkPermissionAndRefresh()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        mainVm.snackbar.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Legacy storage runtime permission launcher (Android 7 - 10)
    val legacyPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        mainVm.checkPermissionAndRefresh()
    }

    // Zero-permission Android Photo Picker for importing existing photos into PDF Studio
    val photoPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 30)
    ) { uris ->
        if (uris.isNotEmpty()) {
            mainVm.selectTab(AppTab.PDF_STUDIO)
            pdfVm.addPhotosFromUris(uris) { count ->
                mainVm.emitMessage("Added $count photo(s) to PDF")
            }
        }
    }

    val launchPhotoPicker: () -> Unit = {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    val requestAllFilesAccess: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                context.startActivity(StoragePermissionHelper.createAllFilesAccessIntent(context))
            }.onFailure {
                runCatching {
                    context.startActivity(StoragePermissionHelper.createAllFilesAccessFallbackIntent())
                }.onFailure {
                    mainVm.emitMessage("Open Settings -> Apps -> File Manager -> All files access")
                }
            }
        } else {
            val perms = buildList {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
                if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q) {
                    add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                }
            }.toTypedArray()
            legacyPermLauncher.launch(perms)
        }
    }

    FileManagerTheme(themeMode = prefs.themeMode) {
        if (!hasAccess) {
            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) }
            ) { innerPadding ->
                PermissionScreen(
                    onGrantAccess = requestAllFilesAccess,
                    modifier = Modifier.padding(innerPadding)
                )
            }
        } else {
            // Render full-screen overlays (Search, PDF Viewer, Image Viewer, Text Viewer, Camera Scanner, Doc Editor)
            when (val ov = overlay) {
                is FullScreenOverlay.Search -> {
                    SearchScreen(
                        rootDir = mainVm.storageRepo.rootStorageDir,
                        state = searchState,
                        history = searchHistory,
                        onBack = { mainVm.closeOverlay() },
                        onUpdateFilter = mainVm::updateSearchFilter,
                        onSearch = mainVm::executeSearch,
                        onCancelSearch = mainVm::cancelSearch,
                        onClearHistory = mainVm::clearSearchHistory,
                        onItemClick = mainVm::onFileClicked,
                        onShare = mainVm::sharePaths,
                        onRename = mainVm::renameItem,
                        onCopyOrMove = mainVm::copyOrMove,
                        onDeletePermanently = { mainVm.deletePermanently(it) },
                        onToggleFavorite = mainVm::toggleFavorite,
                        onCompressZip = mainVm::compressToZip,
                        onExtractHere = mainVm::extractZipHere,
                        onExtractToFolder = mainVm::extractZipToFolder,
                        onInspectZip = mainVm::inspectZip,
                        onJumpToFolder = { path ->
                            mainVm.closeOverlay()
                            mainVm.openDirectory(path)
                        },
                        onOpenWith = mainVm::openWithExternal
                    )
                }
                is FullScreenOverlay.PdfViewer -> {
                    PdfViewerScreen(
                        filePath = ov.path,
                        onBack = { mainVm.closeOverlay() },
                        onShare = { mainVm.sharePaths(listOf(ov.path)) },
                        onDelete = { pendingOverlayDelete = ov.path }
                    )
                }
                is FullScreenOverlay.ImageViewer -> {
                    ImageViewerScreen(
                        filePath = ov.path,
                        onBack = { mainVm.closeOverlay() },
                        onShare = { mainVm.sharePaths(listOf(ov.path)) },
                        onDelete = { pendingOverlayDelete = ov.path }
                    )
                }
                is FullScreenOverlay.TextViewer -> {
                    TextViewerScreen(
                        filePath = ov.path,
                        onBack = { mainVm.closeOverlay() },
                        onShare = { mainVm.sharePaths(listOf(ov.path)) },
                        onSaved = { mainVm.emitMessage(it) }
                    )
                }
                is FullScreenOverlay.CameraScanner -> {
                    CameraScanScreen(
                        draftCount = pdfState.pages.size,
                        onCaptured = { file -> pdfVm.addCapturedPhotoFile(file) },
                        onDone = {
                            mainVm.closeOverlay()
                            mainVm.selectTab(AppTab.PDF_STUDIO)
                        },
                        onClose = { mainVm.closeOverlay() }
                    )
                }
                is FullScreenOverlay.DocEditor -> {
                    val idx = pdfState.pages.indexOfFirst { it.id == ov.pageId }
                    val page = pdfState.pages.getOrNull(idx)
                    if (page != null) {
                        DocCropEnhanceScreen(
                            page = page,
                            pageIndex = idx,
                            totalPages = pdfState.pages.size,
                            onRotate = { delta -> pdfVm.rotatePage(page.id, delta) },
                            onRemove = {
                                pdfVm.removePage(page.id)
                                mainVm.closeOverlay()
                            },
                            onDone = { mainVm.closeOverlay() }
                        )
                    } else {
                        LaunchedEffect(Unit) { mainVm.closeOverlay() }
                    }
                }
                FullScreenOverlay.None -> {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val useRail = maxWidth >= 600.dp

                        Scaffold(
                            contentWindowInsets = WindowInsets.safeDrawing,
                            snackbarHost = { SnackbarHost(snackbarHostState) },
                            bottomBar = {
                                if (!useRail) {
                                    NavigationBar {
                                        AppTab.entries.forEach { tab ->
                                            val selected = activeTab == tab
                                            NavigationBarItem(
                                                selected = selected,
                                                onClick = { mainVm.selectTab(tab) },
                                                icon = {
                                                    Icon(
                                                        imageVector = tabIcon(tab, selected),
                                                        contentDescription = tab.label
                                                    )
                                                },
                                                label = { Text(tab.label, maxLines = 1) },
                                                modifier = Modifier.testTag("nav_${tab.name.lowercase()}")
                                            )
                                        }
                                    }
                                }
                            }
                        ) { innerPadding ->
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                            ) {
                                if (useRail) {
                                    NavigationRail {
                                        AppTab.entries.forEach { tab ->
                                            val selected = activeTab == tab
                                            NavigationRailItem(
                                                selected = selected,
                                                onClick = { mainVm.selectTab(tab) },
                                                icon = {
                                                    Icon(
                                                        imageVector = tabIcon(tab, selected),
                                                        contentDescription = tab.label
                                                    )
                                                },
                                                label = { Text(tab.label, maxLines = 1) }
                                            )
                                        }
                                    }
                                }

                                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                                    when (activeTab) {
                                        AppTab.HOME -> {
                                            HomeScreen(
                                                storage = storage,
                                                recentFiles = recents,
                                                favoritesCount = favorites.size,
                                                themeMode = prefs.themeMode,
                                                onCycleTheme = mainVm::cycleThemeMode,
                                                onRefresh = mainVm::refreshAll,
                                                onSearchClick = { mainVm.openOverlay(FullScreenOverlay.Search) },
                                                onOpenInternalStorage = {
                                                    mainVm.openDirectory(mainVm.storageRepo.rootStorageDir.absolutePath)
                                                },
                                                onOpenDownloads = mainVm::openDownloads,
                                                onOpenCategory = mainVm::openCategory,
                                                onOpenFavorites = mainVm::openFavorites,
                                                onOpenCleaner = { mainVm.selectTab(AppTab.CLEANER) },
                                                onScanToPdf = { mainVm.openOverlay(FullScreenOverlay.CameraScanner) },
                                                onPhotosToPdf = launchPhotoPicker,
                                                onRecentClick = { rec ->
                                                    val f = File(rec.path)
                                                    if (f.exists()) {
                                                        mainVm.onFileClicked(f.toFileItem(favoritePaths))
                                                    } else {
                                                        mainVm.emitMessage("File no longer exists on device.")
                                                    }
                                                }
                                            )
                                        }
                                        AppTab.FILES -> {
                                            FilesBrowserScreen(
                                                rootDir = mainVm.storageRepo.rootStorageDir,
                                                state = browser,
                                                prefs = prefs,
                                                onNavigateUp = mainVm::navigateUpInBrowser,
                                                onOpenDirectory = mainVm::openDirectory,
                                                onItemClick = mainVm::onFileClicked,
                                                onToggleSelect = mainVm::toggleSelection,
                                                onSelectAll = mainVm::selectAllVisible,
                                                onClearSelection = mainVm::clearSelection,
                                                onSearchClick = { mainVm.openOverlay(FullScreenOverlay.Search) },
                                                onSetSort = mainVm::setSort,
                                                onToggleViewMode = mainVm::toggleViewMode,
                                                onToggleHidden = mainVm::setShowHidden,
                                                onCreateFolder = mainVm::createFolder,
                                                onCreateTextFile = mainVm::createTextFile,
                                                onRename = mainVm::renameItem,
                                                onDeletePermanently = { mainVm.deletePermanently(it) },
                                                onCopyOrMove = mainVm::copyOrMove,
                                                onShare = mainVm::sharePaths,
                                                onToggleFavorite = mainVm::toggleFavorite,
                                                onCompressZip = mainVm::compressToZip,
                                                onExtractHere = mainVm::extractZipHere,
                                                onExtractToFolder = mainVm::extractZipToFolder,
                                                onInspectZip = mainVm::inspectZip,
                                                onOpenWith = mainVm::openWithExternal,
                                                onScanToPdf = { mainVm.openOverlay(FullScreenOverlay.CameraScanner) },
                                                onPhotosToPdf = launchPhotoPicker,
                                                onRefresh = mainVm::reloadBrowser
                                            )
                                        }
                                        AppTab.PDF_STUDIO -> {
                                            PdfStudioScreen(
                                                state = pdfState,
                                                savedRecords = savedPdfs,
                                                onScanCamera = { mainVm.openOverlay(FullScreenOverlay.CameraScanner) },
                                                onPickPhotos = launchPhotoPicker,
                                                onEditPage = { id -> mainVm.openOverlay(FullScreenOverlay.DocEditor(id)) },
                                                onMovePage = pdfVm::movePage,
                                                onRemovePage = pdfVm::removePage,
                                                onClearDraft = pdfVm::clearDraft,
                                                onGeneratePdf = { title, pageSize, quality ->
                                                    pdfVm.generatePdf(title, pageSize, quality) { res ->
                                                        res.onSuccess { pdfFile ->
                                                            mainVm.emitMessage("Saved ${pdfFile.name}")
                                                            mainVm.refreshStorageBreakdown()
                                                            mainVm.openOverlay(FullScreenOverlay.PdfViewer(pdfFile.absolutePath))
                                                        }.onFailure { err ->
                                                            mainVm.emitMessage(err.message ?: "Failed to generate PDF")
                                                        }
                                                    }
                                                },
                                                onOpenPdf = { path ->
                                                    mainVm.openOverlay(FullScreenOverlay.PdfViewer(path))
                                                },
                                                onSharePdf = { path -> mainVm.sharePaths(listOf(path)) }
                                            )
                                        }
                                        AppTab.CLEANER -> {
                                            CleanerScreen(
                                                storage = storage,
                                                junkState = junkState,
                                                isCleaning = isCleaning,
                                                onRefreshStorage = mainVm::refreshStorageBreakdown,
                                                onStartJunkScan = cleanerVm::startScan,
                                                onCancelJunkScan = cleanerVm::cancelScan,
                                                onToggleCategoryAll = cleanerVm::toggleCategoryAll,
                                                onToggleJunkItem = cleanerVm::toggleJunkItem,
                                                onCleanSelected = {
                                                    cleanerVm.cleanSelected { count, freed ->
                                                        mainVm.emitMessage("Cleaned $count item(s) · Freed ${com.example.core.FormatUtils.formatBytes(freed)}")
                                                        mainVm.refreshStorageBreakdown()
                                                        mainVm.reloadBrowser()
                                                    }
                                                },
                                                onOpenLargeFile = mainVm::onFileClicked,
                                                onShareFile = { path -> mainVm.sharePaths(listOf(path)) },
                                                onDeleteLargeFile = { item ->
                                                    mainVm.deletePermanently(listOf(item.path))
                                                },
                                                onOpenCategory = mainVm::openCategory
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Global Modals (ZIP Inspect, APK Action Sheet, Progress Dialog, Overlay Delete Confirm)
            zipInspect?.let { zState ->
                ZipInspectSheet(
                    state = zState,
                    onExtractHere = { mainVm.extractZipHere(zState.zipFile) },
                    onExtractToFolder = { mainVm.extractZipToFolder(zState.zipFile) },
                    onShare = { mainVm.sharePaths(listOf(zState.zipFile.absolutePath)) },
                    onDismiss = mainVm::dismissZipInspect
                )
            }

            apkInspect?.let { apk ->
                ApkActionSheet(
                    apkInfo = apk,
                    onInstall = { mainVm.installApk(apk.filePath) },
                    onSaveToDownloads = { mainVm.saveApkToDownloads(apk.filePath) },
                    onShare = { mainVm.sharePaths(listOf(apk.filePath)) },
                    onDelete = {
                        mainVm.dismissApkInspect()
                        pendingOverlayDelete = apk.filePath
                    },
                    onDismiss = mainVm::dismissApkInspect
                )
            }

            progress?.let { pState ->
                ProgressModalDialog(
                    state = pState,
                    onCancel = mainVm::cancelActiveOperation
                )
            }

            deleteProgress?.let { dState ->
                DeleteProgressModalDialog(
                    state = dState,
                    onCancel = mainVm::cancelActiveOperation
                )
            } ?: cleanerDeleteProgress?.let { cState ->
                DeleteProgressModalDialog(
                    state = cState,
                    onCancel = cleanerVm::cancelClean
                )
            }

            pendingOverlayDelete?.let { path ->
                val f = File(path)
                ConfirmDeleteDialog(
                    itemCount = 1,
                    totalSizeBytes = f.length(),
                    sampleName = f.name,
                    onConfirm = {
                        pendingOverlayDelete = null
                        mainVm.deletePermanently(listOf(path)) {
                            if (overlay is FullScreenOverlay.PdfViewer || overlay is FullScreenOverlay.ImageViewer) {
                                mainVm.closeOverlay()
                            }
                        }
                    },
                    onDismiss = { pendingOverlayDelete = null }
                )
            }
        }
    }
}

private fun tabIcon(tab: AppTab, selected: Boolean) = when (tab) {
    AppTab.HOME -> if (selected) Icons.Rounded.Home else Icons.Outlined.Home
    AppTab.FILES -> if (selected) Icons.Rounded.Folder else Icons.Outlined.Folder
    AppTab.PDF_STUDIO -> if (selected) Icons.Rounded.PictureAsPdf else Icons.Outlined.PictureAsPdf
    AppTab.CLEANER -> if (selected) Icons.Rounded.CleaningServices else Icons.Outlined.CleaningServices
}
