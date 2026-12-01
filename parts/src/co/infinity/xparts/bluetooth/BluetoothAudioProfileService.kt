/*
 * SPDX-License-Identifier: Apache-2.0
 */
package co.infinity.xparts.bluetooth

import android.app.Service
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothCodecConfig as C
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.Log
import co.infinity.xparts.R

@Suppress("DEPRECATION")
class BluetoothAudioProfileService : Service() {
    private lateinit var worker: Handler
    private lateinit var thread: HandlerThread
    private var adapter: BluetoothAdapter? = null
    private var a2dp: BluetoothA2dp? = null
    @Volatile private var destroyed = false
    private var active: String? = null
    private var pending = false
    private var attempts = 0
    private var message = R.string.bt_audio_waiting

    private val refreshTask = Runnable { refresh() }
    private fun schedule(delay: Long = 0) {
        worker.removeCallbacks(refreshTask)
        worker.postDelayed(refreshTask, delay)
    }

    private val listener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile != BluetoothProfile.A2DP) return
            if (destroyed) {
                adapter?.closeProfileProxy(profile, proxy)
                return
            }
            worker.post {
                if (destroyed) {
                    adapter?.closeProfileProxy(profile, proxy)
                    return@post
                }
                a2dp = proxy as BluetoothA2dp
                active = null
                schedule()
            }
        }
        override fun onServiceDisconnected(profile: Int) {
            if (profile == BluetoothProfile.A2DP && !destroyed) worker.post {
                a2dp = null
                active = null
                BluetoothAudioProfiles.state.value = AudioState()
            }
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!destroyed) worker.post { schedule(150) }
        }
    }

    override fun onCreate() {
        super.onCreate()
        thread = HandlerThread("SmartBluetoothAudio").apply { start() }
        worker = Handler(thread.looper)
        if (!BluetoothAudioProfiles.owner()) { stopSelf(); return }
        adapter = getSystemService(BluetoothManager::class.java)?.adapter
        registerReceiver(receiver, IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(BluetoothA2dp.ACTION_ACTIVE_DEVICE_CHANGED)
            addAction(BluetoothA2dp.ACTION_CODEC_CONFIG_CHANGED)
        }, android.Manifest.permission.BLUETOOTH_PRIVILEGED, null, Context.RECEIVER_EXPORTED)
        runCatching { adapter?.getProfileProxy(this, listener, BluetoothProfile.A2DP) }
            .onFailure { Log.w(TAG, "Cannot obtain A2DP proxy", it) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!BluetoothAudioProfiles.owner()) return START_NOT_STICKY
        worker.post {
            if (destroyed) return@post
            if (intent?.action == ACTION_SELECT) {
                val address = intent.getStringExtra(EXTRA_ADDRESS)
                val profile = runCatching { AudioProfile.valueOf(intent.getStringExtra(EXTRA_PROFILE) ?: "") }.getOrNull()
                val device = runCatching {
                    adapter?.getActiveDevices(BluetoothProfile.A2DP)?.firstOrNull()
                }.getOrNull()
                if (address != null && device?.address == address && profile != null) {
                    val previous = BluetoothAudioProfiles.read(this, address)
                    val choice = AudioChoice(profile,
                        intent.getIntExtra(EXTRA_CODEC, previous.codec),
                        intent.getIntExtra(EXTRA_RATE, previous.rate),
                        intent.getIntExtra(EXTRA_BITS, previous.bits),
                        intent.getIntExtra(EXTRA_LDAC, previous.ldac))
                    BluetoothAudioProfiles.save(this, address, choice)
                    pending = true
                    attempts = 0
                }
            }
            schedule()
        }
        return START_STICKY
    }

    private fun refresh() {
        if (destroyed) return
        try {
            val proxy = a2dp
            val device = if (adapter?.isEnabled == true) {
                adapter?.getActiveDevices(BluetoothProfile.A2DP)?.firstOrNull()
            } else null
            if (proxy == null || device == null) {
                active = null
                pending = false
                BluetoothAudioProfiles.state.value = AudioState()
                return
            }
            val address = device.address
            if (active != address) {
                active = address
                pending = true
                attempts = 0
                message = R.string.bt_audio_waiting
            }
            val choice = BluetoothAudioProfiles.read(this, address)
            val status = proxy.getCodecStatus(device)
            val caps = status?.codecsSelectableCapabilities.orEmpty()
            val current = status?.codecConfig
            if (status == null || current == null || caps.none { it.isMandatoryCodec }) {
                BluetoothAudioProfiles.state.value = AudioState(address, device.name ?: address,
                    current, caps, choice, R.string.bt_audio_negotiating)
                if (pending && attempts++ < 5) schedule(600)
                return
            }
            if (pending) {
                pending = false
                val lastForced = BluetoothAudioProfiles.forced(this, address)
                // Reset a previous explicit preference before applying a different one.
                if (lastForced != BluetoothAudioProfiles.AUTO &&
                    (choice.profile == AudioProfile.BALANCED || current.codecType == lastForced)) {
                    caps.firstOrNull { it.codecType == lastForced }?.let { cap ->
                        proxy.setCodecConfigPreference(device, BluetoothAudioProfiles.request(
                            cap, 0, 0, BluetoothAudioProfiles.LDAC_ADAPTIVE, C.CODEC_PRIORITY_DEFAULT))
                    }
                }
                val request = BluetoothAudioProfiles.desired(status, choice)
                if (request != null) {
                    proxy.setCodecConfigPreference(device, request)
                    BluetoothAudioProfiles.rememberForced(this, address,
                        if (choice.profile == AudioProfile.BALANCED) BluetoothAudioProfiles.AUTO else request.codecType)
                    message = R.string.bt_audio_requested
                } else {
                    BluetoothAudioProfiles.rememberForced(this, address, BluetoothAudioProfiles.AUTO)
                    message = if (choice.profile == AudioProfile.BALANCED)
                        R.string.bt_audio_auto else R.string.bt_audio_unavailable
                }
                // Re-read negotiated status once. Codec broadcasts also refresh the display,
                // but never continuously force a codec when the stack chooses a fallback.
                schedule(1000)
            }
            BluetoothAudioProfiles.state.value = AudioState(address, device.name ?: address,
                current, caps, choice, message)
        } catch (e: Exception) {
            Log.w(TAG, "Bluetooth audio profile unavailable", e)
            pending = false
            BluetoothAudioProfiles.state.value = AudioState(message = R.string.bt_audio_error)
        }
    }

    override fun onDestroy() {
        destroyed = true
        runCatching { unregisterReceiver(receiver) }
        worker.removeCallbacksAndMessages(null)
        worker.post {
            a2dp?.let { adapter?.closeProfileProxy(BluetoothProfile.A2DP, it) }
            a2dp = null
        }
        thread.quitSafely()
        BluetoothAudioProfiles.state.value = AudioState()
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "SmartBluetoothAudio"
        private const val ACTION_SELECT = "co.infinity.xparts.bluetooth.SELECT"
        private const val EXTRA_ADDRESS = "address"
        private const val EXTRA_PROFILE = "profile"
        private const val EXTRA_CODEC = "codec"
        private const val EXTRA_RATE = "rate"
        private const val EXTRA_BITS = "bits"
        private const val EXTRA_LDAC = "ldac"

        @JvmStatic fun start(context: Context) {
            if (BluetoothAudioProfiles.owner()) context.startService(Intent(context, BluetoothAudioProfileService::class.java))
        }
        internal fun select(context: Context, address: String, choice: AudioChoice) {
            if (!BluetoothAudioProfiles.owner()) return
            context.startService(Intent(context, BluetoothAudioProfileService::class.java).apply {
                action = ACTION_SELECT
                putExtra(EXTRA_ADDRESS, address)
                putExtra(EXTRA_PROFILE, choice.profile.name)
                putExtra(EXTRA_CODEC, choice.codec)
                putExtra(EXTRA_RATE, choice.rate)
                putExtra(EXTRA_BITS, choice.bits)
                putExtra(EXTRA_LDAC, choice.ldac)
            })
        }
    }
}
