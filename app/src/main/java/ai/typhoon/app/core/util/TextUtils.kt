package ai.typhoon.app.core.util

import java.text.BreakIterator
import java.util.Locale

/** Small, testable string helpers shared by the offline skills and summarizer. */
object TextUtils {

    fun normalize(input: String): String =
        input.lowercase(Locale.ROOT)
            .replace(Regex("\\s+"), " ")
            .trim()

    fun splitSentences(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        val iterator = BreakIterator.getSentenceInstance(Locale.getDefault())
        iterator.setText(text)
        val out = mutableListOf<String>()
        var start = iterator.first()
        var end = iterator.next()
        while (end != BreakIterator.DONE) {
            val sentence = text.substring(start, end).trim()
            if (sentence.isNotEmpty()) out.add(sentence)
            start = end
            end = iterator.next()
        }
        return out
    }

    /** Extractive summary: highest-scoring sentences in original order. */
    fun extractiveSummary(text: String, maxSentences: Int = 5): String {
        val sentences = splitSentences(text)
        if (sentences.size <= maxSentences) return sentences.joinToString(" ")
        val wordFreq = mutableMapOf<String, Int>()
        val stop = STOPWORDS
        for (s in sentences) {
            for (w in s.lowercase(Locale.ROOT).split(Regex("[^\\p{L}\\p{N}]+"))) {
                if (w.length < 3 || w in stop) continue
                wordFreq[w] = (wordFreq[w] ?: 0) + 1
            }
        }
        val scored = sentences.mapIndexed { index, sentence ->
            val words = sentence.lowercase(Locale.ROOT).split(Regex("[^\\p{L}\\p{N}]+"))
            val score = words.sumOf { (wordFreq[it] ?: 0).toDouble() } / (words.size + 1)
            index to score
        }
        return scored.sortedByDescending { it.second }
            .take(maxSentences)
            .map { it.first }
            .sorted()
            .joinToString(" ") { sentences[it] }
    }

    fun truncate(text: String, max: Int): String =
        if (max <= 1) "" else if (text.length <= max) text else text.take(max - 1).trimEnd() + "…"

    fun looksLikeQuestion(text: String): Boolean =
        text.trim().endsWith("?") ||
            Regex("""^(what|who|when|where|why|how|which|is|are|can|could|do|does|did|will|would|should)\b""")
                .containsMatchIn(normalize(text))

    /** Rough token estimate used to budget model context. */
    fun approxTokens(text: String): Int = (text.length / 4) + 1

    private val STOPWORDS = setOf(
        "the", "and", "for", "are", "but", "not", "you", "all", "any", "can",
        "her", "was", "one", "our", "out", "has", "have", "his", "him", "how",
        "its", "may", "new", "now", "old", "see", "two", "way", "who", "boy",
        "did", "get", "let", "put", "say", "she", "too", "use", "that", "with",
        "this", "from", "they", "will", "been", "than", "them", "then", "some",
        "when", "what", "your", "which", "their", "would", "there", "about",
    )
}
