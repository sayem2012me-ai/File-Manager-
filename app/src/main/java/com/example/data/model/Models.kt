package com.example.data.model

import android.graphics.Bitmap
import android.graphics.PointF
import android.graphics.drawable.Drawable

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

enum class SortField(val label: String) {
    NAME("Name"),
    DATE("Date Modified"),
    SIZE("Size"),
    TYPE("Type")
}

enum class SortOrder(val label: String) {
    ASC("Ascending"),
    DESC("Descending")
}

enum class ViewMode {
    LIST,
    GRID
}

enum class FileCategory(val label: String) {
    ALL("All Files"),
    FOLDER("Folders"),
    IMAGE("Images"),
    VIDEO("Videos"),
    AUDIO("Audio"),
    PDF("PDFs"),
    DOCUMENT("Documents"),
    ARCHIVE("Archives"),
    APK("APKs"),
    OTHER("Other")
}

enum class AppTab(val label: String) {
    HOME("Home"),
    FILES("Files"),
    PDF_STUDIO("PDF Studio"),
    CLEANER("Cleaner")
}

data class FileItem(
    val path: String,
    val name: String,
    val parentPath: String,
    val extension: String,
    val category: FileCategory,
    val sizeBytes: Long,
    val lastModified: Long,
    val isDirectory: Boolean,
    val isHidden: Boolean,
    val childCount: Int = 0,
    val isFavorite: Boolean = false
)

data class CategoryStats(
    val category: FileCategory,
    val count: Int = 0,
    val totalBytes: Long = 0L
)

data class StorageBreakdown(
    val totalBytes: Long = 0L,
    val freeBytes: Long = 0L,
    val usedBytes: Long = 0L,
    val categories: List<CategoryStats> = emptyList(),
    val largeFiles: List<FileItem> = emptyList(),
    val isScanning: Boolean = false
) {
    val usedFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class ZipEntryInfo(
    val name: String,
    val uncompressedSize: Long,
    val compressedSize: Long,
    val isDirectory: Boolean,
    val lastModified: Long
)

data class ApkInfo(
    val filePath: String,
    val fileName: String,
    val appLabel: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val fileSize: Long,
    val icon: Drawable?
)

enum class JunkCategory(val label: String, val subtitle: String) {
    TEMP_LOG("Temp & Log Files", "Leftover .tmp, .log, .bak, .chk, .cache files"),
    THUMBNAILS("Thumbnail Caches", "Cached preview thumbnails outside system locks"),
    EMPTY_FOLDERS("Empty Folders", "Unused directories containing zero files"),
    APK_INSTALLERS("APK Installers", "Downloaded installer files you may no longer need"),
    DUPLICATES("Duplicate Files", "Identical files verified by SHA-256 checksum")
}

data class JunkItem(
    val id: String,
    val path: String,
    val name: String,
    val sizeBytes: Long,
    val category: JunkCategory,
    val isDirectory: Boolean = false,
    val selected: Boolean = true,
    val detail: String = ""
)

data class DuplicateGroup(
    val hash: String,
    val sizeBytes: Long,
    val items: List<JunkItem>
)

data class JunkScanState(
    val isScanning: Boolean = false,
    val hasScanned: Boolean = false,
    val scanStatus: String = "",
    val scannedFilesCount: Int = 0,
    val itemsByCategory: Map<JunkCategory, List<JunkItem>> = emptyMap(),
    val duplicateGroups: List<DuplicateGroup> = emptyList(),
    val lastFreedBytes: Long = 0L,
    val lastCleanedCount: Int = 0
) {
    val allItems: List<JunkItem>
        get() = itemsByCategory.values.flatten() + duplicateGroups.flatMap { it.items }

    val totalReclaimableBytes: Long
        get() = allItems.filter { it.selected }.sumOf { it.sizeBytes }

    val totalSelectedCount: Int
        get() = allItems.count { it.selected }

    val totalFoundBytes: Long
        get() = allItems.sumOf { it.sizeBytes }
}

enum class SizeFilter(val label: String, val minBytes: Long) {
    ANY("Any size", 0L),
    OVER_1MB("> 1 MB", 1024L * 1024L),
    OVER_10MB("> 10 MB", 10L * 1024L * 1024L),
    OVER_100MB("> 100 MB", 100L * 1024L * 1024L),
    OVER_1GB("> 1 GB", 1024L * 1024L * 1024L)
}

enum class DateFilter(val label: String, val maxAgeMillis: Long) {
    ANY("Any time", Long.MAX_VALUE),
    TODAY("Today", 24L * 60L * 60L * 1000L),
    WEEK("Last 7 days", 7L * 24L * 60L * 60L * 1000L),
    MONTH("Last 30 days", 30L * 24L * 60L * 60L * 1000L)
}

data class SearchFilter(
    val query: String = "",
    val category: FileCategory = FileCategory.ALL,
    val sizeFilter: SizeFilter = SizeFilter.ANY,
    val dateFilter: DateFilter = DateFilter.ANY,
    val includeHidden: Boolean = false
)

enum class PdfPageSize(val label: String, val widthPt: Int, val heightPt: Int) {
    FIT_IMAGE("Exact Size", 0, 0),
    A4("A4", 595, 842),
    LETTER("Letter", 612, 792)
}

enum class PdfQuality(val label: String, val jpegQuality: Int, val maxEdgePx: Int) {
    COMPACT("Compact", 72, 1400),
    BALANCED("Balanced", 86, 2000),
    HIGH("High", 96, 3000)
}

data class ScanPage(
    val id: String,
    val originalPath: String,
    val rotationDegrees: Int = 0,
    val previewPath: String? = null
)

data class DeleteProgressState(
    val currentName: String = "",
    val deletedCount: Int = 0,
    val totalCount: Int = 0,
    val freedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val progress: Float? = null, // null = indeterminate while preparing
    val isComplete: Boolean = false,
    val failedCount: Int = 0
)

data class ProgressDialogState(
    val title: String,
    val message: String,
    val progress: Float? = null, // null = indeterminate
    val cancellable: Boolean = false
)

sealed interface FullScreenOverlay {
    data object None : FullScreenOverlay
    data object Search : FullScreenOverlay
    data class PdfViewer(val path: String) : FullScreenOverlay
    data class ImageViewer(val path: String) : FullScreenOverlay
    data class TextViewer(val path: String) : FullScreenOverlay
    data object CameraScanner : FullScreenOverlay
    data class DocEditor(val pageId: String) : FullScreenOverlay
}
