package ai.typhoon.app.features.vision

import ai.typhoon.app.core.util.TextUtils
import ai.typhoon.app.ui.components.GlassCard
import ai.typhoon.app.ui.components.GlassChip
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * Vision screen: scan a QR code, pull text out of an image, or read a PDF.
 * Uses the Photo Picker (no storage permission) plus the document picker (SAF).
 */
@Composable
fun VisionScreen(
    onScanRequested: () -> Unit,
    viewModel: VisionViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            // Read the live mode, not the captured composition value.
            when (viewModel.state.value.mode) {
                VisionViewModel.Mode.Text -> viewModel.readText(uri)
                VisionViewModel.Mode.Describe -> viewModel.describe(uri)
                else -> viewModel.scanCode(uri)
            }
        }
    }

    val documentPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            viewModel.readDocument(uri)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(20.dp))
        Text(
            text = "Vision",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "Scanning and text recognition happen on your device.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassChip(
                label = "QR / barcode",
                selected = state.mode == VisionViewModel.Mode.Code,
                onClick = { viewModel.setMode(VisionViewModel.Mode.Code) },
            )
            GlassChip(
                label = "Read text",
                selected = state.mode == VisionViewModel.Mode.Text,
                onClick = { viewModel.setMode(VisionViewModel.Mode.Text) },
            )
            GlassChip(
                label = "Documents",
                selected = state.mode == VisionViewModel.Mode.Document,
                onClick = { viewModel.setMode(VisionViewModel.Mode.Document) },
            )
            GlassChip(
                label = "Describe",
                selected = state.mode == VisionViewModel.Mode.Describe,
                onClick = { viewModel.setMode(VisionViewModel.Mode.Describe) },
            )
        }

        Spacer(Modifier.height(20.dp))

        when (state.mode) {
            VisionViewModel.Mode.Code -> ActionCard(
                icon = Icons.Default.QrCodeScanner,
                title = "Scan a code",
                body = "Open the camera for a live scan, or pick an image from your gallery.",
                primaryLabel = "Open camera",
                onPrimary = onScanRequested,
                secondaryLabel = "Choose image",
                onSecondary = {
                    imagePicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
            )

            VisionViewModel.Mode.Text -> ActionCard(
                icon = Icons.Default.TextFields,
                title = "Extract text",
                body = "Point at a document, sign or receipt. Text is recognised locally, never uploaded by default.",
                primaryLabel = "Open camera",
                onPrimary = onScanRequested,
                secondaryLabel = "Choose image",
                onSecondary = {
                    imagePicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
            )

            VisionViewModel.Mode.Document -> ActionCard(
                icon = Icons.Default.Description,
                title = "Read a document",
                body = "PDFs and plain text are parsed on-device. You can then ask Typhoon to summarise or question it.",
                primaryLabel = "Pick a file",
                onPrimary = { documentPicker.launch(arrayOf("application/pdf", "text/plain")) },
                secondaryLabel = null,
                onSecondary = null,
            )

            VisionViewModel.Mode.Describe -> ActionCard(
                icon = Icons.Default.CenterFocusStrong,
                title = "Describe an image",
                body = "Ask what's in a photo. This is the only vision path that uses the cloud — the image is sent inline and never stored. Requires cloud AI.",
                primaryLabel = "Choose image",
                onPrimary = {
                    imagePicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                secondaryLabel = null,
                onSecondary = null,
            )
        }

        Spacer(Modifier.height(20.dp))

        if (state.busy) {
            Box(
                modifier = Modifier.fillMaxWidth().height(140.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        }

        state.output?.let { output ->
            when (output) {
                is VisionViewModel.Output.Code -> ResultCard(
                    title = output.format,
                    body = output.text,
                    actions = buildList {
                        add("Copy" to {
                            clipboard.setText(AnnotatedString(output.text))
                        })
                        if (output.isUrl) {
                            add("Open" to {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(output.text))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }
                            })
                        }
                    },
                    onClear = viewModel::clear,
                )

                is VisionViewModel.Output.Text -> ResultCard(
                    title = "Recognised text",
                    body = output.text,
                    actions = listOf("Copy" to { clipboard.setText(AnnotatedString(output.text)) }),
                    onClear = viewModel::clear,
                )

                is VisionViewModel.Output.Document -> ResultCard(
                    title = "${output.fileName} · ${output.pages} pages",
                    body = TextUtils.truncate(output.text, 1200) +
                        if (output.truncated) "\n\n…truncated for display." else "",
                    actions = listOf("Copy" to { clipboard.setText(AnnotatedString(output.text)) }),
                    onClear = viewModel::clear,
                )

                is VisionViewModel.Output.Description -> ResultCard(
                    title = "Image description",
                    body = output.text,
                    actions = listOf("Copy" to { clipboard.setText(AnnotatedString(output.text)) }),
                    onClear = viewModel::clear,
                )

                is VisionViewModel.Output.Error -> GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(18.dp),
                    cornerRadius = 20.dp,
                ) {
                    Text(
                        text = output.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun ActionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String,
    primaryLabel: String,
    onPrimary: () -> Unit,
    secondaryLabel: String?,
    onSecondary: (() -> Unit)?,
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(20.dp),
        cornerRadius = 24.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .height(46.dp)
                    .fillMaxWidth(0.12f),
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Spacer(Modifier.padding(4.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassChip(label = primaryLabel, selected = true, onClick = onPrimary)
            if (secondaryLabel != null && onSecondary != null) {
                GlassChip(label = secondaryLabel, onClick = onSecondary)
            }
        }
    }
}

@Composable
private fun ResultCard(
    title: String,
    body: String,
    actions: List<Pair<String, () -> Unit>>,
    onClear: () -> Unit,
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(20.dp),
        cornerRadius = 22.dp,
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(8.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            actions.forEach { (label, action) ->
                GlassChip(label = label, onClick = action)
            }
            GlassChip(label = "Clear", onClick = onClear)
        }
    }
}
