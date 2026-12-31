package com.ghostbridge.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ghostbridge.app.ui.theme.GhostColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Material 3 Expressive thick capsule slider (matches Pixel Companion / Android 16 style).
 * Displays leading icon + label inside the filled track and a live percentage pill on the right.
 */
@Composable
fun ExpressivePillSlider(
    label: String,
    icon: ImageVector,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueLabel: String,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null
) {
    val haptics = LocalHapticFeedback.current
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)

    var widthPx by remember { mutableStateOf(1f) }
    var lastHapticStep by remember { mutableStateOf(value.roundToInt()) }

    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestOnFinished by rememberUpdatedState(onValueChangeFinished)
    val latestRange by rememberUpdatedState(valueRange)

    fun xToValue(x: Float): Float {
        val frac = (x / widthPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
        val r = latestRange
        return r.start + frac * (r.endInclusive - r.start)
    }

    val fillColor = if (enabled) GhostColors.Primary else GhostColors.Primary.copy(alpha = 0.4f)
    val trackColor = GhostColors.SurfaceVariant
    val onFill = GhostColors.OnPrimary

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(RoundedCornerShape(50))
            .background(trackColor)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset ->
                    val next = xToValue(offset.x)
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    lastHapticStep = next.roundToInt()
                    latestOnChange(next)
                    latestOnFinished?.invoke()
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val next = xToValue(offset.x)
                        lastHapticStep = next.roundToInt()
                        latestOnChange(next)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val next = xToValue(change.position.x)
                        val step = next.roundToInt()
                        if (step != lastHapticStep) {
                            lastHapticStep = step
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        latestOnChange(next)
                    },
                    onDragEnd = { latestOnFinished?.invoke() },
                    onDragCancel = { latestOnFinished?.invoke() }
                )
            }
    ) {
        // Filled capsule proportional track (minimum pill width keeps icon comfortably inside!)
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0.14f, 1f))
                .clip(RoundedCornerShape(50))
                .background(fillColor)
        )

        // Overlay icon + label + right readout pill
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .padding(start = 16.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = onFill,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (fraction >= 0.42f) onFill else GhostColors.TextPrimary,
                modifier = Modifier.weight(1f)
            )
            Surface(
                shape = RoundedCornerShape(50),
                color = if (fraction >= 0.88f) onFill.copy(alpha = 0.2f) else GhostColors.Surface
            ) {
                Text(
                    text = valueLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (fraction >= 0.88f) onFill else GhostColors.TextPrimary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

/**
 * Sleek rounded pill slider for seekbars, compression controls, and thresholds.
 */
@Composable
fun GhostSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    enabled: Boolean = true,
    activeColor: Color = GhostColors.Primary,
    trackColor: Color = GhostColors.SurfaceElevated,
    onValueChangeFinished: (() -> Unit)? = null
) {
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)

    var widthPx by remember { mutableStateOf(1f) }
    var dragging by remember { mutableStateOf(false) }

    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestOnFinished by rememberUpdatedState(onValueChangeFinished)
    val latestRange by rememberUpdatedState(valueRange)

    val thumbRadius by animateDpAsState(targetValue = if (dragging) 9.dp else 7.dp, label = "thumb")

    fun xToValue(x: Float): Float {
        val pad = 14f
        val usable = (widthPx - pad * 2f).coerceAtLeast(1f)
        val frac = ((x - pad) / usable).coerceIn(0f, 1f)
        val r = latestRange
        return r.start + frac * (r.endInclusive - r.start)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(30.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset ->
                    latestOnChange(xToValue(offset.x))
                    latestOnFinished?.invoke()
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        latestOnChange(xToValue(offset.x))
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        latestOnChange(xToValue(change.position.x))
                    },
                    onDragEnd = {
                        dragging = false
                        latestOnFinished?.invoke()
                    },
                    onDragCancel = {
                        dragging = false
                        latestOnFinished?.invoke()
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(28.dp)) {
            val hPad = 14f
            val usableW = (size.width - hPad * 2f).coerceAtLeast(1f)
            val trackH = 5.dp.toPx()
            val cy = size.height / 2f
            val corner = CornerRadius(trackH / 2f, trackH / 2f)

            val inactive = if (enabled) trackColor else trackColor.copy(alpha = 0.45f)
            val active = if (enabled) activeColor else activeColor.copy(alpha = 0.35f)

            drawRoundRect(
                color = inactive,
                topLeft = Offset(hPad, cy - trackH / 2f),
                size = Size(usableW, trackH),
                cornerRadius = corner
            )

            val fillW = (usableW * fraction).coerceAtLeast(0f)
            if (fillW > 0f) {
                drawRoundRect(
                    color = active,
                    topLeft = Offset(hPad, cy - trackH / 2f),
                    size = Size(fillW, trackH),
                    cornerRadius = corner
                )
            }

            if (enabled) {
                val thumbX = hPad + fillW
                if (dragging) {
                    drawCircle(
                        color = active.copy(alpha = 0.22f),
                        radius = (thumbRadius + 5.dp).toPx(),
                        center = Offset(thumbX, cy)
                    )
                }
                drawCircle(
                    color = active,
                    radius = thumbRadius.toPx(),
                    center = Offset(thumbX, cy)
                )
            }
        }
    }
}

/**
 * Subtle breathing live indicator dot for active Bluetooth / Call Bridge / Playback status.
 */
@Composable
fun LivePulseDot(
    color: Color,
    size: Dp = 8.dp,
    pulsing: Boolean = true
) {
    val transition = rememberInfiniteTransition(label = "pulse")
    val alpha by if (pulsing) {
        transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.4f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1000, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulseAlpha"
        )
    } else {
        remember { mutableStateOf(1f) }
    }
    Box(
        modifier = Modifier
            .size(size)
            .alpha(alpha)
            .clip(CircleShape)
            .background(color)
    )
}

/**
 * Compact geometric GhostBridge hub mark matching the Material 3 Expressive mockups.
 */
@Composable
fun GhostBrandLogo(
    color: Color = GhostColors.Primary,
    size: Dp = 24.dp
) {
    Canvas(modifier = Modifier.size(size)) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val outerR = this.size.minDimension * 0.36f
        val nodeR = this.size.minDimension * 0.11f
        val strokeW = this.size.minDimension * 0.09f

        for (i in 0 until 5) {
            val angle = (-90.0 + i * 72.0) * PI / 180.0
            val nx = cx + (outerR * cos(angle)).toFloat()
            val ny = cy + (outerR * sin(angle)).toFloat()
            drawLine(
                color = color,
                start = Offset(cx, cy),
                end = Offset(nx, ny),
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
            drawCircle(
                color = color,
                radius = nodeR,
                center = Offset(nx, ny)
            )
        }
        drawCircle(
            color = color,
            radius = this.size.minDimension * 0.16f,
            center = Offset(cx, cy)
        )
    }
}
