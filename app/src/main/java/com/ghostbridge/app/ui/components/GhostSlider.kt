package com.ghostbridge.app.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import com.ghostbridge.app.ui.theme.GhostColors

/**
 * Sleek rounded pill slider replacing Material 3's tall vertical-bar thumb.
 * Supports smooth tap-to-jump and continuous horizontal scrubbing.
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
        val pad = 12f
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
            val hPad = 12f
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
                        color = active.copy(alpha = 0.24f),
                        radius = (thumbRadius + 5.dp).toPx(),
                        center = Offset(thumbX, cy)
                    )
                }
                drawCircle(
                    color = Color.White,
                    radius = thumbRadius.toPx(),
                    center = Offset(thumbX, cy)
                )
                drawCircle(
                    color = active,
                    radius = (thumbRadius - 2.dp).toPx(),
                    center = Offset(thumbX, cy)
                )
            }
        }
    }
}
