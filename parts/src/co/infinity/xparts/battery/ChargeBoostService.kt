/*
 * SPDX-FileCopyrightText: The Evolution X Project
 * SPDX-License-Identifier: Apache-2.0
 */
package co.infinity.xparts.battery

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import java.util.concurrent.Executors

class ChargeBoostService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private var wired = false
    private var hot = true
    private var applied = false

    private fun allowed(): Boolean =
        wired && !hot && ChargeBoostUtils.isEnabled(this) && ChargeBoostUtils.normalCharging(this)

    private fun applyCurrent() {
        val shouldApply = allowed()
        ioExecutor.execute {
            if (shouldApply) {
                if (ChargeBoostUtils.applyBoost(true)) {
                    applied = true
                }
            } else if (applied || ChargeBoostUtils.isBoostActive()) {
                if (ChargeBoostUtils.applyBoost(false)) {
                    applied = false
                }
            }
        }
    }

    private val applyRunnable = Runnable { applyCurrent() }

    private fun scheduleApply() {
        handler.removeCallbacks(applyRunnable)
        applyRunnable.run()
        if (wired && !hot && ChargeBoostUtils.isEnabled(this)) {
            longArrayOf(2000L, 5000L, 12000L).forEach { delay ->
                handler.postDelayed(applyRunnable, delay)
            }
        }
    }

    private fun updateBattery(intent: Intent) {
        val wasWired = wired
        val wasHot = hot
        val plug = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        wired = BypassChargingUtils.isWiredPlugged(plug)
        val temp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        hot = when {
            temp <= 0 -> true
            temp >= ChargeBoostUtils.TEMP_HOT -> true
            temp <= ChargeBoostUtils.TEMP_RESUME -> false
            else -> hot
        }
        if (wasWired != wired || wasHot != hot) {
            scheduleApply()
        } else if (applied != allowed()) {
            applyCurrent()
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_BATTERY_CHANGED) {
                updateBattery(intent)
            } else {
                val state = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                if (state != null) updateBattery(state)
                if (intent.action == Intent.ACTION_POWER_DISCONNECTED) {
                    wired = false
                }
                scheduleApply()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        registerReceiver(receiver, filter)?.let { updateBattery(it) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        scheduleApply()
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(applyRunnable)
        if (applied) {
            ioExecutor.execute { ChargeBoostUtils.applyBoost(false) }
        }
        unregisterReceiver(receiver)
        ioExecutor.shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
