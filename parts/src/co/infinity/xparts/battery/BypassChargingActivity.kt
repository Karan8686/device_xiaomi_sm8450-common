/*
 * SPDX-License-Identifier: Apache-2.0
 */
package co.infinity.xparts.battery

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Switch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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

class BypassChargingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val supported = remember { BypassChargingUtils.isSupported() }
            var enabled by remember {
                mutableStateOf(if (supported) BypassChargingUtils.isBypassEnabled() else false)
            }

            fun toggle(next: Boolean) {
                if (!supported) return
                if (BypassChargingUtils.setBypassEnabled(next)) {
                    enabled = BypassChargingUtils.isBypassEnabled()
                }
            }

            PartsTheme {
                PartsScaffold(
                    title = stringResource(R.string.bypass_charging_title),
                    onBack = { finish() }
                ) { padding ->
                    PartsScreen(Modifier.padding(padding)) {
                        PartsGroup(stringResource(R.string.bypass_charging_title)) {
                            item {
                                PartsRow(
                                    title = stringResource(R.string.bypass_charging_switch_title),
                                    summary = if (!supported) {
                                        stringResource(R.string.bypass_charging_unsupported)
                                    } else {
                                        stringResource(R.string.bypass_charging_switch_summary)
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
                                    PartsRow(
                                        title = stringResource(
                                            if (enabled) R.string.bypass_charging_status_on
                                            else R.string.bypass_charging_status_off
                                        )
                                    )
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
