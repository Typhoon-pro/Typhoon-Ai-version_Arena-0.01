package ai.typhoon.app

import ai.typhoon.app.ai.skills.SkillContext
import ai.typhoon.app.ai.skills.SkillRouter
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The router decides what runs locally. False positives are worse than false
 * negatives here (they would hijack the conversation), so the negative cases
 * matter as much as the positive ones.
 */
class SkillRouterTest {

    private val router = SkillRouter(SkillContext.NoOp)

    @Test
    fun `routes timers`() = runTest {
        val skill = router.match("set a timer for 10 minutes")
        assertNotNull(skill)
        assertEquals("Timer", skill!!.skillName)
        val outcome = skill.execute("set a timer for 10 minutes")
        assertTrue(outcome.ok)
        assertTrue(outcome.speech.contains("10m"))
    }

    @Test
    fun `asks for a duration when timer has none`() = runTest {
        val skill = router.match("start a timer")!!
        val outcome = skill.execute("start a timer")
        assertEquals(false, outcome.ok)
        assertTrue(outcome.speech.contains("How long"))
    }

    @Test
    fun `routes alarms with a time`() = runTest {
        val skill = router.match("set an alarm for 6:30 am")!!
        assertEquals("Alarm", skill.skillName)
        assertTrue(skill.execute("set an alarm for 6:30 am").ok)
    }

    @Test
    fun `routes reminders and extracts the subject`() = runTest {
        val skill = router.match("remind me to call the dentist tomorrow at 9 am")!!
        assertEquals("Reminder", skill.skillName)
        val outcome = skill.execute("")
        assertTrue(outcome.ok)
        assertTrue(outcome.speech.contains("dentist", ignoreCase = true))
    }

    @Test
    fun `routes notes`() = runTest {
        val skill = router.match("take a note: buy milk and bread")!!
        assertEquals("Notes", skill.skillName)
        assertTrue(skill.execute("").display!!.contains("buy milk"))
    }

    @Test
    fun `routes calculations`() = runTest {
        val skill = router.match("what is 12 * 12")!!
        assertEquals("Calculator", skill.skillName)
        assertTrue(skill.execute("").speech.contains("144"))
    }

    @Test
    fun `routes conversions`() = runTest {
        val skill = router.match("convert 5 km to miles")
        assertNotNull(skill)
        assertEquals("Conversion", skill!!.skillName)
        assertTrue(skill.execute("").speech.contains("3.1"))
    }

    @Test
    fun `routes time questions`() = runTest {
        assertEquals("Clock", router.match("what time is it")!!.skillName)
        assertEquals("Clock", router.match("what's the date today")!!.skillName)
    }

    @Test
    fun `does not hijack open-ended conversation`() {
        assertNull(router.match("how are you feeling about the future of AI in education"))
        assertNull(router.match("what do you think about the philosophy of mind"))
        assertNull(router.match("tell me a story about a storm"))
    }

    @Test
    fun `does not treat prose with numbers as maths`() {
        assertNull(router.match("I have 3 apples and my friend has 2"))
    }
}
