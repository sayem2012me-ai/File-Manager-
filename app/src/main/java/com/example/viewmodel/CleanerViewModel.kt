package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.JunkScanner
import com.example.core.StorageRepository
import com.example.data.model.DeleteProgressState
import com.example.data.model.JunkCategory
import com.example.data.model.JunkScanState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class CleanerViewModel(application: Application) : AndroidViewModel(application) {
    private val storageRepo = StorageRepository(application.applicationContext)
    private val scanner = JunkScanner(storageRepo)

    private val _state = MutableStateFlow(JunkScanState())
    val state: StateFlow<JunkScanState> = _state.asStateFlow()

    private val _isCleaning = MutableStateFlow(false)
    val isCleaning: StateFlow<Boolean> = _isCleaning.asStateFlow()

    private val _deleteProgress = MutableStateFlow<DeleteProgressState?>(null)
    val deleteProgress: StateFlow<DeleteProgressState?> = _deleteProgress.asStateFlow()

    private var scanJob: Job? = null
    private var cleanJob: Job? = null

    fun startScan() {
        scanJob?.cancel()
        _state.value = JunkScanState(
            isScanning = true,
            scanStatus = "Starting deep junk scan..."
        )
        scanJob = viewModelScope.launch {
            val result = runCatching {
                scanner.scan { status, count ->
                    _state.update {
                        it.copy(scanStatus = status, scannedFilesCount = count)
                    }
                }
            }
            result.onSuccess { scanned ->
                _state.value = scanned
            }.onFailure {
                _state.update { it.copy(isScanning = false, scanStatus = "Scan cancelled") }
            }
        }
    }

    fun cancelScan() {
        scanJob?.cancel()
        scanJob = null
        _state.update { it.copy(isScanning = false, scanStatus = "Scan stopped") }
    }

    fun toggleCategoryAll(category: JunkCategory, selectAll: Boolean) {
        _state.update { current ->
            if (category == JunkCategory.DUPLICATES) {
                val updatedGroups = current.duplicateGroups.map { group ->
                    group.copy(
                        items = group.items.mapIndexed { idx, item ->
                            item.copy(selected = if (idx == 0 && selectAll) false else selectAll)
                        }
                    )
                }
                current.copy(duplicateGroups = updatedGroups)
            } else {
                val list = current.itemsByCategory[category] ?: return@update current
                val updated = list.map { it.copy(selected = selectAll) }
                current.copy(itemsByCategory = current.itemsByCategory + (category to updated))
            }
        }
    }

    fun toggleJunkItem(itemId: String) {
        _state.update { current ->
            val updatedMap = current.itemsByCategory.mapValues { (_, items) ->
                items.map { if (it.id == itemId) it.copy(selected = !it.selected) else it }
            }
            val updatedGroups = current.duplicateGroups.map { group ->
                group.copy(
                    items = group.items.map { if (it.id == itemId) it.copy(selected = !it.selected) else it }
                )
            }
            current.copy(itemsByCategory = updatedMap, duplicateGroups = updatedGroups)
        }
    }

    fun cleanSelected(onComplete: (Int, Long) -> Unit) {
        val selected = _state.value.allItems.filter { it.selected }
        if (selected.isEmpty()) return

        cleanJob?.cancel()
        cleanJob = viewModelScope.launch {
            _isCleaning.value = true
            val paths = selected.map { it.path }
            _deleteProgress.value = DeleteProgressState(
                currentName = "Preparing ${paths.size} junk item(s)...",
                deletedCount = 0,
                totalCount = paths.size,
                progress = null
            )

            val summary = storageRepo.deletePermanentlyDetailed(paths) { update ->
                val frac = if (update.totalItems > 0) {
                    update.deletedItems.toFloat() / update.totalItems.toFloat()
                } else 0f
                _deleteProgress.value = DeleteProgressState(
                    currentName = update.currentName,
                    deletedCount = update.deletedItems,
                    totalCount = update.totalItems,
                    freedBytes = update.freedBytes,
                    totalBytes = update.totalBytes,
                    progress = if (update.deletedItems == 0 && update.currentName.startsWith("Preparing")) null else frac.coerceIn(0f, 1f)
                )
                update.deletedRootPath?.let { removePathsFromState(setOf(it)) }
            }

            removePathsFromState(summary.deletedPaths)
            _state.update {
                it.copy(
                    lastFreedBytes = summary.freedBytes,
                    lastCleanedCount = summary.deletedCount
                )
            }

            _deleteProgress.value = DeleteProgressState(
                currentName = "",
                deletedCount = summary.deletedCount,
                totalCount = paths.distinct().size,
                freedBytes = summary.freedBytes,
                progress = 1f,
                isComplete = true,
                failedCount = summary.failedCount
            )
            delay(550)
            _deleteProgress.value = null
            _isCleaning.value = false
            onComplete(summary.deletedCount, summary.freedBytes)
        }
    }

    fun cancelClean() {
        cleanJob?.cancel()
        cleanJob = null
        _isCleaning.value = false
        _deleteProgress.value = null
    }

    private fun removePathsFromState(deletedSet: Set<String>) {
        if (deletedSet.isEmpty()) return
        _state.update { current ->
            val remainingMap = current.itemsByCategory
                .mapValues { (_, items) -> items.filterNot { it.path in deletedSet } }
                .filterValues { it.isNotEmpty() }
            val remainingGroups = current.duplicateGroups
                .map { group -> group.copy(items = group.items.filterNot { it.path in deletedSet }) }
                .filter { it.items.size >= 2 }
            current.copy(
                itemsByCategory = remainingMap,
                duplicateGroups = remainingGroups
            )
        }
    }
}
