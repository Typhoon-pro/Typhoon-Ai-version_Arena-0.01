package ai.typhoon.app.vision

import ai.typhoon.app.core.util.TextUtils
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.BufferedReader
import java.io.InputStreamReader
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import dagger.hilt.android.qualifiers.ApplicationContext

/**
 * Extracts text from PDFs and plain-text files chosen through the Storage
 * Access Framework (no file permissions required — the user hands us one URI).
 *
 * Text is processed on-device and capped so a 900-page manual cannot exhaust
 * memory. The caller decides whether to send the result to a cloud model.
 */
@Singleton
class DocumentReader @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    data class Extracted(
        val fileName: String,
        val text: String,
        val pageCount: Int,
        val truncated: Boolean,
    )

    sealed interface Result {
        data class Success(val extracted: Extracted) : Result
        data class Failure(val message: String) : Result
    }

    suspend fun read(uri: Uri): Result = withContext(Dispatchers.IO) {
        val name = displayName(uri) ?: "document"
        val mime = context.contentResolver.getType(uri).orEmpty()

        try {
            when {
                mime.contains("pdf") || name.endsWith(".pdf", ignoreCase = true) -> readPdf(uri, name)
                mime.startsWith("text/") || name.endsWith(".txt") || name.endsWith(".md") -> readText(uri, name)
                else -> Result.Failure("I can read PDFs and plain text files. That one is ${mime.ifBlank { "an unknown type" }}.")
            }
        } catch (e: Exception) {
            Result.Failure("I couldn't read that file: ${e.message ?: "unreadable"}")
        }
    }

    private fun readPdf(uri: Uri, name: String): Result {
        PDFBoxResourceLoader.init(context)
        context.contentResolver.openInputStream(uri)?.use { stream ->
            PDDocument.load(stream).use { document ->
                val pageCount = document.numberOfPages
                val stripper = PDFTextStripper().apply {
                    startPage = 1
                    endPage = minOf(pageCount, MAX_PAGES)
                }
                val raw = stripper.getText(document)
                val cleaned = raw.replace(Regex("[ \\t]+"), " ").replace(Regex("\\n{3,}"), "\n\n").trim()
                if (cleaned.isBlank()) {
                    return Result.Failure("That PDF looks like scanned images rather than text. Try the camera scanner instead.")
                }
                val truncated = cleaned.length > MAX_CHARS
                return Result.Success(
                    Extracted(
                        fileName = name,
                        text = if (truncated) cleaned.take(MAX_CHARS) else cleaned,
                        pageCount = pageCount,
                        truncated = truncated,
                    ),
                )
            }
        }
        return Result.Failure("I couldn't open that PDF.")
    }

    private fun readText(uri: Uri, name: String): Result {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val text = BufferedReader(InputStreamReader(stream)).use { reader ->
                val builder = StringBuilder()
                var line = reader.readLine()
                while (line != null && builder.length < MAX_CHARS) {
                    builder.appendLine(line)
                    line = reader.readLine()
                }
                builder.toString()
            }
            val truncated = text.length >= MAX_CHARS
            return Result.Success(
                Extracted(
                    fileName = name,
                    text = TextUtils.truncate(text, MAX_CHARS),
                    pageCount = 0,
                    truncated = truncated,
                ),
            )
        }
        return Result.Failure("I couldn't open that file.")
    }

    private fun displayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        }.getOrNull()
    }

    private companion object {
        const val MAX_PAGES = 60
        const val MAX_CHARS = 60_000
    }
}
