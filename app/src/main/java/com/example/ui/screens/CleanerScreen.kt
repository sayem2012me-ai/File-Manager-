package com.example.ui.screens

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.FolderDelete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.FormatUtils
import com.example.data.model.FileItem
import com.example.data.model.JunkCategory
import com.example.data.model.JunkScanState
import com.example.data.model.StorageBreakdown
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.EmptyStateView
import com.example.ui.components.FileThumbnailIcon
import com.example.ui.components.categoryColor
import com.example.ui.components.categoryIcon
import com.example.ui.theme.MonoFontFamily

@Composable
fun CleanerScreen(
    storage: StorageBreakdown,
    junkState: JunkScanState,
    isCleaning: Boolean,
    onRefreshStorage: () -> Unit,
    onStartJunkScan: () -> Unit,
    onCancelJunkScan: () -> Unit,
    onToggleCategoryAll: (JunkCategory, Boolean) -> Unit,
    onToggleJunkItem: (String) -> Unit,
    onCleanSelected: () -> Unit,
    onOpenLargeFile: (FileItem) -> Unit,
    onShareFile: (String) -> Unit,
    onDeleteLargeFile: (FileItem) -> Unit,
    onOpenCategory: (com.example.data.model.FileCategory) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val expandedCategories = remember { mutableStateMapOf<JunkCategory, Boolean>() }
    var showConfirmClean by remember { mutableStateOf(false) }
    var deleteLargeTarget by remember { mutableStateOf<FileItem?>(null) }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Storage & Cleaner", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Analyze usage & remove junk permanently",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = {
                if (selectedTab == 0) onStartJunkScan() else onRefreshStorage()
            }) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Rescan")
            }
        }

        PrimaryTabRow(selectedTabIndex = selectedTab) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("Junk Cleaner") }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("Storage Stats") }
            )
        }

        if (selectedTab == 0) {
            JunkCleanerTab(
                junkState = junkState,
                isCleaning = isCleaning,
                expandedCategories = expandedCategories,
                onStartScan = onStartJunkScan,
                onCancelScan = onCancelJunkScan,
                onToggleCategoryAll = onToggleCategoryAll,
                onToggleItem = onToggleJunkItem,
                onRequestClean = { showConfirmClean = true }
            )
        } else {
            StorageBreakdownTab(
                storage = storage,
                onRefresh = onRefreshStorage,
                onOpenCategory = onOpenCategory,
                onOpenFile = onOpenLargeFile,
                onShareFile = onShareFile,
                onDeleteFile = { deleteLargeTarget = it }
            )
        }
    }

    if (showConfirmClean) {
        ConfirmDeleteDialog(
            itemCount = junkState.totalSelectedCount,
            totalSizeBytes = junkState.totalReclaimableBytes,
            onConfirm = {
                showConfirmClean = false
                onCleanSelected()
            },
            onDismiss = { showConfirmClean = false }
        )
    }

    deleteLargeTarget?.let { item ->
        ConfirmDeleteDialog(
            itemCount = 1,
            totalSizeBytes = item.sizeBytes,
            sampleName = item.name,
            onConfirm = {
                deleteLargeTarget = null
                onDeleteLargeFile(item)
            },
            onDismiss = { deleteLargeTarget = null }
        )
    }
}

