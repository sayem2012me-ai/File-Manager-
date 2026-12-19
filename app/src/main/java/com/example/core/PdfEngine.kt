package com.example.core

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.example.data.model.PdfPageSize
import com.example.data.model.PdfQuality
import com.example.data.model.ScanPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.min

object PdfEngine {

    /**
     * Generates a multi-page PDF directly from the user's exact uploaded or captured images.
     * No auto-cropping, no filters, and no AI alteration are applied.
     */
    suspend fun generatePdf(
        pages: List<ScanPage>,
        outputDir: File,
        title: String,
        pageSize: PdfPageSize,
        quality: PdfQuality,
        onProgress: (Int, Int, String) -> Unit
    ): Result<File> = withContext(Dispatchers.Default) {
        runCatching {
            if (pages.isEmpty()) throw IllegalStateException("Add at least one photo before creating a PDF.")
            if (!outputDir.exists()) outputDir.mkdirs()

            val safeBase = FormatUtils.sanitizeFileName(title.removeSuffix(".pdf"), "Document")
            val outFile = FormatUtils.uniqueTargetFile(outputDir, "$safeBase.pdf")
            val doc = PdfDocument()

            try {
                pages.forEachIndexed { idx, scanPage ->
                    currentCoroutineContext().ensureActive()
                    onProgress(idx + 1, pages.size, "Adding page ${idx + 1} of ${pages.size}...")

                    val loaded = LocalDocumentEnhancer.loadOrientedBitmap(
                        scanPage.originalPath,
                        maxEdgePx = quality.maxEdgePx
                    ) ?: throw IllegalStateException("Could not load page ${idx + 1}.")

                    val oriented = LocalDocumentEnhancer.rotateBitmap(loaded, scanPage.rotationDegrees)
                    if (oriented !== loaded) loaded.recycle()

                    // Compress only according to user-selected PDF size/quality option
                    val finalBmp = if (quality == PdfQuality.HIGH && quality.jpegQuality >= 95) {
                        oriented
                    } else {
                        val baos = ByteArrayOutputStream()
                        oriented.compress(Bitmap.CompressFormat.JPEG, quality.jpegQuality, baos)
                        val jpgBytes = baos.toByteArray()
                        val decoded = BitmapFactory.decodeByteArray(jpgBytes, 0, jpgBytes.size) ?: oriented
                        if (decoded !== oriented) oriented.recycle()
                        decoded
                    }

                    val (pdfW, pdfH) = when (pageSize) {
                        PdfPageSize.FIT_IMAGE -> {
                            // Keep exact aspect ratio of the uploaded/captured photo
                            val w = finalBmp.width.coerceAtLeast(100)
                            val h = finalBmp.height.coerceAtLeast(100)
                            val maxPt = 1440f
                            val maxDim = maxOf(w, h).toFloat()
                            if (maxDim > maxPt) {
                                val r = maxPt / maxDim
                                (w * r).toInt().coerceAtLeast(100) to (h * r).toInt().coerceAtLeast(100)
                            } else {
                                w to h
                            }
                        }
                        else -> {
                            if (finalBmp.width > finalBmp.height) {
                                pageSize.heightPt to pageSize.widthPt
                            } else {
                                pageSize.widthPt to pageSize.heightPt
                            }
                        }
                    }

                    val pageInfo = PdfDocument.PageInfo.Builder(pdfW, pdfH, idx + 1).create()
                    val pdfPage = doc.startPage(pageInfo)
                    val canvas: Canvas = pdfPage.canvas
                    canvas.drawColor(Color.WHITE)

                    val dest = if (pageSize == PdfPageSize.FIT_IMAGE) {
                        RectF(0f, 0f, pdfW.toFloat(), pdfH.toFloat())
                    } else {
                        val margin = 12f
                        val availW = (pdfW - margin * 2f).coerceAtLeast(1f)
                        val availH = (pdfH - margin * 2f).coerceAtLeast(1f)
                        val scale = min(availW / finalBmp.width.toFloat(), availH / finalBmp.height.toFloat())
                        val drawW = finalBmp.width * scale
                        val drawH = finalBmp.height * scale
                        val left = (pdfW - drawW) / 2f
                        val top = (pdfH - drawH) / 2f
                        RectF(left, top, left + drawW, top + drawH)
                    }
                    canvas.drawBitmap(
                        finalBmp,
                        null,
                        dest,
                        Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
                    )

                    doc.finishPage(pdfPage)
                    finalBmp.recycle()
                }

                onProgress(pages.size, pages.size, "Saving PDF...")
                withContext(Dispatchers.IO) {
                    FileOutputStream(outFile).use { fos -> doc.writeTo(fos) }
                }
            } finally {
                doc.close()
            }
            outFile
        }
    }

    /** Safely reads page count of a local PDF using native PdfRenderer. */
    suspend fun getPageCount(file: File): Int = withContext(Dispatchers.IO) {
        runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer -> renderer.pageCount }
            }
        }.getOrDefault(0)
    }

    /** Renders a single PDF page onto a white ARGB_8888 Bitmap sized cleanly for display. */
    suspend fun renderPage(
        file: File,
        pageIndex: Int,
        targetWidthPx: Int = 1080
    ): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (pageIndex !in 0 until renderer.pageCount) return@runCatching null
                    renderer.openPage(pageIndex).use { page ->
                        val ratio = page.height.toFloat() / page.width.toFloat().coerceAtLeast(1f)
                        val w = targetWidthPx.coerceIn(320, 1800)
                        val h = (w * ratio).toInt().coerceIn(200, 3200)
                        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(bitmap)
                        canvas.drawColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmap
                    }
                }
            }
        }.getOrNull()
    }
}
