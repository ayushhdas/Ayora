package com.example.ui.components

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.audio.AudioTelemetryBus
import com.example.data.prefs.AppThemeMode
import com.example.data.prefs.UserPreferencesRepository
import com.example.data.prefs.UserPrefs
import com.example.ui.theme.AyoraCyan
import com.example.ui.theme.AyoraMagenta
import com.example.ui.theme.AyoraViolet
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.MonoFontFamily
import kotlinx.coroutines.isActive

/**
 * Signature Ayora logo + glowing cyan-to-magenta lowercase `ayora` wordmark used on the
 * Splash Screen, Home top header, and About/Settings header.
 */
@Composable
fun AyoraWordmark(
    modifier: Modifier = Modifier,
    iconSize: Dp = 36.dp,
    fontSize: TextUnit = 26.sp,
    showSubtitle: Boolean = false
) {
    val gradientBrush = remember {
        Brush.horizontalGradient(listOf(AyoraCyan, AyoraViolet, AyoraMagenta))
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
    ) {
        Surface(
            shape = RoundedCornerShape(iconSize * 0.28f),
            color = Color(0xFF0B0E13),
            border = BorderStroke(1.dp, AyoraCyan.copy(alpha = 0.35f)),
            modifier = Modifier.size(iconSize)
        ) {
            Image(
                painter = painterResource(id = R.drawable.ayora_launcher_icon),
                contentDescription = "Ayora logo",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(Modifier.width(10.dp))
        Column {
            Text(
                text = "ayora",
                style = TextStyle(
                    brush = gradientBrush,
                    fontFamily = DisplayFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = fontSize,
                    letterSpacing = (-0.8).sp
                )
            )
            if (showSubtitle) {
                Text(
                    text = "FLAGSHIP LOCAL HI-RES PLAYER",
                    fontFamily = MonoFontFamily,
                    fontSize = 10.sp,
                    letterSpacing = 1.4.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Optional subtle audio-reactive screen-edge glow pulsing with live bass RMS from AudioTelemetryBus.
 * Non-interactive overlay drawn smoothly at up to 144 Hz only while audio is actively playing.
 */
@Composable
fun AudioReactiveEdgeGlow(
    telemetry: AudioTelemetryBus,
    accentColor: Color,
    isPlaying: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    if (!enabled) return
    var smoothBass by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isPlaying, enabled) {
        if (!isPlaying) {
            smoothBass = 0f
            return@LaunchedEffect
        }
        while (isActive) {
            withFrameNanos {
                val bass = (telemetry.beatPulse * 0.7f + telemetry.rmsLevel * 1.4f).coerceIn(0f, 1f)
                smoothBass = smoothBass * 0.82f + bass * 0.18f
            }
        }
    }

    if (smoothBass > 0.015f) {
        Canvas(modifier = modifier.fillMaxSize()) {
            val strokePx = (3.dp.toPx() + smoothBass * 10.dp.toPx())
            val alpha = (0.10f + smoothBass * 0.34f).coerceIn(0f, 0.48f)
            drawRect(
                brush = Brush.sweepGradient(
                    listOf(
                        accentColor.copy(alpha = alpha),
                        AyoraMagenta.copy(alpha = alpha * 0.85f),
                        AyoraViolet.copy(alpha = alpha * 0.75f),
                        accentColor.copy(alpha = alpha)
                    )
                ),
                style = Stroke(width = strokePx)
            )
        }
    }
}

/**
 * Reusable Custom Accent Color Picker (curated swatches + custom Hue Slider) used inside both
 * the Quick Theme Sheet and Settings -> Appearance.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccentColorPickerSection(
    currentAccentHex: Long,
    onSelectAccentHex: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentColor = Color(currentAccentHex.toInt())
    val initialHue = remember(currentAccentHex) {
        val hsv = FloatArray(3)
        AndroidColor.colorToHSV(currentAccentHex.toInt(), hsv)
        hsv[0]
    }
    var hue by remember(currentAccentHex) { mutableFloatStateOf(initialHue) }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.Palette, contentDescription = null, tint = currentColor, modifier = Modifier.size(18.dp))
                Text("Accent Color", style = MaterialTheme.typography.titleSmall)
            }
            Text(
                text = String.format("#%06X", (currentAccentHex and 0xFFFFFFL)),
                fontFamily = MonoFontFamily,
                style = MaterialTheme.typography.labelSmall,
                color = currentColor
            )
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            UserPreferencesRepository.CURATED_ACCENTS.forEach { (label, hex) ->
                val swatch = Color(hex.toInt())
                val selected = (hex and 0xFFFFFFL) == (currentAccentHex and 0xFFFFFFL)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(swatch)
                        .border(
                            width = if (selected) 2.5.dp else 1.dp,
                            color = if (selected) Color.White else Color.White.copy(alpha = 0.25f),
                            shape = CircleShape
                        )
                        .clickable { onSelectAccentHex(hex) }
                        .testTag("swatch_${label.lowercase().replace(" ", "_")}")
                ) {
                    if (selected) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = "Selected $label",
                            tint = Color(0xFF061019),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }

        // Custom Hue Slider with rainbow gradient preview bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            Color(0xFFFF3B30),
                            Color(0xFFFFCC00),
                            Color(0xFF34C759),
                            Color(0xFF38BDF8),
                            Color(0xFF6366F1),
                            Color(0xFFEC4899),
                            Color(0xFFFF3B30)
                        )
                    )
                )
        )
        Slider(
            value = hue,
            onValueChange = { nextHue ->
                hue = nextHue
                val argb = AndroidColor.HSVToColor(floatArrayOf(nextHue.coerceIn(0f, 360f), 0.78f, 0.96f))
                onSelectAccentHex(argb.toLong() and 0xFFFFFFFFL)
            },
            valueRange = 0f..360f,
            colors = SliderDefaults.colors(
                thumbColor = currentColor,
                activeTrackColor = currentColor
            ),
            modifier = Modifier.testTag("slider_custom_accent_hue")
        )
    }
}

/**
 * 1-Tap Quick Theme & Accent Bottom Sheet accessible directly from the NavigationRail / Home header.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickThemeAndAccentSheet(
    prefs: UserPrefs,
    onSelectTheme: (AppThemeMode) -> Unit,
    onSelectAccentHex: (Long) -> Unit,
    onToggleEdgeGlow: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Ayora Look & Theme", style = MaterialTheme.typography.titleLarge)
                Text(
                    prefs.themeMode.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            // 4 Theme Preset Cards in a 2x2 grid
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val modes = AppThemeMode.entries
                modes.chunked(2).forEach { rowModes ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowModes.forEach { mode ->
                            val selected = prefs.themeMode == mode
                            val previewBg = when (mode) {
                                AppThemeMode.FROSTED_GLASS -> Color(0xFF141A29)
                                AppThemeMode.AMOLED -> Color(0xFF000000)
                                AppThemeMode.STUDIO_LIGHT -> Color(0xFFF3F6FA)
                                AppThemeMode.WARM_VINYL -> Color(0xFF1C140F)
                            }
                            val previewText = if (mode == AppThemeMode.STUDIO_LIGHT) Color(0xFF0F172A) else Color.White
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = previewBg,
                                border = BorderStroke(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onSelectTheme(mode) }
                                    .testTag("quick_theme_${mode.name.lowercase()}")
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            mode.label,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = previewText,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        if (selected) {
                                            Icon(
                                                Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        mode.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = previewText.copy(alpha = 0.72f),
                                        maxLines = 2
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider()

            AccentColorPickerSection(
                currentAccentHex = prefs.customAccentHex,
                onSelectAccentHex = onSelectAccentHex
            )

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Audio-Reactive Screen-Edge Glow", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Subtle bass-RMS halo along tablet edges during playback",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = prefs.edgeGlowEnabled,
                    onCheckedChange = onToggleEdgeGlow,
                    modifier = Modifier.testTag("switch_quick_edge_glow")
                )
            }
        }
    }
}
