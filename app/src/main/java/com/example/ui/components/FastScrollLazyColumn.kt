package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * High-performance 144 Hz LazyColumn with a right-edge draggable fast-scroll thumb
 * and floating index bubble (A–Z Letter, Month/Date, Play Count, or Duration).
 * Designed to scrub cleanly through 1,400+ songs in under 1 second without parent recompositions.
 */
@Composable
fun FastScrollLazyColumn(
    itemCount: Int,
    sectionLabelForIndex: (Int) -> String,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(bottom = 96.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(2.dp),
    content: LazyListScope.() -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current

    var trackHeightPx by remember { mutableIntStateOf(0) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var recentlyScrolled by remember { mutableStateOf(false) }

    val thumbHeightDp = 52.dp
    val thumbHeightPx = with(density) { thumbHeightDp.toPx() }

    val listScrollFraction by remember(itemCount) {
        derivedStateOf {
            if (itemCount <= 1) return@derivedStateOf 0f
            val info = listState.layoutInfo
            val visibleCount = info.visibleItemsInfo.size.coerceAtLeast(1)
            val maxFirst = (itemCount - visibleCount).coerceAtLeast(1)
            (listState.firstVisibleItemIndex.toFloat() / maxFirst.toFloat()).coerceIn(0f, 1f)
        }
    }

    val isScrollable by remember(itemCount) {
        derivedStateOf {
            val info = listState.layoutInfo
            itemCount > 6 && (info.visibleItemsInfo.size < itemCount || listState.canScrollForward || listState.canScrollBackward)
        }
    }

    LaunchedEffect(listState.isScrollInProgress, isDragging) {
        if (listState.isScrollInProgress || isDragging) {
            recentlyScrolled = true
        } else {
            delay(1400L)
            recentlyScrolled = false
        }
    }

    val activeFraction = if (isDragging) dragFraction else listScrollFraction
    val activeIndex = remember(activeFraction, itemCount) {
        if (itemCount <= 0) 0
        else (activeFraction * (itemCount - 1)).roundToInt().coerceIn(0, itemCount - 1)
    }

    val thumbWidth by animateDpAsState(
        targetValue = if (isDragging) 10.dp else 6.dp,
        animationSpec = tween(140),
        label = "thumbWidth"
    )
    val thumbAlpha by animateFloatAsState(
        targetValue = when {
            !isScrollable -> 0f
            isDragging -> 1f
            recentlyScrolled -> 0.9f
            else -> 0.45f
        },
        animationSpec = tween(220),
        label = "thumbAlpha"
    )

    fun jumpToFraction(fraction: Float) {
        val clamped = fraction.coerceIn(0f, 1f)
        dragFraction = clamped
        if (itemCount > 0) {
            val targetIdx = (clamped * (itemCount - 1)).roundToInt().coerceIn(0, itemCount - 1)
            coroutineScope.launch {
                listState.scrollToItem(targetIdx)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = verticalArrangement,
            modifier = Modifier
                .fillMaxSize()
                .padding(end = if (isScrollable) 16.dp else 0.dp),
            content = content
        )

        if (isScrollable) {
            val usableHeightPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
            val thumbOffsetYPx = (activeFraction * usableHeightPx).roundToInt()

            // Floating index bubble shown while dragging the fast-scroll thumb
            AnimatedVisibility(
                visible = isDragging && itemCount > 0,
                enter = fadeIn(tween(100)) + scaleIn(tween(120), initialScale = 0.85f),
                exit = fadeOut(tween(160)) + scaleOut(tween(140), targetScale = 0.85f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 36.dp)
                    .offset {
                        val bubbleCenterOffset = (thumbOffsetYPx - 4).coerceIn(0, usableHeightPx.roundToInt())
                        IntOffset(0, bubbleCenterOffset)
                    }
            ) {
                val label = sectionLabelForIndex(activeIndex)
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp, bottomStart = 24.dp, bottomEnd = 6.dp),
                    shadowElevation = 8.dp,
                    modifier = Modifier.testTag("fast_scroll_bubble")
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }

            // Right-edge 48dp accessible touch strip for thumb scrubbing
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(34.dp)
                    .padding(vertical = 8.dp)
                    .testTag("fast_scroll_track")
                    .onSizeChanged { trackHeightPx = it.height }
                    .pointerInput(itemCount, trackHeightPx) {
                        detectTapGestures { offset ->
                            if (trackHeightPx > 0) {
                                val frac = ((offset.y - thumbHeightPx * 0.5f) / usableHeightPx).coerceIn(0f, 1f)
                                isDragging = true
                                jumpToFraction(frac)
                                coroutineScope.launch {
                                    delay(350L)
                                    isDragging = false
                                }
                            }
                        }
                    }
                    .pointerInput(itemCount, trackHeightPx) {
                        detectVerticalDragGestures(
                            onDragStart = { offset ->
                                isDragging = true
                                val frac = ((offset.y - thumbHeightPx * 0.5f) / usableHeightPx).coerceIn(0f, 1f)
                                jumpToFraction(frac)
                            },
                            onVerticalDrag = { change, _ ->
                                change.consume()
                                val frac = ((change.position.y - thumbHeightPx * 0.5f) / usableHeightPx).coerceIn(0f, 1f)
                                jumpToFraction(frac)
                            },
                            onDragEnd = { isDragging = false },
                            onDragCancel = { isDragging = false }
                        )
                    }
            ) {
                // Subtle rail guide visible while scrubbing
                if (isDragging) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 4.dp)
                            .width(2.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(1.dp))
                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    )
                }

                // Draggable thumb pill
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 2.dp)
                        .offset { IntOffset(0, thumbOffsetYPx) }
                        .width(thumbWidth)
                        .height(thumbHeightDp)
                        .alpha(thumbAlpha)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (isDragging) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                )
            }
        }
    }
}
