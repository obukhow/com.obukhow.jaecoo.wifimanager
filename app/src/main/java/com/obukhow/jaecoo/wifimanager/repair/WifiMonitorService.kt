package com.obukhow.jaecoo.wifimanager.repair

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.obukhow.jaecoo.wifimanager.R
import com.obukhow.jaecoo.wifimanager.WifiManagerActivity
import com.obukhow.jaecoo.wifimanager.wifi.CancelledException
import com.obukhow.jaecoo.wifimanager.wifi.WifiController
import com.obukhow.jaecoo.wifimanager.wifi.WifiMonitorPrefs
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Keeps Wi-Fi enabled on head units that drop STA when SoftAP races
 * (same idea as wifihelper repair, including Desay sleep/wake signals).
 */
class WifiMonitorService : Service() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val cancelled = AtomicBoolean(false)
    private var monitoring = false
    private var carSignalsRegistered = false

    private val carSignalReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_DESAY_DISCONNECT_WIFI -> {
                    WifiMonitorPrefs.setSuppressedForSleep(this@WifiMonitorService, true)
                    monitoring = false
                    mainHandler.removeCallbacks(tick)
                }
                ACTION_DESAY_RESTORE_WIFI -> {
                    WifiMonitorPrefs.setSuppressedForSleep(this@WifiMonitorService, false)
                    if (WifiMonitorPrefs.isMonitoringEnabled(this@WifiMonitorService)) {
                        monitoring = true
                        schedule(2_000)
                    }
                }
            }
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            if (!monitoring || cancelled.get()) return
            worker.execute {
                try {
                    if (!WifiMonitorPrefs.shouldAutoEnable(this@WifiMonitorService)) {
                        schedule(30_000)
                        return@execute
                    }
                    val controller = WifiController(this@WifiMonitorService, cancelled)
                    val wifi = getSystemService(WIFI_SERVICE) as WifiManager
                    when (wifi.wifiState) {
                        WifiManager.WIFI_STATE_ENABLED,
                        WifiManager.WIFI_STATE_ENABLING,
                        -> schedule(30_000)
                        WifiManager.WIFI_STATE_DISABLED,
                        WifiManager.WIFI_STATE_UNKNOWN,
                        -> {
                            controller.enableWifiWithHotspotDance()
                            schedule(2_000)
                        }
                        else -> schedule(5_000)
                    }
                } catch (_: CancelledException) {
                } catch (_: Exception) {
                    schedule(5_000)
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        if (!carSignalsRegistered) {
            val filter = IntentFilter().apply {
                addAction(ACTION_DESAY_DISCONNECT_WIFI)
                addAction(ACTION_DESAY_RESTORE_WIFI)
            }
            ContextCompat.registerReceiver(this, carSignalReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
            carSignalsRegistered = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP, ACTION_SUSPEND_FOR_SLEEP -> {
                if (intent.action == ACTION_SUSPEND_FOR_SLEEP) {
                    WifiMonitorPrefs.setSuppressedForSleep(this, true)
                }
                monitoring = false
                mainHandler.removeCallbacks(tick)
                if (intent.action == ACTION_STOP) {
                    WifiMonitorPrefs.setMonitoringEnabled(this, false)
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
            ACTION_RESUME_AFTER_SLEEP -> {
                WifiMonitorPrefs.setSuppressedForSleep(this, false)
                WifiMonitorPrefs.setMonitoringEnabled(this, true)
                monitoring = true
                startForeground(NOTIF_ID, buildNotification())
                schedule(2_000)
            }
            ACTION_CHECK_WIFI_NOW -> {
                monitoring = true
                startForeground(NOTIF_ID, buildNotification())
                schedule(0)
            }
            else -> {
                WifiMonitorPrefs.setMonitoringEnabled(this, true)
                monitoring = true
                startForeground(NOTIF_ID, buildNotification())
                schedule(1_000)
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        cancelled.set(true)
        monitoring = false
        mainHandler.removeCallbacks(tick)
        if (carSignalsRegistered) {
            unregisterReceiver(carSignalReceiver)
            carSignalsRegistered = false
        }
        worker.shutdownNow()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun schedule(delayMs: Long) {
        mainHandler.removeCallbacks(tick)
        if (monitoring && !cancelled.get()) {
            mainHandler.postDelayed(tick, delayMs)
        }
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                getString(R.string.wifi_monitor_channel),
                NotificationManager.IMPORTANCE_LOW,
            ),
        )
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, WifiManagerActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.wifi_monitor_notification))
            .setSmallIcon(R.drawable.ic_wifi)
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val ACTION_ENSURE = "com.obukhow.jaecoo.wifimanager.action.ENSURE_MONITOR"
        const val ACTION_STOP = "com.obukhow.jaecoo.wifimanager.action.STOP_MONITOR"
        const val ACTION_SUSPEND_FOR_SLEEP = "com.obukhow.jaecoo.wifimanager.action.SUSPEND_FOR_SLEEP"
        const val ACTION_RESUME_AFTER_SLEEP = "com.obukhow.jaecoo.wifimanager.action.RESUME_AFTER_SLEEP"
        const val ACTION_CHECK_WIFI_NOW = "com.obukhow.jaecoo.wifimanager.action.CHECK_WIFI_NOW"

        // Desay / Chery head-unit car signals (same as wifihelper).
        private const val ACTION_DESAY_DISCONNECT_WIFI = "dsv.intent.action.carsignal.DISCONNECT_WIFI"
        private const val ACTION_DESAY_RESTORE_WIFI = "dsv.intent.action.carsignal.RESTORE_WIFI"

        private const val CHANNEL_ID = "wifi_monitor"
        private const val NOTIF_ID = 42
    }
}
