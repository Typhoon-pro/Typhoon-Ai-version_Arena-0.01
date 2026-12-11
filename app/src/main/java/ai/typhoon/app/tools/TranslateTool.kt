package ai.typhoon.app.tools

import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.plugin.Schemas
import ai.typhoon.app.plugin.TyphoonTool
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * On-device translation with ML Kit. Models are downloaded on demand (a few MB
 * per language) and stay on the device — the text being translated never leaves
 * the phone.
 */
class TranslateTool @Inject constructor() : TyphoonTool {
    override val name = "translate"
    override val description =
        "Translate text between languages on-device. Omit source language to detect it automatically."
    override val parameters = Schemas.obj(
        required = listOf("text", "target_language"),
        properties = mapOf(
            "text" to Schemas.string("Text to translate"),
            "target_language" to Schemas.string("Target language BCP-47 code or name, e.g. 'fr', 'Swahili'"),
            "source_language" to Schemas.string("Source language code or name (optional)", required = false),
        ),
    )
    override val runsOffline = true

    override suspend fun execute(args: Args): ToolOutcome {
        val text = args.requireString("text")
        val targetInput = args.requireString("target_language")

        val targetCode = resolveLanguage(targetInput)
            ?: return ToolOutcome(false, "I don't support $targetInput yet. I can translate most major languages.")

        val sourceCode = args.string("source_language")?.let(::resolveLanguage)
            ?: detectLanguage(text)
            ?: TranslateLanguage.ENGLISH

        if (sourceCode == targetCode) {
            return ToolOutcome(true, "That's already in the target language.", display = text)
        }

        val options = TranslatorOptions.Builder()
            .setSourceLanguage(sourceCode)
            .setTargetLanguage(targetCode)
            .build()
        val translator = Translation.getClient(options)

        return try {
            val downloaded = suspendCancellableCoroutine<Boolean> { cont ->
                translator.downloadModelIfNeeded(DownloadConditions.Builder().build())
                    .addOnSuccessListener { cont.resume(true) }
                    .addOnFailureListener { cont.resume(false) }
            }
            if (!downloaded) {
                return ToolOutcome(
                    ok = false,
                    speech = "I need to download the ${languageName(targetCode)} model first, and I couldn't. Check your connection.",
                )
            }
            val translated = suspendCancellableCoroutine<Result<String>> { cont ->
                translator.translate(text)
                    .addOnSuccessListener { cont.resume(Result.success(it)) }
                    .addOnFailureListener { cont.resume(Result.failure(it)) }
            }
            translated.fold(
                onSuccess = { result ->
                    ToolOutcome(
                        ok = true,
                        speech = result,
                        display = "🌐 **${languageName(sourceCode)} → ${languageName(targetCode)}**\n\n$result",
                        data = mapOf("translation" to result, "from" to sourceCode, "to" to targetCode),
                    )
                },
                onFailure = { ToolOutcome(false, "Translation failed: ${it.message}") },
            )
        } finally {
            translator.close()
        }
    }

    private suspend fun detectLanguage(text: String): String? = suspendCancellableCoroutine { cont ->
        val identifier = LanguageIdentification.getClient()
        identifier.identifyLanguage(text)
            .addOnSuccessListener { code ->
                identifier.close()
                cont.resume(if (code == "und") null else code)
            }
            .addOnFailureListener {
                identifier.close()
                cont.resume(null)
            }
    }

    /** Accepts ISO codes or common names. */
    private fun resolveLanguage(input: String): String? {
        val normalized = input.trim().lowercase(Locale.ROOT)
        TranslateLanguage.getAllLanguages().firstOrNull { it == normalized }?.let { return it }

        val byName = mapOf(
            "english" to "en", "swahili" to "sw", "kiswahili" to "sw", "french" to "fr",
            "spanish" to "es", "german" to "de", "italian" to "it", "portuguese" to "pt",
            "hindi" to "hi", "arabic" to "ar", "chinese" to "zh", "mandarin" to "zh",
            "japanese" to "ja", "korean" to "ko", "russian" to "ru", "dutch" to "nl",
            "turkish" to "tr", "polish" to "pl", "greek" to "el", "hebrew" to "he",
            "thai" to "th", "vietnamese" to "vi", "indonesian" to "id", "bengali" to "bn",
            "urdu" to "ur", "somali" to "so", "amharic" to "am", "hausa" to "ha",
            "yoruba" to "yo", "zulu" to "zu", "afrikaans" to "af", "tagalog" to "tl",
            "filipino" to "tl", "ukrainian" to "uk", "romanian" to "ro", "swedish" to "sv",
        )
        return byName[normalized]
    }

    private fun languageName(code: String): String = when (code) {
        "en" -> "English"; "sw" -> "Swahili"; "fr" -> "French"; "es" -> "Spanish"
        "de" -> "German"; "zh" -> "Chinese"; "ar" -> "Arabic"; "hi" -> "Hindi"
        else -> code.uppercase(Locale.ROOT)
    }
}
