package ai.typhoon.app.tools

import ai.typhoon.app.ai.skills.UnitConverter
import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.plugin.Schemas
import ai.typhoon.app.plugin.TyphoonTool
import javax.inject.Inject

/** Length, mass, volume, time, data, temperature and speed conversions. */
class ConversionTool @Inject constructor() : TyphoonTool {
    override val name = "convert_units"
    override val description =
        "Convert a value between units of length, mass, volume, time, data size, temperature or speed."
    override val parameters = Schemas.obj(
        required = listOf("value", "from_unit", "to_unit"),
        properties = mapOf(
            "value" to Schemas.number("The numeric value to convert"),
            "from_unit" to Schemas.string("Source unit, e.g. km, lb, celsius, mb"),
            "to_unit" to Schemas.string("Target unit, e.g. mi, kg, fahrenheit, gb"),
        ),
    )

    override suspend fun execute(args: Args): ToolOutcome {
        val value = args.double("value")
            ?: return ToolOutcome(false, "I need a number to convert.")
        val from = args.requireString("from_unit").lowercase().trim()
        val to = args.requireString("to_unit").lowercase().trim()

        val result = UnitConverter.convert(value, from, to) ?: UnitConverter.convertSpeed(value, from, to)
            ?: return ToolOutcome(
                ok = false,
                speech = "I can't convert between $from and $to. I support length, mass, volume, time, data, temperature and speed.",
            )

        return ToolOutcome(
            ok = true,
            speech = "$value $from is ${result.formatted} $to.",
            display = "$value $from → **${result.formatted} $to**",
            data = mapOf("result" to result.formatted),
        )
    }
}
