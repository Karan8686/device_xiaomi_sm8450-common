/*
 * SPDX-License-Identifier: Apache-2.0
 */
package co.infinity.xparts.bluetooth

import android.bluetooth.BluetoothCodecConfig as C
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import co.infinity.xparts.R
import co.infinity.xparts.theme.XPartsTheme

@Suppress("DEPRECATION")
class BluetoothAudioProfileActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (BluetoothAudioProfiles.owner()) BluetoothAudioProfileService.start(this)
        setContent {
            val state by BluetoothAudioProfiles.state.collectAsState()
            val owner = BluetoothAudioProfiles.owner()
            var dialog by remember(state.address) { mutableStateOf("") }
            val choice = state.choice
            val current = state.current
            val caps = state.capabilities.filter(BluetoothAudioProfiles::known)
            val ready = owner && state.address != null && current != null &&
                caps.any { it.isMandatoryCodec }
            val auto = stringResource(R.string.bt_audio_automatic)
            val unknown = stringResource(R.string.bt_audio_unknown)
            val codecs = caps.distinctBy { it.codecType }.associate {
                it.codecType to BluetoothAudioProfiles.codecName(it)
            }
            val chosenType = if (choice.codec == BluetoothAudioProfiles.AUTO) current?.codecType
                else choice.codec
            val selectedCaps = caps.filter { it.codecType == chosenType }
            val rateOptions = linkedMapOf(0 to auto).apply {
                putAll(BluetoothAudioProfiles.rates.filterKeys { rate ->
                    selectedCaps.any { it.sampleRate and rate != 0 }
                })
            }
            val bitOptions = linkedMapOf(0 to auto).apply {
                putAll(BluetoothAudioProfiles.depths.filterKeys { bits ->
                    selectedCaps.any { it.bitsPerSample and bits != 0 }
                })
            }
            val ldacOptions = linkedMapOf(
                BluetoothAudioProfiles.LDAC_HIGH to stringResource(R.string.bt_audio_ldac_high),
                BluetoothAudioProfiles.LDAC_STANDARD to stringResource(R.string.bt_audio_ldac_standard),
                BluetoothAudioProfiles.LDAC_STABLE to stringResource(R.string.bt_audio_ldac_stable),
                BluetoothAudioProfiles.LDAC_ADAPTIVE to stringResource(R.string.bt_audio_ldac_adaptive))
            fun submit(next: AudioChoice) {
                val address = state.address ?: return
                if (ready) BluetoothAudioProfileService.select(this@BluetoothAudioProfileActivity, address, next)
            }
            PartsTheme {
                PartsScaffold(title = stringResource(R.string.bt_audio_title), onBack = { finish() }) { padding ->
                    PartsScreen(Modifier.padding(padding)) {
                        PartsGroup(stringResource(R.string.bt_audio_active)) {
                            item { PartsRow(state.name.ifEmpty { unknown },
                                summary = stringResource(state.message)) }
                            item { PartsRow(stringResource(R.string.bt_audio_negotiated),
                                summary = if (current == null) unknown else listOf(
                                    BluetoothAudioProfiles.codecName(current),
                                    BluetoothAudioProfiles.rates[current.sampleRate] ?: unknown,
                                    BluetoothAudioProfiles.depths[current.bitsPerSample] ?: unknown
                                ).joinToString(" • ")) }
                            if (current?.codecType == BluetoothAudioProfiles.LDAC) item {
                                PartsRow(stringResource(R.string.bt_audio_ldac),
                                    summary = ldacOptions[current.codecSpecific1.toInt()] ?: unknown)
                            }
                        }
                        PartsGroup(stringResource(R.string.bt_audio_profiles)) {
                            for (profile in AudioProfile.entries) item {
                                PartsRow(title = stringResource(profile.title),
                                    summary = stringResource(profile.summary), enabled = ready,
                                    onClick = { submit(choice.copy(profile = profile)) },
                                    trailing = { RadioButton(selected = choice.profile == profile,
                                        onClick = null, enabled = ready) })
                            }
                        }
                        if (choice.profile == AudioProfile.CUSTOM) {
                            PartsGroup(stringResource(R.string.bt_audio_custom_options)) {
                                item { PartsRow(stringResource(R.string.bt_audio_codec),
                                    summary = if (choice.codec == BluetoothAudioProfiles.AUTO) auto
                                        else codecs[choice.codec] ?: unknown,
                                    enabled = ready, onClick = { dialog = "codec" }) }
                                item { PartsRow(stringResource(R.string.bt_audio_rate),
                                    summary = rateOptions[choice.rate] ?: unknown,
                                    enabled = ready && selectedCaps.isNotEmpty(),
                                    onClick = { dialog = "rate" }) }
                                item { PartsRow(stringResource(R.string.bt_audio_bits),
                                    summary = bitOptions[choice.bits] ?: unknown,
                                    enabled = ready && selectedCaps.isNotEmpty(),
                                    onClick = { dialog = "bits" }) }
                                if (chosenType == BluetoothAudioProfiles.LDAC) item {
                                    PartsRow(stringResource(R.string.bt_audio_ldac),
                                        summary = ldacOptions[choice.ldac] ?: unknown,
                                        enabled = ready, onClick = { dialog = "ldac" })
                                }
                            }
                        }
                        PartsFooter(stringResource(if (owner) R.string.bt_audio_footer else R.string.bt_audio_owner))
                    }
                }
                if (dialog.isNotEmpty() && ready && choice.profile == AudioProfile.CUSTOM) {
                    val options = when (dialog) {
                        "codec" -> linkedMapOf(BluetoothAudioProfiles.AUTO to auto).apply { putAll(codecs) }
                        "rate" -> rateOptions
                        "bits" -> bitOptions
                        else -> ldacOptions
                    }
                    val title = when (dialog) {
                        "codec" -> R.string.bt_audio_codec
                        "rate" -> R.string.bt_audio_rate
                        "bits" -> R.string.bt_audio_bits
                        else -> R.string.bt_audio_ldac
                    }
                    val selected = when (dialog) {
                        "codec" -> choice.codec
                        "rate" -> choice.rate
                        "bits" -> choice.bits
                        else -> choice.ldac
                    }
                    AlertDialog(onDismissRequest = { dialog = "" },
                        title = { Text(stringResource(title)) },
                        text = {
                            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                                options.forEach { (value, label) ->
                                    PartsRow(label, onClick = {
                                        val next = when (dialog) {
                                            "codec" -> choice.copy(codec = value, rate = 0, bits = 0)
                                            "rate" -> choice.copy(rate = value)
                                            "bits" -> choice.copy(bits = value)
                                            else -> choice.copy(ldac = value)
                                        }
                                        dialog = ""
                                        submit(next)
                                    }, trailing = { RadioButton(selected = selected == value, onClick = null) })
                                }
                            }
                        },
                        confirmButton = { TextButton(onClick = { dialog = "" }) {
                            Text(stringResource(R.string.bt_audio_close))
                        } })
                }
            }
        }
    }
}
