package com.yanz.pocof7kerneltweak

import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * PureHos Engine: the single entry point the UI talks to.
 *
 * The engine owns the tweak lifecycle on this device: profile modes,
 * frequency lock enforcement, thermal guard, and diagnostics. Kernel
 * sysfs details stay in KernelRepository; root access stays in RootShell
 * behind its whitelist.
 */
object PureHosEngine {
    const val NAME = "PureHos Engine"

    data class Status(
        val rootActive: Boolean,
        val mode: String,
        val frequencyLock: Boolean,
        val thermalGuard: Boolean,
        val thermalThresholdC: Int
    )

    fun status(context: Context, state: KernelState?): Status = Status(
        rootActive = state?.rootAvailable ?: RootShell.isRootAvailable(),
        mode = KernelRepository.lastProfile(context)?.label ?: "Kustom",
        frequencyLock = KernelRepository.frequencyLockEnabled(context),
        thermalGuard = KernelRepository.thermalGuardEnabled(context),
        thermalThresholdC = KernelRepository.thermalGuardThreshold(context)
    )

    fun loadState(): KernelState = KernelRepository.load()

    fun applyProfile(context: Context, state: KernelState, profile: Profile): Boolean {
        val ok = KernelRepository.applyProfile(context, profile, state) > 0
        if (ok && KernelRepository.frequencyLockEnabled(context)) {
            KernelRepository.saveLockedFrequencies(context, KernelRepository.load())
        }
        AppLog.init(context)
        AppLog.log("engine", "Mode ${profile.label} diterapkan=$ok")
        return ok
    }

    fun setCpuFrequencies(
        context: Context,
        state: KernelState,
        policy: CpuPolicy,
        minKhz: Long,
        maxKhz: Long
    ): Boolean {
        val ok = KernelRepository.setCpuFrequencies(context, state, policy, minKhz, maxKhz)
        if (ok && KernelRepository.frequencyLockEnabled(context)) {
            KernelRepository.updateLockedFrequency(context, policy.path, minKhz, maxKhz)
        }
        return ok
    }

    fun setFrequencyLock(context: Context, enabled: Boolean, state: KernelState?) {
        KernelRepository.setFrequencyLockEnabled(context, enabled)
        if (enabled) {
            if (state != null) KernelRepository.saveLockedFrequencies(context, state)
            startLockService(context)
        } else {
            context.stopService(Intent(context, FrequencyLockService::class.java))
        }
        AppLog.init(context)
        AppLog.log("engine", "Kunci frekuensi=$enabled")
    }

    fun ensureLockServiceRunning(context: Context) {
        if (KernelRepository.frequencyLockEnabled(context)) {
            startLockService(context)
            AppLog.init(context)
            AppLog.log("engine", "Layanan kunci dipastikan berjalan")
        }
    }

    private fun startLockService(context: Context) {
        val intent = Intent(context, FrequencyLockService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    fun setThermalGuard(
        context: Context,
        enabled: Boolean,
        thresholdC: Int,
        state: KernelState?
    ) {
        KernelRepository.setThermalGuard(context, enabled, thresholdC, state)
        if (enabled && !KernelRepository.frequencyLockEnabled(context)) {
            setFrequencyLock(context, true, state)
        }
    }

    fun restoreOriginal(context: Context): Boolean =
        KernelRepository.restore(context) > 0

    fun diagnostics(context: Context): String =
        KernelRepository.collectDiagnostics(context)
}
