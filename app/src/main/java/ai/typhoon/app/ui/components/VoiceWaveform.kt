package ai.typhoon.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlin.math.PI

/**
 * Scrolling voice waveform.
 *
 * A ring buffer of amplitudes is pushed on every [level] change, and mirrored
 * around a centre line so it reads like a sound wave rather than a bar chart.
 * When idle it falls back to a slow sine shimmer so the screen never looks dead.
 */
@Composable
fun VoiceWaveform(
    modifier: Modifier = Modifier,
    level: Float = 0f,
    active: Boolean = true,
    barCount: Int = 44,
    height: Dp = 72.dp,
    color: Color = Color(0xFF3BD9FF),
    accent: Color = Color(0xFFFFC46B),
) {
    val amplitudes = remember { mutableStateListOf<Float>().apply { repeat(barCount) { add(0f) } } }

    LaunchedEffect(level, active) {
        if (!active) {
            // Decay to rest.
            repeat(8) { step ->
                for (i in amplitudes.indices) {
                    amplitudes[i] = amplitudes[i] * (0.72f - step * 0.05f).coerceAtLeast(0f)
                }
                delay(40)
            }
            return@LaunchedEffect
        }
        amplitudes.removeAt(0)
        amplitudes.add(level.coerceIn(0f, 1f))
    }

    val smoothed by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(300),
        label = "waveformAlpha",
    )

    Box(modifier = modifier.fillMaxWidth().height(height)) {
        Canvas(Modifier.fillMaxWidth().height(height)) {
            val midY = size.height / 2f
            val spacing = size.width / barCount
            val barWidth = (spacing * 0.42f).coerceAtLeast(1.5f)

            amplitudes.forEachIndexed { index, amplitude ->
                val x = index * spacing + spacing / 2f
                val distanceFromCentre = abs(index - barCount / 2f) / (barCount / 2f)
                val taper = (1f - distanceFromCentre * 0.45f)
                val idleShimmer = if (!active) {
                    (sin(index * 0.5 + System.currentTimeMillis() / 900.0) * 0.08 + 0.10).toFloat()
                } else {
                    0f
                }
                val magnitude = ((amplitude * 0.9f) + idleShimmer) * taper
                val barHeight = (size.height * 0.08f) + size.height * 0.82f * magnitude

                val brush = Brush.verticalGradient(
                    colors = listOf(
                        color.copy(alpha = 0.25f * smoothed + 0.35f),
                        color.copy(alpha = 0.9f * smoothed + 0.1f),
                        accent.copy(alpha = 0.7f * smoothed),
                        color.copy(alpha = 0.9f * smoothed + 0.1f),
                        color.copy(alpha = 0.25f * smoothed + 0.35f),
                    ),
                )

                drawLine(
                    brush = brush,
                    start = Offset(x, midY - barHeight / 2f),
                    end = Offset(x, midY + barHeight / 2f),
                    strokeWidth = barWidth,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}

/**
 * Compact 12-bar variant used inside chat bubbles to show that a reply is
 * being spoken.
 */
@Composable
fun MiniWaveform(
    level: Float,
    modifier: Modifier = Modifier,
    color: Color = Color(0xFF3BD9FF),
) {
    val bars = remember { mutableStateListOf<Float>().apply { repeat(5) { add(0.2f) } } }
    LaunchedEffect(level) {
        bars.removeAt(0)
        bars.add(level.coerceIn(0.1f, 1f))
    }
    Canvas(modifier.height(18.dp)) {
        val spacing = size.width / bars.size
        bars.forEachIndexed { index, value ->
            val barHeight = size.height * value
            drawLine(
                color = color.copy(alpha = 0.55f + value * 0.45f),
                start = Offset(index * spacing + spacing / 2, size.height / 2f - barHeight / 2f),
                end = Offset(index * spacing + spacing / 2, size.height / 2f + barHeight / 2f),
                strokeWidth = spacing * 0.4f,
                cap = StrokeCap.Round,
            )
        }
    }
}

/** Simple deterministic pseudo level for ambient animation (0..1). */
internal fun ambientLevel(tick: Long, seed: Int = 0): Float {
    val phase = (tick / 12.0) + seed
    return (0.35f + 0.45f * abs(sin(phase * PI / 3.0)).toFloat()).coerceIn(0f, 1f)
}
