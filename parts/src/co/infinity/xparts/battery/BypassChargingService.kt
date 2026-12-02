/*
 * SPDX-FileCopyrightText: The LineageOS Project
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

class BypassChargingService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private var wired = false

    private val restoreRunnable = Runnable {
        if (!wired || !BypassChargingUtils.isBypassRequested(this)) return@Runnable
        ioExecutor.execute {
            BypassChargingUtils.restoreIfRequested(this)
        }
    }

    private fun scheduleRestore() {
        handler.removeCallbacks(restoreRunnable)
        restoreRunnable.run()
        if (wired && BypassChargingUtils.isBypassRequested(this)) {
            longArrayOf(2000L, 5000L, 12000L).forEach { delay ->
                handler.postDelayed(restoreRunnable, delay)
            }
        }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val plug = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
            val wasWired = wired
            wired = BypassChargingUtils.isWiredPlugged(plug)
            if (wired && (!wasWired || BypassChargingUtils.isBypassRequested(context))) {
                scheduleRestore()
            } else if (!wired) {
                handler.removeCallbacks(restoreRunnable)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (BypassChargingUtils.isWiredConnected(this)) {
            wired = true
            scheduleRestore()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(restoreRunnable)
        unregisterReceiver(batteryReceiver)
        ioExecutor.shutdownNow()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
