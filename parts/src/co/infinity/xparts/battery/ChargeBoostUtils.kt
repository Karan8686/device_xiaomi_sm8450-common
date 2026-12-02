/*
 * SPDX-FileCopyrightText: The Evolution X Project
 * SPDX-License-Identifier: Apache-2.0
 */
package co.infinity.xparts.battery

import android.content.Context
import android.content.Intent
import android.util.Log
import java.io.File

object ChargeBoostUtils {
    private const val TAG = "ChargeBoostUtils"
    private const val SPORT = "/sys/class/qcom-battery/sport_mode"
    private const val CHARGER_MODE = "/sys/class/thermal/thermal_message/charger_temp"
    private const val CHARGING_ENABLED = "/sys/class/qcom-battery/charging_enabled"
    private const val PREFS_NAME = "charge_boost"
    private const val KEY_ENABLED = "enabled"

    const val TEMP_HOT = 420
    const val TEMP_RESUME = 400

    private fun prefs(context: Context) =
        context.createDeviceProtectedStorageContext()
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isSupported(): Boolean = runCatching {
        val file = File(SPORT)
        file.exists() && file.canWrite()
    }.getOrDefault(false)

    fun isBoostActive(): Boolean = runCatching {
        File(SPORT).readText().trim() == "1"
    }.onFailure {
        Log.e(TAG, "Failed to read sport_mode state", it)
    }.getOrDefault(false)

    fun isEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
        startService(context)
    }

    fun normalCharging(context: Context): Boolean {
        if (BypassChargingUtils.isBypassRequested(context) || BypassChargingUtils.isBypassActive()) {
            return false
        }
        return runCatching {
            File(CHARGING_ENABLED).readText().trim() == "1"
        }.getOrDefault(true)
    }

    private fun writeNode(path: String, value: String): Boolean = runCatching {
        File(path).writeText(value)
        true
    }.onFailure {
        Log.e(TAG, "Failed to write $value to $path", it)
    }.getOrDefault(false)

    // Request the vendor charging profile, never force charger authentication.
    @Synchronized
    fun applyBoost(on: Boolean): Boolean {
        if (!isSupported()) return false
        val ok = writeNode(SPORT, if (on) "1" else "0")
        val chargerMode = File(CHARGER_MODE)
        if (chargerMode.exists() && chargerMode.canWrite() && (!on || ok)) {
            writeNode(CHARGER_MODE, if (on) "8" else "0")
        }
        return ok
    }

    fun startService(context: Context) {
        if (isSupported()) {
            context.startService(Intent(context, ChargeBoostService::class.java))
        }
    }
}
