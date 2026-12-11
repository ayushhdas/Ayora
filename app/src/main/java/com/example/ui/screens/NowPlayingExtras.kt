package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay5
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AssistChip
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.EqPreset
import com.example.data.db.LinkedTrackPairEntity
import com.example.data.db.SavedQueueEntity
import com.example.data.db.TrackAudioMemoryEntity
import com.example.data.db.TrackEntity
import com.example.service.DualSyncController
import com.example.service.PlaybackUiState
import com.example.ui.components.TrackArtworkImage
import com.example.ui.components.formatDurationMs
import com.example.ui.theme.CyanSpeaker
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StudioHairlineBorder
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Draggable Up Next Queue Pane (used directly inside 2-Pane 12.7" Landscape Now Playing
 * AND inside the compact Queue Bottom Sheet) with Multiple Persistent Named Queues,
 * Drag-to-Reorder, Queue Lock, and Song Linking.
 */
@Composable
fun DraggableUpNextQueuePane(
    pb: PlaybackUiState,
    savedQueues: List<SavedQueueEntity>,
    linkedPairs: List<LinkedTrackPairEntity>,
    accentColor: Color,
    isDarkGlassBackdrop: Boolean = false,
    onSwitchQueue: (String) -> Unit,
    onDeleteQueue: (String) -> Unit,
    onOpenNewQueueDialog: () -> Unit,
    onToggleQueueLock: () -> Unit,
    onPlayIndex: (Int) -> Unit,
    onMoveItem: (Int, Int) -> Unit,
    onRemoveTrack: (String) -> Unit,
    onToggleLink: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val queueListState = rememberLazyListState()
    val uiScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val linkedSet = remember(linkedPairs) { linkedPairs.associate { it.firstTrackId to it.secondTrackId } }

    var draggingIndex by remember { mutableIntStateOf(-1) }
    var dragAccumulatedPx by remember { mutableFloatStateOf(0f) }

    val textColor = if (isDarkGlassBackdrop) Color.White else MaterialTheme.colorScheme.onSurface
    val subTextColor = if (isDarkGlassBackdrop) Color.White.copy(alpha = 0.65f) else MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "${pb.activeQueueName} (${pb.queue.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = textColor,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Hold handle to drag or use arrows • Shuffle: ${pb.shuffleMode.label}",
                    style = MaterialTheme.typography.labelSmall,
                    color = subTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (pb.queueIndex in pb.queue.indices) {
                    IconButton(
                        onClick = { uiScope.launch { queueListState.animateScrollToItem(pb.queueIndex.coerceAtLeast(0)) } },
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Rounded.MyLocation, contentDescription = "Jump to current", tint = accentColor, modifier = Modifier.size(18.dp))
                    }
                }
                FilterChip(
                    selected = pb.queueLocked,
                    onClick = onToggleQueueLock,
                    leadingIcon = {
                        Icon(
                            if (pb.queueLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                    },
                    label = { Text(if (pb.queueLocked) "Locked" else "Lock", style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.testTag("chip_queue_lock")
                )
            }
        }

        // Multiple Named Queues Switcher (Main, Late Night IEM, Party Mix, + New Queue)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(savedQueues, key = { it.id }) { sq ->
                val isActiveQ = sq.id == pb.activeQueueId
                val isProtected = sq.id == DualSyncController.QUEUE_ID_MAIN
                FilterChip(
                    selected = isActiveQ,
                    onClick = { onSwitchQueue(sq.id) },
                    label = { Text(sq.name, style = MaterialTheme.typography.labelSmall) },
                    trailingIcon = if (!isProtected) {
                        {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Delete queue ${sq.name}",
                                modifier = Modifier
                                    .size(14.dp)
                                    .clickable { onDeleteQueue(sq.id) }
                            )
                        }
                    } else null,
                    modifier = Modifier.testTag("queue_chip_${sq.id}")
                )
            }
            item {
                AssistChip(
                    onClick = onOpenNewQueueDialog,
                    leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    label = { Text("New Queue", style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.testTag("btn_new_queue")
                )
            }
        }

        LazyColumn(
            state = queueListState,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) {
            itemsIndexed(pb.queue, key = { idx, t -> "${t.id}_$idx" }) { idx, item ->
                val active = idx == pb.queueIndex
                val nextItem = pb.queue.getOrNull(idx + 1)
                val isLinkedToNext = nextItem != null && linkedSet[item.id] == nextItem.id
                val isBeingDragged = draggingIndex == idx

                Surface(
                    color = when {
                        isBeingDragged -> accentColor.copy(alpha = 0.28f)
                        active -> accentColor.copy(alpha = 0.20f)
                        isDarkGlassBackdrop -> Color.White.copy(alpha = 0.08f)
                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    border = BorderStroke(
                        1.dp,
                        when {
                            isBeingDragged -> accentColor
                            isLinkedToNext -> CyanSpeaker.copy(alpha = 0.55f)
                            else -> StudioHairlineBorder
                        }
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            if (isBeingDragged) {
                                scaleX = 1.02f
                                scaleY = 1.02f
                            }
                        }
                        .clickable { onPlayIndex(idx) }
                        .testTag("queue_row_$idx")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Tactile Drag Handle (long-press & drag vertically to reorder)
                        Icon(
                            imageVector = Icons.Rounded.DragHandle,
                            contentDescription = "Drag to reorder",
                            tint = subTextColor,
                            modifier = Modifier
                                .size(28.dp)
                                .padding(4.dp)
                                .pointerInput(pb.queue.size, idx) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            draggingIndex = idx
                                            dragAccumulatedPx = 0f
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragAccumulatedPx += dragAmount.y
                                            val rowThreshold = 68f
                                            if (dragAccumulatedPx > rowThreshold && draggingIndex in 0 until pb.queue.lastIndex) {
                                                val target = draggingIndex + 1
                                                onMoveItem(draggingIndex, target)
                                                draggingIndex = target
                                                dragAccumulatedPx = 0f
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            } else if (dragAccumulatedPx < -rowThreshold && draggingIndex > 0) {
                                                val target = draggingIndex - 1
                                                onMoveItem(draggingIndex, target)
                                                draggingIndex = target
                                                dragAccumulatedPx = 0f
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                        },
                                        onDragEnd = {
                                            draggingIndex = -1
                                            dragAccumulatedPx = 0f
                                        },
                                        onDragCancel = {
                                            draggingIndex = -1
                                            dragAccumulatedPx = 0f
                                        }
                                    )
                                }
                        )

                        TrackArtworkImage(
                            artModel = item.customCoverUri ?: item.coverUrl,
                            track = item,
                            contentDescription = item.title,
                            thumbnailMode = true,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                item.title,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (active) accentColor else textColor
                            )
                            Text(
                                if (isLinkedToNext) "${item.artist} • Joined" else item.artist,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isLinkedToNext) CyanSpeaker else subTextColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Compact Up/Down + Link + Remove controls
                        if (idx > 0) {
                            IconButton(
                                onClick = { onMoveItem(idx, idx - 1) },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up", tint = subTextColor, modifier = Modifier.size(16.dp))
                            }
                        }
                        if (idx < pb.queue.lastIndex) {
                            IconButton(
                                onClick = { onMoveItem(idx, idx + 1) },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down", tint = subTextColor, modifier = Modifier.size(16.dp))
                            }
                        }
                        if (nextItem != null) {
                            IconButton(
                                onClick = { onToggleLink(item.id, nextItem.id) },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    imageVector = if (isLinkedToNext) Icons.Rounded.Link else Icons.Rounded.LinkOff,
                                    contentDescription = "Join with next",
                                    tint = if (isLinkedToNext) CyanSpeaker else subTextColor.copy(alpha = 0.55f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        if (!active) {
                            IconButton(
                                onClick = { onRemoveTrack(item.id) },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove", tint = subTextColor, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Per-Track Audio Memory Bottom Sheet:
 * Remembers Skip Intro, End Trim, Custom Speed/Pitch, and Per-Track EQ Preset in Room DB.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PerTrackAudioMemorySheet(
    track: TrackEntity,
    existingMemory: TrackAudioMemoryEntity?,
    currentPositionMs: Long,
    onSave: (TrackAudioMemoryEntity) -> Unit,
    onClear: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val durSec = (track.durationMs / 1000f).coerceAtLeast(10f)
    var skipIntroSec by remember(track.id, existingMemory) {
        mutableFloatStateOf(((existingMemory?.skipIntroMs ?: 0L) / 1000f).coerceIn(0f, durSec * 0.5f))
    }
    var endTrimSec by remember(track.id, existingMemory) {
        mutableFloatStateOf(
            if ((existingMemory?.endTrimMs ?: 0L) > 0L) {
                (existingMemory!!.endTrimMs / 1000f).coerceIn(10f, durSec)
            } else durSec
        )
    }
    var speed by remember(track.id, existingMemory) {
        mutableFloatStateOf(existingMemory?.customSpeed ?: 1.0f)
    }
    var pitch by remember(track.id, existingMemory) {
        mutableFloatStateOf(existingMemory?.customPitchSemitones ?: 0f)
    }
    var eqPresetId by remember(track.id, existingMemory) {
        mutableStateOf(existingMemory?.customEqPresetId)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Per-Track Audio Memory", style = MaterialTheme.typography.titleLarge)
                    Text(
                        track.title,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (existingMemory != null) {
                    TextButton(onClick = {
                        onClear(track.id)
                        onDismiss()
                    }) { Text("Reset") }
                }
            }

            // Skip Intro
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Skip Intro: ${formatDurationMs((skipIntroSec * 1000).toLong())}",
                    fontFamily = MonoFontFamily,
                    style = MaterialTheme.typography.labelLarge
                )
                FilledTonalButton(
                    onClick = {
                        skipIntroSec = (currentPositionMs / 1000f).coerceIn(0f, (durSec * 0.5f))
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) { Text("Use Current (${formatDurationMs(currentPositionMs)})", style = MaterialTheme.typography.labelSmall) }
            }
            Slider(
                value = skipIntroSec,
                onValueChange = { skipIntroSec = it },
                valueRange = 0f..(durSec * 0.5f).coerceAtLeast(1f)
            )

            // End Trim
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val isFull = endTrimSec >= durSec - 1f
                Text(
                    if (isFull) "End Trim: Full Track" else "End Trim at: ${formatDurationMs((endTrimSec * 1000).toLong())}",
                    fontFamily = MonoFontFamily,
                    style = MaterialTheme.typography.labelLarge
                )
                FilledTonalButton(
                    onClick = {
                        endTrimSec = (currentPositionMs / 1000f).coerceIn(10f, durSec)
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) { Text("Stamp End", style = MaterialTheme.typography.labelSmall) }
            }
            Slider(
                value = endTrimSec,
                onValueChange = { endTrimSec = it },
                valueRange = (skipIntroSec + 5f).coerceAtMost(durSec - 1f)..durSec
            )

            HorizontalDivider()

            // Speed & Pitch Memory
            Text(
                "Speed: ${String.format(Locale.US, "%.2fx", speed)}  •  Pitch: ${if (pitch >= 0f) "+" else ""}${String.format(Locale.US, "%.1f", pitch)} st",
                fontFamily = MonoFontFamily,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Slider(value = speed, onValueChange = { speed = it }, valueRange = 0.5f..2.0f, modifier = Modifier.weight(1f))
                Slider(value = pitch, onValueChange = { pitch = it }, valueRange = -6f..6f, modifier = Modifier.weight(1f))
            }

            // Per-Track EQ Preset
            Text("Per-Track EQ Preset", style = MaterialTheme.typography.titleSmall)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = eqPresetId == null,
                        onClick = { eqPresetId = null },
                        label = { Text("Global EQ") }
                    )
                }
                items(EqPreset.BUILT_IN, key = { it.id }) { preset ->
                    FilterChip(
                        selected = eqPresetId == preset.id,
                        onClick = { eqPresetId = preset.id },
                        label = { Text(preset.name) }
                    )
                }
            }

            Button(
                onClick = {
                    val trimMs = if (endTrimSec >= durSec - 1.5f) 0L else (endTrimSec * 1000L).toLong()
                    onSave(
                        TrackAudioMemoryEntity(
                            trackId = track.id,
                            skipIntroMs = (skipIntroSec * 1000L).toLong(),
                            endTrimMs = trimMs,
                            customSpeed = speed,
                            customPitchSemitones = pitch,
                            customEqPresetId = eqPresetId
                        )
                    )
                    onDismiss()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("btn_save_track_memory")
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Save Per-Track Audio Memory")
            }
        }
    }
}

/**
 * 1-Tap Tap-to-Sync Lyrics Editor:
 * Stamp `[mm:ss.xx]` timestamps line-by-line in real time while the track plays and save locally!
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TapToSyncLyricsSheet(
    track: TrackEntity,
    initialLyricsText: String,
    isPlaying: Boolean,
    positionProvider: () -> Long,
    onTogglePlay: () -> Unit,
    onRewind5s: () -> Unit,
    onSaveSyncedLrc: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val cleanedInitial = remember(initialLyricsText) {
        initialLyricsText
            .replace(Regex("\\[\\d{1,2}:\\d{2}(?:[.:]\\d{1,3})?]\\s*"), "")
            .trim()
    }
    var editingRawText by remember { mutableStateOf(cleanedInitial.isBlank()) }
    var rawText by remember { mutableStateOf(cleanedInitial) }

    val lines = remember(rawText) {
        rawText.lines().map { it.trim() }.filter { it.isNotBlank() }
    }
    val stampedTimesMs = remember(rawText) { mutableStateListOf<Long?>().apply { repeat(lines.size) { add(null) } } }
    var cursorIdx by remember(rawText) { mutableIntStateOf(0) }
    var livePosMs by remember { mutableLongStateOf(positionProvider()) }
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    val uiScope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        while (isActive) {
            livePosMs = positionProvider()
            delay(45L)
        }
    }

    fun formatLrcTag(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val mins = safe / 60_000L
        val secs = (safe % 60_000L) / 1000L
        val cs = (safe % 1000L) / 10L
        return String.format(Locale.US, "[%02d:%02d.%02d]", mins, secs, cs)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("1-Tap Tap-to-Sync Lyrics", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "${track.title} • Live: ${formatLrcTag(livePosMs)}",
                        fontFamily = MonoFontFamily,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                TextButton(onClick = { editingRawText = !editingRawText }) {
                    Text(if (editingRawText) "Start Syncing" else "Edit Text")
                }
            }

            if (editingRawText) {
                OutlinedTextField(
                    value = rawText,
                    onValueChange = { rawText = it },
                    label = { Text("Paste or type plain lyrics (one line per lyric)") },
                    minLines = 6,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth().testTag("input_tap_sync_raw")
                )
                Button(
                    enabled = rawText.isNotBlank(),
                    onClick = { editingRawText = false },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Load ${rawText.lines().count { it.isNotBlank() }} Lines for Tap-to-Sync")
                }
            } else {
                // Live transport bar for easy syncing
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(onClick = onTogglePlay) {
                        Icon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (isPlaying) "Pause" else "Play")
                    }
                    OutlinedButton(onClick = onRewind5s) {
                        Icon(Icons.Rounded.Replay5, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("-5s")
                    }
                    OutlinedButton(
                        enabled = cursorIdx > 0,
                        onClick = {
                            val prev = (cursorIdx - 1).coerceAtLeast(0)
                            if (prev in stampedTimesMs.indices) stampedTimesMs[prev] = null
                            cursorIdx = prev
                        }
                    ) {
                        Icon(Icons.Rounded.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Undo")
                    }
                }

                // Giant tactile stamp button
                val currentLineText = lines.getOrNull(cursorIdx) ?: "All lines stamped — tap Save below!"
                Button(
                    enabled = cursorIdx in lines.indices,
                    onClick = {
                        if (cursorIdx in stampedTimesMs.indices) {
                            stampedTimesMs[cursorIdx] = positionProvider()
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            cursorIdx++
                            uiScope.launch {
                                runCatching { listState.animateScrollToItem((cursorIdx - 1).coerceAtLeast(0)) }
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .testTag("btn_stamp_lyric_line")
                ) {
                    Icon(Icons.Rounded.TouchApp, contentDescription = null, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = if (cursorIdx in lines.indices) "STAMP: ${currentLineText.take(36)}" else "All Lines Stamped!",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Bold
                    )
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier.height(220.dp).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    itemsIndexed(lines) { idx, line ->
                        val ts = stampedTimesMs.getOrNull(idx)
                        val isNext = idx == cursorIdx
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = when {
                                isNext -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                ts != null -> EmeraldOk.copy(alpha = 0.14f)
                                else -> MaterialTheme.colorScheme.surfaceContainer
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { cursorIdx = idx }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = ts?.let { formatLrcTag(it) } ?: "[--:--.--]",
                                    fontFamily = MonoFontFamily,
                                    fontSize = 11.sp,
                                    color = if (ts != null) EmeraldOk else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = line,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isNext) FontWeight.Bold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                val stampedCount = stampedTimesMs.count { it != null }
                Button(
                    enabled = stampedCount > 0,
                    onClick = {
                        val lrc = buildString {
                            lines.forEachIndexed { idx, line ->
                                val ts = stampedTimesMs.getOrNull(idx)
                                if (ts != null) {
                                    appendLine("${formatLrcTag(ts)} $line")
                                }
                            }
                        }
                        onSaveSyncedLrc(lrc)
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("btn_save_tap_sync_lrc")
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Save Synced .lrc ($stampedCount/${lines.size} lines)")
                }
            }
        }
    }
}
