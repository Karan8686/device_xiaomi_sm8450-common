/*
 * SPDX-License-Identifier: Apache-2.0
 */
package co.infinity.xparts.bluetooth

import android.bluetooth.BluetoothCodecConfig as C
import android.bluetooth.BluetoothCodecStatus
import android.content.Context
import android.os.UserHandle
import co.infinity.xparts.R
import kotlinx.coroutines.flow.MutableStateFlow

internal enum class AudioProfile(val title: Int, val summary: Int) {
    BALANCED(R.string.bt_audio_balanced, R.string.bt_audio_balanced_desc),
    QUALITY(R.string.bt_audio_quality, R.string.bt_audio_quality_desc),
    GAMING(R.string.bt_audio_gaming, R.string.bt_audio_gaming_desc),
    STABLE(R.string.bt_audio_stable, R.string.bt_audio_stable_desc),
    CUSTOM(R.string.bt_audio_custom, R.string.bt_audio_custom_desc)
}

internal data class AudioChoice(
    val profile: AudioProfile = AudioProfile.BALANCED,
    val codec: Int = -1,
    val rate: Int = 0,
    val bits: Int = 0,
    val ldac: Int = 1003
)

internal data class AudioState(
    val address: String? = null,
    val name: String = "",
    val current: C? = null,
    val capabilities: List<C> = emptyList(),
    val choice: AudioChoice = AudioChoice(),
    val message: Int = R.string.bt_audio_waiting
)

@Suppress("DEPRECATION")
internal object BluetoothAudioProfiles {
    val state = MutableStateFlow(AudioState())
    const val AUTO = -1
    const val LDAC = C.SOURCE_CODEC_TYPE_LDAC
    const val SBC = C.SOURCE_CODEC_TYPE_SBC
    private const val AAC = C.SOURCE_CODEC_TYPE_AAC
    private const val APTX = C.SOURCE_CODEC_TYPE_APTX
    private const val APTX_HD = C.SOURCE_CODEC_TYPE_APTX_HD
    const val LDAC_HIGH = 1000
    const val LDAC_STANDARD = 1001
    const val LDAC_STABLE = 1002
    const val LDAC_ADAPTIVE = 1003

    val rates = linkedMapOf(
        C.SAMPLE_RATE_44100 to "44.1 kHz", C.SAMPLE_RATE_48000 to "48 kHz",
        C.SAMPLE_RATE_88200 to "88.2 kHz", C.SAMPLE_RATE_96000 to "96 kHz",
        C.SAMPLE_RATE_176400 to "176.4 kHz", C.SAMPLE_RATE_192000 to "192 kHz")
    val depths = linkedMapOf(C.BITS_PER_SAMPLE_16 to "16-bit",
        C.BITS_PER_SAMPLE_24 to "24-bit", C.BITS_PER_SAMPLE_32 to "32-bit")
    fun owner() = UserHandle.myUserId() == UserHandle.USER_SYSTEM
    private fun prefs(context: Context) = context.getSharedPreferences("smart_bluetooth_audio", Context.MODE_PRIVATE)
    private fun key(address: String, field: String) = "$address:$field"

    fun read(context: Context, address: String): AudioChoice {
        val p = prefs(context)
        return AudioChoice(
            runCatching { AudioProfile.valueOf(p.getString(key(address, "profile"), "BALANCED")!!) }
                .getOrDefault(AudioProfile.BALANCED),
            p.getInt(key(address, "codec"), AUTO),
            p.getInt(key(address, "rate"), 0),
            p.getInt(key(address, "bits"), 0),
            p.getInt(key(address, "ldac"), LDAC_ADAPTIVE))
    }

    fun save(context: Context, address: String, choice: AudioChoice) {
        prefs(context).edit().putString(key(address, "profile"), choice.profile.name)
            .putInt(key(address, "codec"), choice.codec)
            .putInt(key(address, "rate"), choice.rate)
            .putInt(key(address, "bits"), choice.bits)
            .putInt(key(address, "ldac"), choice.ldac).apply()
    }

    fun forced(context: Context, address: String) = prefs(context).getInt(key(address, "forced"), AUTO)
    fun rememberForced(context: Context, address: String, codec: Int) {
        prefs(context).edit().putInt(key(address, "forced"), codec).apply()
    }

