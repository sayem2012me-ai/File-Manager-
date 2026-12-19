package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.FormatUtils
import com.example.data.local.RecentFileEntity
import com.example.data.model.FileCategory
import com.example.data.model.StorageBreakdown
import com.example.data.model.ThemeMode
import com.example.ui.components.FileThumbnailIcon
import com.example.ui.components.categoryColor
import com.example.ui.components.categoryIcon
import com.example.ui.theme.CatArchiveColor
import com.example.ui.theme.MonoFontFamily

@Composable
fun HomeScreen(
    storage: StorageBreakdown,
    recentFiles: List<RecentFileEntity>,
    favoritesCount: Int,
    themeMode: ThemeMode,
    onCycleTheme: () -> Unit,
    onRefresh: () -> Unit,
    onSearchClick: () -> Unit,
    onOpenInternalStorage: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenCategory: (FileCategory) -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenCleaner: () -> Unit,
    onScanToPdf: () -> Unit,
    onPhotosToPdf: () -> Unit,
    onRecentClick: (RecentFileEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val categoryOrder = listOf(
        FileCategory.IMAGE,
        FileCategory.VIDEO,
        FileCategory.AUDIO,
        FileCategory.PDF,
        FileCategory.DOCUMENT,
        FileCategory.ARCHIVE,
        FileCategory.APK
    )

    val statsMap = storage.categories.associateBy { it.category }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // Header Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "File Manager",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Offline · All Files Access",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("home_refresh_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh storage")
                }
                IconButton(
                    onClick = onCycleTheme,
                    modifier = Modifier.testTag("theme_toggle_button")
                ) {
                    val icon = when (themeMode) {
                        ThemeMode.SYSTEM -> Icons.Rounded.AutoMode
                        ThemeMode.LIGHT -> Icons.Rounded.LightMode
                        ThemeMode.DARK -> Icons.Rounded.DarkMode
                    }
                    Icon(icon, contentDescription = "Switch theme (${themeMode.label})")
                }
            }
        }

        // Deep Search Entry Bar
        item {
            Surface(
                onClick = onSearchClick,
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_search_bar")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "Deep search files, PDFs, APKs...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Storage Summary Hero Card
        item {
            StorageHeroCard(
                storage = storage,
                onAnalyzeClean = onOpenCleaner,
                onBrowseRoot = onOpenInternalStorage
            )
        }

        // Quick Tools Strip
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Quick Tools",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        QuickToolCard(
                            icon = Icons.Rounded.DocumentScanner,
                            title = "Scan to PDF",
                            subtitle = "Camera to PDF",
                            accent = MaterialTheme.colorScheme.secondary,
                            onClick = onScanToPdf,
                            tag = "quick_scan_pdf"
                        )
                    }
                    item {
                        QuickToolCard(
                            icon = Icons.Rounded.PhotoLibrary,
                            title = "Photos to PDF",
                            subtitle = "Pick from gallery",
                            accent = MaterialTheme.colorScheme.primary,
                            onClick = onPhotosToPdf,
                            tag = "quick_photos_pdf"
                        )
                    }
                    item {
                        QuickToolCard(
                            icon = Icons.Rounded.CleaningServices,
                            title = "Junk Cleaner",
                            subtitle = "Free up space",
                            accent = MaterialTheme.colorScheme.tertiary,
                            onClick = onOpenCleaner,
                            tag = "quick_junk_cleaner"
                        )
                    }
                    item {
                        QuickToolCard(
                            icon = Icons.Rounded.Star,
                            title = "Favorites",
                            subtitle = "$favoritesCount pinned",
                            accent = CatArchiveColor,
                            onClick = onOpenFavorites,
                            tag = "quick_favorites"
                        )
                    }
                }
            }
        }

        // Categories 2-column Grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Categories",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    TextButton(onClick = onOpenInternalStorage) {
                        Text("Browse All")
                    }
                }

                val rows = (categoryOrder.map { it to (statsMap[it]) } + listOf(null to null)).chunked(2)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rows.forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            pair.forEach { (cat, stat) ->
                                if (cat != null) {
                                    CategoryTile(
                                        title = cat.label,
                                        subtitle = if (stat != null) {
                                            "${stat.count} · ${FormatUtils.formatBytes(stat.totalBytes)}"
                                        } else {
                                            if (storage.isScanning) "Scanning..." else "0 items"
                                        },
                                        icon = categoryIcon(cat),
                                        accent = categoryColor(cat),
                                        onClick = { onOpenCategory(cat) },
                                        modifier = Modifier.weight(1f)
                                    )
                                } else {
                                    CategoryTile(
                                        title = "Downloads",
                                        subtitle = "Saved files & APKs",
                                        icon = Icons.Rounded.Download,
                                        accent = MaterialTheme.colorScheme.primary,
                                        onClick = onOpenDownloads,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Recent Files Section
        if (recentFiles.isNotEmpty()) {
            item {
                Text(
                    text = "Recent Files",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            items(recentFiles.take(6), key = { it.path }) { rec ->
                val cat = FormatUtils.categorizeExtension(rec.extension)
                Surface(
                    onClick = { onRecentClick(rec) },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FileThumbnailIcon(
                            item = com.example.data.model.FileItem(
                                path = rec.path,
                                name = rec.name,
                                parentPath = "",
                                extension = rec.extension,
                                category = cat,
                                sizeBytes = rec.sizeBytes,
                                lastModified = rec.openedAt,
                                isDirectory = false,
                                isHidden = false
                            ),
                            size = 42.dp
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = rec.name,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${FormatUtils.formatBytes(rec.sizeBytes)} · ${FormatUtils.formatShortDate(rec.openedAt)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun StorageHeroCard(
    storage: StorageBreakdown,
    onAnalyzeClean: () -> Unit,
    onBrowseRoot: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.96f),
                            Color(0xFF1D4ED8),
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.92f)
                        )
                    )
                )
                .padding(20.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column {
                        Text(
                            text = "Device Storage",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = FormatUtils.formatBytes(storage.usedBytes),
                            style = MaterialTheme.typography.displaySmall.copy(fontFamily = MonoFontFamily),
                            color = Color.White
                        )
                        Text(
                            text = "used of ${FormatUtils.formatBytes(storage.totalBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.82f)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White.copy(alpha = 0.18f)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.End
                        ) {
                            Text(
                                text = "Free",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.82f)
                            )
                            Text(
                                text = FormatUtils.formatBytes(storage.freeBytes),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = Color.White
                            )
                        }
                    }
                }

                // Segmented Storage Bar by Category
                val totalRef = storage.totalBytes.coerceAtLeast(1L).toFloat()
                val activeCats = storage.categories.filter { it.totalBytes > 0L }
                if (activeCats.isNotEmpty() && !storage.isScanning) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.22f))
                    ) {
                        activeCats.forEach { catStat ->
                            val frac = (catStat.totalBytes / totalRef).coerceAtLeast(0.01f)
                            Box(
                                modifier = Modifier
                                    .weight(frac)
                                    .height(10.dp)
                                    .background(categoryColor(catStat.category))
                            )
                        }
                        val freeWeight = (storage.freeBytes / totalRef).coerceAtLeast(0.05f)
                        Spacer(Modifier.weight(freeWeight))
                    }
                    // Compact color legend for top categories
                    val topLegend = activeCats.sortedByDescending { it.totalBytes }.take(4)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        topLegend.forEach { catStat ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(categoryColor(catStat.category))
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = catStat.category.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }
                } else {
                    LinearProgressIndicator(
                        progress = { storage.usedFraction },
                        color = Color.White,
                        trackColor = Color.White.copy(alpha = 0.25f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(CircleShape)
                    )
                }

                val healthText = when {
                    storage.usedFraction >= 0.90f -> "Storage almost full"
                    storage.usedFraction >= 0.75f -> "Running low on space"
                    else -> "Healthy storage"
                }
                Text(
                    text = if (storage.isScanning) "Analyzing storage categories..." else "${(storage.usedFraction * 100).toInt()}% used · $healthText",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.88f)
                )

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onAnalyzeClean,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color(0xFF1E3A8A)
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_analyze_clean_btn")
                    ) {
                        Icon(Icons.Rounded.CleaningServices, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Analyze & Clean", maxLines = 1)
                    }
                    Surface(
                        onClick = onBrowseRoot,
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White.copy(alpha = 0.18f),
                        modifier = Modifier.testTag("home_browse_files_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.FolderOpen, null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Files", style = MaterialTheme.typography.labelLarge, color = Color.White)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickToolCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = Modifier
            .width(138.dp)
            .testTag(tag)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = accent, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CategoryTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = accent, modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
