package com.example.core

import android.webkit.MimeTypeMap
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FormatUtils {
    private val imageExts = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif", "svg")
    private val videoExts = setOf("mp4", "mkv", "avi", "mov", "wmv", "flv", "webm", "3gp", "m4v", "ts")
    private val audioExts = setOf("mp3", "wav", "ogg", "m4a", "flac", "aac", "wma", "opus", "mid")
    private val docExts = setOf(
        "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv", "json", "xml",
        "html", "htm", "css", "js", "kt", "java", "py", "c", "cpp", "h", "rtf", "log",
        "ini", "cfg", "yaml", "yml", "gradle", "properties", "sh", "sql", "epub"
    )
    private val textPreviewExts = setOf(
        "txt", "md", "csv", "json", "xml", "html", "htm", "css", "js", "kt", "java", "py",
        "c", "cpp", "h", "log", "ini", "cfg", "yaml", "yml", "gradle", "properties", "sh", "sql", "svg"
    )
    private val archiveExts = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "xz", "jar")

    fun categorize(file: File): FileCategory {
        if (file.isDirectory) return FileCategory.FOLDER
        return categorizeExtension(file.extension.lowercase(Locale.ROOT))
    }

    fun categorizeExtension(ext: String): FileCategory = when (ext.lowercase(Locale.ROOT)) {
        "pdf" -> FileCategory.PDF
        "apk" -> FileCategory.APK
        in imageExts -> FileCategory.IMAGE
        in videoExts -> FileCategory.VIDEO
        in audioExts -> FileCategory.AUDIO
        in docExts -> FileCategory.DOCUMENT
        in archiveExts -> FileCategory.ARCHIVE
        else -> FileCategory.OTHER
    }

    fun isTextPreviewable(extension: String): Boolean =
        extension.lowercase(Locale.ROOT) in textPreviewExts

    fun isZipFile(extension: String): Boolean =
        extension.equals("zip", ignoreCase = true)

    fun formatBytes(bytes: Long): String {
        if (bytes < 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var idx = 0
        while (value >= 1024.0 && idx < units.lastIndex) {
            value /= 1024.0
            idx++
        }
        val df = if (idx == 0) DecimalFormat("0") else if (value < 10.0) DecimalFormat("0.00") else DecimalFormat("0.0")
        return "${df.format(value)} ${units[idx]}"
    }

    fun formatDate(millis: Long): String {
        if (millis <= 0L) return "Unknown"
        val sdf = SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.getDefault())
        return sdf.format(Date(millis))
    }

    fun formatShortDate(millis: Long): String {
        if (millis <= 0L) return ""
        val sdf = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
        return sdf.format(Date(millis))
    }

    fun getMimeType(file: File): String {
        val ext = file.extension.lowercase(Locale.ROOT)
        if (ext == "apk") return "application/vnd.android.package-archive"
        if (ext == "pdf") return "application/pdf"
        if (ext == "zip") return "application/zip"
        if (ext.isNotBlank()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.let { return it }
        }
        return "*/*"
    }

    fun uniqueTargetFile(parentDir: File, desiredName: String): File {
        val candidate = File(parentDir, desiredName)
        if (!candidate.exists()) return candidate
        val dot = desiredName.lastIndexOf('.')
        val base = if (dot > 0) desiredName.substring(0, dot) else desiredName
        val ext = if (dot > 0) desiredName.substring(dot) else ""
        var index = 1
        while (true) {
            val next = File(parentDir, "$base ($index)$ext")
            if (!next.exists()) return next
            index++
        }
    }

    fun sanitizeFileName(raw: String, fallback: String = "Untitled"): String {
        val cleaned = raw.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_").trim('.')
        return cleaned.ifBlank { fallback }
    }

    fun computeHash(file: File, algorithm: String = "SHA-256"): String? {
        if (!file.exists() || !file.isFile || !file.canRead()) return null
        return runCatching {
            val digest = MessageDigest.getInstance(algorithm)
            FileInputStream(file).use { input ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }

    fun File.toFileItem(favorites: Set<String> = emptySet(), includeChildCount: Boolean = false): FileItem {
        val isDir = isDirectory
        val children = if (isDir && includeChildCount) {
            runCatching { listFiles()?.size ?: 0 }.getOrDefault(0)
        } else 0
        return FileItem(
            path = absolutePath,
            name = name,
            parentPath = parent ?: absolutePath,
            extension = if (isDir) "" else extension.lowercase(Locale.ROOT),
            category = categorize(this),
            sizeBytes = if (isDir) 0L else length(),
            lastModified = lastModified(),
            isDirectory = isDir,
            isHidden = isHidden || name.startsWith("."),
            childCount = children,
            isFavorite = absolutePath in favorites
        )
    }
}
