package ai.typhoon.app.vision

import ai.typhoon.app.core.util.TextUtils

/**
 * On-device document analysis: key-point extraction and passage retrieval.
 *
 * These are deliberately classical IR techniques (term frequency + position
 * weighting) rather than a model call, for three reasons:
 *  - they work offline and instantly,
 *  - they never send document text anywhere,
 *  - their failures are predictable, so the UI can say "no matching passage"
 *    honestly instead of hallucinating an answer.
 */
object DocumentInsights {

    /** Top-scoring sentences, ordered as they appear in the source. */
    fun keyPoints(text: String, max: Int = 6): List<String> {
        val sentences = TextUtils.splitSentences(text)
            .filter { it.split(" ").size >= 4 }
        if (sentences.isEmpty()) return emptyList()
        if (sentences.size <= max) return sentences

        val frequencies = termFrequencies(text)
        val maxFrequency = frequencies.values.maxOrNull()?.toDouble() ?: 1.0

        val scored = sentences.mapIndexed { index, sentence ->
            val terms = tokenize(sentence)
            if (terms.isEmpty()) {
                Triple(index, sentence, 0.0)
            } else {
                val score = terms.sumOf { (frequencies[it] ?: 0) / maxFrequency } / terms.size
                // Early sentences carry more weight in most documents.
                val positionalBoost = if (index < 3) 0.15 else 0.0
                Triple(index, sentence, score + positionalBoost)
            }
        }

        return scored.sortedByDescending { it.third }
            .take(max)
            .sortedBy { it.first }
            .map { it.second }
    }

    /** The two sentences that best answer [question], or "" if nothing matches. */
    fun bestPassage(text: String, question: String): String {
        val questionTerms = tokenize(question)
        if (questionTerms.isEmpty()) return ""

        val sentences = TextUtils.splitSentences(text)
        if (sentences.isEmpty()) return ""

        val scored = sentences.mapIndexed { index, sentence ->
            val sentenceTerms = tokenize(sentence)
            val overlap = questionTerms.count { sentenceTerms.contains(it) }
            // Normalise by sentence length so long sentences do not always win.
            val score = if (sentenceTerms.isEmpty()) 0.0 else overlap.toDouble() / kotlin.math.sqrt(sentenceTerms.size.toDouble())
            Triple(index, sentence, score)
        }.filter { it.third > 0.0 }
            .sortedByDescending { it.third }
            .take(2)
            .sortedBy { it.first }

        return scored.joinToString(" ") { it.second }
    }

    private fun termFrequencies(text: String): Map<String, Int> {
        val counts = mutableMapOf<String, Int>()
        tokenize(text).forEach { counts[it] = (counts[it] ?: 0) + 1 }
        return counts
    }

    private val STOPWORDS = setOf(
        "the", "and", "for", "are", "but", "not", "you", "all", "any", "can", "had",
        "her", "was", "one", "our", "out", "has", "have", "his", "him", "how", "its",
        "may", "new", "now", "old", "see", "two", "way", "who", "did", "get", "let",
        "put", "say", "she", "too", "use", "that", "with", "this", "from", "they",
        "will", "been", "than", "them", "then", "some", "when", "what", "your",
        "which", "their", "would", "there", "about", "were", "also", "such", "into",
        "more", "other", "very", "just", "over", "only", "most", "each", "after",
    )

    private fun tokenize(text: String): List<String> =
        TextUtils.normalize(text)
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length > 2 && it !in STOPWORDS }
}
