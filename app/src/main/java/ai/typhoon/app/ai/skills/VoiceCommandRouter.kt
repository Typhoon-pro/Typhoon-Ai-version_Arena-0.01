package ai.typhoon.app.ai.skills

import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.core.util.TextUtils

/**
 * Turning spoken commands into tool calls.
 *
 * The cloud model also has every tool available, but a phone assistant must work
 * when the network does not. This router recognises the high-frequency, low-
 * ambiguity commands ("call Mum", "navigate home", "pause music") and delegates
 * to the same [ai.typhoon.app.plugin.TyphoonTool] implementations the model
 * uses — one code path, two entry points.
 *
 * Anything ambiguous falls through to the model, which is where open-ended
 * language belongs.
 */
class VoiceCommandRouter(
    private val toolRunner: suspend (name: String, argsJson: String) -> ToolOutcome,
) {

    fun route(rawInput: String): MatchedSkill? {
        val text = TextUtils.normalize(rawInput)
        if (text.isEmpty()) return null
        return appCommand(text) ?: navCommand(text) ?: contactCommand(text)
    }

    // ------------------------------------------------------------- app control
    private fun appCommand(text: String): MatchedSkill? {
        val openMatch = Regex("""^(open|launch|start)\s+(.+)$""").find(text)
        if (openMatch != null) {
            val target = openMatch.groupValues[2].trim()
            if (target.isEmpty() || target.length > 60) return null
            return MatchedSkill("App", "App") { _ ->
                toolRunner("open_app_or_link", """{"target":"${target.escape()}"}""")
            }
        }

        val searchMatch = Regex("""^(?:search|google|look up)\s+(?:for\s+)?(.+)$""").find(text)
        if (searchMatch != null) {
            val query = searchMatch.groupValues[1].trim()
            return MatchedSkill("Web search", "Web search") { _ ->
                toolRunner("web_search", """{"query":"${query.escape()}"}""")
            }
        }

        if (Regex("""\b(pause|stop) (the )?(music|playback|audio|song|podcast)\b""").containsMatchIn(text)) {
            return MatchedSkill("Media", "Media") { _ ->
                toolRunner("control_media", """{"action":"pause"}""")
            }
        }
        if (Regex("""\b(resume|play) (the )?(music|song|podcast|playback)\b""").containsMatchIn(text) ||
            text == "play music" || text == "next song" || text == "next track"
        ) {
            val action = if (text.contains("next")) "next" else "play"
            return MatchedSkill("Media", "Media") { _ ->
                toolRunner("control_media", """{"action":"$action"}""")
            }
        }
        if (Regex("""\b(previous|last) (song|track)\b""").containsMatchIn(text)) {
            return MatchedSkill("Media", "Media") { _ ->
                toolRunner("control_media", """{"action":"previous"}""")
            }
        }
        if (Regex("""\bturn (the )?(volume|it) (up|down)\b""").containsMatchIn(text)) {
            val action = if (text.contains("down")) "volume_down" else "volume_up"
            return MatchedSkill("Volume", "Volume") { _ ->
                toolRunner("control_media", """{"action":"$action"}""")
            }
        }
        return null
    }

    // ---------------------------------------------------------------- navigation
    private fun navCommand(text: String): MatchedSkill? {
        val navigate = Regex("""^(navigate|directions) to (.+)$""").find(text)
        if (navigate != null) {
            val destination = navigate.groupValues[2].trim()
            return MatchedSkill("Navigation", "Navigation") { _ ->
                toolRunner("open_maps", """{"destination":"${destination.escape()}","navigate":true}""")
            }
        }
        val map = Regex("""^(show me|where is|find) (.+?) (on (the )?map|map)$""").find(text)
        if (map != null) {
            val place = map.groupValues[2].trim()
            return MatchedSkill("Maps", "Maps") { _ ->
                toolRunner("open_maps", """{"destination":"${place.escape()}"}""")
            }
        }
        return null
    }

    // ------------------------------------------------------------------ calling
    private fun contactCommand(text: String): MatchedSkill? {
        val callMatch = Regex("""^(call|phone|ring) (.+)$""").find(text)
        if (callMatch != null) {
            val who = callMatch.groupValues[2]
                .removePrefix("up ")
                .replace(Regex("""\b(my|the)\b"""), "")
                .trim()
            if (who.isNotEmpty()) {
                return MatchedSkill("Call", "Call") { _ ->
                    // Resolution + confirmation both happen inside CallTool so a
                    // single place owns the safety rules.
                    toolRunner(
                        "make_call",
                        """{"number":"${who.escape()}","contact_name":"${who.escape()}","confirm":false}""",
                    )
                }
            }
        }

        val smsMatch = Regex("""^(?:text|message|sms) (.+?)(?: saying| that says| with)?[:\s]+(.+)$""").find(text)
        if (smsMatch != null) {
            val who = smsMatch.groupValues[1].trim()
            val body = smsMatch.groupValues[2].trim()
            if (who.isNotEmpty() && body.isNotEmpty()) {
                return MatchedSkill("Message", "Message") { _ ->
                    toolRunner(
                        "send_sms",
                        """{"number":"${who.escape()}","message":"${body.escape()}","recipient_name":"${who.escape()}","confirm":false}""",
                    )
                }
            }
        }
        return null
    }

    private fun String.escape(): String =
        replace("\\", "").replace("\"", "'").take(300)
}
