package com.yanz.pocof7kerneltweak

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import kotlin.concurrent.thread

/**
 * Keeps the user-selected CPU frequency limits applied. Some ROM power
 * services rewrite cpufreq limits after a tweak; re-applying every few
 * seconds is how kernel managers counter that. Runs only while the user
 * enables "Kunci frekuensi CPU" in the app.
 */
class FrequencyLockService : Service() {
    @Volatile
    private var running = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        AppLog.init(applicationContext)
        AppLog.log("lock", "FrequencyLockService dimulai")
        startForeground(NOTIFICATION_ID, buildNotification())
        if (!running) {
            running = true
            thread(name = "frequency-lock") {
                while (running) {
                    val lockOn =
                        KernelRepository.frequencyLockEnabled(applicationContext)
                    val lmkOn =
                        KernelRepository.lmkPreset(applicationContext) != null
                    if (!lockOn && !lmkOn) {
                        break
                    }
                    if (lockOn) {
                        KernelRepository.applyLockedFrequencies(applicationContext)
                    }
                    if (lmkOn) {
                        KernelRepository.enforceLmk(applicationContext)
                    }
                    KernelRepository.thermalGuardTick(applicationContext)
                    updateNotification()
                    try {
                        Thread.sleep(3000)
                    } catch (_: InterruptedException) {
                        break
                    }
                }
                running = false
                stopSelf()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        AppLog.init(applicationContext)
        AppLog.log("lock", "FrequencyLockService berhenti")
        running = false
        super.onDestroy()
    }

    private var lastNotificationText: String? = null

    private fun updateNotification() {
        try {
            val stats = KernelRepository.readDeviceStats(applicationContext)
            val notification = buildNotification(stats)
            val key = notification.extras
                .getCharSequence(Notification.EXTRA_TEXT)?.toString()
            if (key != lastNotificationText) {
                lastNotificationText = key
                getSystemService(NotificationManager::class.java)
                    .notify(NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {
            // Stats are decorative; never let them kill the lock loop.
        }
    }

    private fun buildNotification(stats: DeviceStats? = null): Notification {
        val channelId = "frequency_lock"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(channelId) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        channelId,
                        "Kunci frekuensi CPU",
                        NotificationManager.IMPORTANCE_LOW
                    )
                )
            }
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val battery = stats?.batteryPercent?.let { "$it%" } ?: "-"
        val cpuTemp = stats?.cpuTempCelsius?.let { "%.1f°C".format(it) } ?: "-"
        val cpuMhz = stats?.cpuMaxMhz?.let { "$it MHz" } ?: "-"
        val power = stats?.powerWatt?.let { "%.1f W".format(it) } ?: "-"
        val chargeInfo = if (stats?.charging == true) {
            val ma = stats.currentMa?.let { "${kotlin.math.abs(it)} mA" } ?: "-"
            "Mengisi $power ($ma)"
        } else {
            "Daya $power"
        }
        val title = "PureHos Engine • $battery • $cpuTemp"
        val text = "CPU $cpuMhz • Baterai $battery • $chargeInfo"
        val bigText = buildString {
            append("Baterai: $battery")
            stats?.batteryTempCelsius?.let { append(" (%.1f°C)".format(it)) }
            append("\nCPU: $cpuMhz, suhu $cpuTemp")
            append("\n$chargeInfo")
            stats?.batteryStatus?.let { append("\nStatus: $it") }
            append("\nKunci frekuensi CPU aktif")
        }
        return builder
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(bigText))
            .setSmallIcon(R.drawable.ic_stat_engine)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    companion object {
        private const val NOTIFICATION_ID = 1001
    }
}
