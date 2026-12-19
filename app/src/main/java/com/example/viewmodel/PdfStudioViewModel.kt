package com.example.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.PdfEngine
import com.example.core.StorageRepository
import com.example.data.local.AppDatabase
import com.example.data.local.PdfRecordEntity
import com.example.data.model.PdfPageSize
import com.example.data.model.PdfQuality
import com.example.data.model.ScanPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class PdfStudioUiState(
    val pages: List<ScanPage> = emptyList(),
    val isImporting: Boolean = false,
    val isGenerating: Boolean = false,
    val progressText: String = "",
    val progressFraction: Float = 0f,
    val lastGeneratedPdfPath: String? = null
)

class PdfStudioViewModel(application: Application) : AndroidViewModel(application) {
    private val context = application.applicationContext
    private val storageRepo = StorageRepository(context)
    private val pdfDao = AppDatabase.getInstance(context).pdfRecordDao()

    val savedPdfRecords: StateFlow<List<PdfRecordEntity>> = pdfDao.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _state = MutableStateFlow(PdfStudioUiState())
    val state: StateFlow<PdfStudioUiState> = _state.asStateFlow()

    fun addCapturedPhotoFile(file: File, onAdded: (String) -> Unit = {}) {
        val id = UUID.randomUUID().toString()
        val page = ScanPage(
            id = id,
            originalPath = file.absolutePath,
            rotationDegrees = 0,
            previewPath = file.absolutePath
        )
        _state.update { it.copy(pages = it.pages + page) }
        onAdded(page.id)
    }

    fun addPhotosFromUris(uris: List<Uri>, onDone: (Int) -> Unit = {}) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(isImporting = true) }
            val added = mutableListOf<ScanPage>()
            val scanDir = File(context.cacheDir, "scan_originals").also { if (!it.exists()) it.mkdirs() }

            for (uri in uris) {
                val dest = withContext(Dispatchers.IO) {
                    runCatching {
                        val file = File(scanDir, "import_${UUID.randomUUID()}.jpg")
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            FileOutputStream(file).use { out -> input.copyTo(out) }
                        }
                        if (file.exists() && file.length() > 0) file else null
                    }.getOrNull()
                }
                if (dest != null) {
                    // Add exact original image directly with zero cropping or filtering
                    added.add(
                        ScanPage(
                            id = UUID.randomUUID().toString(),
                            originalPath = dest.absolutePath,
                            rotationDegrees = 0,
                            previewPath = dest.absolutePath
                        )
                    )
                }
            }
            _state.update { it.copy(pages = it.pages + added, isImporting = false) }
            onDone(added.size)
        }
    }

    fun rotatePage(pageId: String, deltaDegrees: Int) {
        _state.update { current ->
            current.copy(
                pages = current.pages.map { page ->
                    if (page.id == pageId) {
                        val nextRot = (((page.rotationDegrees + deltaDegrees) % 360) + 360) % 360
                        page.copy(rotationDegrees = nextRot)
                    } else page
                }
            )
        }
    }

    fun movePage(index: Int, delta: Int) {
        _state.update { st ->
            val list = st.pages.toMutableList()
            val target = index + delta
            if (index !in list.indices || target !in list.indices) return@update st
            val item = list.removeAt(index)
            list.add(target, item)
            st.copy(pages = list)
        }
    }

    fun removePage(pageId: String) {
        _state.update { st -> st.copy(pages = st.pages.filterNot { it.id == pageId }) }
    }

    fun clearDraft() {
        _state.update { it.copy(pages = emptyList()) }
    }

    fun generatePdf(
        title: String,
        pageSize: PdfPageSize,
        quality: PdfQuality,
        outputDir: File? = null,
        onResult: (Result<File>) -> Unit
    ) {
        val pagesSnapshot = _state.value.pages
        if (pagesSnapshot.isEmpty()) return
        val destDir = outputDir ?: storageRepo.pdfOutputDir

        viewModelScope.launch {
            _state.update {
                it.copy(
                    isGenerating = true,
                    progressFraction = 0f,
                    progressText = "Preparing pages..."
                )
            }
            val result = PdfEngine.generatePdf(
                pages = pagesSnapshot,
                outputDir = destDir,
                title = title,
                pageSize = pageSize,
                quality = quality
            ) { cur, total, msg ->
                _state.update {
                    it.copy(
                        progressFraction = cur.toFloat() / total.coerceAtLeast(1),
                        progressText = msg
                    )
                }
            }
            result.onSuccess { pdfFile ->
                storageRepo.scanPaths(listOf(pdfFile.absolutePath))
                pdfDao.upsert(
                    PdfRecordEntity(
                        path = pdfFile.absolutePath,
                        title = pdfFile.nameWithoutExtension,
                        pageCount = pagesSnapshot.size,
                        sizeBytes = pdfFile.length()
                    )
                )
                _state.update {
                    it.copy(
                        isGenerating = false,
                        pages = emptyList(),
                        lastGeneratedPdfPath = pdfFile.absolutePath
                    )
                }
            }.onFailure {
                _state.update { it.copy(isGenerating = false) }
            }
            onResult(result)
        }
    }
}
