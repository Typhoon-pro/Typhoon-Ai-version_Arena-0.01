package ai.typhoon.app

import ai.typhoon.app.voice.wake.WakeWordMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The wake phrase is matched against platform speech-recognition text, which is
 * lossy. These tests pin the two-sided contract: catch ordinary mishearings,
 * and stay quiet for everything else.
 *
 * A false positive here is a privacy event — the phone starts listening and
 * uploading audio without being asked — so the negative cases matter as much as
 * the positive ones.
 */
class WakeWordMatchingTest {

    @Test
    fun `matches the exact phrase`() {
        assertTrue(WakeWordMatcher.matches("hey typhoon"))
        assertTrue(WakeWordMatcher.matches("Hey Typhoon."))
        assertTrue(WakeWordMatcher.matches("  hey   typhoon  "))
    }

    @Test
    fun `matches with words around the phrase`() {
        assertTrue(WakeWordMatcher.matches("okay so hey typhoon what's the weather"))
        assertTrue(WakeWordMatcher.matches("um hey typhoon"))
    }

    @Test
    fun `tolerates common mishearings`() {
        assertTrue(WakeWordMatcher.matches("hay typhoon"))
        assertTrue(WakeWordMatcher.matches("hey typhon"))
        assertTrue(WakeWordMatcher.matches("hey tyfoon"))
        assertTrue(WakeWordMatcher.matches("hey typoon"))
        assertTrue(WakeWordMatcher.matches("hi typhoon"))
    }

    @Test
    fun `ignores punctuation and casing`() {
        assertTrue(WakeWordMatcher.matches("HEY, TYPHOON!"))
        assertTrue(WakeWordMatcher.matches("hey—typhoon"))
    }

    @Test
    fun `does not fire on ordinary speech`() {
        assertFalse(WakeWordMatcher.matches("hey"))
        assertFalse(WakeWordMatcher.matches("typhoon"))
        assertFalse(WakeWordMatcher.matches(""))
        assertFalse(WakeWordMatcher.matches("   "))
        assertFalse(WakeWordMatcher.matches("hey there everyone"))
        assertFalse(WakeWordMatcher.matches("what's the weather tomorrow"))
        assertFalse(WakeWordMatcher.matches("the typhoon season starts in june"))
        assertFalse(WakeWordMatcher.matches("play some music"))
    }

    @Test
    fun `does not match a distant name`() {
        // "cartoon" is two edits from a greeting and far from the name.
        assertFalse(WakeWordMatcher.matches("hey cartoon"))
        assertFalse(WakeWordMatcher.matches("a typhoon"))
    }

    @Test
    fun `three edits away is too far`() {
        // "tifoon" / "taifoon" are three edits from "typhoon": beyond the budget.
        assertFalse(WakeWordMatcher.matches("hey tifoon"))
        assertFalse(WakeWordMatcher.matches("hey taifoon"))
    }

    @Test
    fun `levenshtein is symmetric and bounded`() {
        assertEquals(0, WakeWordMatcher.levenshtein("typhoon", "typhoon"))
        assertEquals(1, WakeWordMatcher.levenshtein("typhoon", "typhon"))
        assertEquals(WakeWordMatcher.levenshtein("kitten", "sitting"), WakeWordMatcher.levenshtein("sitting", "kitten"))
        assertEquals(3, WakeWordMatcher.levenshtein("kitten", "sitting"))
        assertEquals(7, WakeWordMatcher.levenshtein("", "typhoon"))
    }
}
