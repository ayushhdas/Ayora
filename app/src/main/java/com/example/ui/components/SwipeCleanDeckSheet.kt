package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.data.db.TrackEntity
import com.example.ui.theme.AmberSoundbar
import com.example.ui.theme.CoralAccent
import com.example.ui.theme.CyanSpeaker
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.StudioHairlineBorder
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Swipe-to-Clean 20-Second Chorus Deck:
 * Plays a 20-second chorus preview starting at 35% of each local track.
 * Swipe Right = Keep, Swipe Left = Queue for permanent MediaStore device deletion in a single batch.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwipeCleanDeckSheet(
    tracks: List<TrackEntity>,
    onPreviewChorus: (TrackEntity, Long) -> Unit,
    onStopPreview: () -> Unit,
    onKeepFavorite: (TrackEntity) -> Unit,
    onCommitBatchDelete: (List<TrackEntity>) -> Unit,
    onDismiss: () -> Unit
) {
    val candidates = remember(tracks) {
        tracks.filter { !it.isBuiltIn && !it.isOnline }
            .sortedBy { it.playCount }
            .take(60)
    }
    var currentIndex by remember { mutableIntStateOf(0) }
    var dragOffsetX by remember { mutableFloatStateOf(0f) }
    val queuedForDelete = remember { mutableStateListOf<TrackEntity>() }

    val currentTrack = candidates.getOrNull(currentIndex)
    val animatedX by animateFloatAsState(targetValue = dragOffsetX, label = "swipe_deck_x")

    // Play a 20-second chorus snippet starting at 35% of the track
    LaunchedEffect(currentTrack?.id) {
        val tr = currentTrack ?: return@LaunchedEffect
        val chorusStartMs = (tr.durationMs * 0.35f).toLong().coerceAtLeast(0L)
        onPreviewChorus(tr, chorusStartMs)
        delay(20_000L)
        onStopPreview()
    }

    fun advance(markForDelete: Boolean, favorite: Boolean = false) {
        val tr = currentTrack ?: return
        if (markForDelete) {
            if (queuedForDelete.none { it.id == tr.id }) queuedForDelete.add(tr)
        } else if (favorite) {
            onKeepFavorite(tr)
        }
        dragOffsetX = 0f
        currentIndex++
    }

    ModalBottomSheet(
        onDismissRequest = {
            onStopPreview()
            onDismiss()
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Swipe-to-Clean Chorus Deck", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "20s chorus preview • Swipe Right to Keep • Swipe Left to Queue Delete",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    color = CoralAccent.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        "${queuedForDelete.size} queued",
                        style = MaterialTheme.typography.labelMedium,
                        color = CoralAccent,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            if (currentTrack != null) {
                val swipeColor = when {
                    animatedX > 45f -> EmeraldOk
                    animatedX < -45f -> CoralAccent
                    else -> StudioHairlineBorder
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    border = BorderStroke(1.5.dp, swipeColor),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .offset { IntOffset(animatedX.roundToInt(), 0) }
                        .graphicsLayer { rotationZ = (animatedX / 40f).coerceIn(-12f, 12f) }
                        .pointerInput(currentTrack.id) {
                            detectHorizontalDragGestures(
                                onDragEnd = {
                                    when {
                                        dragOffsetX < -150f -> advance(markForDelete = true)
                                        dragOffsetX > 150f -> advance(markForDelete = false)
                                        else -> dragOffsetX = 0f
                                    }
                                },
                                onDragCancel = { dragOffsetX = 0f },
                                onHorizontalDrag = { _, dragAmount ->
                                    dragOffsetX += dragAmount
                                }
                            )
                        }
                        .testTag("swipe_clean_card")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TrackArtworkImage(
                            artModel = currentTrack.customCoverUri ?: currentTrack.coverUrl,
                            contentDescription = currentTrack.title,
                            thumbnailMode = false,
                            cacheKey = currentTrack.id,
                            track = currentTrack,
                            modifier = Modifier
                                .size(196.dp)
                                .clip(RoundedCornerShape(18.dp))
                        )
                        Text(
                            text = currentTrack.title,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${currentTrack.artist} • ${currentTrack.formatBadge} • ${formatDurationMs(currentTrack.durationMs)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val chorusStartMs = (currentTrack.durationMs * 0.35f).toLong().coerceAtLeast(0L)
                                    onPreviewChorus(currentTrack, chorusStartMs)
                                }
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Replay Chorus")
                            }
                            Text(
                                "${currentIndex + 1} / ${candidates.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = CyanSpeaker,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        colors = ButtonDefaults.buttonColors(containerColor = CoralAccent),
                        onClick = { advance(markForDelete = true) },
                        modifier = Modifier.weight(1f).testTag("btn_swipe_toss")
                    ) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Toss")
                    }
                    FilledTonalButton(
                        onClick = { advance(markForDelete = false, favorite = true) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Favorite, contentDescription = null, tint = AmberSoundbar, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Love")
                    }
                    Button(
                        onClick = { advance(markForDelete = false) },
                        modifier = Modifier.weight(1f).testTag("btn_swipe_keep")
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Keep")
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        if (candidates.isEmpty()) "No local songs available to review."
                        else "You reviewed all ${candidates.size} songs in this deck!",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }

            if (queuedForDelete.isNotEmpty()) {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = CoralAccent),
                    onClick = {
                        onStopPreview()
                        onCommitBatchDelete(queuedForDelete.toList())
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("btn_swipe_commit_delete")
                ) {
                    Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Delete ${queuedForDelete.size} Queued Song(s) from Device")
                }
            }

            Spacer(Modifier.height(18.dp))
        }
    }
}
