package ai.typhoon.app.plugin

import ai.typhoon.app.ai.ToolCall
import ai.typhoon.app.ai.ToolSpec
import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.security.ConsentManager
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Central registry for every capability the model can invoke.
 *
 * Responsibilities:
 *  - expose [ToolSpec]s to the model,
 *  - enforce consent + timeout on execution,
 *  - never let one failing tool break the conversation.
 */
@Singleton
class ToolManager @Inject constructor(
    private val tools: Set<@JvmSuppressWildcards TyphoonTool>,
    private val consent: ConsentManager,
) {
    private val byName: Map<String, TyphoonTool> by lazy { tools.associateBy { it.name } }

    fun specs(): List<ToolSpec> = tools.map { it.spec() }.sortedBy { it.name }

    fun toolNames(): List<String> = tools.map { it.name }.sorted()

    suspend fun execute(call: ToolCall): ToolOutcome {
        val tool = byName[call.name]
            ?: return ToolOutcome(false, "I don't have a tool called ${call.name}.")

        if (!consentSatisfied(tool)) {
            return ToolOutcome(
                ok = false,
                speech = "That needs your permission first. You can grant it in Typhoon's privacy settings.",
                display = "Permission required for **${tool.name}**.",
            )
        }

        val result = withTimeoutOrNull(EXECUTION_TIMEOUT_MS) {
            runCatching { tool.execute(TyphoonTool.Args.of(call.argumentsJson)) }
        }

        return when {
            result == null -> ToolOutcome(false, "That took too long, so I stopped. Want to try again?")
            result.isFailure -> {
                val message = result.exceptionOrNull()?.message ?: "unknown error"
                ToolOutcome(false, "I couldn't finish that: $message")
            }
            else -> result.getOrThrow()
        }
    }

    private suspend fun consentSatisfied(tool: TyphoonTool): Boolean = when {
        ToolCapability.PHONE in tool.capabilities -> consent.isGranted(ConsentManager.Capability.PHONE_CALLS)
        ToolCapability.SMS in tool.capabilities -> consent.isGranted(ConsentManager.Capability.SMS)
        ToolCapability.CONTACTS in tool.capabilities -> consent.isGranted(ConsentManager.Capability.CONTACTS)
        ToolCapability.NOTIFICATIONS in tool.capabilities -> consent.isGranted(ConsentManager.Capability.NOTIFICATION_READ)
        ToolCapability.CALENDAR in tool.capabilities -> consent.isGranted(ConsentManager.Capability.CALENDAR)
        ToolCapability.SMART_HOME in tool.capabilities -> consent.isGranted(ConsentManager.Capability.SMART_HOME)
        else -> true
    }

    private companion object {
        const val EXECUTION_TIMEOUT_MS = 20_000L
    }
}
