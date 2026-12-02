/*
 * SPDX-FileCopyrightText: The Evolution X Project
 * SPDX-License-Identifier: Apache-2.0
 */
package co.infinity.xparts.battery

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Switch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import co.infinity.xparts.R
import co.infinity.xparts.bluetooth.PartsFooter
import co.infinity.xparts.bluetooth.PartsGroup
import co.infinity.xparts.bluetooth.PartsRow
import co.infinity.xparts.bluetooth.PartsScaffold
import co.infinity.xparts.bluetooth.PartsScreen
import co.infinity.xparts.bluetooth.PartsTheme

class ChargeBoostActivity : ComponentActivity() {
    private var wired by mutableStateOf(false)
    private var hot by mutableStateOf(false)
    private var enabled by mutableStateOf(false)
    private var active by mutableStateOf(false)
    private var bypassActive by mutableStateOf(false)
    private val supported by lazy { ChargeBoostUtils.isSupported() }

    private fun refreshState(intent: Intent? = null) {
        val state = intent ?: registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val plug = state?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val temp = state?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        wired = BypassChargingUtils.isWiredPlugged(plug)
        hot = temp >= ChargeBoostUtils.TEMP_HOT || (hot && temp > ChargeBoostUtils.TEMP_RESUME)
        enabled = ChargeBoostUtils.isEnabled(this)
        bypassActive = BypassChargingUtils.isBypassRequested(this) || BypassChargingUtils.isBypassActive()
        active = wired && enabled && !hot && !bypassActive && ChargeBoostUtils.isBoostActive()
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            refreshState(intent)
        }
    }

    override fun onStart() {
        super.onStart()
        if (supported) {
            refreshState()
            registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }
    }

    override fun onStop() {
        if (supported) {
            unregisterReceiver(batteryReceiver)
        }
        super.onStop()
    }

    private fun toggle(next: Boolean) {
        if (!supported) return
        ChargeBoostUtils.setEnabled(this, next)
        refreshState()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PartsTheme {
                PartsScaffold(
                    title = stringResource(R.string.charge_boost_title),
                    onBack = { finish() }
                ) { padding ->
                    PartsScreen(Modifier.padding(padding)) {
                        PartsGroup(stringResource(R.string.charge_boost_title)) {
                            item {
                                PartsRow(
                                    title = stringResource(R.string.charge_boost_switch_title),
                                    summary = if (supported) {
                                        stringResource(R.string.charge_boost_switch_summary)
                                    } else {
                                        stringResource(R.string.charge_boost_unsupported)
                                    },
                                    enabled = supported,
                                    onClick = { toggle(!enabled) },
                                    trailing = {
                                        Switch(
                                            checked = enabled,
                                            onCheckedChange = { toggle(it) },
                                            enabled = supported
                                        )
                                    }
                                )
                            }
                            if (supported) {
                                item {
                                    val statusRes = when {
                                        !enabled -> R.string.charge_boost_status_off
                                        bypassActive -> R.string.charge_boost_status_bypass
                                        !wired -> R.string.charge_boost_status_waiting
                                        hot -> R.string.charge_boost_status_hot
                                        active -> R.string.charge_boost_status_on
                                        else -> R.string.charge_boost_status_waiting
                                    }
                                    PartsRow(title = stringResource(statusRes))
                                }
                            }
                        }
                        PartsFooter(stringResource(R.string.charge_boost_footer))
                    }
                }
            }
        }
    }
}
