package ai.typhoon.app.features.chat

import ai.typhoon.app.core.model.ChatMessage
import ai.typhoon.app.core.model.Role
import ai.typhoon.app.ui.components.MiniWaveform
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Renders a single turn. Assistant bubbles get a left "eye" accent and support
 * minimal inline formatting (bold + bullets) without pulling in a markdown
 * renderer — enough for the model's typical output, cheap to lay out.
 */
@Composable
fun MessageBubble(
    message: ChatMessage,
    isSpeaking: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val isUser = message.role == Role.USER
    val shape = if (isUser) {
        RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 6.dp)
    } else {
        RoundedCornerShape(topStart = 6.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 22.dp)
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        if (!isUser) {
            Box(
                modifier = Modifier
                    .padding(end = 10.dp, top = 6.dp)
                    .size(26.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.22f),
                            ),
                        ),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.secondary),
                )
            }
        }

        Column(
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(shape)
                    .background(
                        if (isUser) {
                            Brush.linearGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                                ),
                            )
                        } else {
                            Brush.linearGradient(
                                listOf(Color(0x14FFFFFF), Color(0x08FFFFFF)),
                            )
                        },
                    )
                    .border(
                        1.dp,
                        if (isUser) MaterialTheme.colorScheme.primary.copy(alpha = 0.26f)
                        else if (message.isError) MaterialTheme.colorScheme.error.copy(alpha = 0.35f)
                        else Color(0x1FFFFFFF),
                        shape,
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                SelectionContainer {
                    RichText(
                        text = message.content,
                        color = if (message.isError) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurface,
                        isUser = isUser,
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = formatTime(message.timestamp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                )
                if (message.toolName != null) {
                    Text(
                        text = "· ${message.toolName.humanizeTool()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                    )
                }
                if (isSpeaking) {
                    Spacer(Modifier.width(8.dp))
                    MiniWaveform(level = 0.6f, modifier = Modifier.width(34.dp))
                }
            }
        }
    }
}

/** Minimal inline renderer: **bold**, `code`, • bullets, and paragraphs. */
@Composable
private fun RichText(text: String, color: Color, isUser: Boolean) {
    val lines = text.split("\n")
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        lines.forEach { line ->
            if (line.isBlank()) {
                Spacer(Modifier.size(4.dp))
            } else {
                val trimmed = line.trimStart()
                val bullet = trimmed.startsWith("• ") || trimmed.startsWith("- ") || trimmed.startsWith("* ")
                val content = if (bullet) trimmed.drop(2) else line
                Row {
                    if (bullet) {
                        Text("•", color = color.copy(alpha = 0.65f), style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.width(8.dp))
                    }
                    InlineFormatted(content, color, isUser)
                }
            }
        }
    }
}

@Composable
private fun InlineFormatted(text: String, color: Color, isUser: Boolean) {
    val segments = androidx.compose.runtime.remember(text) { parseBold(text) }
    androidx.compose.foundation.text.BasicText(
        text = buildAnnotatedString {
            segments.forEach { (content, bold) ->
                if (bold) {
                    withStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.SemiBold, color = color)) {
                        append(content)
                    }
                } else {
                    withStyle(androidx.compose.ui.text.SpanStyle(color = color)) {
                        append(content)
                    }
                }
            }
        },
        style = MaterialTheme.typography.bodyLarge.copy(color = color),
    )
}

private fun parseBold(text: String): List<Pair<String, Boolean>> {
    val out = mutableListOf<Pair<String, Boolean>>()
    var index = 0
    while (index < text.length) {
        val start = text.indexOf("**", index)
        if (start == -1) {
            out.add(text.substring(index) to false)
            break
        }
        val end = text.indexOf("**", start + 2)
        if (end == -1) {
            out.add(text.substring(index) to false)
            break
        }
        if (start > index) out.add(text.substring(index, start) to false)
        out.add(text.substring(start + 2, end) to true)
        index = end + 2
    }
    return out.filter { it.first.isNotEmpty() }
}

@Composable
fun TypingIndicator(modifier: Modifier = Modifier, toolName: String? = null) {
    val transition = rememberInfiniteTransition(label = "typing")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(800, easing = LinearEasing), RepeatMode.Reverse),
        label = "typingAlpha",
    )

    Row(
        modifier = modifier.padding(start = 36.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0x10FFFFFF))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(3) { index ->
                Box(
                    Modifier
                        .size(6.dp)
                        .alpha(if (index == 0) alpha else if (index == 1) 0.7f else 0.45f)
                        .clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
            if (toolName != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = toolName.humanizeTool(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

fun String.humanizeTool(): String = when (this) {
    "get_weather" -> "Checking weather"
    "web_search" -> "Searching the web"
    "get_news" -> "Reading headlines"
    "manage_calendar" -> "Calendar"
    "create_reminder" -> "Setting a reminder"
    "set_timer" -> "Starting timer"
    "set_alarm" -> "Setting alarm"
    "manage_notes" -> "Notes"
    "device_status" -> "Checking device"
    "open_app_or_link" -> "Opening"
    "control_media" -> "Media"
    "translate" -> "Translating"
    "summarise_text", "read_document" -> "Summarising"
    "make_call" -> "Calling"
    "send_sms" -> "Messaging"
    "find_contact" -> "Looking up contact"
    "open_maps" -> "Maps"
    "control_smart_home" -> "Smart home"
    "remember_fact" -> "Remembering"
    "calculate" -> "Calculating"
    "convert_units" -> "Converting"
    else -> "Working"
}

private fun formatTime(timestamp: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestamp))
