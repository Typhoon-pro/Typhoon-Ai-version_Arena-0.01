package ai.typhoon.app.tools

import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.plugin.Schemas
import ai.typhoon.app.plugin.TyphoonTool
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.view.KeyEvent
import javax.inject.Inject
import dagger.hilt.android.qualifiers.ApplicationContext

/**
 * Media and volume control.
 *
 * Playback uses the standard media-button broadcast / [KeyEvent] path, which
 * the active media app honours. Volume uses [AudioManager], with the correct
 * stream for alarms and ringtones. No Accessibility hacks, no root.
 */
class MediaControlTool @Inject constructor(
    @ApplicationContext private val context: Context,
) : TyphoonTool {
    override val name = "control_media"
    override val description =
        "Control media playback (play/pause/toggle, next, previous, stop) or adjust volume."
    override val parameters = Schemas.obj(
        required = listOf("action"),
        properties = mapOf(
            "action" to Schemas.string(
                "What to do",
                enum = listOf("toggle", "play", "pause", "next", "previous", "stop", "volume_up", "volume_down", "mute", "unmute", "set_volume"),
            ),
            "level" to Schemas.integer("Target volume percentage 0-100 (set_volume only)", ),
            "stream" to Schemas.string("Which stream: media, alarm, ring", enum = listOf("media", "alarm", "ring"), required = false),
        ),
    )

    override suspend fun execute(args: Args): ToolOutcome {
        val action = args.requireString("action").lowercase()
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return ToolOutcome(false, "I can't reach the audio system right now.")

        val stream = when (args.string("stream")?.lowercase()) {
            "alarm" -> AudioManager.STREAM_ALARM
            "ring" -> AudioManager.STREAM_RING
            else -> AudioManager.STREAM_MUSIC
        }

        return when (action) {
            "toggle" -> sendMedia(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "Playback toggled.")
            "play" -> sendMedia(KeyEvent.KEYCODE_MEDIA_PLAY, "Playing.")
            "pause" -> sendMedia(KeyEvent.KEYCODE_MEDIA_PAUSE, "Paused.")
            "next" -> sendMedia(KeyEvent.KEYCODE_MEDIA_NEXT, "Next track.")
            "previous" -> sendMedia(KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Previous track.")
            "stop" -> sendMedia(KeyEvent.KEYCODE_MEDIA_STOP, "Stopped.")

            "volume_up" -> {
                audio.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                volumeOutcome(audio, stream, "Turning it up.")
            }
            "volume_down" -> {
                audio.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                volumeOutcome(audio, stream, "Turning it down.")
            }
            "mute" -> {
                audio.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                ToolOutcome(true, "Muted.", display = "🔇 Muted")
            }
            "unmute" -> {
                audio.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
                ToolOutcome(true, "Unmuted.", display = "🔊 Unmuted")
            }
            "set_volume" -> {
                val level = (args.int("level") ?: return ToolOutcome(false, "What volume level?")).coerceIn(0, 100)
                val max = audio.getStreamMaxVolume(stream)
                audio.setStreamVolume(stream, Math.round(max * level / 100f), AudioManager.FLAG_SHOW_UI)
                ToolOutcome(true, "Volume set to $level percent.", display = "🔊 Volume · $level%")
            }
            else -> ToolOutcome(false, "I don't know that media action.")
        }
    }

    private fun volumeOutcome(audio: AudioManager, stream: Int, speech: String): ToolOutcome {
        val current = audio.getStreamVolume(stream)
        val max = audio.getStreamMaxVolume(stream).coerceAtLeast(1)
        val percent = Math.round(current * 100f / max)
        return ToolOutcome(true, speech, display = "🔊 Volume · $percent%")
    }

    private fun sendMedia(keyCode: Int, speech: String): ToolOutcome {
        // Preferred: the media-button intent that the active media session reads.
        val intent = Intent(Intent.ACTION_MEDIA_BUTTON).apply {
            putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        }
        runCatching { context.sendBroadcast(intent) }

        // Also ask the audio service, which covers apps listening for remote keys.
        runCatching {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }

        return ToolOutcome(true, speech, display = "🎵 ${speech.trimEnd('.')}")
    }
}
