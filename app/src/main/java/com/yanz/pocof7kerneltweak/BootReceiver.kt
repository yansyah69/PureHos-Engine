package com.yanz.pocof7kerneltweak

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlin.concurrent.thread

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val lockEnabled = KernelRepository.frequencyLockEnabled(context)
        if (!KernelRepository.applyOnBoot(context) && !lockEnabled) return
        val profile = KernelRepository.lastProfile(context)
        val pending = goAsync()
        thread {
            try {
                // Give the system and root manager a moment to settle.
                Thread.sleep(5000)
                if (profile != null && KernelRepository.applyOnBoot(context)) {
                    KernelRepository.applyProfile(context.applicationContext, profile)
                }
                if (lockEnabled) {
                    KernelRepository.applyLockedFrequencies(context.applicationContext)
                    try {
                        val serviceIntent = Intent(
                            context, FrequencyLockService::class.java
                        )
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                            context.startForegroundService(serviceIntent)
                        } else {
                            context.startService(serviceIntent)
                        }
                    } catch (_: Exception) {
                        // Some ROMs block FGS start from boot; opening the
                        // app and toggling the lock restarts the service.
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
