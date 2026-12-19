package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import com.example.core.FormatUtils
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.UserPrefs
import com.example.data.model.FileItem
import com.example.data.model.SortField
import com.example.data.model.SortOrder
import com.example.data.model.ViewMode
import com.example.ui.components.BreadcrumbBar
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.components.FileActionSheet
import com.example.ui.components.FileGridItem
import com.example.ui.components.FileRowItem
import com.example.ui.components.FolderPickerDialog
import com.example.ui.components.PropertiesSheet
import com.example.ui.components.SortAndViewSheet
import com.example.ui.components.TextInputDialog
import com.example.viewmodel.BrowserState
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesBrowserScreen(
    rootDir: File,
    state: BrowserState,
    prefs: UserPrefs,
    onNavigateUp: () -> Boolean,
    onOpenDirectory: (String) -> Unit,
    onItemClick: (FileItem) -> Unit,
    onToggleSelect: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onSearchClick: () -> Unit,
    onSetSort: (SortField, SortOrder) -> Unit,
    onToggleViewMode: () -> Unit,
    onToggleHidden: (Boolean) -> Unit,
    onCreateFolder: (String) -> Unit,
    onCreateTextFile: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDeletePermanently: (List<String>) -> Unit,
    onCopyOrMove: (List<String>, String, Boolean) -> Unit,
    onShare: (List<String>) -> Unit,
    onToggleFavorite: (FileItem) -> Unit,
    onCompressZip: (List<String>, String) -> Unit,
    onExtractHere: (File) -> Unit,
    onExtractToFolder: (File, String?) -> Unit,
    onInspectZip: (File) -> Unit,
    onOpenWith: (String) -> Unit,
    onScanToPdf: () -> Unit,
    onPhotosToPdf: () -> Unit,
    onRefresh: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val canGoBack = state.isSelectionMode || !state.isAtRootDirectory || state.currentPath != rootDir.absolutePath
    BackHandler(enabled = canGoBack) { onNavigateUp() }

    var showSortSheet by remember { mutableStateOf(false) }
    var showCreateSheet by remember { mutableStateOf(false) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var showNewFileDialog by remember { mutableStateOf(false) }
    var actionItem by remember { mutableStateOf<FileItem?>(null) }
    var propertiesItem by remember { mutableStateOf<FileItem?>(null) }
    var renameTarget by remember { mutableStateOf<FileItem?>(null) }
    var deleteTargets by remember { mutableStateOf<List<String>?>(null) }
    var compressTargets by remember { mutableStateOf<List<String>?>(null) }
    var extractFolderTarget by remember { mutableStateOf<File?>(null) }
    var copyMoveState by remember { mutableStateOf<Pair<List<String>, Boolean>?>(null) }

    Scaffold(
        modifier = modifier,
        topBar = {
            if (state.isSelectionMode) {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = onClearSelection) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear selection")
                        }
                    },
                    title = {
                        Text("${state.selectedPaths.size} selected", style = MaterialTheme.typography.titleLarge)
                    },
                    actions = {
                        IconButton(onClick = onSelectAll) {
                            Icon(Icons.Rounded.SelectAll, contentDescription = "Select all")
                        }
                    }
                )
            } else {
                TopAppBar(
                    navigationIcon = {
                        if (!state.isAtRootDirectory || state.currentPath != rootDir.absolutePath) {
                            IconButton(onClick = { onNavigateUp() }) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                            }
                        }
                    },
                    title = {
                        Text(
                            text = state.headerTitle,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    actions = {
                        IconButton(onClick = onSearchClick) {
                            Icon(Icons.Rounded.Search, contentDescription = "Deep search")
                        }
                        IconButton(onClick = onToggleViewMode) {
                            Icon(
                                imageVector = if (prefs.viewMode == ViewMode.LIST) Icons.Rounded.GridView else Icons.Rounded.ViewList,
                                contentDescription = "Toggle view mode"
                            )
                        }
                        IconButton(onClick = { showSortSheet = true }) {
                            Icon(Icons.Rounded.Sort, contentDescription = "Sort and filter")
                        }
                    }
                )
            }
        },
        floatingActionButton = {
            if (!state.isSelectionMode && state.isAtRootDirectory) {
                FloatingActionButton(
                    onClick = { showCreateSheet = true },
                    modifier = Modifier.testTag("browser_fab_create")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Create")
                }
            }
        },
        bottomBar = {
            AnimatedVisibility(visible = state.isSelectionMode) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        val selectedList = state.selectedPaths.toList()
                        BatchActionItem(Icons.Rounded.ContentCopy, "Copy") {
                            copyMoveState = selectedList to false
                        }
                        BatchActionItem(Icons.Rounded.DriveFileMove, "Move") {
                            copyMoveState = selectedList to true
                        }
                        BatchActionItem(Icons.Rounded.FolderZip, "ZIP") {
                            compressTargets = selectedList
                        }
                        BatchActionItem(Icons.Rounded.Share, "Share") {
                            onShare(selectedList)
                        }
                        BatchActionItem(Icons.Rounded.DeleteForever, "Delete", isError = true) {
                            deleteTargets = selectedList
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (state.isAtRootDirectory) {
                BreadcrumbBar(
                    rootPath = rootDir.absolutePath,
                    currentPath = state.currentPath,
                    onSegmentClick = onOpenDirectory
                )
            }

            if (!state.isLoading && state.items.isNotEmpty()) {
                val folderCount = state.items.count { it.isDirectory }
                val fileCount = state.items.size - folderCount
                val totalSize = state.items.sumOf { it.sizeBytes }
                val summary = buildString {
                    if (folderCount > 0) append("$folderCount folder${if (folderCount == 1) "" else "s"}")
                    if (folderCount > 0 && fileCount > 0) append(" · ")
                    if (fileCount > 0) append("$fileCount file${if (fileCount == 1) "" else "s"}")
                    if (totalSize > 0L) append(" · ${FormatUtils.formatBytes(totalSize)}")
                    append("  ·  ${prefs.sortField.label} (${if (prefs.sortOrder == SortOrder.ASC) "A–Z" else "Z–A"})")
                }
                Text(
                    text = summary,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
                )
            }

            PullToRefreshBox(
                isRefreshing = state.isLoading,
                onRefresh = onRefresh,
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                when {
                    state.isLoading && state.items.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    state.errorMessage != null -> {
                        EmptyStateView(
                            title = "Folder restricted",
                            subtitle = state.errorMessage,
                            icon = Icons.Rounded.FolderOpen,
                            actionLabel = "Go Back",
                            onAction = { onNavigateUp() }
                        )
                    }
                    state.items.isEmpty() -> {
                        EmptyStateView(
                            title = if (state.showingFavoritesOnly) "No favorites yet" else "This folder is empty",
                            subtitle = if (state.showingFavoritesOnly) {
                                "Pin important files or folders from their menu to access them quickly."
                            } else {
                                "Tap + to create a folder, note, or scan documents into a PDF."
                            },
                            icon = Icons.Rounded.FolderOpen
                        )
                    }
                    prefs.viewMode == ViewMode.LIST -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            items(state.items, key = { it.path }) { item ->
                                val selected = item.path in state.selectedPaths
                                FileRowItem(
                                    item = item,
                                    selected = selected,
                                    selectionMode = state.isSelectionMode,
                                    onClick = {
                                        if (state.isSelectionMode) onToggleSelect(item.path) else onItemClick(item)
                                    },
                                    onLongClick = { onToggleSelect(item.path) },
                                    onMoreClick = { actionItem = item }
                                )
                            }
                            item { Spacer(Modifier.height(72.dp)) }
                        }
                    }
                    else -> {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 112.dp),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(state.items, key = { it.path }) { item ->
                                val selected = item.path in state.selectedPaths
                                FileGridItem(
                                    item = item,
                                    selected = selected,
                                    onClick = {
                                        if (state.isSelectionMode) onToggleSelect(item.path) else onItemClick(item)
                                    },
                                    onLongClick = { onToggleSelect(item.path) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Create Bottom Sheet
    if (showCreateSheet) {
        ModalBottomSheet(onDismissRequest = { showCreateSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    "Create or Scan",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
                CreateSheetRow(Icons.Rounded.CreateNewFolder, "New Folder", "Organize files inside this directory") {
                    showCreateSheet = false
                    showNewFolderDialog = true
                }
                CreateSheetRow(Icons.Rounded.NoteAdd, "New Text File", "Create an editable .txt note") {
                    showCreateSheet = false
                    showNewFileDialog = true
                }
                CreateSheetRow(Icons.Rounded.DocumentScanner, "Camera to PDF", "Take photos directly into a PDF") {
                    showCreateSheet = false
                    onScanToPdf()
                }
                CreateSheetRow(Icons.Rounded.PhotoLibrary, "Photos to PDF", "Add exact gallery photos into a PDF") {
                    showCreateSheet = false
                    onPhotosToPdf()
                }
            }
        }
    }

    // Sort & View Sheet
    if (showSortSheet) {
        SortAndViewSheet(
            currentField = prefs.sortField,
            currentOrder = prefs.sortOrder,
            currentViewMode = prefs.viewMode,
            showHidden = prefs.showHidden,
            onSelectSort = onSetSort,
            onToggleViewMode = onToggleViewMode,
            onToggleHidden = onToggleHidden,
            onDismiss = { showSortSheet = false }
        )
    }

    // Single-item Action Sheet (with separate Extract Here & Extract to Folder!)
    actionItem?.let { item ->
        FileActionSheet(
            item = item,
            onOpen = {
                actionItem = null
                onItemClick(item)
            },
            onShare = {
                actionItem = null
                onShare(listOf(item.path))
            },
            onRename = {
                actionItem = null
                renameTarget = item
            },
            onCopy = {
                actionItem = null
                copyMoveState = listOf(item.path) to false
            },
            onMove = {
                actionItem = null
                copyMoveState = listOf(item.path) to true
            },
            onToggleFavorite = {
                actionItem = null
                onToggleFavorite(item)
            },
            onCompressZip = {
                actionItem = null
                compressTargets = listOf(item.path)
            },
            onExtractHere = {
                actionItem = null
                onExtractHere(File(item.path))
            },
            onExtractToFolder = {
                actionItem = null
                extractFolderTarget = File(item.path)
            },
            onInspectZip = {
                actionItem = null
                onInspectZip(File(item.path))
            },
            onProperties = {
                actionItem = null
                propertiesItem = item
            },
            onOpenWith = {
                actionItem = null
                onOpenWith(item.path)
            },
            onDelete = {
                actionItem = null
                deleteTargets = listOf(item.path)
            },
            onDismiss = { actionItem = null }
        )
    }

    propertiesItem?.let { item ->
        PropertiesSheet(item = item, onDismiss = { propertiesItem = null })
    }

    if (showNewFolderDialog) {
        TextInputDialog(
            title = "New Folder",
            label = "Folder name",
            initialValue = "",
            confirmLabel = "Create",
            onConfirm = {
                showNewFolderDialog = false
                onCreateFolder(it)
            },
            onDismiss = { showNewFolderDialog = false }
        )
    }

    if (showNewFileDialog) {
        TextInputDialog(
            title = "New Text File",
            label = "File name (e.g. notes.txt)",
            initialValue = "notes.txt",
            confirmLabel = "Create",
            onConfirm = {
                showNewFileDialog = false
                onCreateTextFile(it)
            },
            onDismiss = { showNewFileDialog = false }
        )
    }

    renameTarget?.let { item ->
        TextInputDialog(
            title = "Rename",
            label = "New name",
            initialValue = item.name,
            confirmLabel = "Rename",
            onConfirm = {
                renameTarget = null
                onRename(item.path, it)
            },
            onDismiss = { renameTarget = null }
        )
    }

    compressTargets?.let { paths ->
        val defaultName = if (paths.size == 1) File(paths.first()).nameWithoutExtension else "Archive"
        TextInputDialog(
            title = "Compress to ZIP",
            label = "Archive name",
            initialValue = defaultName,
            confirmLabel = "Create ZIP",
            supportingText = "Compresses ${paths.size} selected item(s)",
            onConfirm = {
                compressTargets = null
                onCompressZip(paths, it)
            },
            onDismiss = { compressTargets = null }
        )
    }

    extractFolderTarget?.let { zip ->
        TextInputDialog(
            title = "Extract to Folder",
            label = "Folder name",
            initialValue = zip.nameWithoutExtension.ifBlank { "Extracted" },
            confirmLabel = "Extract",
            supportingText = "Creates this subfolder next to the ZIP and extracts inside it",
            onConfirm = {
                extractFolderTarget = null
                onExtractToFolder(zip, it)
            },
            onDismiss = { extractFolderTarget = null }
        )
    }

    copyMoveState?.let { (paths, isMove) ->
        FolderPickerDialog(
            title = if (isMove) "Move ${paths.size} item(s) to..." else "Copy ${paths.size} item(s) to...",
            rootDir = rootDir,
            confirmLabel = if (isMove) "Move Here" else "Copy Here",
            onPick = { dest ->
                copyMoveState = null
                onCopyOrMove(paths, dest.absolutePath, isMove)
            },
            onDismiss = { copyMoveState = null }
        )
    }

    deleteTargets?.let { paths ->
        val sampleName = if (paths.size == 1) File(paths.first()).name else null
        val sizeSum = paths.sumOf { p -> File(p).let { if (it.isFile) it.length() else 0L } }
        ConfirmDeleteDialog(
            itemCount = paths.size,
            totalSizeBytes = sizeSum,
            sampleName = sampleName,
            onConfirm = {
                deleteTargets = null
                onDeletePermanently(paths)
            },
            onDismiss = { deleteTargets = null }
        )
    }
}

@Composable
private fun BatchActionItem(
    icon: ImageVector,
    label: String,
    isError: Boolean = false,
    onClick: () -> Unit
) {
    val tint = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(2.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = tint)
    }
}

@Composable
private fun CreateSheetRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
