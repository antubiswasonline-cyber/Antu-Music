package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.database.PlaylistWithCount
import com.example.core.model.AudioTrackItem
import com.example.core.model.SortOrder
import com.example.ui.components.AlbumArtImage
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.FormatBadge
import com.example.ui.components.formatDuration
import com.example.ui.theme.JetBrainsMonoFont
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlin.math.abs

private enum class LibraryFilter(val label: String) {
    TRACKS("Tracks"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    FOLDERS("Folders"),
    PLAYLISTS("Playlists"),
    FAVORITES("Favorites")
}

private data class SmartPlaylistDef(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val tone: Int,
    val tracks: List<AudioTrackItem>
)

private data class OpenedCollection(
    val key: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val tracks: List<AudioTrackItem> = emptyList(),
    val customPlaylistId: Long? = null
)

/**
 * Standard Pro Music Player Library (Apple Music / Tidal / Poweramp clarity):
 * - Clean header with Library title + subtle count + right-aligned File/Folder/Scan icons
 * - Sleek pill search bar with trailing Sort menu
 * - Crisp horizontal filter tab strip with active underline indicator
 * - Borderless hairline track rows with rounded artwork & tabular timestamps
 * - Full-bleed 2-column Album & Artist grids with clean typography beneath
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    allTracks: List<AudioTrackItem>,
    tracks: List<AudioTrackItem>,
    favorites: List<AudioTrackItem>,
    playlists: List<PlaylistWithCount>,
    searchQuery: String,
    sortOrder: SortOrder,
    isScanning: Boolean,
    currentTrackId: Long?,
    onSearchChange: (String) -> Unit,
    onSortChange: (SortOrder) -> Unit,
    onScanStorage: () -> Unit,
    onImportFolder: () -> Unit,
    onImportFile: () -> Unit,
    onPlayQueue: (List<AudioTrackItem>, Int) -> Unit,
    onEnqueueNext: (AudioTrackItem) -> Unit,
    onEnqueueLater: (AudioTrackItem) -> Unit,
    onToggleFavorite: (AudioTrackItem) -> Unit,
    onUpdateMetadata: (Long, String, String, String, String, String, Int) -> Unit,
    onDeleteTrack: (Long) -> Unit,
    onCreatePlaylist: (String, String) -> Unit,
    onAddTrackToPlaylist: (Long, Long) -> Unit,
    onDeletePlaylist: (Long) -> Unit,
    observePlaylistTracks: (Long) -> Flow<List<AudioTrackItem>> = { emptyFlow() },
    gestureControlsEnabled: Boolean = true,
    isGridView: Boolean = false,
    onToggleGridView: () -> Unit = {},
    bottomContentPadding: Dp = 16.dp
) {
    var editingTrack by remember { mutableStateOf<AudioTrackItem?>(null) }
    var playlistTargetTrack by remember { mutableStateOf<AudioTrackItem?>(null) }
    var showCreatePlaylist by remember { mutableStateOf(false) }
    var openedCollection by remember { mutableStateOf<OpenedCollection?>(null) }
    var sortMenuOpen by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val cs = MaterialTheme.colorScheme
    val coroutineScope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { LibraryFilter.entries.size })
    val tabScrollState = rememberScrollState()
    val tabMetrics = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    var tabViewportWidth by remember { mutableStateOf(0f) }

    val activeFilter = LibraryFilter.entries[pagerState.currentPage]

    // Auto-scroll the filter tab strip smoothly so Tracks/Albums/Artists/etc. move along with swipe
    LaunchedEffect(pagerState.currentPage, tabViewportWidth) {
        if (tabViewportWidth > 0f) {
            tabMetrics[pagerState.currentPage]?.let { (left, width) ->
                val target = (left + width / 2f - tabViewportWidth / 2f)
                    .toInt()
                    .coerceIn(0, tabScrollState.maxValue)
                tabScrollState.animateScrollTo(target)
            }
        }
    }

    LaunchedEffect(pagerState.settledPage) {
        if (gestureControlsEnabled && pagerState.isScrollInProgress.not()) {
            // Keep subtle alignment when page settles after swipe
            if (tabViewportWidth > 0f) {
                tabMetrics[pagerState.settledPage]?.let { (left, width) ->
                    val target = (left + width / 2f - tabViewportWidth / 2f)
                        .toInt()
                        .coerceIn(0, tabScrollState.maxValue)
                    tabScrollState.animateScrollTo(target)
                }
            }
        }
    }

    BackHandler(enabled = openedCollection != null) {
        openedCollection = null
    }

    val tabSwipeModifier: Modifier = Modifier

    val smartPlaylists = remember(allTracks, favorites) {
        listOf(
            SmartPlaylistDef("smart_hires", "Hi-Res Masters", "24-bit+ / >48 kHz", Icons.Rounded.HighQuality, 0, allTracks.filter { it.isHiRes }),
            SmartPlaylistDef("smart_lossless", "Lossless", "FLAC · WAV · ALAC", Icons.Rounded.GraphicEq, 1, allTracks.filter { it.isLossless }),
            SmartPlaylistDef("smart_dsd", "DSD / SACD", "DSF & DFF stream", Icons.Rounded.AudioFile, 2, allTracks.filter { it.isDsd }),
            SmartPlaylistDef("smart_favorites", "Favorites", "Hearted tracks", Icons.Rounded.Favorite, 3, favorites)
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(cs.background)
    ) {
        // 1. Clean Masthead + Right Action Icons
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 6.dp, top = 10.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Library",
                    style = MaterialTheme.typography.headlineMedium,
                    color = cs.onBackground
                )
                Text(
                    text = "${tracks.size} tracks indexed",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont),
                    color = cs.onSurfaceVariant
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onToggleGridView,
                    modifier = Modifier.testTag("lib_view_toggle_btn")
                ) {
                    Icon(
                        imageVector = if (isGridView) Icons.Rounded.ViewList else Icons.Rounded.GridView,
                        contentDescription = if (isGridView) "Switch to list view" else "Switch to grid view",
                        tint = if (isGridView) cs.primary else cs.onSurfaceVariant,
                        modifier = Modifier.size(21.dp)
                    )
                }
                IconButton(
                    onClick = onImportFile,
                    modifier = Modifier.testTag("lib_import_file_btn")
                ) {
                    Icon(Icons.Rounded.AudioFile, contentDescription = "Import audio file", tint = cs.onSurfaceVariant, modifier = Modifier.size(21.dp))
                }
                IconButton(
                    onClick = onImportFolder,
                    modifier = Modifier.testTag("lib_import_folder_btn")
                ) {
                    Icon(Icons.Rounded.CreateNewFolder, contentDescription = "Import folder", tint = cs.onSurfaceVariant, modifier = Modifier.size(22.dp))
                }
                IconButton(
                    onClick = onScanStorage,
                    modifier = Modifier.testTag("lib_scan_btn")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Scan storage", tint = cs.primary, modifier = Modifier.size(22.dp))
                }
            }
        }

        if (isScanning) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(50)),
                color = cs.primary,
                trackColor = cs.surfaceContainerHigh
            )
        }

        // 2. Sleek Pill Search Bar with Inline Sort Menu
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = {
                Text(
                    "Search songs, artists, albums, codecs…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
            },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Rounded.Clear, contentDescription = "Clear search", tint = cs.onSurfaceVariant, modifier = Modifier.size(18.dp))
                        }
                    }
                    Box {
                        IconButton(onClick = { sortMenuOpen = true }) {
                            Icon(Icons.Rounded.Sort, contentDescription = "Sort tracks", tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        }
                        DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                            SortOrder.entries.forEach { order ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = order.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() },
                                            fontWeight = if (order == sortOrder) FontWeight.Bold else FontWeight.Normal,
                                            color = if (order == sortOrder) cs.primary else cs.onSurface
                                        )
                                    },
                                    onClick = {
                                        onSortChange(order)
                                        sortMenuOpen = false
                                    }
                                )
                            }
                        }
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = cs.surfaceContainer,
                unfocusedContainerColor = cs.surfaceContainerLow,
                focusedBorderColor = cs.primary,
                unfocusedBorderColor = cs.outlineVariant.copy(alpha = 0.55f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
                .testTag("library_search_input")
        )

        // 3. Clean Underlined Filter Tabs (auto-scrolls smoothly with HorizontalPager)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { coords ->
                    tabViewportWidth = coords.size.width.toFloat()
                }
                .horizontalScroll(tabScrollState)
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            LibraryFilter.entries.forEachIndexed { idx, filter ->
                val selected = activeFilter == filter
                Column(
                    modifier = Modifier
                        .onGloballyPositioned { coords ->
                            tabMetrics[idx] = coords.positionInParent().x to coords.size.width.toFloat()
                        }
                        .height(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            coroutineScope.launch { pagerState.animateScrollToPage(idx) }
                        }
                        .padding(horizontal = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = filter.label,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (selected) cs.primary else cs.onSurfaceVariant,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(5.dp))
                    Box(
                        modifier = Modifier
                            .width(if (selected) 26.dp else 0.dp)
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) cs.primary else Color.Transparent)
                    )
                }
            }
        }
        HorizontalDivider(thickness = 0.75.dp, color = cs.outlineVariant.copy(alpha = 0.45f))

        // 4. Swipeable HorizontalPager Filter Content (slides 1:1 with finger & syncs tabs!)
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = gestureControlsEnabled,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) { pageIndex ->
            val currentFilter = LibraryFilter.entries[pageIndex]
            when (currentFilter) {
                LibraryFilter.TRACKS -> {
                    if (tracks.isEmpty()) {
                        EmptyStateCard(
                            icon = Icons.Rounded.LibraryMusic,
                            title = "Your library is empty",
                            message = "Tap Scan, Folder, or File in the top bar to load FLAC, WAV, AIFF, MP3, M4A, OGG, Opus, DSF, or DFF audio.",
                            actionText = "Import Music Folder",
                            onAction = onImportFolder,
                            modifier = Modifier.then(tabSwipeModifier).padding(20.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize().then(tabSwipeModifier),
                            contentPadding = PaddingValues(top = 6.dp, bottom = bottomContentPadding)
                        ) {
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${tracks.size} songs",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = cs.onSurfaceVariant
                                    )
                                    FilledTonalButton(
                                        onClick = { onPlayQueue(tracks, 0) },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = cs.primaryContainer,
                                            contentColor = cs.onPrimaryContainer
                                        ),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Play All", style = MaterialTheme.typography.labelLarge)
                                    }
                                }
                            }
                            if (isGridView) {
                                itemsIndexed(tracks.chunked(2), key = { rowIdx, pair -> "tg_${rowIdx}_${pair.first().id}" }) { rowIdx, pair ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        pair.forEachIndexed { colIdx, track ->
                                            val trackIdx = rowIdx * 2 + colIdx
                                            StudioTrackGridCard(
                                                track = track,
                                                isActive = track.id == currentTrackId,
                                                onClick = { onPlayQueue(tracks, trackIdx) },
                                                onToggleFavorite = { onToggleFavorite(track) },
                                                onEnqueueNext = {
                                                    onEnqueueNext(track)
                                                    Toast.makeText(context, "Playing next: ${track.title}", Toast.LENGTH_SHORT).show()
                                                },
                                                onEnqueueLater = { onEnqueueLater(track) },
                                                onAddToPlaylist = { playlistTargetTrack = track },
                                                onEditMetadata = { editingTrack = track },
                                                onDelete = { onDeleteTrack(track.id) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            } else {
                                itemsIndexed(tracks, key = { _, t -> t.id }) { idx, track ->
                                    StudioTrackRow(
                                        track = track,
                                        isActive = track.id == currentTrackId,
                                        onClick = { onPlayQueue(tracks, idx) },
                                        onToggleFavorite = { onToggleFavorite(track) },
                                        onEnqueueNext = {
                                            onEnqueueNext(track)
                                            Toast.makeText(context, "Playing next: ${track.title}", Toast.LENGTH_SHORT).show()
                                        },
                                        onEnqueueLater = { onEnqueueLater(track) },
                                        onAddToPlaylist = { playlistTargetTrack = track },
                                        onEditMetadata = { editingTrack = track },
                                        onDelete = { onDeleteTrack(track.id) }
                                    )
                                    if (idx < tracks.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(start = 78.dp, end = 16.dp),
                                            thickness = 0.5.dp,
                                            color = cs.outlineVariant.copy(alpha = 0.35f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                LibraryFilter.ALBUMS -> {
                    val grouped = remember(tracks) {
                        tracks.groupBy { it.album.ifBlank { "Unknown Album" } }.entries.sortedBy { it.key.lowercase() }
                    }
                    if (grouped.isEmpty()) {
                        EmptyStateCard(icon = Icons.Rounded.Album, title = "No albums yet", message = "Scan or import music files to browse albums.", modifier = Modifier.then(tabSwipeModifier).padding(20.dp))
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize().then(tabSwipeModifier),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomContentPadding),
                            verticalArrangement = Arrangement.spacedBy(if (isGridView) 18.dp else 0.dp)
                        ) {
                            if (isGridView) {
                                itemsIndexed(grouped.chunked(2), key = { rowIdx, pair -> "${rowIdx}_${pair.first().key}" }) { _, pair ->
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                        pair.forEach { (album, list) ->
                                            val lead = list.firstOrNull()
                                            val bestFmt = list.maxByOrNull { it.sampleRateHz }?.formatShort ?: ""
                                            EditorialGridItem(
                                                title = album,
                                                subtitle = lead?.artist ?: "Various",
                                                badge = bestFmt,
                                                artworkPath = lead?.artworkPath,
                                                onClick = {
                                                    openedCollection = OpenedCollection("album_$album", album, "${lead?.artist ?: "Various"} · ${list.size} track(s)", Icons.Rounded.Album, list)
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            } else {
                                itemsIndexed(grouped, key = { _, e -> "al_${e.key}" }) { idx, (album, list) ->
                                    val lead = list.firstOrNull()
                                    val bestFmt = list.maxByOrNull { it.sampleRateHz }?.formatShort ?: ""
                                    EditorialListRow(
                                        title = album,
                                        subtitle = "${lead?.artist ?: "Various"} · ${list.size} track(s)",
                                        badge = bestFmt,
                                        artworkPath = lead?.artworkPath,
                                        onClick = {
                                            openedCollection = OpenedCollection("album_$album", album, "${lead?.artist ?: "Various"} · ${list.size} track(s)", Icons.Rounded.Album, list)
                                        }
                                    )
                                    if (idx < grouped.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(start = 66.dp),
                                            thickness = 0.5.dp,
                                            color = cs.outlineVariant.copy(alpha = 0.35f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                LibraryFilter.ARTISTS -> {
                    val grouped = remember(tracks) {
                        tracks.groupBy { it.artist.ifBlank { "Unknown Artist" } }.entries.sortedBy { it.key.lowercase() }
                    }
                    if (grouped.isEmpty()) {
                        EmptyStateCard(icon = Icons.Rounded.Person, title = "No artists yet", message = "Scan or import music files to browse artists.", modifier = Modifier.then(tabSwipeModifier).padding(20.dp))
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize().then(tabSwipeModifier),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomContentPadding),
                            verticalArrangement = Arrangement.spacedBy(if (isGridView) 18.dp else 0.dp)
                        ) {
                            if (isGridView) {
                                itemsIndexed(grouped.chunked(2), key = { rowIdx, pair -> "${rowIdx}_${pair.first().key}" }) { _, pair ->
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                        pair.forEach { (artist, list) ->
                                            val albumCount = list.map { it.album }.distinct().size
                                            EditorialGridItem(
                                                title = artist,
                                                subtitle = "$albumCount album(s) · ${list.size} tracks",
                                                badge = "",
                                                artworkPath = list.firstOrNull()?.artworkPath,
                                                onClick = {
                                                    openedCollection = OpenedCollection("artist_$artist", artist, "$albumCount album(s) · ${list.size} track(s)", Icons.Rounded.Person, list)
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            } else {
                                itemsIndexed(grouped, key = { _, e -> "ar_${e.key}" }) { idx, (artist, list) ->
                                    val albumCount = list.map { it.album }.distinct().size
                                    EditorialListRow(
                                        title = artist,
                                        subtitle = "$albumCount album(s) · ${list.size} tracks",
                                        badge = "",
                                        artworkPath = list.firstOrNull()?.artworkPath,
                                        onClick = {
                                            openedCollection = OpenedCollection("artist_$artist", artist, "$albumCount album(s) · ${list.size} track(s)", Icons.Rounded.Person, list)
                                        }
                                    )
                                    if (idx < grouped.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(start = 66.dp),
                                            thickness = 0.5.dp,
                                            color = cs.outlineVariant.copy(alpha = 0.35f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                LibraryFilter.FOLDERS -> {
                    val grouped = remember(tracks) {
                        tracks.groupBy { it.folderPath.ifBlank { "Imported" } }.entries.sortedBy { it.key.lowercase() }
                    }
                    if (grouped.isEmpty()) {
                        EmptyStateCard(
                            icon = Icons.Rounded.Folder,
                            title = "No folders indexed",
                            message = "Use Storage Access Framework to add any internal, SD card, or USB music folder.",
                            actionText = "Select Folder",
                            onAction = onImportFolder,
                            modifier = Modifier.then(tabSwipeModifier).padding(20.dp)
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize().then(tabSwipeModifier),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = bottomContentPadding),
                            verticalArrangement = Arrangement.spacedBy(if (isGridView) 12.dp else 0.dp)
                        ) {
                            if (isGridView) {
                                itemsIndexed(grouped.chunked(2), key = { rowIdx, pair -> "fg_${rowIdx}_${pair.first().key}" }) { _, pair ->
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        pair.forEach { (folder, list) ->
                                            val folderName = folder.substringAfterLast('/').ifBlank { folder }
                                            Surface(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(16.dp))
                                                    .clickable {
                                                        openedCollection = OpenedCollection("folder_$folder", folderName, "${list.size} track(s) · $folder", Icons.Rounded.Folder, list)
                                                    },
                                                shape = RoundedCornerShape(16.dp),
                                                color = cs.surfaceContainerLow,
                                                border = BorderStroke(0.75.dp, cs.outlineVariant.copy(alpha = 0.45f))
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(14.dp),
                                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(44.dp)
                                                            .clip(RoundedCornerShape(12.dp))
                                                            .background(cs.primaryContainer.copy(alpha = 0.7f)),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Icon(Icons.Rounded.Folder, contentDescription = null, tint = cs.primary, modifier = Modifier.size(22.dp))
                                                    }
                                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                        Text(folderName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        Text("${list.size} track(s)", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1)
                                                    }
                                                }
                                            }
                                        }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            } else {
                                itemsIndexed(grouped, key = { _, e -> e.key }) { idx, (folder, list) ->
                                    val folderName = folder.substringAfterLast('/').ifBlank { folder }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                openedCollection = OpenedCollection("folder_$folder", folderName, "${list.size} track(s) · $folder", Icons.Rounded.Folder, list)
                                            }
                                            .padding(vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(46.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(cs.surfaceContainerHigh),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Rounded.Folder, contentDescription = null, tint = cs.primary, modifier = Modifier.size(22.dp))
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(folderName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${list.size} track(s) · $folder", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    if (idx < grouped.lastIndex) {
                                        HorizontalDivider(modifier = Modifier.padding(start = 60.dp), thickness = 0.5.dp, color = cs.outlineVariant.copy(alpha = 0.35f))
                                    }
                                }
                            }
                        }
                    }
                }

                LibraryFilter.PLAYLISTS -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().then(tabSwipeModifier),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomContentPadding),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Text(
                                "SMART COLLECTIONS",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont, letterSpacing = 0.7.sp),
                                color = cs.onSurfaceVariant
                            )
                        }
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                smartPlaylists.chunked(2).forEach { pair ->
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        pair.forEach { sp ->
                                            val (bg, fg) = when (sp.tone) {
                                                0 -> cs.primaryContainer to cs.onPrimaryContainer
                                                1 -> cs.secondaryContainer to cs.onSecondaryContainer
                                                2 -> cs.tertiaryContainer to cs.onTertiaryContainer
                                                else -> cs.surfaceContainerHigh to cs.onSurface
                                            }
                                            Surface(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(18.dp))
                                                    .clickable {
                                                        openedCollection = OpenedCollection(sp.id, sp.title, "${sp.tracks.size} track(s) · ${sp.subtitle}", sp.icon, sp.tracks)
                                                    }
                                                    .testTag("smart_playlist_${sp.id}"),
                                                shape = RoundedCornerShape(18.dp),
                                                color = bg
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(14.dp),
                                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Icon(sp.icon, contentDescription = sp.title, tint = fg, modifier = Modifier.size(22.dp))
                                                        if (sp.tracks.isNotEmpty()) {
                                                            IconButton(
                                                                onClick = { onPlayQueue(sp.tracks, 0) },
                                                                modifier = Modifier.testTag("play_${sp.id}")
                                                            ) {
                                                                Box(
                                                                    modifier = Modifier
                                                                        .size(30.dp)
                                                                        .clip(CircleShape)
                                                                        .background(fg.copy(alpha = 0.14f)),
                                                                    contentAlignment = Alignment.Center
                                                                ) {
                                                                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Play ${sp.title}", tint = fg, modifier = Modifier.size(18.dp))
                                                                }
                                                            }
                                                        }
                                                    }
                                                    Column {
                                                        Text(sp.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        Text("${sp.tracks.size} · ${sp.subtitle}", style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.78f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item {
                            Button(
                                onClick = { showCreatePlaylist = true },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("create_playlist_btn")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Create New Playlist", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                            }
                        }

                        if (playlists.isEmpty()) {
                            item {
                                EmptyStateCard(
                                    icon = Icons.Rounded.QueueMusic,
                                    title = "No custom playlists yet",
                                    message = "Create a playlist to organize your favorite hi-res albums and reference tracks."
                                )
                            }
                        } else {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = cs.surfaceContainerLow,
                                    border = BorderStroke(0.75.dp, cs.outlineVariant.copy(alpha = 0.45f))
                                ) {
                                    Column {
                                        playlists.forEachIndexed { idx, pl ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        openedCollection = OpenedCollection("playlist_${pl.id}", pl.name, "${pl.trackCount} track(s) · Custom Playlist", Icons.Rounded.QueueMusic, customPlaylistId = pl.id)
                                                    }
                                                    .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(42.dp)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(cs.primaryContainer),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(Icons.Rounded.QueueMusic, contentDescription = null, tint = cs.onPrimaryContainer)
                                                }
                                                Spacer(Modifier.width(12.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(pl.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                                    Text("${pl.trackCount} track(s)", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                                                }
                                                IconButton(onClick = { onDeletePlaylist(pl.id) }) {
                                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete playlist", tint = cs.error)
                                                }
                                            }
                                            if (idx < playlists.lastIndex) {
                                                HorizontalDivider(modifier = Modifier.padding(start = 68.dp), thickness = 0.5.dp, color = cs.outlineVariant.copy(alpha = 0.35f))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                LibraryFilter.FAVORITES -> {
                    if (favorites.isEmpty()) {
                        EmptyStateCard(icon = Icons.Rounded.FavoriteBorder, title = "No favorites yet", message = "Tap the heart icon on any track to save it here.", modifier = Modifier.then(tabSwipeModifier).padding(20.dp))
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize().then(tabSwipeModifier),
                            contentPadding = PaddingValues(top = 6.dp, bottom = bottomContentPadding)
                        ) {
                            if (isGridView) {
                                itemsIndexed(favorites.chunked(2), key = { rowIdx, pair -> "favg_${rowIdx}_${pair.first().id}" }) { rowIdx, pair ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        pair.forEachIndexed { colIdx, track ->
                                            val trackIdx = rowIdx * 2 + colIdx
                                            StudioTrackGridCard(
                                                track = track,
                                                isActive = track.id == currentTrackId,
                                                onClick = { onPlayQueue(favorites, trackIdx) },
                                                onToggleFavorite = { onToggleFavorite(track) },
                                                onEnqueueNext = {
                                                    onEnqueueNext(track)
                                                    Toast.makeText(context, "Playing next: ${track.title}", Toast.LENGTH_SHORT).show()
                                                },
                                                onEnqueueLater = { onEnqueueLater(track) },
                                                onAddToPlaylist = { playlistTargetTrack = track },
                                                onEditMetadata = { editingTrack = track },
                                                onDelete = { onDeleteTrack(track.id) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                                    }
                                }
                            } else {
                                itemsIndexed(favorites, key = { _, t -> t.id }) { idx, track ->
                                    StudioTrackRow(
                                        track = track,
                                        isActive = track.id == currentTrackId,
                                        onClick = { onPlayQueue(favorites, idx) },
                                        onToggleFavorite = { onToggleFavorite(track) },
                                        onEnqueueNext = {
                                            onEnqueueNext(track)
                                            Toast.makeText(context, "Playing next: ${track.title}", Toast.LENGTH_SHORT).show()
                                        },
                                        onEnqueueLater = { onEnqueueLater(track) },
                                        onAddToPlaylist = { playlistTargetTrack = track },
                                        onEditMetadata = { editingTrack = track },
                                        onDelete = { onDeleteTrack(track.id) }
                                    )
                                    if (idx < favorites.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(start = 78.dp, end = 16.dp),
                                            thickness = 0.5.dp,
                                            color = cs.outlineVariant.copy(alpha = 0.35f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Drill-down sheet for collections
    openedCollection?.let { col ->
        val liveTracksFlow = remember(col.customPlaylistId) {
            col.customPlaylistId?.let(observePlaylistTracks) ?: emptyFlow()
        }
        val livePlaylistTracks by liveTracksFlow.collectAsStateWithLifecycle(initialValue = col.tracks)
        val favoriteIds = remember(favorites) { favorites.mapTo(HashSet()) { it.id } }
        val displayTracks = remember(col.customPlaylistId, livePlaylistTracks, col.tracks, favoriteIds) {
            val raw = if (col.customPlaylistId != null) livePlaylistTracks else col.tracks
            raw.map { t -> if (t.isFavorite == (t.id in favoriteIds)) t else t.copy(isFavorite = t.id in favoriteIds) }
        }

        ModalBottomSheet(onDismissRequest = { openedCollection = null }) {
            Column(modifier = Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { openedCollection = null }, modifier = Modifier.testTag("collection_back_btn")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to library", tint = cs.onSurface)
                    }
                    Spacer(Modifier.width(4.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(col.title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (col.customPlaylistId != null) "${displayTracks.size} track(s) · Custom Playlist" else col.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (displayTracks.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = {
                                onPlayQueue(displayTracks, 0)
                                openedCollection = null
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(48.dp).testTag("collection_play_all_btn")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Play All", fontWeight = FontWeight.Bold)
                        }
                    }
                }
                HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.45f))
                if (displayTracks.isEmpty()) {
                    Box(modifier = Modifier.padding(20.dp)) {
                        EmptyStateCard(icon = col.icon, title = "No tracks inside yet", message = "Add tracks here from the menu on any song.")
                    }
                } else {
                    LazyColumn(modifier = Modifier.height(400.dp)) {
                        itemsIndexed(displayTracks, key = { _, t -> "${col.key}_${t.id}" }) { idx, track ->
                            StudioTrackRow(
                                track = track,
                                isActive = track.id == currentTrackId,
                                onClick = {
                                    onPlayQueue(displayTracks, idx)
                                    openedCollection = null
                                },
                                onToggleFavorite = {
                                    onToggleFavorite(track)
                                    Toast.makeText(context, if (track.isFavorite) "Removed from Favorites" else "Added to Favorites", Toast.LENGTH_SHORT).show()
                                },
                                onEnqueueNext = {
                                    onEnqueueNext(track)
                                    Toast.makeText(context, "Playing next: ${track.title}", Toast.LENGTH_SHORT).show()
                                },
                                onEnqueueLater = { onEnqueueLater(track) },
                                onAddToPlaylist = { playlistTargetTrack = track },
                                onEditMetadata = { editingTrack = track },
                                onDelete = { onDeleteTrack(track.id) }
                            )
                            if (idx < displayTracks.lastIndex) {
                                HorizontalDivider(modifier = Modifier.padding(start = 78.dp, end = 16.dp), thickness = 0.5.dp, color = cs.outlineVariant.copy(alpha = 0.35f))
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreatePlaylist) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreatePlaylist = false },
            title = { Text("New Playlist") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description (optional)") }, singleLine = true)
                }
            },
            confirmButton = { TextButton(onClick = { onCreatePlaylist(name, desc); showCreatePlaylist = false }) { Text("Create") } },
            dismissButton = { TextButton(onClick = { showCreatePlaylist = false }) { Text("Cancel") } }
        )
    }

    playlistTargetTrack?.let { tr ->
        AlertDialog(
            onDismissRequest = { playlistTargetTrack = null },
            title = { Text("Add to Playlist") },
            text = {
                if (playlists.isEmpty()) {
                    Text("No playlists created yet. Switch to Playlists tab to create one.")
                } else {
                    Column {
                        playlists.forEach { pl ->
                            TextButton(
                                onClick = { onAddTrackToPlaylist(pl.id, tr.id); playlistTargetTrack = null },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("${pl.name} (${pl.trackCount})") }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { playlistTargetTrack = null }) { Text("Close") } }
        )
    }

    editingTrack?.let { tr ->
        var title by remember { mutableStateOf(tr.title) }
        var artist by remember { mutableStateOf(tr.artist) }
        var album by remember { mutableStateOf(tr.album) }
        var genre by remember { mutableStateOf(tr.genre) }
        var composer by remember { mutableStateOf(tr.composer) }
        var year by remember { mutableStateOf(if (tr.year > 0) tr.year.toString() else "") }
        AlertDialog(
            onDismissRequest = { editingTrack = null },
            title = { Text("Edit Metadata") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true)
                    OutlinedTextField(value = artist, onValueChange = { artist = it }, label = { Text("Artist") }, singleLine = true)
                    OutlinedTextField(value = album, onValueChange = { album = it }, label = { Text("Album") }, singleLine = true)
                    OutlinedTextField(value = genre, onValueChange = { genre = it }, label = { Text("Genre") }, singleLine = true)
                    OutlinedTextField(value = composer, onValueChange = { composer = it }, label = { Text("Composer") }, singleLine = true)
                    OutlinedTextField(value = year, onValueChange = { year = it.filter(Char::isDigit) }, label = { Text("Year") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdateMetadata(tr.id, title, artist, album, genre, composer, year.toIntOrNull() ?: 0)
                    editingTrack = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editingTrack = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun EditorialGridItem(
    title: String,
    subtitle: String,
    badge: String,
    artworkPath: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
            AlbumArtImage(
                artworkPath = artworkPath,
                contentDescription = title,
                size = 180.dp,
                cornerRadius = 14.dp
            )
            if (badge.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = badge.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFont,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = Color.White
                    )
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = cs.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun StudioTrackRow(
    track: AudioTrackItem,
    isActive: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onEnqueueNext: () -> Unit,
    onEnqueueLater: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onEditMetadata: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isActive) cs.primaryContainer.copy(alpha = 0.36f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            AlbumArtImage(
                artworkPath = track.artworkPath,
                contentDescription = track.title,
                size = 50.dp,
                cornerRadius = 11.dp
            )
            if (isActive) {
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(Color.Black.copy(alpha = 0.52f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = "Playing",
                        tint = cs.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold
                ),
                color = if (isActive) cs.primary else cs.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${track.artist} · ${track.album}",
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FormatBadge(text = track.formatShort, accent = if (isActive) cs.primary else cs.onSurfaceVariant)
                Text(
                    text = formatDuration(track.durationMs),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFont),
                    color = cs.onSurfaceVariant
                )
            }
        }
        IconButton(onClick = onToggleFavorite) {
            Icon(
                imageVector = if (track.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = "Toggle favorite",
                tint = if (track.isFavorite) cs.primary else cs.onSurfaceVariant,
                modifier = Modifier.size(19.dp)
            )
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "Track options", tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(text = { Text("Play Next") }, onClick = { menuOpen = false; onEnqueueNext() })
                DropdownMenuItem(text = { Text("Add to Queue") }, onClick = { menuOpen = false; onEnqueueLater() })
                DropdownMenuItem(text = { Text("Add to Playlist") }, leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, null) }, onClick = { menuOpen = false; onAddToPlaylist() })
                DropdownMenuItem(text = { Text("Edit Metadata") }, leadingIcon = { Icon(Icons.Rounded.Edit, null) }, onClick = { menuOpen = false; onEditMetadata() })
                DropdownMenuItem(text = { Text("Remove from Library") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = { menuOpen = false; onDelete() })
            }
        }
    }
}

@Composable
private fun EditorialListRow(
    title: String,
    subtitle: String,
    badge: String,
    artworkPath: String?,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        AlbumArtImage(
            artworkPath = artworkPath,
            contentDescription = title,
            size = 52.dp,
            cornerRadius = 12.dp
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = cs.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (badge.isNotBlank()) {
            FormatBadge(text = badge, accent = cs.primary)
        }
    }
}

@Composable
private fun StudioTrackGridCard(
    track: AudioTrackItem,
    isActive: Boolean,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onEnqueueNext: () -> Unit,
    onEnqueueLater: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onEditMetadata: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var menuOpen by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (isActive) cs.primaryContainer.copy(alpha = 0.42f) else cs.surfaceContainerLow,
        border = BorderStroke(
            width = if (isActive) 1.dp else 0.75.dp,
            color = if (isActive) cs.primary.copy(alpha = 0.7f) else cs.outlineVariant.copy(alpha = 0.42f)
        )
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
                AlbumArtImage(
                    artworkPath = track.artworkPath,
                    contentDescription = track.title,
                    size = 180.dp,
                    cornerRadius = 12.dp
                )
                if (isActive) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.48f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = "Playing",
                            tint = cs.primary,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = formatDuration(track.durationMs),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFont,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = Color.White
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = track.formatShort.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = JetBrainsMonoFont,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = Color.White
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold
                        ),
                        color = if (isActive) cs.primary else cs.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = track.artist,
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        imageVector = if (track.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = "Toggle favorite",
                        tint = if (track.isFavorite) cs.primary else cs.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "Track options", tint = cs.onSurfaceVariant, modifier = Modifier.size(19.dp))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Play Next") }, onClick = { menuOpen = false; onEnqueueNext() })
                        DropdownMenuItem(text = { Text("Add to Queue") }, onClick = { menuOpen = false; onEnqueueLater() })
                        DropdownMenuItem(text = { Text("Add to Playlist") }, leadingIcon = { Icon(Icons.Rounded.PlaylistAdd, null) }, onClick = { menuOpen = false; onAddToPlaylist() })
                        DropdownMenuItem(text = { Text("Edit Metadata") }, leadingIcon = { Icon(Icons.Rounded.Edit, null) }, onClick = { menuOpen = false; onEditMetadata() })
                        DropdownMenuItem(text = { Text("Remove from Library") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = { menuOpen = false; onDelete() })
                    }
                }
            }
        }
    }
}
