package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.data.local.SearchHistoryEntity
import com.example.data.model.DateFilter
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.SearchFilter
import com.example.data.model.SizeFilter
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.components.FileActionSheet
import com.example.ui.components.FileRowItem
import com.example.ui.components.FolderPickerDialog
import com.example.ui.components.PropertiesSheet
import com.example.ui.components.TextInputDialog
import com.example.viewmodel.SearchUiState
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    rootDir: File,
    state: SearchUiState,
    history: List<SearchHistoryEntity>,
    onBack: () -> Unit,
    onUpdateFilter: ((SearchFilter) -> SearchFilter) -> Unit,
    onSearch: (String?) -> Unit,
    onCancelSearch: () -> Unit,
    onClearHistory: () -> Unit,
    onItemClick: (FileItem) -> Unit,
    onShare: (List<String>) -> Unit,
    onRename: (String, String) -> Unit,
    onCopyOrMove: (List<String>, String, Boolean) -> Unit,
    onDeletePermanently: (List<String>) -> Unit,
    onToggleFavorite: (FileItem) -> Unit,
    onCompressZip: (List<String>, String) -> Unit,
    onExtractHere: (File) -> Unit,
    onExtractToFolder: (File, String?) -> Unit,
    onInspectZip: (File) -> Unit,
    onJumpToFolder: (String) -> Unit,
    onOpenWith: (String) -> Unit
) {
    BackHandler(onBack = {
        onCancelSearch()
        onBack()
    })
    val keyboard = LocalSoftwareKeyboardController.current
    var actionItem by remember { mutableStateOf<FileItem?>(null) }
    var propsItem by remember { mutableStateOf<FileItem?>(null) }
    var deleteItem by remember { mutableStateOf<FileItem?>(null) }
    var renameItem by remember { mutableStateOf<FileItem?>(null) }
    var compressItem by remember { mutableStateOf<FileItem?>(null) }
    var extractFolderZip by remember { mutableStateOf<File?>(null) }
    var copyMoveState by remember { mutableStateOf<Pair<FileItem, Boolean>?>(null) }

    val filterCategories = listOf(
        FileCategory.ALL, FileCategory.PDF, FileCategory.IMAGE, FileCategory.VIDEO,
        FileCategory.AUDIO, FileCategory.DOCUMENT, FileCategory.ARCHIVE, FileCategory.APK
    )

    val hasActiveFilters = state.filter.category != FileCategory.ALL ||
        state.filter.sizeFilter != SizeFilter.ANY ||
        state.filter.dateFilter != DateFilter.ANY ||
        state.filter.includeHidden

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = {
                        onCancelSearch()
                        onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    OutlinedTextField(
                        value = state.filter.query,
                        onValueChange = { q -> onUpdateFilter { it.copy(query = q) } },
                        placeholder = { Text("Search name, .pdf, .apk...") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = {
                            keyboard?.hide()
                            onSearch(null)
                        }),
                        trailingIcon = {
                            if (state.filter.query.isNotEmpty()) {
                                IconButton(onClick = { onUpdateFilter { it.copy(query = "") } }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Clear")
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("deep_search_input")
                    )
                },
                actions = {
                    if (state.isSearching) {
                        IconButton(onClick = onCancelSearch) {
                            Icon(Icons.Rounded.Stop, contentDescription = "Stop search", tint = MaterialTheme.colorScheme.error)
                        }
                    } else {
                        IconButton(
                            onClick = {
                                keyboard?.hide()
                                onSearch(null)
                            },
                            modifier = Modifier.testTag("deep_search_go_btn")
                        ) {
                            Icon(Icons.Rounded.Search, contentDescription = "Run deep search")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // File type filter chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                filterCategories.forEach { cat ->
                    FilterChip(
                        selected = state.filter.category == cat,
                        onClick = {
                            onUpdateFilter { it.copy(category = cat) }
                            onSearch(null)
                        },
                        label = { Text(cat.label) }
                    )
                }
            }

            // Size + Date + Hidden filters
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SizeFilter.entries.forEach { sf ->
                    FilterChip(
                        selected = state.filter.sizeFilter == sf,
                        onClick = {
                            onUpdateFilter { it.copy(sizeFilter = sf) }
                            onSearch(null)
                        },
                        label = { Text(sf.label) }
                    )
                }
                DateFilter.entries.filter { it != DateFilter.ANY }.forEach { df ->
                    FilterChip(
                        selected = state.filter.dateFilter == df,
                        onClick = {
                            val next = if (state.filter.dateFilter == df) DateFilter.ANY else df
                            onUpdateFilter { it.copy(dateFilter = next) }
                            onSearch(null)
                        },
                        label = { Text(df.label) }
                    )
                }
                FilterChip(
                    selected = state.filter.includeHidden,
                    onClick = {
                        onUpdateFilter { it.copy(includeHidden = !it.includeHidden) }
                        onSearch(null)
                    },
                    label = { Text("Hidden") }
                )
            }

            if (state.isSearching) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            when {
                !state.hasSearched && history.isNotEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Recent searches", style = MaterialTheme.typography.titleSmall)
                            TextButton(onClick = onClearHistory) { Text("Clear") }
                        }
                        history.forEach { entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        onUpdateFilter { it.copy(query = entry.query) }
                                        onSearch(entry.query)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.History, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(12.dp))
                                Text(entry.query, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                !state.hasSearched -> {
                    EmptyStateView(
                        title = "Deep Search Storage",
                        subtitle = "Search every accessible folder by name, file type, size threshold, date modified, or hidden files.",
                        icon = Icons.Rounded.Search
                    )
                }
                state.results.isEmpty() && !state.isSearching -> {
                    EmptyStateView(
                        title = "No matching files",
                        subtitle = "Try broadening your query or resetting the filter chips.",
                        icon = Icons.Rounded.Search,
                        actionLabel = if (hasActiveFilters) "Reset Filters" else null,
                        onAction = if (hasActiveFilters) {
                            {
                                onUpdateFilter { SearchFilter(query = it.query) }
                                onSearch(null)
                            }
                        } else null
                    )
                }
                else -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${state.results.size} result(s)${if (state.isSearching) " · scanning..." else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (hasActiveFilters) {
                            TextButton(onClick = {
                                onUpdateFilter { SearchFilter(query = it.query) }
                                onSearch(null)
                            }) {
                                Text("Reset filters")
                            }
                        }
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        items(state.results, key = { it.path }) { item ->
                            FileRowItem(
                                item = item,
                                selected = false,
                                selectionMode = false,
                                onClick = { onItemClick(item) },
                                onLongClick = { actionItem = item },
                                onMoreClick = { actionItem = item }
                            )
                        }
                        item { Spacer(Modifier.height(24.dp)) }
                    }
                }
            }
        }
    }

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
                renameItem = item
            },
            onCopy = {
                actionItem = null
                copyMoveState = item to false
            },
            onMove = {
                actionItem = null
                copyMoveState = item to true
            },
            onToggleFavorite = {
                actionItem = null
                onToggleFavorite(item)
            },
            onCompressZip = {
                actionItem = null
                compressItem = item
            },
            onExtractHere = {
                actionItem = null
                onExtractHere(File(item.path))
            },
            onExtractToFolder = {
                actionItem = null
                extractFolderZip = File(item.path)
            },
            onInspectZip = {
                actionItem = null
                onInspectZip(File(item.path))
            },
            onProperties = {
                actionItem = null
                propsItem = item
            },
            onOpenWith = {
                actionItem = null
                onOpenWith(item.path)
            },
            onOpenContainingFolder = {
                actionItem = null
                onJumpToFolder(item.parentPath)
            },
            onDelete = {
                actionItem = null
                deleteItem = item
            },
            onDismiss = { actionItem = null }
        )
    }

    renameItem?.let { item ->
        TextInputDialog(
            title = "Rename",
            label = "New name",
            initialValue = item.name,
            confirmLabel = "Rename",
            onConfirm = { newName ->
                renameItem = null
                onRename(item.path, newName)
            },
            onDismiss = { renameItem = null }
        )
    }

    compressItem?.let { item ->
        TextInputDialog(
            title = "Compress to ZIP",
            label = "Archive name",
            initialValue = item.name.substringBeforeLast('.').ifBlank { item.name },
            confirmLabel = "Create ZIP",
            onConfirm = { archiveName ->
                compressItem = null
                onCompressZip(listOf(item.path), archiveName)
            },
            onDismiss = { compressItem = null }
        )
    }

    extractFolderZip?.let { zip ->
        TextInputDialog(
            title = "Extract to Folder",
            label = "Folder name",
            initialValue = zip.nameWithoutExtension.ifBlank { "Extracted" },
            confirmLabel = "Extract",
            onConfirm = { folderName ->
                extractFolderZip = null
                onExtractToFolder(zip, folderName)
            },
            onDismiss = { extractFolderZip = null }
        )
    }

    copyMoveState?.let { (item, isMove) ->
        FolderPickerDialog(
            title = if (isMove) "Move to..." else "Copy to...",
            rootDir = rootDir,
            confirmLabel = if (isMove) "Move Here" else "Copy Here",
            onPick = { dest ->
                copyMoveState = null
                onCopyOrMove(listOf(item.path), dest.absolutePath, isMove)
            },
            onDismiss = { copyMoveState = null }
        )
    }

    propsItem?.let { item ->
        PropertiesSheet(item = item, onDismiss = { propsItem = null })
    }

    deleteItem?.let { item ->
        ConfirmDeleteDialog(
            itemCount = 1,
            totalSizeBytes = item.sizeBytes,
            sampleName = item.name,
            onConfirm = {
                deleteItem = null
                onDeletePermanently(listOf(item.path))
            },
            onDismiss = { deleteItem = null }
        )
    }
}
