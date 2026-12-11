package ai.typhoon.app.tools

import ai.typhoon.app.BuildConfig
import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.core.util.TextUtils
import ai.typhoon.app.plugin.Schemas
import ai.typhoon.app.plugin.TyphoonTool
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import javax.inject.Inject
import dagger.hilt.android.qualifiers.ApplicationContext

/**
 * Shares files with other apps through the app's FileProvider (scoped, read-only,
 * time-limited URI grants) — the only sanctioned way to hand a file to another
 * app on modern Android.
 */
class FileTool @Inject constructor(
    @ApplicationContext private val context: Context,
) : TyphoonTool {
    override val name = "share_file"
    override val description =
        "Create a text file from content (notes, summaries, code) and share it with another app."
    override val parameters = Schemas.obj(
        required = listOf("content"),
        properties = mapOf(
            "content" to Schemas.string("File contents"),
            "filename" to Schemas.string("File name ending in .txt or .md", required = false),
            "mime_type" to Schemas.string("MIME type (default text/plain)", required = false),
        ),
    )
    override val sideEffecting = true

    override suspend fun execute(args: Args): ToolOutcome {
        val content = args.requireString("content")
        val rawName = args.string("filename") ?: "typhoon-note.txt"
        val safeName = rawName
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .take(80)
            .ifBlank { "typhoon-note.txt" }
            .let { if (!it.contains('.')) "$it.txt" else it }

        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        val file = File(dir, safeName)
        runCatching { file.writeText(content) }
            .recoverCatching { return ToolOutcome(false, "I couldn't write that file.") }

        val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.fileprovider", file)
        val share = Intent(Intent.ACTION_SEND).apply {
            type = args.string("mime_type") ?: "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, TextUtils.truncate(content, 500))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return runCatching {
            context.startActivity(
                Intent.createChooser(share, "Share ${file.name}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            ToolOutcome(true, "Ready to share ${file.name}.", display = "📎 Sharing **$safeName**")
        }.getOrElse {
            ToolOutcome(false, "No app available to share that file.")
        }
    }
}
