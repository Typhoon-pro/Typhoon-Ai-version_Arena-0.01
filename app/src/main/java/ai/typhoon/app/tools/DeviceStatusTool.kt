package ai.typhoon.app.tools

import ai.typhoon.app.core.model.ToolOutcome
import ai.typhoon.app.core.util.NetworkMonitor
import ai.typhoon.app.plugin.Schemas
import ai.typhoon.app.plugin.TyphoonTool
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import javax.inject.Inject
import dagger.hilt.android.qualifiers.ApplicationContext

/**
 * Battery, charging, storage, connectivity and device identity — read only,
 * from public Android APIs. No analytics, no identifiers transmitted anywhere.
 */
class DeviceStatusTool @Inject constructor(
    @ApplicationContext private val context: Context,
    private val network: NetworkMonitor,
) : TyphoonTool {
    override val name = "device_status"
    override val description =
        "Report battery level and charging state, free storage, connection type, and basic device details."
    override val parameters = Schemas.obj(required = emptyList(), properties = emptyMap())

    override suspend fun execute(args: Args): ToolOutcome {
        val battery = batteryStatus()
        val storage = storageStatus()
        val online = network.isOnline()
        val connection = connectionLabel()

        val speech = buildString {
            append("Battery is ${battery.percent}%")
            if (battery.charging) append(" and charging") else append(", not charging")
            append(". ${storage.freeGb} gigabytes free of ${storage.totalGb}.")
            append(if (online) " You're connected over $connection." else " You're offline right now.")
        }

        val display = buildString {
            appendLine("🔋 **Battery** ${battery.percent}% · ${if (battery.charging) "charging" else "on battery"}")
            appendLine("💾 **Storage** ${storage.freeGb} GB free / ${storage.totalGb} GB")
            appendLine("📶 **Network** " + if (online) connection else "offline")
            append("📱 **Device** ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}")
        }

        return ToolOutcome(
            ok = true,
            speech = speech,
            display = display,
            data = mapOf(
                "battery" to battery.percent.toString(),
                "charging" to battery.charging.toString(),
                "freeGb" to storage.freeGb.toString(),
                "online" to online.toString(),
            ),
        )
    }

    private data class Battery(val percent: Int, val charging: Boolean)

    private fun batteryStatus(): Battery {
        val manager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val percent = manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1

        val intent: Intent? = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL || plugged != 0

        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val fallbackPercent = if (level >= 0 && scale > 0) (level * 100 / scale) else -1

        return Battery(
            percent = if (percent >= 0) percent else fallbackPercent.coerceAtLeast(0),
            charging = charging,
        )
    }

    private data class Storage(val freeGb: String, val totalGb: String)

    private fun storageStatus(): Storage {
        val stat = StatFs(Environment.getDataDirectory().path)
        val gb = 1024.0 * 1024.0 * 1024.0
        val free = stat.availableBytes / gb
        val total = stat.totalBytes / gb
        return Storage("%.1f".format(free), "%.1f".format(total))
    }

    private fun connectionLabel(): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        val caps = cm?.activeNetwork?.let { cm.getNetworkCapabilities(it) }
            ?: return "a network"
        return when {
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> {
                val ssid = runCatching {
                    context.applicationContext.getSystemService(Context.WIFI_SERVICE)
                        .let { it as WifiManager }
                        .connectionInfo
                        .ssid
                        ?.trim('"')
                }.getOrNull()
                if (!ssid.isNullOrBlank() && ssid != "<unknown ssid>") "Wi-Fi ($ssid)" else "Wi-Fi"
            }
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile data"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
            else -> "a network"
        }
    }
}
