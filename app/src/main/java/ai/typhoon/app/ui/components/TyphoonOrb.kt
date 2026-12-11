package ai.typhoon.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Typhoon's animated orb: a glassy sphere with a slow cyclone swirl, a breathing
 * halo, and an amber "eye" at the centre.
 *
 * States drive the motion, not the colour alone:
 *  - [OrbState.Idle]      ~4s breathing, gentle rotation
 *  - [OrbState.Listening] tighter, faster swirl + reactive radius
 *  - [OrbState.Thinking]  two counter-rotating arcs
 *  - [OrbState.Speaking]  amplitude pulses driven by [speechLevel]
 *
 * Everything is drawn on one Canvas: no bitmaps, so it stays crisp at any size
 * and costs nothing to ship.
 */
enum class OrbState { Idle, Listening, Thinking, Speaking }

@Composable
fun TyphoonOrb(
    state: OrbState,
    modifier: Modifier = Modifier,
    size: Dp = 220.dp,
    speechLevel: Float = 0f,
    micLevel: Float = 0f,
    coreColor: Color = Color(0xFF3BD9FF),
    glowColor: Color = Color(0xFF12B5E5),
    eyeColor: Color = Color(0xFFFFC46B),
) {
    val transition = rememberInfiniteTransition(label = "orb")

    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (state) {
                    OrbState.Idle -> 18_000
                    OrbState.Listening -> 7_000
                    OrbState.Thinking -> 3_200
                    OrbState.Speaking -> 9_000
                },
                easing = LinearEasing,
            ),
            repeatMode = RepeatMode.Restart,
        ),
        label = "rotation",
    )

    val breathe by transition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(2_400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "breathe",
    )

    val haloPulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.72f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (state == OrbState.Listening) 900 else 2_000,
                easing = FastOutSlowInEasing,
            ),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "halo",
    )

    // A short attack/decay envelope for speaking pulses.
    val pulse = remember { Animatable(0f) }
    LaunchedEffect(state, speechLevel) {
        if (state == OrbState.Speaking) {
            pulse.snapTo(speechLevel.coerceIn(0f, 1f))
        } else {
            pulse.animateTo(0f, tween(400))
        }
    }

    Box(modifier = modifier.size(size)) {
        Canvas(Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val baseRadius = this.size.minDimension / 2f

            val energy = when (state) {
                OrbState.Idle -> 0f
                OrbState.Listening -> 0.35f + micLevel * 0.65f
                OrbState.Thinking -> 0.45f
                OrbState.Speaking -> 0.3f + pulse.value * 0.7f
            }

            drawHalo(center, baseRadius, haloPulse, glowColor, energy)
            drawOrbitRings(center, baseRadius, rotation, state, glowColor)
            drawCore(center, baseRadius * breathe * (1f + energy * 0.05f), coreColor, glowColor, eyeColor)
            if (state == OrbState.Thinking) {
                drawCounterArcs(center, baseRadius, rotation, coreColor)
            }
        }
    }
}

private fun DrawScope.drawHalo(
    center: Offset,
    baseRadius: Float,
    haloPulse: Float,
    glowColor: Color,
    energy: Float,
) {
    val haloRadius = baseRadius * (1.12f + haloPulse * 0.22f + energy * 0.12f)
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                glowColor.copy(alpha = 0.22f + energy * 0.18f),
                glowColor.copy(alpha = 0.08f),
                Color.Transparent,
            ),
            center = center,
            radius = haloRadius * 1.35f,
        ),
        radius = haloRadius * 1.35f,
        center = center,
    )
}

