package ai.typhoon.app

import ai.typhoon.app.ai.skills.MathEvaluator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The calculator is a hand-written parser, so it is exactly the kind of code
 * that needs tests: precedence, associativity, unary signs and hostile input.
 */
class MathEvaluatorTest {

    @Test
    fun `handles operator precedence`() {
        assertEquals(14.0, MathEvaluator.evaluate("2 + 3 * 4")!!, 1e-9)
        assertEquals(20.0, MathEvaluator.evaluate("(2 + 3) * 4")!!, 1e-9)
        assertEquals(2.0, MathEvaluator.evaluate("10 - 8 / 2")!!, 1e-9)
    }

    @Test
    fun `is left associative for subtraction and division`() {
        assertEquals(0.0, MathEvaluator.evaluate("10 - 5 - 5")!!, 1e-9)
        assertEquals(1.0, MathEvaluator.evaluate("100 / 10 / 10")!!, 1e-9)
    }

    @Test
    fun `right associative exponent`() {
        assertEquals(512.0, MathEvaluator.evaluate("2 ^ 3 ^ 2")!!, 1e-9)
    }

    @Test
    fun `supports unary minus and decimals`() {
        assertEquals(-5.0, MathEvaluator.evaluate("-5")!!, 1e-9)
        assertEquals(2.5, MathEvaluator.evaluate("5 / 2")!!, 1e-9)
        assertEquals(-7.0, MathEvaluator.evaluate("3 + -10")!!, 1e-9)
    }

    @Test
    fun `supports functions and constants`() {
        assertEquals(4.0, MathEvaluator.evaluate("sqrt(16)")!!, 1e-9)
        assertEquals(Math.PI, MathEvaluator.evaluate("pi")!!, 1e-9)
    }

    @Test
    fun `normalises spoken maths`() {
        assertEquals(15.0, MathEvaluator.evaluate(MathEvaluator.normalize("what is 5 plus 10"))!!, 1e-9)
        assertEquals(20.0, MathEvaluator.evaluate(MathEvaluator.normalize("4 times 5"))!!, 1e-9)
        assertEquals(5.0, MathEvaluator.evaluate(MathEvaluator.normalize("25 divided by 5"))!!, 1e-9)
        assertEquals(49.0, MathEvaluator.evaluate(MathEvaluator.normalize("calculate 7 squared"))!!, 1e-9)
    }

    @Test
    fun `handles contractions in spoken input`() {
        // "what's" must not leave a stray "'s" behind.
        assertEquals(1024.0, MathEvaluator.evaluate(MathEvaluator.normalize("what's 2 to the power of 10"))!!, 1e-9)
    }

    @Test
    fun `treats percent-of as a percentage, not a modulo`() {
        assertEquals(30.0, MathEvaluator.evaluate(MathEvaluator.normalize("what is 15% of 200"))!!, 1e-9)
        assertEquals(25.0, MathEvaluator.evaluate(MathEvaluator.normalize("10 percent of 250"))!!, 1e-9)
        // A real modulo still works.
        assertEquals(1.0, MathEvaluator.evaluate(MathEvaluator.normalize("10 % 3"))!!, 1e-9)
    }

    @Test
    fun `parses identifiers that contain digits`() {
        // `log10` must not be read as `log` followed by `10`.
        assertEquals(1.0, MathEvaluator.evaluate("log10(10)")!!, 1e-9)
        assertEquals(3.0, MathEvaluator.evaluate("log10(1000)")!!, 1e-9)
    }

    @Test
    fun `rejects nonsense and unsafe input`() {
        assertNull(MathEvaluator.evaluate(""))
        assertNull(MathEvaluator.evaluate("hello world"))
        assertNull(MathEvaluator.evaluate("2 +"))
        assertNull(MathEvaluator.evaluate("System.exit(0)"))
        assertNull(MathEvaluator.evaluate("2 / 0"))
    }

    @Test
    fun `formats whole numbers without decimals`() {
        assertEquals("42", MathEvaluator.format(42.0))
        assertEquals("2.5", MathEvaluator.format(2.5))
    }
}
