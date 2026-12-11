package ai.typhoon.app.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import dagger.hilt.android.qualifiers.ApplicationContext

/**
 * Camera intelligence running entirely on-device with ML Kit:
 *  - QR / barcode decoding (all common 1D + 2D formats),
 *  - Latin-script OCR for documents, signs and receipts.
 *
 * Image *understanding* ("what is this?") needs a multimodal model; that path
 * lives in [ai.typhoon.app.ai.GeminiClient] and is only used when the user has
 * enabled cloud AI, with the image passed inline and never stored.
 */
@Singleton
class VisionEngine @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    sealed interface ScanResult {
        data class Qr(val text: String, val format: String, val isUrl: Boolean) : ScanResult
        data class Text(val blocks: List<String>, val fullText: String) : ScanResult
        data class Failure(val message: String) : ScanResult
    }

    /** Decode a QR/barcode from an image URI. */
    suspend fun scanCode(uri: Uri): ScanResult = withContext(Dispatchers.Default) {
        val bitmap = loadBitmap(uri) ?: return@withContext ScanResult.Failure("I couldn't open that image.")
        val input = InputImage.fromBitmap(bitmap, 0)
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_QR_CODE,
                Barcode.FORMAT_AZTEC,
                Barcode.FORMAT_DATA_MATRIX,
                Barcode.FORMAT_PDF417,
                Barcode.FORMAT_EAN_13,
                Barcode.FORMAT_EAN_8,
                Barcode.FORMAT_UPC_A,
                Barcode.FORMAT_UPC_E,
                Barcode.FORMAT_CODE_128,
                Barcode.FORMAT_CODE_39,
                Barcode.FORMAT_ITF,
            )
            .build()
        val scanner = BarcodeScanning.getClient(options)

        try {
            val barcodes = suspendCancellableCoroutine<List<Barcode>> { cont ->
                scanner.process(input)
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { cont.resumeWithException(it) }
            }
            val first = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }
                ?: return@withContext ScanResult.Failure("No code found in that image.")
            val value = first.rawValue.orEmpty()
            ScanResult.Qr(
                text = value,
                format = formatName(first.format),
                isUrl = value.startsWith("http://", true) || value.startsWith("https://", true),
            )
        } catch (e: Exception) {
            ScanResult.Failure("Scanning failed: ${e.message}")
        } finally {
            scanner.close()
        }
    }

    /** Extract text from an image URI. */
    suspend fun readText(uri: Uri): ScanResult = withContext(Dispatchers.Default) {
        val bitmap = loadBitmap(uri) ?: return@withContext ScanResult.Failure("I couldn't open that image.")
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val image = InputImage.fromBitmap(bitmap, 0)

        try {
            val result = suspendCancellableCoroutine<com.google.mlkit.vision.text.Text> { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { cont.resumeWithException(it) }
            }
            val blocks = result.textBlocks.mapNotNull { it.text.takeIf { t -> t.isNotBlank() } }
            if (blocks.isEmpty()) {
                ScanResult.Failure("I couldn't find any readable text.")
            } else {
                ScanResult.Text(blocks = blocks, fullText = result.text)
            }
        } catch (e: Exception) {
            ScanResult.Failure("Text recognition failed: ${e.message}")
        } finally {
            recognizer.close()
        }
    }

    /** Downscale to keep memory bounded (ML Kit prefers <= 1280px long edge). */
    private suspend fun loadBitmap(uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }

            var sample = 1
            val longEdge = maxOf(bounds.outWidth, bounds.outHeight)
            while (longEdge / sample > 1600) sample *= 2

            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        } catch (e: IOException) {
            null
        }
    }

    private fun formatName(format: Int): String = when (format) {
        Barcode.FORMAT_QR_CODE -> "QR code"
        Barcode.FORMAT_AZTEC -> "Aztec code"
        Barcode.FORMAT_DATA_MATRIX -> "Data Matrix"
        Barcode.FORMAT_PDF417 -> "PDF417"
        Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8 -> "EAN barcode"
        Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E -> "UPC barcode"
        Barcode.FORMAT_CODE_128 -> "Code 128"
        Barcode.FORMAT_CODE_39 -> "Code 39"
        Barcode.FORMAT_ITF -> "ITF barcode"
        else -> "code"
    }
}
