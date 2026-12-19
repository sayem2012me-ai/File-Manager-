package com.example.core

import com.example.data.model.DuplicateGroup
import com.example.data.model.JunkCategory
import com.example.data.model.JunkItem
import com.example.data.model.JunkScanState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.ArrayDeque

class JunkScanner(private val storageRepo: StorageRepository) {

    private val junkExtensions = setOf("tmp", "temp", "log", "bak", "chk", "dmp", "old", "cache", "thumbdata")
    private val protectedTopDirs = setOf(
        "dcim", "pictures", "music", "movies", "download", "downloads",
        "documents", "podcasts", "ringtones", "alarms", "notifications", "audiobooks", "android"
    )

    suspend fun scan(
        onProgress: (String, Int) -> Unit
    ): JunkScanState = withContext(Dispatchers.IO) {
        val root = storageRepo.rootStorageDir
        val tempItems = mutableListOf<JunkItem>()
        val thumbItems = mutableListOf<JunkItem>()
        val emptyDirs = mutableListOf<JunkItem>()
        val apkItems = mutableListOf<JunkItem>()
        val filesBySize = mutableMapOf<Long, MutableList<File>>()

        var scannedCount = 0
        var lastReport = System.currentTimeMillis()
        val stack = ArrayDeque<File>()
        stack.add(root)
        val dirsVisited = mutableListOf<File>()

        while (stack.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val dir = stack.removeFirst()
            if (storageRepo.isSystemProtectedPath(dir)) continue
            dirsVisited.add(dir)

            val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
            val isThumbDir = dir.name.equals(".thumbnails", ignoreCase = true)

            for (child in children) {
                currentCoroutineContext().ensureActive()
                if (child.isDirectory) {
                    if (!storageRepo.isSystemProtectedPath(child)) {
                        stack.add(child)
                    }
                } else {
                    scannedCount++
                    val len = child.length()
                    val ext = child.extension.lowercase()
                    val nameLower = child.name.lowercase()

                    if (isThumbDir || nameLower.startsWith(".thumbdata")) {
                        thumbItems.add(
                            JunkItem(
                                id = child.absolutePath,
                                path = child.absolutePath,
                                name = child.name,
                                sizeBytes = len,
                                category = JunkCategory.THUMBNAILS,
                                selected = true,
                                detail = child.parent ?: ""
                            )
                        )
                    } else if (ext in junkExtensions) {
                        tempItems.add(
                            JunkItem(
                                id = child.absolutePath,
                                path = child.absolutePath,
                                name = child.name,
                                sizeBytes = len,
                                category = JunkCategory.TEMP_LOG,
                                selected = true,
                                detail = child.parent ?: ""
                            )
                        )
                    } else if (ext == "apk") {
                        apkItems.add(
                            JunkItem(
                                id = child.absolutePath,
                                path = child.absolutePath,
                                name = child.name,
                                sizeBytes = len,
                                category = JunkCategory.APK_INSTALLERS,
                                selected = false, // Unchecked by default for safety
                                detail = child.parent ?: ""
                            )
                        )
                    }

                    // Track candidate files for duplicate detection (> 32 KB to avoid noise)
                    if (len >= 32L * 1024L && !isThumbDir && ext !in junkExtensions) {
                        filesBySize.getOrPut(len) { mutableListOf() }.add(child)
                    }

                    if (System.currentTimeMillis() - lastReport > 140L) {
                        onProgress("Scanning ${dir.name}...", scannedCount)
                        lastReport = System.currentTimeMillis()
                    }
                }
            }
        }

        // Detect empty folders safely (bottom-up order, skipping root and standard media dirs)
        dirsVisited.asReversed().forEach { dir ->
            if (dir.absolutePath == root.absolutePath) return@forEach
            if (dir.parentFile?.absolutePath == root.absolutePath && dir.name.lowercase() in protectedTopDirs) {
                return@forEach
            }
            val list = runCatching { dir.listFiles() }.getOrNull()
            if (list != null && list.isEmpty()) {
                emptyDirs.add(
                    JunkItem(
                        id = dir.absolutePath,
                        path = dir.absolutePath,
                        name = dir.name,
                        sizeBytes = 0L,
                        category = JunkCategory.EMPTY_FOLDERS,
                        isDirectory = true,
                        selected = true,
                        detail = dir.parent ?: ""
                    )
                )
            }
        }

        // Duplicate detection: size bucket -> fast partial hash -> full SHA-256 verification
        onProgress("Checking duplicate files...", scannedCount)
        val duplicateGroups = mutableListOf<DuplicateGroup>()
        val sizeCandidates = filesBySize.values.filter { it.size >= 2 }

        for (bucket in sizeCandidates) {
            currentCoroutineContext().ensureActive()
            val byPartial = bucket.groupBy { partialHash(it) }.filterKeys { it != null }
            for ((_, partialGroup) in byPartial) {
                if (partialGroup.size < 2) continue
                val byFullHash = partialGroup.groupBy { FormatUtils.computeHash(it, "SHA-256") }
                    .filterKeys { it != null }
                for ((hash, exactDupes) in byFullHash) {
                    if (exactDupes.size < 2 || hash == null) continue
                    val sorted = exactDupes.sortedBy { it.lastModified() }
                    val items = sorted.mapIndexed { idx, file ->
                        JunkItem(
                            id = file.absolutePath,
                            path = file.absolutePath,
                            name = file.name,
                            sizeBytes = file.length(),
                            category = JunkCategory.DUPLICATES,
                            selected = idx > 0, // Keep oldest copy unchecked by default
                            detail = if (idx == 0) "Original (kept)" else (file.parent ?: "")
                        )
                    }
                    duplicateGroups.add(
                        DuplicateGroup(
                            hash = hash.take(12),
                            sizeBytes = sorted.first().length(),
                            items = items
                        )
                    )
                }
            }
        }

        val map = buildMap<JunkCategory, List<JunkItem>> {
            if (tempItems.isNotEmpty()) put(JunkCategory.TEMP_LOG, tempItems.sortedByDescending { it.sizeBytes })
            if (thumbItems.isNotEmpty()) put(JunkCategory.THUMBNAILS, thumbItems.sortedByDescending { it.sizeBytes })
            if (emptyDirs.isNotEmpty()) put(JunkCategory.EMPTY_FOLDERS, emptyDirs.sortedBy { it.name.lowercase() })
            if (apkItems.isNotEmpty()) put(JunkCategory.APK_INSTALLERS, apkItems.sortedByDescending { it.sizeBytes })
        }

        JunkScanState(
            isScanning = false,
            hasScanned = true,
            scanStatus = "Scan complete",
            scannedFilesCount = scannedCount,
            itemsByCategory = map,
            duplicateGroups = duplicateGroups.sortedByDescending { it.sizeBytes * (it.items.size - 1) }
        )
    }

    private fun partialHash(file: File): String? {
        if (!file.exists() || !file.canRead()) return null
        return runCatching {
            val md = MessageDigest.getInstance("MD5")
            val buf = ByteArray(16 * 1024)
            FileInputStream(file).use { fis ->
                val headRead = fis.read(buf)
                if (headRead > 0) md.update(buf, 0, headRead)
                val len = file.length()
                if (len > 32 * 1024) {
                    val skipped = fis.skip(len - 32 * 1024)
                    if (skipped >= 0) {
                        val tailRead = fis.read(buf)
                        if (tailRead > 0) md.update(buf, 0, tailRead)
                    }
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }
}
