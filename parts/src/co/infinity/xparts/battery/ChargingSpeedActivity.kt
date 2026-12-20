/*
 * SPDX-License-Identifier: Apache-2.0
 */
package co.infinity.xparts.battery

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.lifecycleScope
import co.infinity.xparts.R
import co.infinity.xparts.battery.ChargingSpeedUtils.ChargingSpeed
import co.infinity.xparts.bluetooth.PartsFooter
import co.infinity.xparts.bluetooth.PartsGroup
import co.infinity.xparts.bluetooth.PartsRow
import co.infinity.xparts.bluetooth.PartsScaffold
import co.infinity.xparts.bluetooth.PartsScreen
import co.infinity.xparts.bluetooth.PartsTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ChargingSpeedActivity : ComponentActivity() {
    private var selectedSpeed by mutableStateOf(ChargingSpeed.SUPER_FAST)
    private var writing by mutableStateOf(false)
    private val supported by lazy { ChargingSpeedUtils.isSupported() }

    override fun onStart() {
        super.onStart()
        selectedSpeed = ChargingSpeedUtils.getSpeed(this)
    }

    private fun selectSpeed(speed: ChargingSpeed) {
        if (!supported || writing || speed == selectedSpeed) return
        writing = true
        lifecycleScope.launch {
            try {
                val success = withContext(Dispatchers.IO) {
                    ChargingSpeedUtils.setSpeed(this@ChargingSpeedActivity, speed)
                }
                if (success) {
                    selectedSpeed = speed
                } else {
                    Toast.makeText(
                        this@ChargingSpeedActivity,
                        R.string.charging_speed_failed,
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
            PartsTheme {
                PartsScaffold(
                    title = stringResource(R.string.charging_speed_title),
                    onBack = { finish() }
                ) { padding ->
                    PartsScreen(Modifier.padding(padding)) {
                        PartsGroup(stringResource(R.string.charging_speed_title)) {
                            if (!supported) {
                                item {
                                    PartsRow(
                                        title = stringResource(R.string.charging_speed_title),
                                        summary = stringResource(R.string.charging_speed_unsupported),
                                        enabled = false
                                    )
                                }
                            } else {
                                val rowEnabled = !writing
                                val options = listOf(
                                    Triple(
                                        ChargingSpeed.SLOW,
                                        R.string.charging_speed_slow_title,
                                        R.string.charging_speed_slow_summary
                                    ),
                                    Triple(
                                        ChargingSpeed.FAST,
                                        R.string.charging_speed_fast_title,
                                        R.string.charging_speed_fast_summary
                                    ),
                                    Triple(
                                        ChargingSpeed.SUPER_FAST,
                                        R.string.charging_speed_super_fast_title,
                                        R.string.charging_speed_super_fast_summary
                                    )
                                )
                                options.forEach { (speed, titleRes, summaryRes) ->
                                    item {
                                        val isSelected = selectedSpeed == speed
                                        PartsRow(
                                            title = stringResource(titleRes),
                                            summary = stringResource(summaryRes),
                                            enabled = rowEnabled,
                                            onClick = { selectSpeed(speed) },
                                            trailing = {
                                                RadioButton(
                                                    selected = isSelected,
                                                    onClick = { selectSpeed(speed) },
                                                    enabled = rowEnabled
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        PartsFooter(stringResource(R.string.charging_speed_footer))
                    }
                }
            }
        }
    }
}
