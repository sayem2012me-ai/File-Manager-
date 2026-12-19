package com.example.core

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.core.content.FileProvider
import com.example.data.model.ApkInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object ApkInspector {

    @Suppress("DEPRECATION")
    suspend fun inspectApk(context: Context, apkFile: File): ApkInfo = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val pkgInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.PackageInfoFlags.of(0))
            } else {
                pm.getPackageArchiveInfo(apkFile.absolutePath, 0)
            }
        }.getOrNull()

        val appInfo = pkgInfo?.applicationInfo?.apply {
            sourceDir = apkFile.absolutePath
            publicSourceDir = apkFile.absolutePath
        }

        val label = runCatching { appInfo?.loadLabel(pm)?.toString() }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: apkFile.nameWithoutExtension
        val icon = runCatching { appInfo?.loadIcon(pm) }.getOrNull()
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo?.longVersionCode ?: 0L
        } else {
            (pkgInfo?.versionCode ?: 0).toLong()
        }

        ApkInfo(
            filePath = apkFile.absolutePath,
            fileName = apkFile.name,
            appLabel = label,
            packageName = pkgInfo?.packageName ?: "Unknown package",
            versionName = pkgInfo?.versionName ?: "—",
            versionCode = versionCode,
            fileSize = apkFile.length(),
            icon = icon
        )
    }

    fun installApk(context: Context, apkFile: File): Result<Unit> = runCatching {
        if (!apkFile.exists() || !apkFile.isFile) throw IllegalStateException("APK file not found.")
        val authority = "${context.packageName}.fileprovider"
        val uri = FileProvider.getUriForFile(context, authority, apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    suspend fun saveApkToDownloads(context: Context, apkFile: File): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!apkFile.exists()) throw IllegalStateException("APK file not found.")
                val downloadsDir = Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_DOWNLOADS
                ).also { if (!it.exists()) it.mkdirs() }
                val target = FormatUtils.uniqueTargetFile(downloadsDir, apkFile.name)
                apkFile.inputStream().use { input ->
                    target.outputStream().use { output ->
                        input.copyTo(output, bufferSize = 32 * 1024)
                    }
                }
                StorageRepository(context).scanPaths(listOf(target.absolutePath))
                target
            }
        }
}
