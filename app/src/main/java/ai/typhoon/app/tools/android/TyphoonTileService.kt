package ai.typhoon.app.tools.android

import ai.typhoon.app.MainActivity
import android.content.Intent
import android.service.quicksettings.TileService

/**
 * Quick Settings tile: one tap from anywhere opens Typhoon straight into voice
 * mode. No privileged access required.
 */
class TyphoonTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            label = "Typhoon"
            state = android.service.quicksettings.Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val intent = Intent(this, MainActivity::class.java).apply {
            action = MainActivity.ACTION_VOICE_MODE
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        // Fall back to a plain start if the device blocks launches from the shade.
        runCatching { startActivityAndCollapse(intent) }
            .recoverCatching { startActivity(intent) }
    }
}
