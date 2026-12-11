package ai.typhoon.app.features.voice

import ai.typhoon.app.ui.components.GlassCard
import ai.typhoon.app.ui.components.OrbState
import ai.typhoon.app.ui.components.StatusPill
import ai.typhoon.app.ui.components.TyphoonOrb
import ai.typhoon.app.ui.components.VoiceWaveform
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * The voice interaction screen: one orb, one waveform, one sentence at a time.
 * Everything else is pushed to the edges so the screen can be used glanceably.
 */
@Composable
fun VoiceScreen(
    onBackToChat: () -> Unit,
    viewModel: VoiceViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    val orbState = when (state.phase) {
        VoiceViewModel.Phase.Listening -> OrbState.Listening
        VoiceViewModel.Phase.Thinking -> OrbState.Thinking
        VoiceViewModel.Phase.Speaking -> OrbState.Speaking
        else -> OrbState.Idle
    }

    // A gentle synthetic level so the waveform keeps breathing while speaking.
    val transition = rememberInfiniteTransition(label = "voiceAmbient")
    val ambient by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(tween(620, easing = LinearEasing), RepeatMode.Reverse),
        label = "ambient",
    )

    LaunchedEffect(Unit) {
        if (state.phase == VoiceViewModel.Phase.Idle) viewModel.startListening()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.background,
                    ),
                    radius = 1600f,
                ),
            )
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(24.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Voice",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            StatusPill(
                text = when (state.phase) {
                    VoiceViewModel.Phase.Listening -> "Listening"
                    VoiceViewModel.Phase.Thinking -> "Thinking"
                    VoiceViewModel.Phase.Speaking -> "Speaking"
                    VoiceViewModel.Phase.Error -> "Problem"
                    VoiceViewModel.Phase.Idle -> "Ready"
                },
                color = when (state.phase) {
                    VoiceViewModel.Phase.Error -> MaterialTheme.colorScheme.error
                    VoiceViewModel.Phase.Listening -> MaterialTheme.colorScheme.secondary
                    else -> MaterialTheme.colorScheme.primary
                },
            )
        }

        Spacer(Modifier.weight(0.6f))

        Box(contentAlignment = Alignment.Center) {
            // Idle glow ring
            Box(
                modifier = Modifier
                    .size(268.dp)
                    .alpha(if (state.phase == VoiceViewModel.Phase.Listening) ambient else 0.35f)
                    .clip(RoundedCornerShape(50))
                    .background(
                        Brush.radialGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                                MaterialTheme.colorScheme.background.copy(alpha = 0f),
                            ),
                        ),
                    ),
            )
            TyphoonOrb(
                state = orbState,
                size = 232.dp,
                micLevel = state.micLevel,
                speechLevel = ambient,
                coreColor = MaterialTheme.colorScheme.primary,
                glowColor = MaterialTheme.colorScheme.primary,
                eyeColor = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.clickable {
                    when (state.phase) {
                        VoiceViewModel.Phase.Listening -> viewModel.stopListening()
                        VoiceViewModel.Phase.Speaking -> viewModel.cancelEverything()
                        else -> viewModel.startListening()
                    }
                },
            )
        }

        Spacer(Modifier.height(10.dp))

        VoiceWaveform(
            level = if (state.phase == VoiceViewModel.Phase.Listening) state.micLevel else ambient,
            active = state.phase == VoiceViewModel.Phase.Listening ||
                state.phase == VoiceViewModel.Phase.Speaking,
            color = MaterialTheme.colorScheme.primary,
            accent = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.padding(horizontal = 8.dp),
        )

        Spacer(Modifier.weight(0.5f))

        // Live transcript / reply.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 560.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedVisibility(visible = state.partialTranscript.isNotBlank()) {
                Text(
                    text = state.partialTranscript,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(bottom = 14.dp),
                )
            }

            AnimatedVisibility(visible = state.lastReply.isNotBlank(), enter = fadeIn(), exit = fadeOut()) {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(18.dp),
                    cornerRadius = 20.dp,
                ) {
                    Text(
                        text = state.lastReply,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            AnimatedVisibility(visible = state.error != null) {
                Text(
                    text = state.error.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }

            Text(
                text = when (state.phase) {
                    VoiceViewModel.Phase.Listening -> "Tap the orb to stop"
                    VoiceViewModel.Phase.Thinking -> "Thinking…"
                    VoiceViewModel.Phase.Speaking -> "Tap to interrupt"
                    else -> "Tap the orb and speak"
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 16.dp),
            )
        }

        Spacer(Modifier.height(18.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PillButton(
                label = if (state.phase == VoiceViewModel.Phase.Listening) "Stop" else "Speak",
                icon = if (state.phase == VoiceViewModel.Phase.Listening) Icons.Default.Stop else Icons.Default.Mic,
                onClick = {
                    if (state.phase == VoiceViewModel.Phase.Listening) viewModel.stopListening()
                    else viewModel.startListening()
                },
            )
            PillButton(
                label = if (state.autoListen) "Auto-listen on" else "Auto-listen off",
                onClick = viewModel::toggleAutoListen,
            )
            PillButton(label = "Type instead", onClick = onBackToChat)
        }
    }
}

@Composable
private fun PillButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
