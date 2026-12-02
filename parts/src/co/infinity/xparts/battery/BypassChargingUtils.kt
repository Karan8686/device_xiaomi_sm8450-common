/*
 * SPDX-License-Identifier: Apache-2.0
 */
package co.infinity.xparts.battery

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.util.Log
import java.io.File

object BypassChargingUtils {
    private const val TAG = "BypassChargingUtils"
    private const val MANUAL_BYPASS = "/sys/class/qcom-battery/manual_bypass"
    private const val PREFS_NAME = "bypass_charging_prefs"
    private const val KEY_MANUAL_BYPASS = "manual_bypass"

    private fun prefs(context: Context) =
        context.createDeviceProtectedStorageContext()
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isSupported(): Boolean = runCatching {
        val file = File(MANUAL_BYPASS)
        file.exists() && file.canWrite()
    }.getOrDefault(false)

    fun isWiredPlugged(plugType: Int): Boolean =
        (plugType and (BatteryManager.BATTERY_PLUGGED_AC or BatteryManager.BATTERY_PLUGGED_USB)) != 0

    fun isWiredConnected(context: Context): Boolean {
        val status = context.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val plug = status?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        return isWiredPlugged(plug)
    }

    fun isBypassActive(): Boolean = runCatching {
        File(MANUAL_BYPASS).readText().trim() == "1"
    }.onFailure {
        Log.e(TAG, "Failed to read manual_bypass state", it)
    }.getOrDefault(false)

    private fun writeManualBypass(enabled: Boolean): Boolean = runCatching {
        File(MANUAL_BYPASS).writeText(if (enabled) "1" else "0")
        true
    }.onFailure {
        Log.e(TAG, "Failed to write manual_bypass=$enabled", it)
    }.getOrDefault(false)

    fun isBypassRequested(context: Context): Boolean =
        prefs(context).getBoolean(KEY_MANUAL_BYPASS, false)

    @Synchronized
    fun setBypassEnabled(context: Context, enabled: Boolean): Boolean {
        if ((enabled || isBypassActive()) && !writeManualBypass(enabled)) {
            return false
        }
        prefs(context).edit().putBoolean(KEY_MANUAL_BYPASS, enabled).apply()
        return true
    }

    @Synchronized
    fun restoreIfRequested(context: Context) {
        if (isBypassRequested(context) && !isBypassActive()) {
            writeManualBypass(true)
        }
    }

    fun startService(context: Context) {
        if (isSupported()) {
            context.startService(Intent(context, BypassChargingService::class.java))
        }
    }
}
