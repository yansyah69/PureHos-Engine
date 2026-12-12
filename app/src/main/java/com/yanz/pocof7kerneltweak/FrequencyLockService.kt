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
                    if (!KernelRepository.frequencyLockEnabled(applicationContext)) {
                        break
                    }
                    KernelRepository.applyLockedFrequencies(applicationContext)
                    KernelRepository.thermalGuardTick(applicationContext)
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

    private fun buildNotification(): Notification {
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
        return builder
            .setContentTitle("Kunci frekuensi CPU aktif")
            .setContentText("Menjaga batas frekuensi CPU pilihanmu tetap diterapkan.")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val NOTIFICATION_ID = 1001
    }
}
