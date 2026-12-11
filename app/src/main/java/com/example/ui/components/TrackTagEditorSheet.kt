package com.example.ui.components

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.db.TrackEntity
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.StudioHairlineBorder
import com.example.ui.viewmodel.DualSyncViewModel

/**
 * In-App Audio Tag & Cover Art Editor (Android 14-16 Scoped Storage Safe).
 * - Edits Title, Artist, Album, Year, Producer, Lyrics, and Cover Art.
 * - Pick cover from Device Gallery via zero-permission PickVisualMedia OR search iTunes/Deezer 1000x1000 art.
 * - Triggers MediaStore.createWriteRequest() before writing tags to local device files, then syncs Room DB & Coil.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackTagEditorSheet(
    track: TrackEntity,
    viewModel: DualSyncViewModel,
    onDismiss: () -> Unit
) {
    val coverResults by viewModel.tagEditorCoverResults.collectAsStateWithLifecycle()
    val coverSearching by viewModel.tagEditorCoverSearching.collectAsStateWithLifecycle()

    var editTitle by remember(track.id) { mutableStateOf(track.title) }
    var editArtist by remember(track.id) { mutableStateOf(track.artist) }
    var editAlbum by remember(track.id) { mutableStateOf(track.album) }
    var editYear by remember(track.id) { mutableStateOf(if (track.year > 0) track.year.toString() else "") }
    var editProducer by remember(track.id) { mutableStateOf(track.producerCredits ?: "") }
    var editLyrics by remember(track.id) { mutableStateOf("") }
    var customCover by remember(track.id) { mutableStateOf(track.customCoverUri ?: track.coverUrl) }
    var coverQuery by remember(track.id) {
        mutableStateOf("${track.title} ${track.artist}".trim())
    }

    DisposableEffect(Unit) {
        onDispose { viewModel.clearTagEditorCoverResults() }
    }

    fun commitTagSave() {
        viewModel.updateTrackInfo(
            track = track,
            title = editTitle,
            artist = editArtist,
            album = editAlbum,
            year = editYear.toIntOrNull() ?: track.year,
            customCoverUri = customCover,
            producerCredits = editProducer.ifBlank { null },
            lyricsText = editLyrics.ifBlank { null }
        )
        onDismiss()
    }

    // Android 14-16 Scoped Storage MediaStore.createWriteRequest() launcher
    val writePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            commitTagSave()
        } else {
            // Still persist to Ayora's Room index even if user declined file write permission
            viewModel.showMessage("File write declined — saving metadata inside Ayora library")
            commitTagSave()
        }
    }

    // Zero-permission Android Photo Picker
    val galleryCoverPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) customCover = uri.toString()
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Edit Tags & Cover Art",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        "Scoped Storage safe • Writes to ID3/FLAC/MP4 & syncs Ayora library",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close tag editor")
                }
            }

            // Cover Art Preview + Gallery Picker
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, StudioHairlineBorder),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        TrackArtworkImage(
                            artModel = customCover,
                            contentDescription = editTitle,
                            thumbnailMode = false,
                            cacheKey = "${track.id}_${customCover.orEmpty()}",
                            track = track,
                            modifier = Modifier
                                .size(82.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .border(1.dp, StudioHairlineBorder, RoundedCornerShape(14.dp))
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    galleryCoverPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("btn_tag_pick_gallery_cover")
                            ) {
                                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Choose from Gallery")
                            }
                            if (!customCover.isNullOrBlank()) {
                                OutlinedButton(
                                    onClick = { customCover = null },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Use File Embedded Cover")
                                }
                            }
                        }
                    }

                    // Search Online 1000x1000 Cover (iTunes / Deezer)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = coverQuery,
                            onValueChange = { coverQuery = it },
                            label = { Text("Search iTunes / Deezer 1000×1000 Cover") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = { viewModel.searchCoversForTagEditor(coverQuery) }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("input_tag_cover_search")
                        )
                        FilledTonalButton(
                            enabled = coverQuery.isNotBlank() && !coverSearching,
                            onClick = { viewModel.searchCoversForTagEditor(coverQuery) },
                            modifier = Modifier.testTag("btn_tag_cover_search")
                        ) {
                            if (coverSearching) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.ImageSearch, contentDescription = "Search covers", modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    if (coverResults.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(coverResults, key = { it }) { url ->
                                val isSelected = customCover == url
                                Box(
                                    modifier = Modifier
                                        .size(78.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .border(
                                            width = if (isSelected) 2.5.dp else 1.dp,
                                            color = if (isSelected) EmeraldOk else StudioHairlineBorder,
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                        .clickable { customCover = url }
                                        .testTag("cover_candidate_${url.hashCode()}")
                                ) {
                                    TrackArtworkImage(
                                        artModel = url,
                                        contentDescription = "Cover candidate",
                                        thumbnailMode = true,
                                        modifier = Modifier.matchParentSize()
                                    )
                                    if (isSelected) {
                                        Icon(
                                            Icons.Rounded.CheckCircle,
                                            contentDescription = "Selected cover",
                                            tint = EmeraldOk,
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(4.dp)
                                                .size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Metadata Fields
            OutlinedTextField(
                value = editTitle,
                onValueChange = { editTitle = it },
                label = { Text("Title") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("input_tag_title")
            )
            OutlinedTextField(
                value = editArtist,
                onValueChange = { editArtist = it },
                label = { Text("Artist") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("input_tag_artist")
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = editAlbum,
                    onValueChange = { editAlbum = it },
                    label = { Text("Album") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("input_tag_album")
                )
                OutlinedTextField(
                    value = editYear,
                    onValueChange = { editYear = it.filter { ch -> ch.isDigit() }.take(4) },
                    label = { Text("Year") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .width(104.dp)
                        .testTag("input_tag_year")
                )
            }
            OutlinedTextField(
                value = editProducer,
                onValueChange = { editProducer = it },
                label = { Text("Producer / Composer (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = editLyrics,
                onValueChange = { editLyrics = it },
                label = { Text("Embed Lyrics / LRC (optional)") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        val writeRequest = viewModel.buildMediaStoreWriteRequest(track)
                        if (writeRequest != null) {
                            writePermissionLauncher.launch(writeRequest)
                        } else {
                            commitTagSave()
                        }
                    },
                    modifier = Modifier
                        .weight(1.4f)
                        .testTag("btn_save_tags_and_cover")
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save Tags & Cover")
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}
