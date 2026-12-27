package com.example.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import com.example.core.database.PlaylistWithCount
import com.example.core.model.AudioTrackItem
import com.example.core.model.SortOrder
import com.example.ui.components.AlbumArtImage
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.FormatBadge
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import com.example.ui.components.formatDuration
import com.example.ui.theme.SignalCyan
import com.example.ui.theme.SignalEmerald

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
    val accent: Color,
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
    bottomContentPadding: Dp = 16.dp
) {
    var activeFilter by remember { mutableStateOf(LibraryFilter.TRACKS) }
    var editingTrack by remember { mutableStateOf<AudioTrackItem?>(null) }
    var playlistTargetTrack by remember { mutableStateOf<AudioTrackItem?>(null) }
    var showCreatePlaylist by remember { mutableStateOf(false) }
    var openedCollection by remember { mutableStateOf<OpenedCollection?>(null) }
    val filterRowState = rememberLazyListState()
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val tabSwipeThresholdPx = remember(density) { with(density) { 64.dp.toPx() } }

    BackHandler(enabled = openedCollection != null) {
        openedCollection = null
    }

    LaunchedEffect(activeFilter) {
        val idx = LibraryFilter.entries.indexOf(activeFilter)
        if (idx >= 0) filterRowState.animateScrollToItem(idx)
    }

    val switchFilterByDelta: (Int) -> Unit = { delta ->
        val entries = LibraryFilter.entries
        val cur = entries.indexOf(activeFilter)
        val next = (cur + delta).coerceIn(0, entries.lastIndex)
        if (next != cur) {
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            activeFilter = entries[next]
        }
    }

    val tabSwipeModifier = if (gestureControlsEnabled) {
        Modifier.pointerInput(activeFilter, tabSwipeThresholdPx) {
            var totalDragX = 0f
            detectHorizontalDragGestures(
                onDragStart = { totalDragX = 0f },
                onDragCancel = { totalDragX = 0f },
                onDragEnd = {
                    when {
                        totalDragX <= -tabSwipeThresholdPx -> switchFilterByDelta(1)
                        totalDragX >= tabSwipeThresholdPx -> switchFilterByDelta(-1)
                    }
                    totalDragX = 0f
                },
                onHorizontalDrag = { change, dragAmount ->
                    totalDragX += dragAmount
                    if (abs(totalDragX) > 12f) change.consume()
                }
            )
        }
    } else {
        Modifier
    }

    val smartPlaylists = remember(allTracks, favorites, SignalCyan, SignalEmerald) {
        val hiRes = allTracks.filter { it.isHiRes }
        val lossless = allTracks.filter { it.isLossless }
        val dsd = allTracks.filter { it.isDsd }
        listOf(
            SmartPlaylistDef(
                id = "smart_hires",
                title = "Hi-Res Audio",
                subtitle = "24-bit+ or > 48 kHz masters",
                icon = Icons.Rounded.HighQuality,
                accent = SignalCyan,
                tracks = hiRes
            ),
            SmartPlaylistDef(
                id = "smart_lossless",
                title = "Lossless Collection",
                subtitle = "FLAC, WAV, AIFF, ALAC, APE, WV",
                icon = Icons.Rounded.GraphicEq,
                accent = SignalEmerald,
                tracks = lossless
            ),
            SmartPlaylistDef(
                id = "smart_dsd",
                title = "DSD / SACD",
                subtitle = "DSF & DFF direct-stream audio",
                icon = Icons.Rounded.AudioFile,
                accent = SignalCyan,
                tracks = dsd
            ),
            SmartPlaylistDef(
                id = "smart_favorites",
                title = "Favorites",
                subtitle = "Your hearted tracks",
                icon = Icons.Rounded.Favorite,
                accent = SignalEmerald,
                tracks = favorites
            )
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Spacious Editorial Header (swipe left/right to switch tabs when gestures enabled)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 1120.dp)
                .then(tabSwipeModifier)
                .padding(start = 20.dp, end = 8.dp, top = 16.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text("Library", style = MaterialTheme.typography.headlineLarge, maxLines = 1)
                Text(
                    text = if (gestureControlsEnabled) {
                        "${tracks.size} tracks · Swipe to switch tabs"
                    } else {
                        "${tracks.size} tracks · Local & SAF"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row {
                IconButton(onClick = onImportFile, modifier = Modifier.testTag("lib_import_file_btn")) {
                    Icon(Icons.Rounded.AudioFile, contentDescription = "Import audio file", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(21.dp))
                }
                IconButton(onClick = onImportFolder, modifier = Modifier.testTag("lib_import_folder_btn")) {
                    Icon(Icons.Rounded.CreateNewFolder, contentDescription = "Import folder via SAF", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(21.dp))
                }
                IconButton(onClick = onScanStorage, modifier = Modifier.testTag("lib_scan_btn")) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Scan MediaStore", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                }
            }
        }

        if (isScanning) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = MaterialTheme.colorScheme.primary
            )
        }

        // Material You borderless tonal pill search bar
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = {
                Text(
                    "Search tracks, artists, albums, codec…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            leadingIcon = {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }) {
                        Icon(Icons.Rounded.Clear, contentDescription = "Clear search", modifier = Modifier.size(18.dp))
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(50),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = Color.Transparent
            ),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 1120.dp)
                .padding(horizontal = 18.dp, vertical = 6.dp)
                .testTag("library_search_input")
        )

        // Expressive Material You tonal filter pills (swipe strictly switches between these 6 tabs)
        LazyRow(
            state = filterRowState,
            modifier = Modifier.widthIn(max = 1120.dp).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(LibraryFilter.entries) { filter ->
                val selected = activeFilter == filter
                Surface(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable { activeFilter = filter },
                    shape = RoundedCornerShape(50),
                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 18.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = filter.label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Open-Canvas Content List with smooth tab transitions & gestures
        AnimatedContent(
            targetState = activeFilter,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
            label = "library_filter_content",
            modifier = Modifier.fillMaxWidth().widthIn(max = 1120.dp).weight(1f)
        ) { currentFilter ->
        when (currentFilter) {
            LibraryFilter.TRACKS -> {
                if (tracks.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Rounded.LibraryMusic,
                        title = "Your library is empty",
                        message = "Scan device storage or import a folder/file (FLAC, WAV, AIFF, MP3, M4A, OGG, Opus, DSF, DFF) via Android Storage Access Framework.",
                        actionText = "Import Music Folder",
                        onAction = onImportFolder,
                        modifier = Modifier.then(tabSwipeModifier).padding(20.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().then(tabSwipeModifier),
                        contentPadding = PaddingValues(top = 6.dp, bottom = bottomContentPadding)
                    ) {
                        itemsIndexed(tracks, key = { _, t -> t.id }) { idx, track ->
                            TrackRowCard(
                                track = track,
                                isActive = track.id == currentTrackId,
                                gestureControlsEnabled = false,
                                onClick = { onPlayQueue(tracks, idx) },
                                onToggleFavorite = {
                                    onToggleFavorite(track)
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
                            if (idx < tracks.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 84.dp, end = 20.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                                )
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
                        contentPadding = PaddingValues(top = 6.dp, bottom = bottomContentPadding)
                    ) {
                        itemsIndexed(grouped, key = { _, entry -> entry.key }) { idx, (album, list) ->
                            val lead = list.firstOrNull()
                            val bestFmt = list.maxByOrNull { it.sampleRateHz }?.formatShort ?: ""
                            GroupRow(
                                title = album,
                                subtitle = "${lead?.artist ?: "Various"} · ${list.size} track(s)",
                                badge = bestFmt,
                                artworkPath = lead?.artworkPath,
                                onClick = {
                                    openedCollection = OpenedCollection(
                                        key = "album_$album",
                                        title = album,
                                        subtitle = "${lead?.artist ?: "Various"} · ${list.size} track(s)",
                                        icon = Icons.Rounded.Album,
                                        tracks = list
                                    )
                                }
                            )
                            if (idx < grouped.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 86.dp, end = 20.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                                )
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
                        contentPadding = PaddingValues(top = 6.dp, bottom = bottomContentPadding)
                    ) {
                        itemsIndexed(grouped, key = { _, entry -> entry.key }) { idx, (artist, list) ->
                            val albumCount = list.map { it.album }.distinct().size
                            GroupRow(
                                title = artist,
                                subtitle = "$albumCount album(s) · ${list.size} track(s)",
                                badge = "",
                                artworkPath = list.firstOrNull()?.artworkPath,
                                onClick = {
                                    openedCollection = OpenedCollection(
                                        key = "artist_$artist",
                                        title = artist,
                                        subtitle = "$albumCount album(s) · ${list.size} track(s)",
                                        icon = Icons.Rounded.Person,
                                        tracks = list
                                    )
                                }
                            )
                            if (idx < grouped.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 86.dp, end = 20.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                                )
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
                        contentPadding = PaddingValues(top = 6.dp, bottom = bottomContentPadding)
                    ) {
                        itemsIndexed(grouped, key = { _, entry -> entry.key }) { idx, (folder, list) ->
                            val folderName = folder.substringAfterLast('/').ifBlank { folder }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        openedCollection = OpenedCollection(
                                            key = "folder_$folder",
                                            title = folderName,
                                            subtitle = "${list.size} track(s) · $folder",
                                            icon = Icons.Rounded.Folder,
                                            tracks = list
                                        )
                                    }
                                    .padding(horizontal = 20.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(14.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Rounded.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                                }
                                Spacer(Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(folderName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "$folder · ${list.size} track(s)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = "Open folder",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            if (idx < grouped.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 80.dp, end = 20.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                                )
                            }
                        }
                    }
                }
            }
            LibraryFilter.PLAYLISTS -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().then(tabSwipeModifier),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = bottomContentPadding),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Text(
                            "SMART COLLECTIONS",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                    items(smartPlaylists, key = { it.id }) { sp ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .clickable {
                                    openedCollection = OpenedCollection(
                                        key = sp.id,
                                        title = sp.title,
                                        subtitle = "${sp.tracks.size} track(s) · ${sp.subtitle}",
                                        icon = sp.icon,
                                        tracks = sp.tracks
                                    )
                                }
                                .testTag("smart_playlist_${sp.id}"),
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .background(sp.accent.copy(alpha = 0.14f), RoundedCornerShape(14.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(sp.icon, contentDescription = sp.title, tint = sp.accent, modifier = Modifier.size(22.dp))
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(sp.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${sp.tracks.size} track(s) · ${sp.subtitle}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (sp.tracks.isNotEmpty()) {
                                    IconButton(
                                        onClick = { onPlayQueue(sp.tracks, 0) },
                                        modifier = Modifier.testTag("play_${sp.id}")
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Play ${sp.title}", tint = sp.accent)
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "YOUR PLAYLISTS",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                    item {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .clip(RoundedCornerShape(50))
                                .clickable { showCreatePlaylist = true }
                                .testTag("create_playlist_btn"),
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primary
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 18.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
                                Spacer(Modifier.width(8.dp))
                                Text("Create New Playlist", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary)
                            }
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
                        itemsIndexed(playlists, key = { _, pl -> pl.id }) { _, pl ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable {
                                        openedCollection = OpenedCollection(
                                            key = "playlist_${pl.id}",
                                            title = pl.name,
                                            subtitle = "${pl.trackCount} track(s) · Custom Playlist",
                                            icon = Icons.Rounded.QueueMusic,
                                            customPlaylistId = pl.id
                                        )
                                    },
                                shape = RoundedCornerShape(20.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(14.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.QueueMusic, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(pl.name, style = MaterialTheme.typography.titleSmall)
                                        Text("${pl.trackCount} track(s)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(onClick = { onDeletePlaylist(pl.id) }) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Delete playlist", tint = MaterialTheme.colorScheme.onSurfaceVariant)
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
                        itemsIndexed(favorites, key = { _, t -> t.id }) { idx, track ->
                            TrackRowCard(
                                track = track,
                                isActive = track.id == currentTrackId,
                                gestureControlsEnabled = false,
                                onClick = { onPlayQueue(favorites, idx) },
                                onToggleFavorite = {
                                    onToggleFavorite(track)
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
                            if (idx < favorites.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 84.dp, end = 20.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                                )
                            }
                        }
                    }
                }
            }
        }
        }
    }

    // Opened Folder / Album / Artist / Playlist drill-down sheet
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
            Column(
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(bottom = 12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 8.dp, end = 16.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { openedCollection = null },
                        modifier = Modifier.testTag("collection_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to library",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = col.title,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (col.customPlaylistId != null) {
                                "${displayTracks.size} track(s) · Custom Playlist"
                            } else {
                                col.subtitle
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (displayTracks.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(50))
                                .clickable {
                                    onPlayQueue(displayTracks, 0)
                                    openedCollection = null
                                }
                                .testTag("collection_play_all_btn")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    "Play All",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                if (displayTracks.isEmpty()) {
                    Box(modifier = Modifier.padding(20.dp)) {
                        EmptyStateCard(
                            icon = col.icon,
                            title = "No tracks inside yet",
                            message = "Add tracks here from the menu on any song."
                        )
                    }
                } else {
                    LazyColumn(modifier = Modifier.height(400.dp)) {
                        itemsIndexed(displayTracks, key = { _, t -> "${col.key}_${t.id}" }) { idx, track ->
                            TrackRowCard(
                                track = track,
                                isActive = track.id == currentTrackId,
                                gestureControlsEnabled = false,
                                onClick = {
                                    onPlayQueue(displayTracks, idx)
                                    openedCollection = null
                                },
                                onToggleFavorite = {
                                    onToggleFavorite(track)
                                    val msg = if (track.isFavorite) "Removed from Favorites" else "Added to Favorites"
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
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
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 84.dp, end = 20.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Create Playlist dialog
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
            confirmButton = {
                TextButton(onClick = {
                    onCreatePlaylist(name, desc)
                    showCreatePlaylist = false
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylist = false }) { Text("Cancel") }
            }
        )
    }

    // Add to playlist dialog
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
                                onClick = {
                                    onAddTrackToPlaylist(pl.id, tr.id)
                                    playlistTargetTrack = null
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("${pl.name} (${pl.trackCount})")
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { playlistTargetTrack = null }) { Text("Close") }
            }
        )
    }

    // Edit Metadata dialog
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
            dismissButton = {
                TextButton(onClick = { editingTrack = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun TrackRowCard(
    track: AudioTrackItem,
    isActive: Boolean,
    gestureControlsEnabled: Boolean = true,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onEnqueueNext: () -> Unit,
    onEnqueueLater: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onEditMetadata: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val actionThresholdPx = remember(density) { with(density) { 84.dp.toPx() } }
    val maxSwipePx = remember(density) { with(density) { 116.dp.toPx() } }

    var dragX by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    val animOffsetX by animateFloatAsState(
        targetValue = if (isDragging) dragX else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 460f),
        label = "track_row_swipe"
    )
    val swipeFraction = (abs(animOffsetX) / actionThresholdPx).coerceIn(0f, 1f)
    val isSwipingRight = animOffsetX > 4f
    val isSwipingLeft = animOffsetX < -4f

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (gestureControlsEnabled) {
                    Modifier.pointerInput(track.id, track.isFavorite, actionThresholdPx) {
                        var totalX = 0f
                        var hapticFired = false
                        detectHorizontalDragGestures(
                            onDragStart = {
                                totalX = 0f
                                hapticFired = false
                                isDragging = true
                            },
                            onDragCancel = {
                                isDragging = false
                                dragX = 0f
                            },
                            onDragEnd = {
                                when {
                                    totalX >= actionThresholdPx -> onEnqueueNext()
                                    totalX <= -actionThresholdPx -> onToggleFavorite()
                                }
                                isDragging = false
                                dragX = 0f
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                totalX = (totalX + dragAmount).coerceIn(-maxSwipePx, maxSwipePx)
                                if (!hapticFired && abs(totalX) >= actionThresholdPx) {
                                    hapticFired = true
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                } else if (hapticFired && abs(totalX) < actionThresholdPx * 0.85f) {
                                    hapticFired = false
                                }
                                change.consume()
                                dragX = totalX
                            }
                        )
                    }
                } else {
                    Modifier
                }
            )
    ) {
        // Revealed gesture action backdrop (swipe right = Play Next, swipe left = Favorite)
        if (abs(animOffsetX) > 2f) {
            val bgColor = if (isSwipingRight) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f + 0.50f * swipeFraction)
            } else {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.14f + 0.24f * swipeFraction)
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(bgColor)
                    .padding(horizontal = 24.dp),
                contentAlignment = if (isSwipingRight) Alignment.CenterStart else Alignment.CenterEnd
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.graphicsLayer {
                        val s = 0.82f + 0.18f * swipeFraction
                        scaleX = s
                        scaleY = s
                        alpha = swipeFraction.coerceIn(0.35f, 1f)
                    }
                ) {
                    if (isSwipingRight) {
                        Icon(
                            imageVector = Icons.Rounded.QueueMusic,
                            contentDescription = "Play next",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Play Next",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else if (isSwipingLeft) {
                        Text(
                            text = if (track.isFavorite) "Unfavorite" else "Favorite",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            imageVector = if (track.isFavorite) Icons.Rounded.FavoriteBorder else Icons.Rounded.Favorite,
                            contentDescription = if (track.isFavorite) "Remove from favorites" else "Add to favorites",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 2.dp)
                .graphicsLayer { translationX = animOffsetX }
                .clip(RoundedCornerShape(20.dp))
                .background(
                    if (isActive) {
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.68f)
                    } else {
                        Color.Transparent
                    }
                )
                .clickable(onClick = onClick)
                .padding(start = 10.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                AlbumArtImage(
                    artworkPath = track.artworkPath,
                    contentDescription = track.title,
                    size = 50.dp,
                    cornerRadius = 15.dp
                )
                if (isActive) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = "Playing",
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold
                    ),
                    color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${track.artist} · ${track.album}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val badgeColor = when {
                        track.isDsd -> SignalCyan
                        track.isLossless -> SignalEmerald
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Text(
                        text = track.formatShort,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeColor,
                        maxLines = 1
                    )
                    Text(
                        text = formatDuration(track.durationMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (track.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = "Toggle favorite",
                    tint = if (track.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp)
                )
            }
            IconButton(onClick = { menuOpen = true }) {
                Icon(
                    Icons.Rounded.MoreVert,
                    contentDescription = "Track options",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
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

@Composable
private fun LibraryActionRow(
    countText: String,
    onPlayAll: () -> Unit,
    onShuffle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            countText,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(
                modifier = Modifier
                    .height(48.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onShuffle),
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.Shuffle, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(16.dp))
                    Text("Shuffle", style = MaterialTheme.typography.labelLarge)
                }
            }
            Surface(
                modifier = Modifier
                    .height(48.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onPlayAll),
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primary
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                    Text("Play All", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary)
                }
            }
        }
    }
}

@Composable
private fun GroupRow(
    title: String,
    subtitle: String,
    badge: String,
    artworkPath: String?,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AlbumArtImage(artworkPath = artworkPath, contentDescription = title, size = 52.dp, cornerRadius = 12.dp)
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (badge.isNotBlank()) {
            FormatBadge(badge, accent = SignalEmerald)
            Spacer(Modifier.width(6.dp))
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = "Open",
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.size(20.dp)
        )
    }
}
