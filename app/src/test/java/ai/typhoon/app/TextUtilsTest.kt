package ai.typhoon.app

import ai.typhoon.app.core.util.TextUtils
import ai.typhoon.app.vision.DocumentInsights
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextUtilsTest {

    @Test
    fun `summary is shorter and keeps high-signal sentences`() {
        val article = buildString {
            append("Kenya's tea exports rose sharply this year. ")
            append("The weather in the highlands was mild. ")
            append("Tea exports reached a record value, according to the board. ")
            append("A farmer in Kericho said the harvest was good. ")
            append("Exports of tea continue to grow. ")
            append("Other crops performed normally. ")
        }
        val summary = TextUtils.extractiveSummary(article, maxSentences = 2)
        assertTrue(summary.length < article.length)
        assertTrue(summary.contains("tea", ignoreCase = true))
    }

    @Test
    fun `question detection is conservative`() {
        assertTrue(TextUtils.looksLikeQuestion("what's the weather?"))
        assertTrue(TextUtils.looksLikeQuestion("How far is Nairobi"))
        assertEquals(false, TextUtils.looksLikeQuestion("set a timer for 5 minutes"))
    }

    @Test
    fun `truncate respects max and never overflows`() {
        assertEquals("abc", TextUtils.truncate("abc", 5))
        assertEquals(5, TextUtils.truncate("abcdefghij", 5).length)
        assertEquals("", TextUtils.truncate("abc", 1))
    }

    @Test
    fun `key points pick relevant sentences`() {
        val doc = "Battery life improved. The device has a 5000 mAh battery. " +
            "Battery charging is faster now. The screen is bright. Battery wear is low."
        val points = DocumentInsights.keyPoints(doc, 2)
        assertEquals(2, points.size)
        assertTrue(points.any { it.contains("attery") })
    }

    @Test
    fun `passage retrieval finds the answering sentence`() {
        val doc = "The office opens at 8 am. Parking is available behind the building. " +
            "Guests should sign in at reception."
        val passage = DocumentInsights.bestPassage(doc, "when does the office open")
        assertTrue(passage.contains("8 am"))
    }
}