@Composable
private fun JunkCleanerTab(
    junkState: JunkScanState,
    isCleaning: Boolean,
    expandedCategories: MutableMap<JunkCategory, Boolean>,
    onStartScan: () -> Unit,
    onCancelScan: () -> Unit,
    onToggleCategoryAll: (JunkCategory, Boolean) -> Unit,
    onToggleItem: (String) -> Unit,
    onRequestClean: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Summary Header Card
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        when {
                            junkState.isScanning -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Scanning device storage...", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            "${junkState.scanStatus} (${junkState.scannedFilesCount} files)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().clip(CircleShape))
                                OutlinedButton(onClick = onCancelScan, shape = RoundedCornerShape(12.dp)) {
                                    Text("Stop Scan")
                                }
                            }
                            !junkState.hasScanned -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Rounded.CleaningServices,
                                        null,
                                        tint = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.size(34.dp)
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Find & Clean Junk Files", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            "Detects temp/log files, thumbnails, empty folders, APKs, and exact SHA-256 duplicates.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Button(
                                    onClick = onStartScan,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("start_junk_scan_btn"),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text("Scan Junk Files")
                                }
                            }
                            else -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            "Selected to clean",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            FormatUtils.formatBytes(junkState.totalReclaimableBytes),
                                            style = MaterialTheme.typography.displaySmall.copy(fontFamily = MonoFontFamily),
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                        Text(
                                            "${junkState.totalSelectedCount} of ${junkState.allItems.size} items selected",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    OutlinedButton(onClick = onStartScan, shape = RoundedCornerShape(12.dp)) {
                                        Text("Rescan")
                                    }
                                }
                                if (junkState.lastCleanedCount > 0) {
                                    Text(
                                        "Last clean freed ${FormatUtils.formatBytes(junkState.lastFreedBytes)} (${junkState.lastCleanedCount} items)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (junkState.hasScanned && !junkState.isScanning && junkState.allItems.isEmpty()) {
                item {
                    EmptyStateView(
                        title = "All Clean!",
                        subtitle = "No leftover junk files, empty folders, or duplicate files were found in accessible storage.",
                        drawableRes = R.drawable.img_all_clean_1797667006940
                    )
                }
            }

            // Standard Junk Categories
            JunkCategory.entries.filter { it != JunkCategory.DUPLICATES }.forEach { category ->
                val list = junkState.itemsByCategory[category].orEmpty()
                if (list.isNotEmpty()) {
                    item(key = category.name) {
                        val expanded = expandedCategories[category] ?: false
                        val selectedCount = list.count { it.selected }
                        val allSelected = selectedCount == list.size
                        val totalBytes = list.sumOf { it.sizeBytes }

                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 1.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { expandedCategories[category] = !expanded }
                                        .padding(horizontal = 10.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = allSelected,
                                        onCheckedChange = { onToggleCategoryAll(category, it) }
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(category.label, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "${list.size} items · ${if (category == JunkCategory.EMPTY_FOLDERS) "Empty dirs" else FormatUtils.formatBytes(totalBytes)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { expandedCategories[category] = !expanded }) {
                                        Icon(
                                            if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                            contentDescription = "Expand"
                                        )
                                    }
                                }
                                AnimatedVisibility(visible = expanded) {
                                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                                        list.take(60).forEach { item ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable { onToggleItem(item.id) }
                                                    .padding(vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Checkbox(
                                                    checked = item.selected,
                                                    onCheckedChange = { onToggleItem(item.id) }
                                                )
                                                Icon(
                                                    if (item.isDirectory) Icons.Rounded.FolderDelete else Icons.Rounded.DeleteForever,
                                                    null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(Modifier.width(8.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(item.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text(item.detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                                if (!item.isDirectory) {
                                                    Text(
                                                        FormatUtils.formatBytes(item.sizeBytes),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                        if (list.size > 60) {
                                            Text(
                                                "+ ${list.size - 60} more items",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(12.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Duplicate Files Section
            if (junkState.duplicateGroups.isNotEmpty()) {
                item(key = "duplicates_header") {
                    val expanded = expandedCategories[JunkCategory.DUPLICATES] ?: true
                    val dupeItems = junkState.duplicateGroups.flatMap { it.items }
                    val selectedDupes = dupeItems.filter { it.selected }
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { expandedCategories[JunkCategory.DUPLICATES] = !expanded }
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = selectedDupes.isNotEmpty(),
                                    onCheckedChange = { onToggleCategoryAll(JunkCategory.DUPLICATES, it) }
                                )
                                Icon(Icons.Rounded.FileCopy, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Duplicate Files (SHA-256)", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        "${junkState.duplicateGroups.size} groups · ${FormatUtils.formatBytes(selectedDupes.sumOf { it.sizeBytes })} selected",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { expandedCategories[JunkCategory.DUPLICATES] = !expanded }) {
                                    Icon(
                                        if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = "Expand duplicates"
                                    )
                                }
                            }
                            AnimatedVisibility(visible = expanded) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    junkState.duplicateGroups.take(25).forEach { group ->
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(modifier = Modifier.padding(8.dp)) {
                                                Text(
                                                    "${group.items.size} identical copies · ${FormatUtils.formatBytes(group.sizeBytes)} each",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                                group.items.forEach { item ->
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clickable { onToggleItem(item.id) },
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Checkbox(
                                                            checked = item.selected,
                                                            onCheckedChange = { onToggleItem(item.id) }
                                                        )
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(item.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                            Text(item.detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(84.dp)) }
        }

        // Sticky Clean Now Button
        if (junkState.hasScanned && !junkState.isScanning && junkState.totalSelectedCount > 0) {
            Button(
                onClick = onRequestClean,
                enabled = !isCleaning,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .height(52.dp)
                    .testTag("clean_selected_junk_btn")
            ) {
                if (isCleaning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.onError,
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Cleaning permanently...")
                } else {
                    Icon(Icons.Rounded.DeleteForever, null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Clean Selected (${FormatUtils.formatBytes(junkState.totalReclaimableBytes)})")
                }
            }
        }
    }
}

@Composable
private fun StorageBreakdownTab(
    storage: StorageBreakdown,
    onRefresh: () -> Unit,
    onOpenCategory: (com.example.data.model.FileCategory) -> Unit,
    onOpenFile: (FileItem) -> Unit,
    onShareFile: (String) -> Unit,
    onDeleteFile: (FileItem) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Used Space", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                FormatUtils.formatBytes(storage.usedBytes),
                                style = MaterialTheme.typography.headlineSmall.copy(fontFamily = MonoFontFamily)
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Free Space", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                FormatUtils.formatBytes(storage.freeBytes),
                                style = MaterialTheme.typography.headlineSmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                    LinearProgressIndicator(
                        progress = { storage.usedFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(CircleShape)
                    )
                    Text(
                        "Total device storage: ${FormatUtils.formatBytes(storage.totalBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            Text("Usage by Category", style = MaterialTheme.typography.titleMedium)
        }

        val totalRef = storage.usedBytes.coerceAtLeast(1L).toFloat()
        items(storage.categories.sortedByDescending { it.totalBytes }, key = { it.category.name }) { stat ->
            val accent = categoryColor(stat.category)
            val pct = ((stat.totalBytes / totalRef) * 100f).coerceIn(0f, 100f)
            Surface(
                onClick = { onOpenCategory(stat.category) },
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(accent.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(categoryIcon(stat.category), null, tint = accent, modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stat.category.label, style = MaterialTheme.typography.titleSmall)
                            Text("${stat.count} files", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                FormatUtils.formatBytes(stat.totalBytes),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                "${pct.toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    LinearProgressIndicator(
                        progress = { (stat.totalBytes / totalRef).coerceIn(0f, 1f) },
                        color = accent,
                        trackColor = accent.copy(alpha = 0.14f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                    )
                }
            }
        }

        if (storage.largeFiles.isNotEmpty()) {
            item {
                Spacer(Modifier.height(6.dp))
                Text("Largest Files (> 5 MB)", style = MaterialTheme.typography.titleMedium)
            }
            items(storage.largeFiles, key = { it.path }) { file ->
                Surface(
                    onClick = { onOpenFile(file) },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FileThumbnailIcon(item = file, size = 44.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(file.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                FormatUtils.formatBytes(file.sizeBytes),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(onClick = { onShareFile(file.path) }) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share", modifier = Modifier.size(20.dp))
                        }
                        IconButton(onClick = { onDeleteFile(file) }) {
                            Icon(Icons.Rounded.DeleteForever, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(24.dp)) }
    }
}
