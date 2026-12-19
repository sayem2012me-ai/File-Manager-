package com.example.core

import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.os.Environment
import android.os.StatFs
import androidx.core.content.FileProvider
import com.example.core.FormatUtils.toFileItem
import com.example.data.model.CategoryStats
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.SearchFilter
import com.example.data.model.SortField
import com.example.data.model.SortOrder
import com.example.data.model.StorageBreakdown
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import java.util.ArrayDeque

class StorageRepository(private val context: Context) {

    val rootStorageDir: File
        get() = Environment.getExternalStorageDirectory()

    val downloadsDir: File
        get() = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            .also { if (!it.exists()) it.mkdirs() }

    val pdfOutputDir: File
        get() = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
            "File Manager PDFs"
        ).also { if (!it.exists()) it.mkdirs() }

    fun isSystemProtectedPath(file: File): Boolean {
        val norm = file.absolutePath.replace('\\', '/')
        val root = rootStorageDir.absolutePath.replace('\\', '/')
        return norm.startsWith("$root/Android/data", ignoreCase = true) ||
            norm.startsWith("$root/Android/obb", ignoreCase = true)
    }

    fun readStatFs(): Triple<Long, Long, Long> {
        return runCatching {
            val stat = StatFs(rootStorageDir.path)
            val total = stat.blockCountLong * stat.blockSizeLong
            val free = stat.availableBlocksLong * stat.blockSizeLong
            val used = (total - free).coerceAtLeast(0L)
            Triple(total, free, used)
        }.getOrDefault(Triple(0L, 0L, 0L))
    }

    suspend fun listDirectory(
        directory: File,
        showHidden: Boolean,
        sortField: SortField,
        sortOrder: SortOrder,
        favorites: Set<String>
    ): Result<List<FileItem>> = withContext(Dispatchers.IO) {
        runCatching {
            if (!directory.exists() || !directory.isDirectory) {
                throw IllegalStateException("Folder does not exist.")
            }
            val raw = directory.listFiles()
                ?: throw IllegalStateException("This folder is restricted by Android.")
            val items = raw
                .filter { showHidden || (!it.isHidden && !it.name.startsWith(".")) }
                .map { it.toFileItem(favorites = favorites, includeChildCount = true) }
            sortItems(items, sortField, sortOrder)
        }
    }

    fun sortItems(
        items: List<FileItem>,
        field: SortField,
        order: SortOrder
    ): List<FileItem> {
        val comparator = when (field) {
            SortField.NAME -> compareBy<FileItem> { it.name.lowercase() }
            SortField.DATE -> compareBy<FileItem> { it.lastModified }
            SortField.SIZE -> compareBy<FileItem> { it.sizeBytes }
            SortField.TYPE -> compareBy<FileItem> { it.extension.lowercase() }.thenBy { it.name.lowercase() }
        }
        val directed = if (order == SortOrder.ASC) comparator else comparator.reversed()
        return items.sortedWith(compareByDescending<FileItem> { it.isDirectory }.then(directed))
    }

    suspend fun listByCategory(
        category: FileCategory,
        showHidden: Boolean,
        favorites: Set<String>,
        sortField: SortField = SortField.DATE,
        sortOrder: SortOrder = SortOrder.DESC
    ): List<FileItem> = withContext(Dispatchers.IO) {
        val results = mutableListOf<FileItem>()
        val stack = ArrayDeque<File>()
        stack.add(rootStorageDir)
        while (stack.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val dir = stack.removeFirst()
            if (isSystemProtectedPath(dir)) continue
            val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
            for (child in children) {
                if (!showHidden && (child.isHidden || child.name.startsWith("."))) continue
                if (child.isDirectory) {
                    if (!isSystemProtectedPath(child)) stack.add(child)
                } else {
                    val cat = FormatUtils.categorize(child)
                    if (category == FileCategory.ALL || cat == category) {
                        results.add(child.toFileItem(favorites = favorites))
                    }
                }
            }
        }
        sortItems(results, sortField, sortOrder)
    }

    suspend fun scanStorageBreakdown(favorites: Set<String>): StorageBreakdown = withContext(Dispatchers.IO) {
        val (total, free, used) = readStatFs()
        val counts = mutableMapOf<FileCategory, Int>()
        val bytes = mutableMapOf<FileCategory, Long>()
        val topLarge = mutableListOf<FileItem>()
        val trackedCategories = listOf(
            FileCategory.IMAGE,
            FileCategory.VIDEO,
            FileCategory.AUDIO,
            FileCategory.PDF,
            FileCategory.DOCUMENT,
            FileCategory.ARCHIVE,
            FileCategory.APK,
            FileCategory.OTHER
        )
        trackedCategories.forEach {
            counts[it] = 0
            bytes[it] = 0L
        }

        val stack = ArrayDeque<File>()
        stack.add(rootStorageDir)
        while (stack.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val dir = stack.removeFirst()
            if (isSystemProtectedPath(dir)) continue
            val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
            for (child in children) {
                if (child.isDirectory) {
                    if (!isSystemProtectedPath(child)) stack.add(child)
                } else {
                    val len = child.length()
                    val cat = FormatUtils.categorize(child)
                    counts[cat] = (counts[cat] ?: 0) + 1
                    bytes[cat] = (bytes[cat] ?: 0L) + len
                    if (len >= 5L * 1024L * 1024L) {
                        topLarge.add(child.toFileItem(favorites = favorites))
                    }
                }
            }
        }

        val categoryStats = trackedCategories.map { cat ->
            CategoryStats(
                category = cat,
                count = counts[cat] ?: 0,
                totalBytes = bytes[cat] ?: 0L
            )
        }
        val largest = topLarge.sortedByDescending { it.sizeBytes }.take(40)
        StorageBreakdown(
            totalBytes = total,
            freeBytes = free,
            usedBytes = used,
            categories = categoryStats,
            largeFiles = largest,
            isScanning = false
        )
    }

    fun deepSearch(
        filter: SearchFilter,
        favorites: Set<String>
    ): Flow<List<FileItem>> = flow {
        val query = filter.query.trim().lowercase()
        val now = System.currentTimeMillis()
        val results = mutableListOf<FileItem>()
        val stack = ArrayDeque<File>()
        stack.add(rootStorageDir)
        var lastEmit = System.currentTimeMillis()

        while (stack.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val dir = stack.removeFirst()
            if (isSystemProtectedPath(dir)) continue
            val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
            for (child in children) {
                val hidden = child.isHidden || child.name.startsWith(".")
                if (!filter.includeHidden && hidden) continue

                if (child.isDirectory) {
                    if (!isSystemProtectedPath(child)) stack.add(child)
                    val matchesDir = query.isNotBlank() &&
                        filter.category == FileCategory.ALL &&
                        filter.sizeFilter.minBytes == 0L &&
                        child.name.lowercase().contains(query)
                    if (matchesDir && matchesDate(child.lastModified(), now, filter.dateFilter.maxAgeMillis)) {
                        results.add(child.toFileItem(favorites = favorites, includeChildCount = false))
                    }
                } else {
                    val cat = FormatUtils.categorize(child)
                    val matchesCat = filter.category == FileCategory.ALL || cat == filter.category
                    val matchesQuery = query.isBlank() ||
                        child.name.lowercase().contains(query) ||
                        child.extension.lowercase().contains(query)
                    val matchesSize = child.length() >= filter.sizeFilter.minBytes
                    val matchesDate = matchesDate(child.lastModified(), now, filter.dateFilter.maxAgeMillis)
                    if (matchesCat && matchesQuery && matchesSize && matchesDate) {
                        results.add(child.toFileItem(favorites = favorites))
                    }
                }

                if (System.currentTimeMillis() - lastEmit > 180L && results.isNotEmpty()) {
                    emit(results.toList())
                    lastEmit = System.currentTimeMillis()
                }
            }
        }
        emit(results.sortedWith(compareByDescending<FileItem> { it.isDirectory }.thenByDescending { it.lastModified }))
    }.flowOn(Dispatchers.IO)

    private fun matchesDate(lastModified: Long, now: Long, maxAge: Long): Boolean {
        if (maxAge == Long.MAX_VALUE) return true
        return (now - lastModified) <= maxAge
    }

    suspend fun createFolder(parentDir: File, name: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = FormatUtils.sanitizeFileName(name, "New Folder")
            val target = File(parentDir, safeName)
            if (target.exists()) throw IllegalStateException("A file or folder with that name already exists.")
            if (!target.mkdirs()) throw IllegalStateException("Unable to create folder here.")
            scanPaths(listOf(target.absolutePath))
            target
        }
    }

    suspend fun createTextFile(parentDir: File, name: String, content: String = ""): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val safeName = FormatUtils.sanitizeFileName(name, "note.txt")
                val finalName = if (safeName.contains('.')) safeName else "$safeName.txt"
                val target = File(parentDir, finalName)
                if (target.exists()) throw IllegalStateException("A file with that name already exists.")
                target.writeText(content)
                scanPaths(listOf(target.absolutePath))
                target
            }
        }

    suspend fun renameFile(file: File, newName: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = FormatUtils.sanitizeFileName(newName, file.name)
            val parent = file.parentFile ?: throw IllegalStateException("Invalid parent folder.")
            val target = File(parent, safeName)
            if (target.exists() && target.absolutePath != file.absolutePath) {
                throw IllegalStateException("That name is already used in this folder.")
            }
            if (!file.renameTo(target)) {
                throw IllegalStateException("Rename failed. Android may restrict this path.")
            }
            scanPaths(listOf(file.absolutePath, target.absolutePath))
            target
        }
    }

    data class DeleteProgressUpdate(
        val deletedItems: Int,
        val totalItems: Int,
        val freedBytes: Long,
        val totalBytes: Long,
        val currentName: String,
        val deletedRootPath: String? = null
    )

    data class DeleteSummary(
        val deletedCount: Int,
        val freedBytes: Long,
        val deletedPaths: Set<String>,
        val failedCount: Int
    )

    suspend fun deletePermanentlyDetailed(
        paths: List<String>,
        onProgress: (DeleteProgressUpdate) -> Unit = {}
    ): DeleteSummary = withContext(Dispatchers.IO) {
        val uniquePaths = paths.distinct()
        var deletedRoots = 0
        var failedRoots = 0
        var freedBytes = 0L
        val deletedSet = LinkedHashSet<String>()
        val scanned = mutableListOf<String>()

        // Fast expansion only when deleting folders so large directories show real smooth progress
        val hasDirectory = uniquePaths.any { File(it).isDirectory }
        var totalEntries = uniquePaths.size
        var totalBytesEstimate = 0L

        if (!hasDirectory) {
            for (p in uniquePaths) {
                val f = File(p)
                if (f.exists()) totalBytesEstimate += f.length()
            }
        } else {
            // Single fast discovery pass to collect bottom-up entries + exact byte total for animated progress bar
            val plan = ArrayList<File>(uniquePaths.size * 4)
            var lastTick = 0L
            for (p in uniquePaths) {
                currentCoroutineContext().ensureActive()
                val root = File(p)
                if (!root.exists()) continue
                if (root.isFile) {
                    totalBytesEstimate += root.length()
                    plan.add(root)
                } else {
                    val stack = ArrayDeque<File>()
                    stack.add(root)
                    while (stack.isNotEmpty()) {
                        currentCoroutineContext().ensureActive()
                        val dir = stack.removeFirst()
                        plan.add(dir)
                        val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
                        for (child in children) {
                            if (child.isDirectory) {
                                stack.add(child)
                            } else {
                                totalBytesEstimate += child.length()
                                plan.add(child)
                            }
                        }
                        val now = System.currentTimeMillis()
                        if (now - lastTick > 80L) {
                            lastTick = now
                            onProgress(
                                DeleteProgressUpdate(
                                    deletedItems = 0,
                                    totalItems = plan.size.coerceAtLeast(1),
                                    freedBytes = 0L,
                                    totalBytes = totalBytesEstimate,
                                    currentName = "Preparing ${dir.name}..."
                                )
                            )
                        }
                    }
                }
            }
            totalEntries = plan.size.coerceAtLeast(1)

            // Delete bottom-up so files vanish before their parent folders
            var processed = 0
            lastTick = 0L
            for (i in plan.indices.reversed()) {
                currentCoroutineContext().ensureActive()
                val entry = plan[i]
                val len = if (entry.isFile) entry.length() else 0L
                val removed = runCatching { entry.delete() }.getOrDefault(false) || !entry.exists()
                processed++
                if (removed) {
                    freedBytes += len
                    if (entry.isFile) scanned.add(entry.absolutePath)
                }
                val now = System.currentTimeMillis()
                if (now - lastTick >= 45L || processed == totalEntries) {
                    lastTick = now
                    onProgress(
                        DeleteProgressUpdate(
                            deletedItems = processed,
                            totalItems = totalEntries,
                            freedBytes = freedBytes,
                            totalBytes = totalBytesEstimate,
                            currentName = entry.name
                        )
                    )
                }
            }

            for (p in uniquePaths) {
                val root = File(p)
                if (!root.exists()) {
                    deletedRoots++
                    deletedSet.add(p)
                    scanned.add(p)
                } else {
                    failedRoots++
                }
            }

            if (scanned.isNotEmpty()) scanPaths(scanned.take(400))
            return@withContext DeleteSummary(deletedRoots, freedBytes, deletedSet, failedRoots)
        }

        // Fast direct file deletion path (no folders)
        var processed = 0
        var lastTick = 0L
        for (path in uniquePaths) {
            currentCoroutineContext().ensureActive()
            val file = File(path)
            if (!file.exists()) {
                processed++
                deletedSet.add(path)
                continue
            }
            val len = file.length()
            val nowPre = System.currentTimeMillis()
            if (nowPre - lastTick >= 40L || processed == 0) {
                lastTick = nowPre
                onProgress(
                    DeleteProgressUpdate(
                        deletedItems = processed,
                        totalItems = totalEntries.coerceAtLeast(1),
                        freedBytes = freedBytes,
                        totalBytes = totalBytesEstimate,
                        currentName = file.name
                    )
                )
            }
            val ok = runCatching { file.delete() }.getOrDefault(false) || !file.exists()
            processed++
            if (ok) {
                deletedRoots++
                freedBytes += len
                deletedSet.add(path)
                scanned.add(path)
                onProgress(
                    DeleteProgressUpdate(
                        deletedItems = processed,
                        totalItems = totalEntries.coerceAtLeast(1),
                        freedBytes = freedBytes,
                        totalBytes = totalBytesEstimate,
                        currentName = file.name,
                        deletedRootPath = path
                    )
                )
            } else {
                failedRoots++
            }
        }
        if (scanned.isNotEmpty()) scanPaths(scanned)
        DeleteSummary(deletedRoots, freedBytes, deletedSet, failedRoots)
    }

    suspend fun deletePermanently(
        paths: List<String>,
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> }
    ): Pair<Int, Long> {
        val summary = deletePermanentlyDetailed(paths) { update ->
            onProgress(update.deletedItems, update.totalItems, update.currentName)
        }
        return Pair(summary.deletedCount, summary.freedBytes)
    }

    suspend fun copyOrMove(
        sourcePaths: List<String>,
        destinationDir: File,
        isMove: Boolean,
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> }
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            if (!destinationDir.exists()) destinationDir.mkdirs()
            if (!destinationDir.isDirectory) throw IllegalStateException("Destination is not a folder.")
            var count = 0
            val pathsToScan = mutableListOf<String>()

            sourcePaths.forEachIndexed { idx, srcPath ->
                currentCoroutineContext().ensureActive()
                val src = File(srcPath)
                if (!src.exists()) return@forEachIndexed
                onProgress(idx + 1, sourcePaths.size, src.name)

                if (src.isDirectory && destinationDir.canonicalPath.startsWith(src.canonicalPath)) {
                    throw IllegalStateException("Cannot place a folder inside itself.")
                }

                val target = FormatUtils.uniqueTargetFile(destinationDir, src.name)
                if (isMove) {
                    val renamed = runCatching { src.renameTo(target) }.getOrDefault(false)
                    if (!renamed) {
                        copyRecursive(src, target)
                        src.deleteRecursively()
                    }
                    pathsToScan.add(src.absolutePath)
                } else {
                    copyRecursive(src, target)
                }
                pathsToScan.add(target.absolutePath)
                count++
            }
            if (pathsToScan.isNotEmpty()) scanPaths(pathsToScan)
            count
        }
    }

    private fun copyRecursive(src: File, dst: File) {
        if (src.isDirectory) {
            if (!dst.exists()) dst.mkdirs()
            src.listFiles()?.forEach { child ->
                copyRecursive(child, File(dst, child.name))
            }
        } else {
            src.inputStream().use { input ->
                dst.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
            }
        }
    }

    fun computeSizeRecursive(file: File): Long {
        if (!file.exists()) return 0L
        if (file.isFile) return file.length()
        var total = 0L
        val stack = ArrayDeque<File>()
        stack.add(file)
        while (stack.isNotEmpty()) {
            val current = stack.removeFirst()
            val children = runCatching { current.listFiles() }.getOrNull() ?: continue
            for (c in children) {
                if (c.isDirectory) stack.add(c) else total += c.length()
            }
        }
        return total
    }

    fun scanPaths(paths: List<String>) {
        if (paths.isEmpty()) return
        runCatching {
            MediaScannerConnection.scanFile(context, paths.toTypedArray(), null, null)
        }
    }

    fun shareFiles(paths: List<String>): Result<Unit> = runCatching {
        val validFiles = paths.map { File(it) }.filter { it.exists() && it.isFile }
        if (validFiles.isEmpty()) throw IllegalStateException("Select at least one file to share.")
        val authority = "${context.packageName}.fileprovider"

        val intent = if (validFiles.size == 1) {
            val file = validFiles.first()
            val uri = FileProvider.getUriForFile(context, authority, file)
            Intent(Intent.ACTION_SEND).apply {
                type = FormatUtils.getMimeType(file)
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            val uris = ArrayList(validFiles.map { FileProvider.getUriForFile(context, authority, it) })
            val mimeTypes = validFiles.map { FormatUtils.getMimeType(it) }.toSet()
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = if (mimeTypes.size == 1) mimeTypes.first() else "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        val chooser = Intent.createChooser(intent, "Share via").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun openWithExternalApp(file: File): Result<Unit> = runCatching {
        if (!file.exists() || !file.isFile) throw IllegalStateException("File not found.")
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, FormatUtils.getMimeType(file))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, "Open with").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }
}
