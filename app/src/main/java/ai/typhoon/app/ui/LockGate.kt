package ai.typhoon.app.ui

import ai.typhoon.app.security.AppLock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import ai.typhoon.app.ui.components.GlassCard
import ai.typhoon.app.ui.components.GlassChip
import ai.typhoon.app.ui.components.TyphoonOrb
import ai.typhoon.app.ui.components.OrbState

/**
 * Shown before the app when a lock is enabled: biometric first, PIN fallback.
 * The gate is a plain composable rather than an Activity so it cannot be
 * bypassed by tapping through the recents thumbnail.
 */
@Composable
fun LockGate(
    appLock: AppLock,
    onUnlocked: () -> Unit,
    activity: androidx.fragment.app.FragmentActivity,
) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current

    LaunchedEffect(Unit) {
        if (appLock.capability() != AppLock.Capability.NONE) {
            appLock.promptBiometric(
                activity = activity,
                title = "Unlock Typhoon",
                subtitle = "Your assistant, your device",
                negativeLabel = "Use PIN",
            ) { success ->
                if (success) onUnlocked() else error = "Use your PIN to continue."
            }
        } else if (appLock.hasPin()) {
            error = "Enter your PIN"
        } else {
            // Lock enabled but nothing configured: fail open with a clear message.
            onUnlocked()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.surface,
                    ),
                ),
            )
            .padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            TyphoonOrb(
                state = OrbState.Idle,
                size = 140.dp,
                coreColor = MaterialTheme.colorScheme.primary,
                glowColor = MaterialTheme.colorScheme.primary,
                eyeColor = MaterialTheme.colorScheme.secondary,
            )
            Spacer(Modifier.height(16.dp))
            Text(
                "Typhoon is locked",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))

            GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp)) {
                Text(
                    "PIN",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                BasicTextField(
                    value = pin,
                    onValueChange = { value ->
                        if (value.length <= 8 && value.all { it.isDigit() }) {
                            pin = value
                            error = null
                        }
                    },
                    textStyle = MaterialTheme.typography.headlineSmall.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.5f),
                            androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                        )
                        .padding(vertical = 14.dp),
                )
                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (it.contains("incorrect", true)) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(14.dp))
                GlassChip(
                    label = "Unlock",
                    selected = true,
                    onClick = {
                        focus.clearFocus()
                        if (appLock.verifyPin(pin)) {
                            onUnlocked()
                        } else {
                            error = "That PIN is incorrect."
                            pin = ""
                        }
                    },
                )
            }
        }
    }
}
