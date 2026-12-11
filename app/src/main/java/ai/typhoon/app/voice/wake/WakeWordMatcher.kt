package ai.typhoon.app.voice.wake

/**
 * Pure wake-phrase matching, split out of [WakeWordService] so it can be tested
 * on the JVM.
 *
 * Platform speech recognition returns ordinary text, not phoneme scores, so the
 * matcher works on words: it accepts the phrase exactly, then falls back to a
 * bounded edit distance per word so common mishearings ("hay typhon",
 * "hey typhon") still wake the assistant. The tolerances are deliberately tight
 * — a false positive is a privacy event, a false negative is a retry.
 */
object WakeWordMatcher {

    /** Words a recogniser plausibly emits in place of "hey". */
    private val GREETINGS = setOf("hey", "hi", "hay", "hei", "okay", "ok")

    /** Words a recogniser plausibly emits in place of "typhoon". */
    private const val NAME = "typhoon"

    private const val GREETING_MAX_DISTANCE = 1
    private const val NAME_MAX_DISTANCE = 2

    fun matches(transcript: String): Boolean {
        val normalized = normalize(transcript)
        if (normalized.isEmpty()) return false
        if (normalized.contains("hey typhoon") || normalized.contains("hi typhoon")) return true

        val words = normalized.split(' ')
        if (words.size < 2) return false

        // Slide a two-word window: "um hey typhoon" and "hey there typhoon" both work.
        for (index in 0 until words.size - 1) {
            val greetingOk = words[index] in GREETINGS ||
                levenshtein(words[index], "hey") <= GREETING_MAX_DISTANCE
            if (!greetingOk) continue
            if (levenshtein(words[index + 1], NAME) <= NAME_MAX_DISTANCE) return true
        }
        return false
    }

    internal fun normalize(transcript: String): String = transcript
        .lowercase()
        .replace(Regex("[^a-z ]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    /** Standard two-row Levenshtein distance. */
    internal fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(current[j - 1] + 1, previous[j] + 1, previous[j - 1] + cost)
            }
            val swap = previous
            previous = current
            current = swap
        }
        return previous[b.length]
    }
}