    fun codecName(c: C): String = c.extendedCodecType?.codecName ?: when (c.codecType) {
        SBC -> "SBC"
        AAC -> "AAC"
        APTX -> "aptX"
        APTX_HD -> "aptX HD"
        LDAC -> "LDAC"
        C.SOURCE_CODEC_TYPE_LC3 -> "LC3"
        C.SOURCE_CODEC_TYPE_OPUS -> "Opus"
        else -> "UNKNOWN CODEC(${c.codecType})"
    }
    fun known(c: C) = c.codecType in listOf(SBC, AAC, APTX, APTX_HD, LDAC,
        C.SOURCE_CODEC_TYPE_OPUS)

    fun request(cap: C, rate: Int, bits: Int, ldac: Int, priority: Int): C =
        C.Builder().setExtendedCodecType(cap.extendedCodecType)
            .setCodecPriority(priority).setSampleRate(rate).setBitsPerSample(bits)
            .setChannelMode(C.CHANNEL_MODE_NONE)
            .setCodecSpecific1(if (cap.codecType == LDAC) ldac.toLong() else 0L).build()

    private fun choose(mask: Int, vararg options: Int) =
        options.firstOrNull { mask and it != 0 } ?: 0

    fun desired(status: BluetoothCodecStatus, choice: AudioChoice): C? {
        val caps = status.codecsSelectableCapabilities.filter(::known)
        val current = status.codecConfig ?: return null
        if (choice.profile == AudioProfile.BALANCED) {
            if (current.codecType != LDAC) return null
            val cap = caps.firstOrNull { it.codecType == LDAC } ?: return null
            return request(cap, 0, 0, LDAC_ADAPTIVE, C.CODEC_PRIORITY_DEFAULT)
                .takeIf { status.isCodecConfigSelectable(it) }
        }
        val order = when (choice.profile) {
            AudioProfile.QUALITY -> listOf(LDAC, APTX_HD, AAC, APTX, SBC)
            AudioProfile.GAMING -> listOf(APTX, SBC, AAC, LDAC, APTX_HD)
            AudioProfile.STABLE -> listOf(LDAC, SBC, AAC, APTX, APTX_HD)
            AudioProfile.CUSTOM -> listOf(if (choice.codec == AUTO) current.codecType else choice.codec)
            else -> emptyList()
        }
        val ordered = order.flatMap { type -> caps.filter { it.codecType == type } }
        for (cap in ordered) {
            val hiRes = cap.codecType == LDAC || cap.codecType == APTX_HD
            val rate = when (choice.profile) {
                AudioProfile.QUALITY -> if (hiRes) choose(cap.sampleRate, C.SAMPLE_RATE_96000,
                    C.SAMPLE_RATE_88200, C.SAMPLE_RATE_48000, C.SAMPLE_RATE_44100) else 0
                AudioProfile.GAMING -> choose(cap.sampleRate, C.SAMPLE_RATE_48000, C.SAMPLE_RATE_44100)
                AudioProfile.STABLE -> choose(cap.sampleRate, C.SAMPLE_RATE_44100, C.SAMPLE_RATE_48000)
                AudioProfile.CUSTOM -> choice.rate
                else -> 0
            }
            val bits = when (choice.profile) {
                AudioProfile.QUALITY -> if (hiRes) choose(cap.bitsPerSample, C.BITS_PER_SAMPLE_24,
                    C.BITS_PER_SAMPLE_32, C.BITS_PER_SAMPLE_16) else 0
                AudioProfile.GAMING, AudioProfile.STABLE -> choose(cap.bitsPerSample, C.BITS_PER_SAMPLE_16)
                AudioProfile.CUSTOM -> choice.bits
                else -> 0
            }
            val ldac = when (choice.profile) {
                AudioProfile.QUALITY -> LDAC_HIGH
                AudioProfile.STABLE, AudioProfile.GAMING -> LDAC_STABLE
                AudioProfile.CUSTOM -> choice.ldac
                else -> LDAC_ADAPTIVE
            }
            val config = request(cap, rate, bits, ldac, C.CODEC_PRIORITY_HIGHEST)
            if (status.isCodecConfigSelectable(config)) return config
        }
        // A saved custom configuration may be invalid after a firmware or capability change.
        // Do not force an unselectable combination.
        return null
    }
}