private fun DrawScope.drawOrbitRings(
    center: Offset,
    baseRadius: Float,
    rotation: Float,
    state: OrbState,
    color: Color,
) {
    rotate(rotation, pivot = center) {
        // A soft ring with a comet-like gap.
        val ringRadius = baseRadius * 0.98f
        drawArc(
            brush = Brush.sweepGradient(
                listOf(
                    Color.Transparent,
                    color.copy(alpha = 0.05f),
                    color.copy(alpha = 0.55f),
                    color.copy(alpha = 0.9f),
                    Color.Transparent,
                ),
                center = center,
            ),
            startAngle = 0f,
            sweepAngle = 300f,
            useCenter = false,
            topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
            size = Size(ringRadius * 2, ringRadius * 2),
            style = Stroke(width = baseRadius * 0.035f),
        )
    }

    if (state == OrbState.Listening) {
        rotate(-rotation * 0.6f, pivot = center) {
            drawCircle(
                color = color.copy(alpha = 0.16f),
                radius = baseRadius * 1.06f,
                center = center,
                style = Stroke(width = baseRadius * 0.012f),
            )
        }
    }
}

private fun DrawScope.drawCore(
    center: Offset,
    radius: Float,
    coreColor: Color,
    glowColor: Color,
    eyeColor: Color,
) {
    // Glass sphere: light from upper-left, deep shadow lower-right.
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                coreColor.copy(alpha = 0.55f),
                glowColor.copy(alpha = 0.32f),
                Color(0xFF07101C).copy(alpha = 0.92f),
            ),
            center = Offset(center.x - radius * 0.32f, center.y - radius * 0.36f),
            radius = radius * 1.6f,
        ),
        radius = radius * 0.86f,
        center = center,
    )

    // Inner swirl: three logarithmic-ish arms.
    for (arm in 0 until 3) {
        val phase = arm * (2 * PI / 3)
        val points = 42
        var previous = Offset.Unspecified
        for (i in 0..points) {
            val t = i / points.toFloat()
            val angle = phase + t * PI * 1.7
            val r = radius * (0.16f + t * 0.62f) * (1f - t * 0.12f)
            val point = Offset(
                center.x + cos(angle).toFloat() * r,
                center.y + sin(angle).toFloat() * r,
            )
            if (previous != Offset.Unspecified) {
                drawLine(
                    color = coreColor.copy(alpha = (0.30f * (1f - t * 0.7f))),
                    start = previous,
                    end = point,
                    strokeWidth = radius * 0.045f * (1f - t * 0.55f),
                )
            }
            previous = point
        }
    }

    // Specular highlight for the glassy look.
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.White.copy(alpha = 0.5f), Color.Transparent),
            center = Offset(center.x - radius * 0.36f, center.y - radius * 0.44f),
            radius = radius * 0.42f,
        ),
        radius = radius * 0.42f,
        center = Offset(center.x - radius * 0.36f, center.y - radius * 0.44f),
    )

    // The eye.
    drawCircle(color = eyeColor.copy(alpha = 0.16f), radius = radius * 0.30f, center = center)
    drawCircle(color = eyeColor, radius = radius * 0.115f, center = center)
    drawCircle(color = Color.White.copy(alpha = 0.85f), radius = radius * 0.042f, center = Offset(center.x - radius * 0.035f, center.y - radius * 0.045f))

    // Rim light.
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color.Transparent, coreColor.copy(alpha = 0.28f)),
            center = center,
            radius = radius * 0.88f,
        ),
        radius = radius * 0.88f,
        center = center,
        style = Stroke(width = radius * 0.018f),
    )
}

private fun DrawScope.drawCounterArcs(
    center: Offset,
    baseRadius: Float,
    rotation: Float,
    color: Color,
) {
    rotate(-rotation * 1.8f, pivot = center) {
        val radius = baseRadius * 1.16f
        drawArc(
            color = color.copy(alpha = 0.5f),
            startAngle = 20f,
            sweepAngle = 80f,
            useCenter = false,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2, radius * 2),
            style = Stroke(width = baseRadius * 0.014f),
        )
        drawArc(
            color = color.copy(alpha = 0.3f),
            startAngle = 210f,
            sweepAngle = 55f,
            useCenter = false,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2, radius * 2),
            style = Stroke(width = baseRadius * 0.010f),
        )
    }
}
