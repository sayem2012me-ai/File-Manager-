package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.ApkInspector
import com.example.core.FormatUtils
import com.example.core.StoragePermissionHelper
import com.example.core.StorageRepository
import com.example.core.ZipService
import com.example.data.local.AppDatabase
import com.example.data.local.FavoriteEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.RecentFileEntity
import com.example.data.local.SearchHistoryEntity
import com.example.data.local.UserPrefs
import com.example.data.model.ApkInfo
import com.example.data.model.AppTab
import com.example.data.model.DeleteProgressState
import com.example.data.model.FileCategory
import com.example.data.model.FileItem
import com.example.data.model.FullScreenOverlay
import com.example.data.model.ProgressDialogState
import com.example.data.model.SearchFilter
import com.example.data.model.SortField
import com.example.data.model.SortOrder
import com.example.data.model.StorageBreakdown
import com.example.data.model.ThemeMode
import com.example.data.model.ViewMode
import com.example.data.model.ZipEntryInfo
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class BrowserState(
    val currentPath: String = "",
    val activeCategory: FileCategory? = null,
    val showingFavoritesOnly: Boolean = false,
    val headerTitle: String = "Internal Storage",
    val items: List<FileItem> = emptyList(),
    val selectedPaths: Set<String> = emptySet(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null
) {
    val isSelectionMode: Boolean get() = selectedPaths.isNotEmpty()
    val isAtRootDirectory: Boolean get() = activeCategory == null && !showingFavoritesOnly
}

data class ZipInspectState(
    val zipFile: File,
    val entries: List<ZipEntryInfo> = emptyList(),
    val isLoading: Boolean = true,
    val error: String? = null
)

data class SearchUiState(
    val filter: SearchFilter = SearchFilter(),
    val results: List<FileItem> = emptyList(),
    val isSearching: Boolean = false,
    val hasSearched: Boolean = false
)

class FileManagerViewModel(application: Application) : AndroidViewModel(application) {
    private val context = application.applicationContext
    val storageRepo = StorageRepository(context)
    private val prefsRepo = PreferencesRepository(context)
    private val db = AppDatabase.getInstance(context)

    val prefs: StateFlow<UserPrefs> = prefsRepo.prefsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPrefs())

    val favoritesList: StateFlow<List<FavoriteEntity>> = db.favoriteDao().getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favoritePaths: StateFlow<Set<String>> = favoritesList
        .map { list -> list.map { it.path }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val recentFiles: StateFlow<List<RecentFileEntity>> = db.recentFileDao().getRecent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val searchHistory: StateFlow<List<SearchHistoryEntity>> = db.searchHistoryDao().getHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _hasAccess = MutableStateFlow(StoragePermissionHelper.hasAllFilesAccess(context))
    val hasAccess: StateFlow<Boolean> = _hasAccess.asStateFlow()

    private val _activeTab = MutableStateFlow(AppTab.HOME)
    val activeTab: StateFlow<AppTab> = _activeTab.asStateFlow()

    private val _overlay = MutableStateFlow<FullScreenOverlay>(FullScreenOverlay.None)
    val overlay: StateFlow<FullScreenOverlay> = _overlay.asStateFlow()

    private val _storageBreakdown = MutableStateFlow(StorageBreakdown())
    val storageBreakdown: StateFlow<StorageBreakdown> = _storageBreakdown.asStateFlow()

    private val _browser = MutableStateFlow(
        BrowserState(currentPath = storageRepo.rootStorageDir.absolutePath)
    )
    val browser: StateFlow<BrowserState> = _browser.asStateFlow()

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _progress = MutableStateFlow<ProgressDialogState?>(null)
    val progress: StateFlow<ProgressDialogState?> = _progress.asStateFlow()

    private val _deleteProgress = MutableStateFlow<DeleteProgressState?>(null)
    val deleteProgress: StateFlow<DeleteProgressState?> = _deleteProgress.asStateFlow()

    private val _zipInspect = MutableStateFlow<ZipInspectState?>(null)
    val zipInspect: StateFlow<ZipInspectState?> = _zipInspect.asStateFlow()

    private val _apkInspect = MutableStateFlow<ApkInfo?>(null)
    val apkInspect: StateFlow<ApkInfo?> = _apkInspect.asStateFlow()

    private val _snackbar = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbar = _snackbar.asSharedFlow()

    private var storageScanJob: Job? = null
    private var searchJob: Job? = null
    private var opJob: Job? = null

    init {
        if (_hasAccess.value) {
            refreshAll()
        }
    }

    fun checkPermissionAndRefresh() {
        val granted = StoragePermissionHelper.hasAllFilesAccess(context)
        val wasGranted = _hasAccess.value
        _hasAccess.value = granted
        if (granted && (!wasGranted || _storageBreakdown.value.totalBytes == 0L)) {
            refreshAll()
        }
    }

    fun refreshAll() {
        refreshStorageBreakdown()
        reloadBrowser()
    }

    fun refreshStorageBreakdown() {
        storageScanJob?.cancel()
        val (total, free, used) = storageRepo.readStatFs()
        _storageBreakdown.update {
            it.copy(totalBytes = total, freeBytes = free, usedBytes = used, isScanning = true)
        }
        storageScanJob = viewModelScope.launch {
            val result = runCatching { storageRepo.scanStorageBreakdown(favoritePaths.value) }
            result.onSuccess { _storageBreakdown.value = it }
                .onFailure { _storageBreakdown.update { s -> s.copy(isScanning = false) } }
        }
    }

    fun selectTab(tab: AppTab) {
        _activeTab.value = tab
        if (tab == AppTab.FILES && _browser.value.items.isEmpty() && _hasAccess.value) {
            reloadBrowser()
        }
    }

    fun openDirectory(path: String) {
        _activeTab.value = AppTab.FILES
        _browser.update {
            it.copy(
                currentPath = path,
                activeCategory = null,
                showingFavoritesOnly = false,
                headerTitle = if (path == storageRepo.rootStorageDir.absolutePath) "Internal Storage" else File(path).name,
                selectedPaths = emptySet()
            )
        }
        reloadBrowser()
    }

    fun openDownloads() {
        openDirectory(storageRepo.downloadsDir.absolutePath)
    }

    fun openCategory(category: FileCategory) {
        _activeTab.value = AppTab.FILES
        _browser.update {
            it.copy(
                activeCategory = category,
                showingFavoritesOnly = false,
                headerTitle = category.label,
                selectedPaths = emptySet()
            )
        }
        reloadBrowser()
    }

    fun openFavorites() {
        _activeTab.value = AppTab.FILES
        _browser.update {
            it.copy(
                activeCategory = null,
                showingFavoritesOnly = true,
                headerTitle = "Favorites",
                selectedPaths = emptySet()
            )
        }
        reloadBrowser()
    }

    fun navigateUpInBrowser(): Boolean {
        val state = _browser.value
        if (state.isSelectionMode) {
            clearSelection()
            return true
        }
        if (state.activeCategory != null || state.showingFavoritesOnly) {
            openDirectory(storageRepo.rootStorageDir.absolutePath)
            return true
        }
        val rootPath = storageRepo.rootStorageDir.absolutePath
        if (state.currentPath != rootPath) {
            val parent = File(state.currentPath).parentFile?.absolutePath ?: rootPath
            val safeParent = if (parent.length < rootPath.length) rootPath else parent
            openDirectory(safeParent)
            return true
        }
        return false
    }

    fun reloadBrowser() {
        if (!_hasAccess.value) return
        val state = _browser.value
        val curPrefs = prefs.value
        val favs = favoritePaths.value

        _browser.update { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            when {
                state.showingFavoritesOnly -> {
                    val items = favoritesList.value
                        .mapNotNull { fav ->
                            val f = File(fav.path)
                            if (f.exists()) {
                                with(FormatUtils) { f.toFileItem(favorites = favs, includeChildCount = true) }
                            } else {
                                db.favoriteDao().deleteByPath(fav.path)
                                null
                            }
                        }
                    val sorted = storageRepo.sortItems(items, curPrefs.sortField, curPrefs.sortOrder)
                    _browser.update { it.copy(items = sorted, isLoading = false) }
                }
                state.activeCategory != null -> {
                    val items = storageRepo.listByCategory(
                        category = state.activeCategory,
                        showHidden = curPrefs.showHidden,
                        favorites = favs,
                        sortField = curPrefs.sortField,
                        sortOrder = curPrefs.sortOrder
                    )
                    _browser.update { it.copy(items = items, isLoading = false) }
                }
                else -> {
                    val res = storageRepo.listDirectory(
                        directory = File(state.currentPath),
                        showHidden = curPrefs.showHidden,
                        sortField = curPrefs.sortField,
                        sortOrder = curPrefs.sortOrder,
                        favorites = favs
                    )
                    res.onSuccess { list ->
                        _browser.update { it.copy(items = list, isLoading = false, errorMessage = null) }
                    }.onFailure { err ->
                        _browser.update {
                            it.copy(
                                items = emptyList(),
                                isLoading = false,
                                errorMessage = err.message ?: "Unable to read folder."
                            )
                        }
                    }
                }
            }
        }
    }

    // Selection helpers
    fun toggleSelection(path: String) {
        _browser.update { s ->
            val next = if (path in s.selectedPaths) s.selectedPaths - path else s.selectedPaths + path
            s.copy(selectedPaths = next)
        }
    }

    fun selectAllVisible() {
        _browser.update { s -> s.copy(selectedPaths = s.items.map { it.path }.toSet()) }
    }

    fun clearSelection() {
        _browser.update { it.copy(selectedPaths = emptySet()) }
    }

    // Item opening & smart dispatch
    fun onFileClicked(item: FileItem) {
        if (item.isDirectory) {
            openDirectory(item.path)
            return
        }
        val file = File(item.path)
        if (!file.exists()) {
            emitMessage("File no longer exists.")
            reloadBrowser()
            return
        }
        recordRecent(item)

        when {
            item.extension.equals("pdf", ignoreCase = true) -> {
                _overlay.value = FullScreenOverlay.PdfViewer(item.path)
            }
            item.category == FileCategory.IMAGE -> {
                _overlay.value = FullScreenOverlay.ImageViewer(item.path)
            }
            item.extension.equals("apk", ignoreCase = true) -> {
                inspectApk(file)
            }
            FormatUtils.isZipFile(item.extension) -> {
                inspectZip(file)
            }
            FormatUtils.isTextPreviewable(item.extension) -> {
                _overlay.value = FullScreenOverlay.TextViewer(item.path)
            }
            else -> {
                storageRepo.openWithExternalApp(file).onFailure {
                    emitMessage("No app found to open this file type.")
                }
            }
        }
    }

    fun openOverlay(overlay: FullScreenOverlay) {
        _overlay.value = overlay
    }

    fun closeOverlay() {
        _overlay.value = FullScreenOverlay.None
    }

    fun recordRecent(item: FileItem) {
        viewModelScope.launch {
            db.recentFileDao().upsert(
                RecentFileEntity(
                    path = item.path,
                    name = item.name,
                    sizeBytes = item.sizeBytes,
                    extension = item.extension
                )
            )
        }
    }

    fun toggleFavorite(item: FileItem) {
        viewModelScope.launch {
            val isFav = item.path in favoritePaths.value
            if (isFav) {
                db.favoriteDao().deleteByPath(item.path)
                emitMessage("Removed from Favorites")
            } else {
                db.favoriteDao().insert(
                    FavoriteEntity(
                        path = item.path,
                        name = item.name,
                        isDirectory = item.isDirectory
                    )
                )
                emitMessage("Added to Favorites")
            }
            // Refresh favorite flags in current view
            _browser.update { state ->
                state.copy(
                    items = state.items.map {
                        if (it.path == item.path) it.copy(isFavorite = !isFav) else it
                    }
                )
            }
            if (_browser.value.showingFavoritesOnly) reloadBrowser()
        }
    }

    // CRUD Operations
    fun createFolder(name: String) {
        val targetDir = File(_browser.value.currentPath)
        viewModelScope.launch {
            storageRepo.createFolder(targetDir, name)
                .onSuccess {
                    emitMessage("Folder \"${it.name}\" created")
                    reloadBrowser()
                }
                .onFailure { emitMessage(it.message ?: "Failed to create folder") }
        }
    }

    fun createTextFile(name: String) {
        val targetDir = File(_browser.value.currentPath)
        viewModelScope.launch {
            storageRepo.createTextFile(targetDir, name)
                .onSuccess {
                    emitMessage("File \"${it.name}\" created")
                    reloadBrowser()
                    _overlay.value = FullScreenOverlay.TextViewer(it.absolutePath)
                }
                .onFailure { emitMessage(it.message ?: "Failed to create file") }
        }
    }

    fun renameItem(path: String, newName: String) {
        viewModelScope.launch {
            storageRepo.renameFile(File(path), newName)
                .onSuccess {
                    emitMessage("Renamed to \"${it.name}\"")
                    db.recentFileDao().deleteByPath(path)
                    if (path in favoritePaths.value) {
                        db.favoriteDao().deleteByPath(path)
                        db.favoriteDao().insert(
                            FavoriteEntity(it.absolutePath, it.name, it.isDirectory)
                        )
                    }
                    clearSelection()
                    reloadBrowser()
                    if (_searchState.value.hasSearched) executeSearch()
                }
                .onFailure { emitMessage(it.message ?: "Rename failed") }
        }
    }

    fun deletePermanently(paths: List<String>, onDone: () -> Unit = {}) {
        if (paths.isEmpty()) return
        opJob?.cancel()
        opJob = viewModelScope.launch {
            _deleteProgress.value = DeleteProgressState(
                currentName = "Preparing ${paths.size} item(s)...",
                deletedCount = 0,
                totalCount = paths.size,
                progress = null
            )

            val summary = storageRepo.deletePermanentlyDetailed(paths) { update ->
                val itemFraction = if (update.totalItems > 0) {
                    update.deletedItems.toFloat() / update.totalItems.toFloat()
                } else 0f
                val progressVal = if (update.deletedItems == 0 && update.currentName.startsWith("Preparing")) {
                    null
                } else {
                    itemFraction.coerceIn(0f, 1f)
                }
                _deleteProgress.value = DeleteProgressState(
                    currentName = update.currentName,
                    deletedCount = update.deletedItems,
                    totalCount = update.totalItems,
                    freedBytes = update.freedBytes,
                    totalBytes = update.totalBytes,
                    progress = progressVal
                )
                // Remove individual files from UI lists immediately the moment they're wiped
                val wiped = update.deletedRootPath
                if (wiped != null) {
                    removePathsFromVisibleState(setOf(wiped))
                }
            }

            // Immediately strip all deleted paths from visible UI state before background rescan finishes
            if (summary.deletedPaths.isNotEmpty()) {
                removePathsFromVisibleState(summary.deletedPaths)
                summary.deletedPaths.forEach { p ->
                    db.favoriteDao().deleteByPath(p)
                    db.recentFileDao().deleteByPath(p)
                    db.pdfRecordDao().deleteByPath(p)
                }
            }

            clearSelection()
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

            val message = when {
                summary.failedCount > 0 && summary.deletedCount > 0 ->
                    "Deleted ${summary.deletedCount} item(s) (${FormatUtils.formatBytes(summary.freedBytes)} freed) · ${summary.failedCount} could not be deleted"
                summary.failedCount > 0 ->
                    "Could not delete ${summary.failedCount} protected item(s)"
                else ->
                    "Deleted ${summary.deletedCount} item(s) · Freed ${FormatUtils.formatBytes(summary.freedBytes)}"
            }
            emitMessage(message)
            reloadBrowser()
            refreshStorageBreakdown()
            onDone()
        }
    }

    private fun removePathsFromVisibleState(removedPaths: Set<String>) {
        if (removedPaths.isEmpty()) return
        _browser.update { st ->
            st.copy(
                items = st.items.filterNot { it.path in removedPaths },
                selectedPaths = st.selectedPaths - removedPaths
            )
        }
        if (_searchState.value.results.isNotEmpty()) {
            _searchState.update { st ->
                st.copy(results = st.results.filterNot { it.path in removedPaths })
            }
        }
        _storageBreakdown.update { st ->
            st.copy(largeFiles = st.largeFiles.filterNot { it.path in removedPaths })
        }
    }

    fun copyOrMove(sourcePaths: List<String>, destinationPath: String, isMove: Boolean) {
        if (sourcePaths.isEmpty()) return
        opJob?.cancel()
        opJob = viewModelScope.launch {
            val label = if (isMove) "Moving" else "Copying"
            _progress.value = ProgressDialogState(
                title = "$label files...",
                message = "Preparing...",
                progress = 0f,
                cancellable = true
            )
            val res = storageRepo.copyOrMove(sourcePaths, File(destinationPath), isMove) { cur, total, name ->
                _progress.value = ProgressDialogState(
                    title = "$label files...",
                    message = name,
                    progress = cur.toFloat() / total.coerceAtLeast(1),
                    cancellable = true
                )
            }
            _progress.value = null
            res.onSuccess { count ->
                val verb = if (isMove) "Moved" else "Copied"
                emitMessage("$verb $count item(s) to ${File(destinationPath).name}")
                clearSelection()
                reloadBrowser()
            }.onFailure {
                emitMessage(it.message ?: "Operation failed")
            }
        }
    }

    fun sharePaths(paths: List<String>) {
        val filePaths = paths.filter { File(it).isFile }
        if (filePaths.isEmpty()) {
            emitMessage("Folders cannot be shared directly. Compress to ZIP first.")
            return
        }
        storageRepo.shareFiles(filePaths).onFailure {
            emitMessage(it.message ?: "Could not open share sheet.")
        }
    }

    fun openWithExternal(path: String) {
        storageRepo.openWithExternalApp(File(path)).onFailure {
            emitMessage("No app available to open this file.")
        }
    }

    // ZIP Tools: Inspect, Extract Here, Extract to Folder, Compress
    fun inspectZip(zipFile: File) {
        _zipInspect.value = ZipInspectState(zipFile = zipFile, isLoading = true)
        viewModelScope.launch {
            ZipService.inspectZip(zipFile)
                .onSuccess { entries ->
                    _zipInspect.value = ZipInspectState(zipFile = zipFile, entries = entries, isLoading = false)
                }
                .onFailure { err ->
                    _zipInspect.value = ZipInspectState(
                        zipFile = zipFile,
                        isLoading = false,
                        error = err.message ?: "Corrupted or unsupported archive."
                    )
                }
        }
    }

    fun dismissZipInspect() {
        _zipInspect.value = null
    }

    fun extractZipHere(zipFile: File) {
        _zipInspect.value = null
        opJob?.cancel()
        opJob = viewModelScope.launch {
            _progress.value = ProgressDialogState("Extracting here...", zipFile.name, null, cancellable = true)
            val res = ZipService.extractHere(zipFile) { count, name ->
                _progress.value = ProgressDialogState("Extracting here...", "($count) $name", null, cancellable = true)
            }
            _progress.value = null
            res.onSuccess { dir ->
                storageRepo.scanPaths(listOf(dir.absolutePath))
                emitMessage("Extracted directly into ${dir.name}")
                reloadBrowser()
                refreshStorageBreakdown()
            }.onFailure {
                emitMessage(it.message ?: "Extraction failed")
            }
        }
    }

    fun extractZipToFolder(zipFile: File, customFolderName: String? = null) {
        _zipInspect.value = null
        opJob?.cancel()
        opJob = viewModelScope.launch {
            _progress.value = ProgressDialogState("Extracting to folder...", zipFile.name, null, cancellable = true)
            val res = ZipService.extractToFolder(zipFile, customFolderName) { count, name ->
                _progress.value = ProgressDialogState("Extracting to folder...", "($count) $name", null, cancellable = true)
            }
            _progress.value = null
            res.onSuccess { folder ->
                storageRepo.scanPaths(listOf(folder.absolutePath))
                emitMessage("Extracted to folder \"${folder.name}\"")
                reloadBrowser()
                refreshStorageBreakdown()
            }.onFailure {
                emitMessage(it.message ?: "Extraction failed")
            }
        }
    }

    fun compressToZip(paths: List<String>, archiveName: String) {
        if (paths.isEmpty()) return
        val firstParent = File(paths.first()).parentFile ?: storageRepo.rootStorageDir
        val outputDir = if (_browser.value.isAtRootDirectory) File(_browser.value.currentPath) else firstParent
        opJob?.cancel()
        opJob = viewModelScope.launch {
            _progress.value = ProgressDialogState("Compressing to ZIP...", archiveName, 0f, cancellable = true)
            val res = ZipService.compressToZip(
                sources = paths.map { File(it) },
                outputDir = outputDir,
                archiveName = archiveName
            ) { cur, total, name ->
                _progress.value = ProgressDialogState(
                    "Compressing to ZIP...",
                    name,
                    cur.toFloat() / total.coerceAtLeast(1),
                    cancellable = true
                )
            }
            _progress.value = null
            res.onSuccess { zip ->
                storageRepo.scanPaths(listOf(zip.absolutePath))
                emitMessage("Created ${zip.name} (${FormatUtils.formatBytes(zip.length())})")
                clearSelection()
                reloadBrowser()
                refreshStorageBreakdown()
            }.onFailure {
                emitMessage(it.message ?: "Compression failed")
            }
        }
    }

    // APK Tools: Inspect, Install, Save Copy to Downloads
    fun inspectApk(apkFile: File) {
        viewModelScope.launch {
            val info = ApkInspector.inspectApk(context, apkFile)
            _apkInspect.value = info
        }
    }

    fun dismissApkInspect() {
        _apkInspect.value = null
    }

    fun installApk(apkPath: String) {
        ApkInspector.installApk(context, File(apkPath)).onFailure {
            emitMessage("Could not launch installer: ${it.message ?: "Allow unknown sources in settings"}")
        }
    }

    fun saveApkToDownloads(apkPath: String) {
        viewModelScope.launch {
            ApkInspector.saveApkToDownloads(context, File(apkPath))
                .onSuccess { saved ->
                    emitMessage("Saved copy to Downloads/${saved.name}")
                    _apkInspect.value = null
                }
                .onFailure {
                    emitMessage(it.message ?: "Could not save APK copy")
                }
        }
    }

    fun cancelActiveOperation() {
        opJob?.cancel()
        opJob = null
        _progress.value = null
        _deleteProgress.value = null
        reloadBrowser()
        refreshStorageBreakdown()
        emitMessage("Operation cancelled")
    }

    // Deep Search
    fun updateSearchFilter(transform: (SearchFilter) -> SearchFilter) {
        _searchState.update { it.copy(filter = transform(it.filter)) }
    }

    fun executeSearch(queryOverride: String? = null) {
        if (!_hasAccess.value) return
        val filter = if (queryOverride != null) {
            _searchState.value.filter.copy(query = queryOverride)
        } else {
            _searchState.value.filter
        }
        _searchState.update { it.copy(filter = filter, isSearching = true, hasSearched = true, results = emptyList()) }

        val trimmed = filter.query.trim()
        if (trimmed.isNotEmpty()) {
            viewModelScope.launch {
                db.searchHistoryDao().upsert(SearchHistoryEntity(trimmed))
            }
        }

        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            runCatching {
                storageRepo.deepSearch(filter, favoritePaths.value).collect { batch ->
                    _searchState.update { it.copy(results = batch) }
                }
            }
            _searchState.update { it.copy(isSearching = false) }
        }
    }

    fun cancelSearch() {
        searchJob?.cancel()
        searchJob = null
        _searchState.update { it.copy(isSearching = false) }
    }

    fun clearSearchHistory() {
        viewModelScope.launch { db.searchHistoryDao().clearAll() }
    }

    // Preferences
    fun cycleThemeMode() {
        val next = when (prefs.value.themeMode) {
            ThemeMode.SYSTEM -> ThemeMode.LIGHT
            ThemeMode.LIGHT -> ThemeMode.DARK
            ThemeMode.DARK -> ThemeMode.SYSTEM
        }
        viewModelScope.launch {
            prefsRepo.setThemeMode(next)
            emitMessage("Theme: ${next.label}")
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    }

    fun setSort(field: SortField, order: SortOrder) {
        viewModelScope.launch {
            prefsRepo.setSort(field, order)
            _browser.update { it.copy(items = storageRepo.sortItems(it.items, field, order)) }
        }
    }

    fun toggleViewMode() {
        val next = if (prefs.value.viewMode == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST
        viewModelScope.launch { prefsRepo.setViewMode(next) }
    }

    fun setShowHidden(show: Boolean) {
        viewModelScope.launch {
            prefsRepo.setShowHidden(show)
            reloadBrowser()
        }
    }

    fun emitMessage(msg: String) {
        _snackbar.tryEmit(msg)
    }
}
