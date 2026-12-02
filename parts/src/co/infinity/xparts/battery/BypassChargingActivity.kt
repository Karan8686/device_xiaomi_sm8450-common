/*
 * SPDX-License-Identifier: Apache-2.0
 */
package co.infinity.xparts.battery

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import co.infinity.xparts.R
import co.infinity.xparts.bluetooth.PartsFooter
import co.infinity.xparts.bluetooth.PartsGroup
import co.infinity.xparts.bluetooth.PartsRow
import co.infinity.xparts.bluetooth.PartsScaffold
import co.infinity.xparts.bluetooth.PartsScreen
import co.infinity.xparts.bluetooth.PartsTheme
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.LottieConstants
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.airbnb.lottie.compose.rememberLottieComposition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class BypassChargingActivity : ComponentActivity() {
    private var wired by mutableStateOf(false)
    private var bypassRequested by mutableStateOf(false)
    private var bypassActive by mutableStateOf(false)
    private var writing by mutableStateOf(false)
    private val supported by lazy { BypassChargingUtils.isSupported() }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val plug = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
            wired = BypassChargingUtils.isWiredPlugged(plug)
            bypassRequested = BypassChargingUtils.isBypassRequested(this@BypassChargingActivity)
            bypassActive = wired && BypassChargingUtils.isBypassActive()
        }
    }

    override fun onStart() {
        super.onStart()
        if (supported) {
            wired = BypassChargingUtils.isWiredConnected(this)
            bypassRequested = BypassChargingUtils.isBypassRequested(this)
            bypassActive = wired && BypassChargingUtils.isBypassActive()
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
        if (!supported || writing) return
        writing = true
        lifecycleScope.launch {
            try {
                val success = withContext(Dispatchers.IO) {
                    BypassChargingUtils.setBypassEnabled(this@BypassChargingActivity, next)
                }
                bypassRequested = BypassChargingUtils.isBypassRequested(this@BypassChargingActivity)
                bypassActive = wired && BypassChargingUtils.isBypassActive()
                BypassChargingUtils.startService(this@BypassChargingActivity)
                if (!success) {
                    Toast.makeText(
                        this@BypassChargingActivity,
                        R.string.bypass_charging_failed,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } finally {
                writing = false
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val composition by rememberLottieComposition(
                LottieCompositionSpec.RawRes(R.raw.bypass_charging)
            )
            val animProgress by animateLottieCompositionAsState(
                composition = composition,
                iterations = LottieConstants.IterateForever,
                isPlaying = bypassActive
            )

            PartsTheme {
                PartsScaffold(
                    title = stringResource(R.string.bypass_charging_title),
                    onBack = { finish() }
                ) { padding ->
                    PartsScreen(Modifier.padding(padding)) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            shape = MaterialTheme.shapes.extraLarge,
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                LottieAnimation(
                                    composition = composition,
                                    progress = { if (bypassActive) animProgress else 0f },
                                    modifier = Modifier.size(220.dp)
                                )
                            }
                        }

                        PartsGroup(stringResource(R.string.bypass_charging_title)) {
                            val rowEnabled = supported && (wired || bypassRequested) && !writing
                            item {
                                PartsRow(
                                    title = stringResource(R.string.bypass_charging_switch_title),
                                    summary = when {
                                        !supported -> stringResource(R.string.bypass_charging_unsupported)
                                        wired || bypassRequested -> stringResource(R.string.bypass_charging_switch_summary)
                                        else -> stringResource(R.string.bypass_charging_unplugged)
                                    },
                                    enabled = rowEnabled,
                                    onClick = { toggle(!bypassRequested) },
                                    trailing = {
                                        Switch(
                                            checked = bypassRequested,
                                            onCheckedChange = { toggle(it) },
                                            enabled = rowEnabled
                                        )
                                    }
                                )
                            }
                            if (supported) {
                                item {
                                    val statusRes = when {
                                        bypassActive -> R.string.bypass_charging_status_on
                                        bypassRequested -> R.string.bypass_charging_status_waiting
                                        else -> R.string.bypass_charging_status_off
                                    }
                                    PartsRow(title = stringResource(statusRes))
                                }
                            }
                        }
                        PartsFooter(stringResource(R.string.bypass_charging_footer))
                    }
                }
            }
        }
    }
}
