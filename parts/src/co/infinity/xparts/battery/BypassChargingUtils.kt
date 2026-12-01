/*
 * SPDX-License-Identifier: Apache-2.0
 */
package co.infinity.xparts.battery

import android.os.ServiceManager
import android.util.Log
import vendor.lineage.health.ChargingControlSupportedMode
import vendor.lineage.health.IChargingControl

object BypassChargingUtils {
    private const val TAG = "BypassChargingUtils"
    private val SERVICE_NAME = "${IChargingControl.DESCRIPTOR}/default"

    private fun getService(): IChargingControl? = runCatching {
        val binder = ServiceManager.waitForDeclaredService(SERVICE_NAME)
            ?: ServiceManager.getService(SERVICE_NAME)
        binder?.let { IChargingControl.Stub.asInterface(it) }
    }.onFailure {
        Log.e(TAG, "Failed to get IChargingControl service", it)
    }.getOrNull()

    fun isSupported(): Boolean = runCatching {
        val service = getService() ?: return false
        (service.supportedMode and ChargingControlSupportedMode.BYPASS) != 0
    }.onFailure {
        Log.e(TAG, "Failed to query charging control supported mode", it)
    }.getOrDefault(false)

    fun isBypassEnabled(): Boolean = runCatching {
        val service = getService() ?: return false
        !service.chargingEnabled
    }.onFailure {
        Log.e(TAG, "Failed to read charging enabled state", it)
    }.getOrDefault(false)

    fun setBypassEnabled(enabled: Boolean): Boolean = runCatching {
        val service = getService() ?: return false
        service.setChargingEnabled(!enabled)
        true
    }.onFailure {
        Log.e(TAG, "Failed to set bypass charging=$enabled", it)
    }.getOrDefault(false)
}
