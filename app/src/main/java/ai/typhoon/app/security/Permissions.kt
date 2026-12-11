package ai.typhoon.app.security

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Tiny helpers so UI code never strings-together raw permission constants.
 * Runtime requests are performed by Compose's `rememberLauncherForActivityResult`.
 */
object Permissions {
    const val MIC = Manifest.permission.RECORD_AUDIO
    const val CAMERA = Manifest.permission.CAMERA
    const val NOTIFICATIONS = Manifest.permission.POST_NOTIFICATIONS
    const val CALL = Manifest.permission.CALL_PHONE
    const val SMS = Manifest.permission.SEND_SMS
    const val CONTACTS = Manifest.permission.READ_CONTACTS
    const val CALENDAR_READ = Manifest.permission.READ_CALENDAR
    const val CALENDAR_WRITE = Manifest.permission.WRITE_CALENDAR

    fun isGranted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    /** Permissions needed for the voice experience (notifications are 33+ only). */
    fun voicePermissions(): List<String> = buildList {
        add(MIC)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(NOTIFICATIONS)
    }

    fun notificationPermissionIfNeeded(): String? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) NOTIFICATIONS else null

    /**
     * Exact alarms are a special access, not a runtime permission: on Android 12+
     * the user can revoke them from Settings, so `canScheduleExactAlarms()` is the
     * only correct check. Older releases always allow them.
     */
    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val manager = context.getSystemService(android.app.AlarmManager::class.java) ?: return false
        return manager.canScheduleExactAlarms()
    }

    fun isNotificationAccessEnabled(context: Context): Boolean {
        val flat = android.provider.Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners",
        ) ?: return false
        return flat.contains(context.packageName)
    }
}
