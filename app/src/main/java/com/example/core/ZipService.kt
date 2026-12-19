package com.example.core

import com.example.data.model.ZipEntryInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object ZipService {

    suspend fun inspectZip(zipFile: File): Result<List<ZipEntryInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            val entries = mutableListOf<ZipEntryInfo>()
            ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    currentCoroutineContext().ensureActive()
                    entries.add(
                        ZipEntryInfo(
                            name = entry.name,
                            uncompressedSize = entry.size.coerceAtLeast(0L),
                            compressedSize = entry.compressedSize.coerceAtLeast(0L),
                            isDirectory = entry.isDirectory,
                            lastModified = entry.time.coerceAtLeast(0L)
                        )
                    )
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            entries.sortedWith(compareByDescending<ZipEntryInfo> { it.isDirectory }.thenBy { it.name.lowercase() })
        }
    }

    /** Extract directly into the parent directory of the ZIP file. */
    suspend fun extractHere(
        zipFile: File,
        onProgress: (Int, String) -> Unit = { _, _ -> }
    ): Result<File> = withContext(Dispatchers.IO) {
        val targetDir = zipFile.parentFile ?: return@withContext Result.failure(
            IllegalStateException("Invalid parent folder.")
        )
        extractInternal(zipFile, targetDir, onProgress)
    }

    /** Separate option: create a dedicated folder named after the archive (or custom name) and extract inside it. */
    suspend fun extractToFolder(
        zipFile: File,
        customFolderName: String? = null,
        onProgress: (Int, String) -> Unit = { _, _ -> }
    ): Result<File> = withContext(Dispatchers.IO) {
        val parent = zipFile.parentFile ?: return@withContext Result.failure(
            IllegalStateException("Invalid parent folder.")
        )
        val rawName = customFolderName?.takeIf { it.isNotBlank() } ?: zipFile.nameWithoutExtension.ifBlank { "Extracted" }
        val safeName = FormatUtils.sanitizeFileName(rawName, "Extracted")
        val targetDir = FormatUtils.uniqueTargetFile(parent, safeName)
        if (!targetDir.mkdirs()) {
            return@withContext Result.failure(IllegalStateException("Could not create destination folder."))
        }
        extractInternal(zipFile, targetDir, onProgress)
    }

    private suspend fun extractInternal(
        zipFile: File,
        destinationDir: File,
        onProgress: (Int, String) -> Unit
    ): Result<File> = runCatching {
        val destCanonical = destinationDir.canonicalPath
        var extractedCount = 0
        val buffer = ByteArray(32 * 1024)

        ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                currentCoroutineContext().ensureActive()
                val outFile = File(destinationDir, entry.name)
                // Zip-Slip path traversal protection
                val outCanonical = outFile.canonicalPath
                if (!outCanonical.startsWith(destCanonical + File.separator) && outCanonical != destCanonical) {
                    throw SecurityException("Blocked unsafe path in archive: ${entry.name}")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    val safeTarget = if (outFile.exists()) {
                        FormatUtils.uniqueTargetFile(outFile.parentFile ?: destinationDir, outFile.name)
                    } else outFile
                    BufferedOutputStream(FileOutputStream(safeTarget)).use { bos ->
                        while (true) {
                            val len = zis.read(buffer)
                            if (len <= 0) break
                            bos.write(buffer, 0, len)
                        }
                    }
                    extractedCount++
                    onProgress(extractedCount, outFile.name)
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        destinationDir
    }

    suspend fun compressToZip(
        sources: List<File>,
        outputDir: File,
        archiveName: String,
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> }
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val validSources = sources.filter { it.exists() }
            if (validSources.isEmpty()) throw IllegalStateException("No valid files selected to compress.")

            val base = FormatUtils.sanitizeFileName(archiveName.removeSuffix(".zip"), "Archive")
            val targetZip = FormatUtils.uniqueTargetFile(outputDir, "$base.zip")

            val allPairs = mutableListOf<Pair<File, String>>()
            validSources.forEach { src ->
                collectZipPairs(src, src.name, allPairs)
            }
            val total = allPairs.size.coerceAtLeast(1)
            val buffer = ByteArray(32 * 1024)

            ZipOutputStream(BufferedOutputStream(FileOutputStream(targetZip))).use { zos ->
                allPairs.forEachIndexed { idx, (file, entryName) ->
                    currentCoroutineContext().ensureActive()
                    onProgress(idx + 1, total, file.name)
                    if (file.isDirectory) {
                        val dirName = if (entryName.endsWith("/")) entryName else "$entryName/"
                        zos.putNextEntry(ZipEntry(dirName))
                        zos.closeEntry()
                    } else {
                        val entry = ZipEntry(entryName).apply { time = file.lastModified() }
                        zos.putNextEntry(entry)
                        BufferedInputStream(FileInputStream(file)).use { bis ->
                            while (true) {
                                val len = bis.read(buffer)
                                if (len <= 0) break
                                zos.write(buffer, 0, len)
                            }
                        }
                        zos.closeEntry()
                    }
                }
            }
            targetZip
        }
    }

    private fun collectZipPairs(file: File, entryPath: String, out: MutableList<Pair<File, String>>) {
        if (file.isDirectory) {
            val children = file.listFiles()
            if (children.isNullOrEmpty()) {
                out.add(file to "$entryPath/")
            } else {
                children.forEach { child ->
                    collectZipPairs(child, "$entryPath/${child.name}", out)
                }
            }
        } else {
            out.add(file to entryPath)
        }
    }
}
