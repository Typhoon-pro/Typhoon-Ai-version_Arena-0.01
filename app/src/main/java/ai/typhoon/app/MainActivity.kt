package ai.typhoon.app

import ai.typhoon.app.data.SettingsStore
import ai.typhoon.app.security.AppLock
import ai.typhoon.app.security.Permissions
import ai.typhoon.app.ui.LockGate
import ai.typhoon.app.ui.TyphoonApp
import ai.typhoon.app.ui.theme.TyphoonTheme
import ai.typhoon.app.vision.BitmapUriWriter
import ai.typhoon.app.vision.VisionEngine
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.sp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Single-activity host.
 *
 * Deliberately thin: it installs the splash screen, enables edge-to-edge,
 * gathers the first settings snapshot (so the lock gate never flashes), routes
 * ASSIST / VOICE_COMMAND intents into voice mode, and owns the camera capture
 * pipeline that feeds [VisionEngine].
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var settings: SettingsStore
    @Inject lateinit var appLock: AppLock
    @Inject lateinit var visionEngine: VisionEngine

    /** Result of the most recent camera capture, surfaced in a dialog. */
    private var scanResult by mutableStateOf<ScanOutcome?>(null)

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) launchCamera()
    }

    private val cameraLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicturePreview(),
    ) { bitmap ->
        if (bitmap == null) return@registerForActivityResult
        val uri = BitmapUriWriter.writeToCache(this, bitmap) ?: return@registerForActivityResult
        lifecycleScope.launch {
            scanResult = when (val outcome = visionEngine.scanCode(uri)) {
                is VisionEngine.ScanResult.Qr -> ScanOutcome(outcome.text, outcome.format, outcome.isUrl)
                is VisionEngine.ScanResult.Failure -> ScanOutcome(null, outcome.message, false)
                else -> ScanOutcome(null, "Nothing was found in that image.", false)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        lifecycleScope.launch {
            val initial = settings.snapshot.first()
            setContent {
                var unlocked by remember { mutableStateOf(!initial.appLockEnabled) }
                val live by settings.snapshot.collectAsStateWithLifecycle(initialValue = initial)

                TyphoonTheme(themeMode = live.themeMode, dynamicColor = live.dynamicColor) {
                    if (!unlocked) {
                        LockGate(
                            appLock = appLock,
                            onUnlocked = { unlocked = true },
                            activity = this@MainActivity,
                        )
                    } else {
                        TyphoonApp(
                            themeMode = live.themeMode,
                            dynamicColor = live.dynamicColor,
                            startInVoiceMode = intent?.action == ACTION_VOICE_MODE,
                            onScanRequested = ::requestCameraScan,
                        )
                    }
                }

                scanResult?.let { result ->
                    ScanResultDialog(
                        outcome = result,
                        onOpenLink = { url ->
                            runCatching {
                                startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            }
                            scanResult = null
                        },
                        onDismiss = { scanResult = null },
                    )
                }
            }
        }
    }

    private fun requestCameraScan() {
        if (Permissions.isGranted(this, Permissions.CAMERA)) {
            launchCamera()
        } else {
            cameraPermissionLauncher.launch(Permissions.CAMERA)
        }
    }

    private fun launchCamera() {
        // Some devices (emulators, tablets without cameras) cannot resolve this.
        runCatching { cameraLauncher.launch(null) }.onFailure {
            scanResult = ScanOutcome(null, "No camera is available on this device.", false)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    data class ScanOutcome(val text: String?, val label: String, val isUrl: Boolean)

    @Composable
    private fun ScanResultDialog(
        outcome: ScanOutcome,
        onOpenLink: (String) -> Unit,
        onDismiss: () -> Unit,
    ) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(outcome.label, style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    text = outcome.text ?: outcome.label,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp),
                )
            },
            confirmButton = {
                if (outcome.isUrl && outcome.text != null) {
                    TextButton(onClick = { onOpenLink(outcome.text) }) { Text("Open") }
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) { Text("Close") }
            },
        )
    }

    companion object {
        const val ACTION_VOICE_MODE = "ai.typhoon.app.action.TALK"
        const val ACTION_SCAN = "ai.typhoon.app.action.SCAN"
    }
}
