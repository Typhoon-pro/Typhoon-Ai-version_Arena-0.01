package ai.typhoon.app.tools

import ai.typhoon.app.ai.skills.MathEvaluator
import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.plugin.Schemas
import ai.typhoon.app.plugin.TyphoonTool
import javax.inject.Inject

/** Evaluates arithmetic safely (no script engine, no I/O). */
class CalculatorTool @Inject constructor() : TyphoonTool {
    override val name = "calculate"
    override val description =
        "Evaluate an arithmetic expression. Supports + - * / % ^, parentheses, and functions sqrt, sin, cos, tan, ln, log, abs."
    override val parameters = Schemas.obj(
        required = listOf("expression"),
        properties = mapOf("expression" to Schemas.string("The expression, e.g. (12.5 * 4) ^ 2 / 7")),
    )
    override val runsOffline = true

    override suspend fun execute(args: Args): ToolOutcome {
        val expression = args.requireString("expression")
        val value = MathEvaluator.evaluate(expression)
            ?: return ToolOutcome(false, "That expression didn't parse. Could you rephrase it as plain maths?")
        val formatted = MathEvaluator.format(value)
        return ToolOutcome(
            ok = true,
            speech = "That's $formatted.",
            display = "🧮 $formatted",
            data = mapOf("result" to formatted),
        )
    }
}
