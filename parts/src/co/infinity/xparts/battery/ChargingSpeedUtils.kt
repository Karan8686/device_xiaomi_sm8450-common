/*
 * SPDX-License-Identifier: Apache-2.0
 */
package co.infinity.xparts.battery

import android.content.Context
import android.util.Log
import java.io.File

object ChargingSpeedUtils {
    private const val TAG = "ChargingSpeedUtils"
    private const val NODE = "/sys/class/qcom-battery/charge_thermal_limit"
    private const val PREFS_NAME = "charging_speed_prefs"
    private const val KEY_SPEED = "charging_speed"

    enum class ChargingSpeed(val key: String, val value: String) {
        SLOW("slow", "11"),
        FAST("fast", "8"),
        SUPER_FAST("super_fast", "0");

        companion object {
            fun fromKey(key: String?): ChargingSpeed =
                entries.firstOrNull { it.key == key } ?: SUPER_FAST
        }
    }

    private fun prefs(context: Context) =
        context.createDeviceProtectedStorageContext()
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isSupported(): Boolean = runCatching {
        val file = File(NODE)
        file.exists() && file.canWrite()
    }.getOrDefault(false)

    fun getSpeed(context: Context): ChargingSpeed =
        ChargingSpeed.fromKey(prefs(context).getString(KEY_SPEED, ChargingSpeed.SUPER_FAST.key))

    private fun writeNode(value: String): Boolean = runCatching {
        File(NODE).writeText(value)
        true
    }.onFailure {
        Log.e(TAG, "Failed to write charge_thermal_limit=$value", it)
    }.getOrDefault(false)

    @Synchronized
    fun setSpeed(context: Context, speed: ChargingSpeed): Boolean {
        if (!writeNode(speed.value)) {
            return false
        }
        prefs(context).edit().putString(KEY_SPEED, speed.key).apply()
        return true
    }

    @Synchronized
    fun restore(context: Context) {
        if (!isSupported()) return
        val speed = getSpeed(context)
        if (speed != ChargingSpeed.SUPER_FAST) {
            writeNode(speed.value)
        }
    }
}
