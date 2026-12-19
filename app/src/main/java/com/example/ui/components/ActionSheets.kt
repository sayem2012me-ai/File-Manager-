package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.example.core.FormatUtils
import com.example.data.model.ApkInfo
import com.example.data.model.FileItem
import com.example.ui.theme.CatApkColor
import com.example.ui.theme.CatArchiveColor
import com.example.ui.theme.CatFolderColor
import com.example.ui.theme.MonoFontFamily
import com.example.viewmodel.ZipInspectState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZipInspectSheet(
    state: ZipInspectState,
    onExtractHere: () -> Unit,
    onExtractToFolder: () -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(CatArchiveColor.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.FolderZip, null, tint = CatArchiveColor, modifier = Modifier.size(26.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.zipFile.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${FormatUtils.formatBytes(state.zipFile.length())} · ${state.entries.size} entries",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onShare) {
                    Icon(Icons.Rounded.Share, contentDescription = "Share archive")
                }
            }

            // Two separate extraction buttons as explicitly requested
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onExtractHere,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("zip_extract_here_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Unarchive, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Extract Here", maxLines = 1)
                }
                Button(
                    onClick = onExtractToFolder,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("zip_extract_folder_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.CreateNewFolder, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("To Folder", maxLines = 1)
                }
            }

            Text(
                text = "“To Folder” creates \"${state.zipFile.nameWithoutExtension}\" and extracts everything neatly inside it.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider()

            when {
                state.isLoading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
                state.error != null -> {
                    Text(
                        text = state.error,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                }
                state.entries.isEmpty() -> {
                    Text(
                        text = "This archive is empty.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(state.entries) { entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (entry.isDirectory) Icons.Rounded.Folder else Icons.Rounded.FolderZip,
                                    contentDescription = null,
                                    tint = if (entry.isDirectory) CatFolderColor else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = entry.name,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (!entry.isDirectory && entry.uncompressedSize > 0) {
                                    Text(
                                        text = FormatUtils.formatBytes(entry.uncompressedSize),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApkActionSheet(
    apkInfo: ApkInfo,
    onInstall: () -> Unit,
    onSaveToDownloads: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val iconBitmap: Bitmap? = remember(apkInfo.filePath) {
        runCatching { apkInfo.icon?.toBitmap(128, 128) }.getOrNull()
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(CatApkColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (iconBitmap != null) {
                        Image(
                            bitmap = iconBitmap.asImageBitmap(),
                            contentDescription = apkInfo.appLabel,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    } else {
                        Icon(Icons.Rounded.Android, null, tint = CatApkColor, modifier = Modifier.size(30.dp))
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = apkInfo.appLabel,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = apkInfo.packageName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Version", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${apkInfo.versionName} (${apkInfo.versionCode})", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Package Size", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(FormatUtils.formatBytes(apkInfo.fileSize), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Button(
                onClick = onInstall,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("apk_install_btn"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.InstallMobile, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Install APK")
            }

            OutlinedButton(
                onClick = onSaveToDownloads,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("apk_download_copy_btn"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.Download, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Save Copy to Downloads")
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onShare,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.Share, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Share")
                }
                OutlinedButton(
                    onClick = onDelete,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.DeleteForever, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Delete")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PropertiesSheet(
    item: FileItem,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var sha256 by remember(item.path) { mutableStateOf<String?>(null) }
    var md5 by remember(item.path) { mutableStateOf<String?>(null) }
    var dirSize by remember(item.path) { mutableStateOf<Long?>(null) }
    var copiedLabel by remember { mutableStateOf<String?>(null) }
    val file = remember(item.path) { File(item.path) }

    fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText(label, text))
        copiedLabel = label
    }

    LaunchedEffect(item.path) {
        withContext(Dispatchers.IO) {
            if (file.isDirectory) {
                var sum = 0L
                val stack = ArrayDeque<File>()
                stack.add(file)
                while (stack.isNotEmpty()) {
                    val cur = stack.removeFirst()
                    cur.listFiles()?.forEach {
                        if (it.isDirectory) stack.add(it) else sum += it.length()
                    }
                }
                dirSize = sum
            } else if (file.length() <= 120L * 1024L * 1024L) {
                sha256 = FormatUtils.computeHash(file, "SHA-256")
                md5 = FormatUtils.computeHash(file, "MD5")
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FileThumbnailIcon(item = item, size = 48.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(item.category.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (copiedLabel != null) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            "Copied $copiedLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
            HorizontalDivider()
            PropRow("Location (tap to copy)", item.path, mono = true, onClick = { copyToClipboard("path", item.path) })
            PropRow(
                "Size",
                if (item.isDirectory) {
                    dirSize?.let { FormatUtils.formatBytes(it) } ?: "Calculating..."
                } else {
                    "${FormatUtils.formatBytes(item.sizeBytes)} (${item.sizeBytes} bytes)"
                },
                mono = true
            )
            PropRow("Modified", FormatUtils.formatDate(item.lastModified))
            PropRow(
                "Type / MIME",
                if (item.isDirectory) "Directory (${item.childCount} items)" else FormatUtils.getMimeType(file),
                mono = true
            )
            val perms = buildString {
                if (file.canRead()) append("Read ")
                if (file.canWrite()) append("Write ")
                if (file.canExecute()) append("Exec")
            }.trim().ifEmpty { "Restricted" }
            PropRow("Permissions", perms)
            if (!item.isDirectory && md5 != null) {
                PropRow("MD5 (tap to copy)", md5 ?: "", mono = true, onClick = { copyToClipboard("MD5", md5 ?: "") })
            }
            if (!item.isDirectory && sha256 != null) {
                PropRow("SHA-256 (tap to copy)", sha256 ?: "", mono = true, onClick = { copyToClipboard("SHA-256", sha256 ?: "") })
            }
        }
    }
}

@Composable
private fun PropRow(label: String, value: String, mono: Boolean = false, onClick: (() -> Unit)? = null) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(vertical = 2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = if (mono) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodyMedium,
            fontFamily = if (mono) MonoFontFamily else null,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun FileActionSheet(
    item: FileItem,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onToggleFavorite: () -> Unit,
    onCompressZip: () -> Unit,
    onExtractHere: () -> Unit,
    onExtractToFolder: () -> Unit,
    onInspectZip: () -> Unit,
    onProperties: () -> Unit,
    onOpenWith: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    onOpenContainingFolder: (() -> Unit)? = null
) {
    @OptIn(ExperimentalMaterial3Api::class)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FileThumbnailIcon(item = item, size = 44.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (item.isDirectory) "${item.childCount} items" else FormatUtils.formatBytes(item.sizeBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            if (!item.isDirectory && FormatUtils.isZipFile(item.extension)) {
                SheetActionRow(Icons.Rounded.Unarchive, "Extract Here", onClick = onExtractHere, tag = "menu_extract_here")
                SheetActionRow(Icons.Rounded.CreateNewFolder, "Extract to Folder", onClick = onExtractToFolder, tag = "menu_extract_to_folder")
                SheetActionRow(Icons.Rounded.FolderZip, "Inspect Archive Contents", onClick = onInspectZip)
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
            }

            if (!item.isDirectory) {
                SheetActionRow(Icons.Rounded.Share, "Share", onClick = onShare)
            }
            if (onOpenContainingFolder != null) {
                SheetActionRow(Icons.Rounded.Folder, "Open Containing Folder", onClick = onOpenContainingFolder)
            }
            SheetActionRow(Icons.Rounded.FolderZip, "Compress to ZIP", onClick = onCompressZip)
            SheetActionRow(
                icon = if (item.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                label = if (item.isFavorite) "Remove from Favorites" else "Add to Favorites",
                onClick = onToggleFavorite
            )
            SheetActionRow(Icons.Rounded.ContentCopy, "Copy to...", onClick = onCopy)
            SheetActionRow(Icons.Rounded.DriveFileMove, "Move to...", onClick = onMove)
            SheetActionRow(Icons.Rounded.Edit, "Rename", onClick = onRename)
            if (!item.isDirectory) {
                SheetActionRow(Icons.AutoMirrored.Rounded.OpenInNew, "Open With...", onClick = onOpenWith)
            }
            SheetActionRow(Icons.Rounded.Info, "Properties & Checksum", onClick = onProperties)
            SheetActionRow(
                icon = Icons.Rounded.DeleteForever,
                label = "Delete Permanently",
                tint = MaterialTheme.colorScheme.error,
                onClick = onDelete,
                tag = "menu_delete_permanently"
            )
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
    tag: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .let { if (tag != null) it.testTag(tag) else it }
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Text(label, style = MaterialTheme.typography.titleSmall, color = tint)
    }
}

@Composable
fun FolderPickerDialog(
    title: String,
    rootDir: File,
    confirmLabel: String,
    onPick: (File) -> Unit,
    onDismiss: () -> Unit
) {
    var currentDir by remember { mutableStateOf(rootDir) }
    var refreshTick by remember { mutableStateOf(0) }
    var showCreateSubfolder by remember { mutableStateOf(false) }

    val subDirs = remember(currentDir, refreshTick) {
        runCatching {
            currentDir.listFiles()
                ?.filter { it.isDirectory && !it.name.startsWith(".") }
                ?.sortedBy { it.name.lowercase() }
                ?: emptyList()
        }.getOrDefault(emptyList())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (currentDir.absolutePath != rootDir.absolutePath) {
                        IconButton(onClick = {
                            currentDir.parentFile?.let { parent ->
                                currentDir = if (parent.absolutePath.length >= rootDir.absolutePath.length) parent else rootDir
                            }
                        }) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Parent folder")
                        }
                    }
                    Text(
                        text = currentDir.absolutePath.removePrefix(rootDir.absolutePath).ifEmpty { "Internal Storage" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { showCreateSubfolder = true }) {
                        Icon(Icons.Rounded.CreateNewFolder, contentDescription = "Create new folder here")
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                if (subDirs.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "No subfolders here",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                    ) {
                        items(subDirs, key = { it.absolutePath }) { dir ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { currentDir = dir }
                                    .padding(horizontal = 8.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Folder, null, tint = CatFolderColor, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(10.dp))
                                Text(dir.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onPick(currentDir) }) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )

    if (showCreateSubfolder) {
        TextInputDialog(
            title = "New Subfolder",
            label = "Folder name",
            confirmLabel = "Create",
            onConfirm = { name ->
                val safe = FormatUtils.sanitizeFileName(name, "New Folder")
                val target = File(currentDir, safe)
                if (!target.exists() && target.mkdirs()) {
                    currentDir = target
                    refreshTick++
                }
                showCreateSubfolder = false
            },
            onDismiss = { showCreateSubfolder = false }
        )
    }
}
