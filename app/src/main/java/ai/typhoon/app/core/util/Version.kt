package ai.typhoon.app.core.util

/**
 * Version ordering for the update checker.
 *
 * A pure object on purpose: the comparison is the only part of the weekly
 * update check with logic worth testing, and keeping it out of the
 * [androidx.work.Worker] lets it run as a plain JVM test.
 *
 * Release tags are not guaranteed to be semver. They arrive as `v1.2.0`, `1.2`,
 * `release-2.0.1`, or `1.0.0-rc1`, so the parser reads the first three numbers
 * anywhere in the string and treats a textual suffix as *older* than the same
 * numbers without one.
 */
object Version {

    /** First three numbers in [raw], padded with zeros. */
    internal fun parts(raw: String): List<Int> {
        val numbers = Regex("\\d+")
            .findAll(raw)
            .map { it.value.toIntOrNull() ?: 0 }
            .take(3)
            .toList()
        return numbers + List(3 - numbers.size) { 0 }
    }

    /**
     * True when [raw] carries a textual prerelease suffix (`-rc1`, `-beta`).
     * A numeric build suffix such as `1.0.0-42` is *not* a prerelease.
     */
    internal fun isPrerelease(raw: String): Boolean {
        if (!raw.contains('-')) return false
        return raw.substringAfter('-').any { it.isLetter() }
    }

    /** -1, 0 or 1 — the sign of [candidate] versus [current]. */
    fun compare(candidate: String, current: String): Int {
        val a = parts(candidate)
        val b = parts(current)
        for (index in 0..2) {
            if (a[index] != b[index]) return a[index].compareTo(b[index])
        }
        // Same numbers: `1.0.0-rc1` precedes `1.0.0`.
        return when {
            isPrerelease(candidate) && !isPrerelease(current) -> -1
            !isPrerelease(candidate) && isPrerelease(current) -> 1
            isPrerelease(candidate) && isPrerelease(current) ->
                candidate.substringAfter('-').compareTo(current.substringAfter('-'), ignoreCase = true)
            else -> 0
        }
    }

    /** True when [candidate] is strictly newer than [current]. */
    fun isNewer(candidate: String, current: String): Boolean = compare(candidate, current) > 0
}
