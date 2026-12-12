package com.yanz.pocof7kerneltweak

import android.content.Context
import android.os.Build

data class CpuPolicy(
    val name: String,
    val path: String,
    val governor: String?,
    val availableGovernors: List<String>,
    val minFreqKhz: Long?,
    val maxFreqKhz: Long?,
    val availableFreqsKhz: List<Long>
)

data class IoDevice(
    val name: String,
    val path: String,
    val currentScheduler: String?,
    val availableSchedulers: List<String>
)

data class KernelState(
    val rootAvailable: Boolean,
    val selinux: String,
    val device: String,
    val romDisplay: String,
    val kernelVersion: String,
    val policies: List<CpuPolicy>,
    val gpuPath: String?,
    val gpuGovernor: String?,
    val gpuAvailableGovernors: List<String>,
    val gpuMinFreqHz: Long? = null,
    val gpuMaxFreqHz: Long? = null,
    val gpuAvailableFreqsHz: List<Long> = emptyList(),
    val thermalMessage: Map<String, String?> = emptyMap(),
    val ioDevices: List<IoDevice>,
    val swappiness: Int?,
    val maxThermalCelsius: Double?,
    val thermalZones: List<ThermalZone> = emptyList(),
    val coolingDevices: List<CoolingDevice> = emptyList()
)

data class SystemTweaks(
    val minFreeKb: Int?,
    val watermarkScaleFactor: Int?,
    val vfsCachePressure: Int?,
    val panicSeconds: Int?,
    val panicOnOops: Boolean?,
    val bypassNode: String?,
    val bypassActive: Boolean
)

data class DeviceStats(
    val batteryPercent: Int?,
    val batteryTempCelsius: Double?,
    val cpuTempCelsius: Double?,
    val cpuMaxMhz: Int?,
    val powerWatt: Double?,
    val currentMa: Int?,
    val charging: Boolean,
    val batteryStatus: String?
)

data class ThermalZone(
    val name: String,
    val type: String?,
    val tempCelsius: Double?,
    val mode: String?,
    val policy: String?
)

data class CoolingDevice(
    val name: String,
    val type: String?,
    val curState: String?,
    val maxState: String?
)

data class MonitorSample(
    val timestampMs: Long,
    val cpuFreqMhz: Map<String, Int?>,
    val maxThermalCelsius: Double?,
    val gpuFreqMhz: Int?
)

enum class Profile(val label: String) {
    BATTERY("Hemat Baterai"),
    BALANCED("Seimbang"),
    PERFORMANCE("Performa")
}

object KernelRepository {
    private const val PREFS = "kernel_tweak"
    private const val KEY_BACKUP = "original_values"
    private const val KEY_PROFILE = "last_profile"
    private const val KEY_APPLY_ON_BOOT = "apply_on_boot"
    private const val KEY_FREQ_LOCK = "frequency_lock_enabled"
    private const val KEY_LOCKED_FREQS = "locked_frequencies"
    private const val KEY_THERMAL_GUARD = "thermal_guard_enabled"
    private const val KEY_THERMAL_THRESHOLD = "thermal_guard_threshold_c"
    private const val KEY_THERMAL_CAPS = "thermal_guard_caps"
    private const val KEY_THERMAL_ACTIVE = "thermal_guard_active"

    fun load(): KernelState {
        val root = RootShell.isRootAvailable()
        val policyBase = "/sys/devices/system/cpu/cpufreq"
        val policies = RootShell.listDir(policyBase)
            .filter { it.startsWith("policy") }
            .map { name ->
                val path = "$policyBase/$name"
                CpuPolicy(
                    name = name,
                    path = path,
                    governor = RootShell.read("$path/scaling_governor"),
                    availableGovernors = splitWords(
                        RootShell.read("$path/scaling_available_governors")
                    ),
                    minFreqKhz = RootShell.read("$path/scaling_min_freq")?.toLongOrNull(),
                    maxFreqKhz = RootShell.read("$path/scaling_max_freq")?.toLongOrNull(),
                    availableFreqsKhz = splitWords(
                        RootShell.read("$path/scaling_available_frequencies")
                    ).mapNotNull { it.toLongOrNull() }.sorted()
                )
            }

        val gpuPath = detectGpuPath()
        val ioDevices = RootShell.listDir("/sys/block")
            .filter { name ->
                name.startsWith("sd") || name.startsWith("mmcblk") || name.startsWith("nvme")
            }
            .mapNotNull { name ->
                val path = "/sys/block/$name/queue/scheduler"
                val raw = RootShell.read(path) ?: return@mapNotNull null
                val current = Regex("\\[([^]]+)]").find(raw)?.groupValues?.get(1)
                val available = raw.replace("[", "").replace("]", "")
                    .split(Regex("\\s+")).filter { it.isNotBlank() }
                IoDevice(name, path, current, available)
            }

        return KernelState(
            rootAvailable = root,
            selinux = if (root) RootShell.selinuxStatus() else "tidak diketahui",
            device = "${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})",
            romDisplay = Build.DISPLAY ?: "tidak diketahui",
            kernelVersion = System.getProperty("os.version") ?: "tidak diketahui",
            policies = policies,
            gpuPath = gpuPath,
            gpuGovernor = gpuPath?.let { RootShell.read("$it/governor") },
            gpuAvailableGovernors = gpuPath?.let {
                splitWords(RootShell.read("$it/available_governors"))
            } ?: emptyList(),
            ioDevices = ioDevices,
            swappiness = RootShell.read("/proc/sys/vm/swappiness")?.toIntOrNull(),
            maxThermalCelsius = readMaxThermal(),
            thermalZones = readThermalZones(),
            coolingDevices = readCoolingDevices()
        )
    }

    /**
     * One lightweight monitoring sample. This intentionally reads only the
     * current-frequency and thermal nodes, not the full kernel state, so it
     * can run every second without hammering sysfs.
     */
    /**
     * Live stats for the foreground notification: battery percent, CPU
     * frequency, temperatures, and charge/discharge power in watts.
     * One batched sysfs read.
     */
    // Bypass-charging nodes differ per vendor kernel. Each candidate maps
    // to the value that means "charging bypassed / input suspended".
    private val bypassCandidates = linkedMapOf(
        "/sys/class/xm_power/charger/smart_charge/bypass_charge" to "1",
        "/sys/class/power_supply/battery/battery_charging_enabled" to "0",
        "/sys/class/power_supply/battery/charging_enabled" to "0",
        "/sys/class/power_supply/battery/input_suspend" to "1",
        "/sys/class/power_supply/battery/batt_slate_mode" to "1",
        "/sys/class/qcom-battery/restricted_charging" to "1",
        "/sys/class/power_supply/battery/store_mode" to "1",
        "/sys/class/power_supply/battery/charge_disable" to "1",
        "/sys/class/power_supply/battery/disable_charging" to "1",
        "/sys/class/power_supply/battery/charging_disable" to "1",
        "/sys/class/power_supply/battery/batt_charge_disable" to "1",
        "/sys/class/power_supply/usb/input_suspend" to "1",
        "/sys/class/power_supply/usb/charging_enabled" to "0",
    )

    fun readSystemTweaks(): SystemTweaks {
        val bypassNode = bypassCandidates.keys.firstOrNull {
            RootShell.read(it) != null
        }
        return SystemTweaks(
            minFreeKb = RootShell.read("/proc/sys/vm/min_free_kbytes")?.toIntOrNull(),
            watermarkScaleFactor = RootShell.read(
                "/proc/sys/vm/watermark_scale_factor"
            )?.toIntOrNull(),
            vfsCachePressure = RootShell.read(
                "/proc/sys/vm/vfs_cache_pressure"
            )?.toIntOrNull(),
            panicSeconds = RootShell.read("/proc/sys/kernel/panic")?.toIntOrNull(),
            panicOnOops = RootShell.read("/proc/sys/kernel/panic_on_oops")
                ?.let { it == "1" },
            bypassNode = bypassNode,
            bypassActive = bypassNode?.let { node ->
                RootShell.read(node) == bypassCandidates[node]
            } ?: false
        )
    }

    private fun writeVm(path: String, value: Int): Boolean =
        RootShell.write(path, value.toString())

    /**
     * Low-memory-killer tuning through vm watermarks. Modern Android uses
     * lmkd, whose aggressiveness follows free-memory pressure, so these
     * are the effective knobs exposed to root.
     */
    private fun lmkValues(preset: String): Triple<Int, Int, Int> = when (preset) {
        "Ringan" -> Triple(8192, 10, 50)
        "Agresif" -> Triple(65536, 200, 200)
        else -> Triple(32768, 100, 100) // Seimbang
    }

    fun lmkPreset(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("lmk_preset", null)

    fun applyLmkPreset(context: Context, preset: String): Boolean {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("lmk_preset", preset).apply()
        val ok = enforceLmk(context)
        AppLog.log("lmk", "Preset $preset diterapkan=$ok")
        return ok
    }

    /**
     * HyperOS reverts watermark_scale_factor to 10 (seen in diagnostics:
     * preset Seimbang wrote 100, readback later showed 10). The lock
     * service calls this every cycle and rewrites only drifted values.
     */
    fun enforceLmk(context: Context): Boolean {
        val preset = lmkPreset(context) ?: return false
        val (minFree, watermark, vfs) = lmkValues(preset)
        var ok = true
        val targets = listOf(
            "/proc/sys/vm/min_free_kbytes" to minFree,
            "/proc/sys/vm/watermark_scale_factor" to watermark,
            "/proc/sys/vm/vfs_cache_pressure" to vfs
        )
        for ((path, value) in targets) {
            if (RootShell.read(path)?.toIntOrNull() != value) {
                val written = writeVm(path, value)
                AppLog.log("lmk", "$path -> $value ok=$written")
                ok = ok && written
            }
        }
        return ok
    }

    fun setKernelPanic(seconds: Int, panicOnOops: Boolean): Boolean {
        val ok = RootShell.write("/proc/sys/kernel/panic", seconds.toString()) &&
            RootShell.write(
                "/proc/sys/kernel/panic_on_oops",
                if (panicOnOops) "1" else "0"
            )
        AppLog.log("panic", "panic=${seconds}s panic_on_oops=$panicOnOops ok=$ok")
        return ok
    }

    fun setBypassCharging(enabled: Boolean): Boolean {
        val node = bypassCandidates.keys.firstOrNull {
            RootShell.read(it) != null
        } ?: return false
        val activeValue = bypassCandidates.getValue(node)
        val inactiveValue = if (activeValue == "1") "0" else "1"
        val ok = RootShell.write(node, if (enabled) activeValue else inactiveValue)
        AppLog.log("bypass", "$node enabled=$enabled ok=$ok")
        return ok
    }

    // ── Game Mode (terinspirasi Pentas/Yasvara untuk onyx) ──────────────
    // sconfig: 0 Default, 6 Performance/NOLIMITS, 19 Balanced Gaming,
    // 18 Heavy Gaming, 20 Genshin, 25 Honkai Star Rail, 26 High FPS.
    fun gameModeEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean("game_mode", false)

    fun thermalSconfig(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt("thermal_sconfig", 18)

    fun setThermalSconfig(context: Context, sconfig: Int): Boolean {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt("thermal_sconfig", sconfig).apply()
        return writeThermalSconfig(sconfig)
    }

    private fun writeThermalSconfig(sconfig: Int): Boolean {
        val ok = RootShell.write(
            "/sys/class/thermal/thermal_message/sconfig", sconfig.toString()
        )
        AppLog.log("game", "sconfig=$sconfig ok=$ok")
        return ok
    }

    fun frameBoostEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean("frame_boost", true)

    fun setFrameBoost(context: Context, enabled: Boolean): Boolean {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean("frame_boost", enabled).apply()
        return writeFrameBoost(enabled)
    }

    private fun writeFrameBoost(enabled: Boolean): Boolean {
        // Layered frame boost for Poco F7 / HyperOS. The Yasvara kernel
        // exposes migt/metis; the stock HyperOS kernel does not, so every
        // layer that exists on this kernel is applied and logged.
        val v = if (enabled) "1" else "0"
        var okCount = 0
        var tried = 0
        fun attempt(path: String, value: String) {
            tried++
            if (RootShell.write(path, value)) {
                okCount++
                AppLog.log("game", "boost ok: $path=$value")
            } else {
                AppLog.log("game", "boost tidak ada/gagal: $path")
            }
        }
        // 1) Vendor frame-boost modules (Yasvara kernel).
        attempt("/sys/module/migt/parameters/frame_boost_enable", v)
        attempt("/sys/module/migt/parameters/flt_preboost_enable", v)
        attempt("/sys/module/metis/parameters/mi_fboost_enable", v)
        attempt("/proc/sys/walt/sched_boost", v)
        if (enabled) {
            attempt("/sys/module/migt/parameters/flt_target_fps", "120")
        }
        // 2) Uclamp: guarantee top-app (the game) a minimum CPU capacity
        //    and mark it latency-sensitive. This is the main lever on
        //    stock HyperOS kernels.
        attempt("/dev/cpuctl/top-app/cpu.uclamp.min", if (enabled) "25" else "0")
        attempt("/dev/cpuctl/top-app/cpu.uclamp.latency_sensitive", v)
        // 3) Schedtune boost for top-app on kernels that still expose it.
        attempt("/dev/stune/top-app/schedtune.boost", if (enabled) "10" else "0")
        attempt("/dev/stune/top-app/schedtune.prefer_idle", v)
        // 4) Scheduler latency tuning.
        val tuning = if (enabled) {
            listOf(
                "/proc/sys/kernel/sched_latency_ns" to "6000000",
                "/proc/sys/kernel/sched_min_granularity_ns" to "750000",
                "/proc/sys/kernel/sched_migration_cost_ns" to "500000",
                "/proc/sys/kernel/sched_nr_migrate" to "128"
            )
        } else {
            listOf(
                "/proc/sys/kernel/sched_latency_ns" to "24000000",
                "/proc/sys/kernel/sched_min_granularity_ns" to "3000000",
                "/proc/sys/kernel/sched_migration_cost_ns" to "500000",
                "/proc/sys/kernel/sched_nr_migrate" to "32"
            )
        }
        for ((path, value) in tuning) attempt(path, value)
        // 5) Touch report-rate bump candidates (Xiaomi touch drivers).
        attempt("/sys/class/touch/touch_dev/bump_sample_rate", v)
        attempt("/sys/devices/virtual/touch/touch_dev/bump_sample_rate", v)
        AppLog.log("game", "frameBoost=$enabled node ok=$okCount/$tried")
        return okCount > 0
    }

    // ── TurboPureHos Lab (Snapdragon 8s Gen 4 / SM8735) ─────────────────
    // Node sets gathered from public kernel-tweak projects (vtools
    // Qualcomm powercfg, Kunzite CoreFlow, Adreno GPU boost scripts,
    // Pentas). Every write is attempted only if the node exists on this
    // kernel and logged individually; OFF restores stock-ish values.
    fun labEnabled(context: Context, key: String): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean("lab_$key", false)

    fun setLabToggle(context: Context, key: String, enabled: Boolean): Boolean {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean("lab_$key", enabled).apply()
        val v = if (enabled) "1" else "0"
        val nodes: List<Pair<String, String>> = when (key) {
            "gpu" -> listOf(
                "/sys/class/kgsl/kgsl-3d0/force_bus_on" to v,
                "/sys/class/kgsl/kgsl-3d0/force_clk_on" to v,
                "/sys/class/kgsl/kgsl-3d0/force_rail_on" to v,
                "/sys/class/kgsl/kgsl-3d0/bus_split" to if (enabled) "0" else "1",
                "/sys/class/kgsl/kgsl-3d0/idle_timer" to if (enabled) "10000" else "80"
            )
            "cpu" -> listOf("policy0", "policy2", "policy5", "policy7").flatMap { p ->
                listOf(
                    "/sys/devices/system/cpu/cpufreq/$p/walt/up_rate_limit_us" to
                        if (enabled) "0" else "500",
                    "/sys/devices/system/cpu/cpufreq/$p/walt/down_rate_limit_us" to
                        if (enabled) "5000" else "20000",
                    "/sys/devices/system/cpu/cpufreq/$p/schedutil/up_rate_limit_us" to
                        if (enabled) "0" else "500",
                    "/sys/devices/system/cpu/cpufreq/$p/schedutil/down_rate_limit_us" to
                        if (enabled) "5000" else "20000"
                )
            }
            "core" -> (0..7).map { cpu ->
                "/sys/devices/system/cpu/cpu$cpu/core_ctl/enable" to
                    if (enabled) "0" else "1"
            }
            "input" -> listOf(
                "/sys/module/cpu_boost/parameters/input_boost_enabled" to v,
                "/sys/module/cpu_boost/parameters/input_boost_ms" to
                    if (enabled) "120" else "40"
            )
            "io" -> listOf("sda", "sdb", "sdc", "sdd", "sde", "sdf").flatMap { dev ->
                listOf(
                    "/sys/block/$dev/queue/read_ahead_kb" to
                        if (enabled) "1024" else "128",
                    "/sys/block/$dev/queue/nr_requests" to
                        if (enabled) "256" else "128",
                    "/sys/block/$dev/queue/add_random" to if (enabled) "0" else "1"
                )
            }
            "net" -> listOf(
                "/proc/sys/net/ipv4/tcp_congestion_control" to
                    if (enabled) "bbr" else "cubic",
                "/proc/sys/net/ipv4/tcp_fastopen" to if (enabled) "3" else "1",
                "/proc/sys/net/core/rmem_max" to
                    if (enabled) "16777216" else "212992",
                "/proc/sys/net/core/wmem_max" to
                    if (enabled) "16777216" else "212992"
            )
            "vm" -> listOf(
                "/proc/sys/vm/dirty_background_ratio" to if (enabled) "5" else "10",
                "/proc/sys/vm/dirty_ratio" to if (enabled) "10" else "20",
                "/proc/sys/vm/dirty_expire_centisecs" to
                    if (enabled) "1500" else "3000",
                "/proc/sys/kernel/sched_schedstats" to if (enabled) "0" else "1"
            )
            "touch" -> listOf(
                "/sys/class/touch/touch_dev/bump_sample_rate" to v,
                "/sys/devices/virtual/touch/touch_dev/bump_sample_rate" to v,
                "/sys/class/touch/touch_dev/game_mode" to v
            )
            else -> emptyList()
        }
        var ok = 0
        for ((path, value) in nodes) {
            if (RootShell.write(path, value)) {
                ok++
                AppLog.log("lab", "$key ok: $path=$value")
            } else {
                AppLog.log("lab", "$key tidak ada/gagal: $path")
            }
        }
        AppLog.log("lab", "$key enabled=$enabled node ok=$ok/${nodes.size}")
        return ok > 0
    }

    fun applyGameMode(context: Context, state: KernelState, enabled: Boolean): Boolean {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean("game_mode", enabled).apply()
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return if (enabled) {
            // The frequency lock reapplies saved caps every 3 s and would
            // fight Game Mode (diagnostics showed policy7 capped at
            // 1670 MHz). Save the caps, then lock to full range instead.
            if (frequencyLockEnabled(context)) {
                val current = lockedFrequencies(context)
                prefs.edit().putString(
                    "pre_game_locked",
                    current.entries.joinToString(";") {
                        "${it.key}=${it.value.first},${it.value.second}"
                    }
                ).apply()
            }
            val profileOk = applyProfile(context, Profile.PERFORMANCE, state) > 0
            if (frequencyLockEnabled(context)) {
                val full = state.policies.associate { policy ->
                    policy.path to (
                        (policy.availableFreqsKhz.minOrNull() ?: 0L) to
                            (policy.availableFreqsKhz.maxOrNull() ?: 0L)
                        )
                }.filterValues { it.second > 0 }
                saveLockedMap(context, full)
            }
            val thermalOk = setThermalSconfig(context, thermalSconfig(context))
            val boostOk = setFrameBoost(context, frameBoostEnabled(context))
            AppLog.log("game", "Mode Game ON profile=$profileOk thermal=$thermalOk boost=$boostOk")
            profileOk && thermalOk && boostOk
        } else {
            // Raw writes only: keep the user's saved sconfig/frame-boost
            // choices so turning Game Mode back on restores them.
            writeThermalSconfig(0)
            writeFrameBoost(false)
            prefs.getString("pre_game_locked", null)?.let { raw ->
                val restored = raw.split(";").mapNotNull { entry ->
                    val parts = entry.split("=")
                    val freqs = parts.getOrNull(1)?.split(",")
                    val min = freqs?.getOrNull(0)?.toLongOrNull()
                    val max = freqs?.getOrNull(1)?.toLongOrNull()
                    if (parts.size == 2 && min != null && max != null) {
                        parts[0] to (min to max)
                    } else null
                }.toMap()
                if (restored.isNotEmpty()) saveLockedMap(context, restored)
                prefs.edit().remove("pre_game_locked").apply()
            }
            val ok = applyProfile(context, Profile.BALANCED, state) > 0
            AppLog.log("game", "Mode Game OFF ok=$ok")
            ok
        }
    }

    fun gamePackages(context: Context): List<String> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("game_packages", "")
            ?.split(",")?.filter { it.isNotBlank() } ?: emptyList()

    fun addGamePackage(context: Context, pkg: String) {
        val list = (gamePackages(context) + pkg.trim()).distinct()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString("game_packages", list.joinToString(",")).apply()
    }

    fun removeGamePackage(context: Context, pkg: String) {
        val list = gamePackages(context) - pkg
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString("game_packages", list.joinToString(",")).apply()
    }

    fun hudEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean("hud_enabled", false)

    fun setHudEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean("hud_enabled", enabled).apply()
    }

    fun bypassState(): String? =
        RootShell.read("/sys/class/xm_power/charger/smart_charge/bypass_charge_state")

    fun readDeviceStats(context: Context): DeviceStats {
        val batteryBase = "/sys/class/power_supply/battery"
        val lockedPaths = lockedFrequencies(context).keys.toList()
        val policyPaths = lockedPaths.ifEmpty {
            listOf("policy0", "policy2", "policy5", "policy7")
                .map { "/sys/devices/system/cpu/cpufreq/$it" }
        }
        val cpuThermPath = cachedCpuThermPath()
        val paths = listOf(
            "$batteryBase/capacity", "$batteryBase/temp",
            "$batteryBase/current_now", "$batteryBase/voltage_now",
            "$batteryBase/status"
        ) + policyPaths.map { "$it/scaling_cur_freq" } +
            listOfNotNull(cpuThermPath)
        val values = RootShell.readMany(paths)
        val currentRaw = values["$batteryBase/current_now"]?.toLongOrNull()
        val voltageRaw = values["$batteryBase/voltage_now"]?.toLongOrNull()
        // Qualcomm reports current in uA and voltage in uV; normalize
        // defensively in case a kernel reports mA/mV instead.
        val currentMa = currentRaw?.let {
            if (kotlin.math.abs(it) > 20000) (it / 1000).toInt() else it.toInt()
        }
        val voltageV = voltageRaw?.let {
            if (it > 100000) it / 1_000_000.0 else it / 1000.0
        }
        val powerWatt = if (currentMa != null && voltageV != null) {
            kotlin.math.abs(currentMa) / 1000.0 * voltageV
        } else null
        val status = values["$batteryBase/status"]
        return DeviceStats(
            batteryPercent = values["$batteryBase/capacity"]?.toIntOrNull(),
            batteryTempCelsius = values["$batteryBase/temp"]?.toDoubleOrNull()
                ?.let { if (it > 200) it / 10.0 else it },
            cpuTempCelsius = cpuThermPath?.let { path ->
                values[path]?.toDoubleOrNull()?.let { raw ->
                    if (raw > 1000) raw / 1000.0 else raw
                }
            },
            cpuMaxMhz = policyPaths.mapNotNull { path ->
                values["$path/scaling_cur_freq"]?.toLongOrNull()?.div(1000)?.toInt()
            }.maxOrNull(),
            powerWatt = powerWatt,
            currentMa = currentMa,
            charging = status.equals("Charging", ignoreCase = true) ||
                status.equals("Full", ignoreCase = true),
            batteryStatus = status
        )
    }

    @Volatile
    private var cpuThermPathCache: String? = null

    private fun cachedCpuThermPath(): String? {
        cpuThermPathCache?.let { return it }
        val base = "/sys/class/thermal"
        val zones = RootShell.listDir(base).filter { it.startsWith("thermal_zone") }
        val types = RootShell.readMany(zones.map { "$base/$it/type" })
        val zone = zones.firstOrNull { types["$base/$it/type"] == "cpu_therm" }
        val path = zone?.let { "$base/$it/temp" }
        cpuThermPathCache = path
        return path
    }

    fun readMonitorSample(state: KernelState): MonitorSample {
        // One batched round-trip per sample instead of one root call per
        // cluster plus a full 74-zone thermal scan every second.
        val cpuPaths = state.policies.map { "${it.path}/scaling_cur_freq" }
        val gpuPath = state.gpuPath?.let { "$it/cur_freq" }
        val thermalPaths = state.thermalZones
            .filter { isRealTemperatureZone(it) }
            .filter { zone ->
                val type = zone.type?.lowercase() ?: ""
                type.startsWith("cpu") || type == "cpu_therm"
            }
            .map { "/sys/class/thermal/${it.name}/temp" }
        val values = RootShell.readMany(
            cpuPaths + listOfNotNull(gpuPath) + thermalPaths
        )
        val cpuFreq = state.policies.associate { policy ->
            policy.name to values["${policy.path}/scaling_cur_freq"]
                ?.toLongOrNull()?.div(1000)?.toInt()
        }
        val gpuFreq = gpuPath?.let { path ->
            values[path]?.toLongOrNull()?.let { raw ->
                // KGSL devfreq usually reports Hz; some kernels report kHz.
                when {
                    raw > 10_000_000 -> (raw / 1_000_000).toInt()
                    raw > 10_000 -> (raw / 1000).toInt()
                    else -> raw.toInt()
                }
            }
        }
        val maxThermal = thermalPaths.mapNotNull { path ->
            values[path]?.toDoubleOrNull()?.let { raw ->
                if (raw > 1000) raw / 1000.0 else raw
            }
        }.filter { it in 0.0..120.0 }.maxOrNull()
        return MonitorSample(
            timestampMs = System.currentTimeMillis(),
            cpuFreqMhz = cpuFreq,
            maxThermalCelsius = maxThermal,
            gpuFreqMhz = gpuFreq
        )
    }

    private fun detectGpuPath(): String? {
        val candidates = mutableListOf("/sys/class/kgsl/kgsl-3d0/devfreq")
        RootShell.listDir("/sys/class/devfreq")
            .filter { it.contains("gpu", true) || it.contains("kgsl", true) }
            .forEach { candidates.add("/sys/class/devfreq/$it") }
        return candidates.firstOrNull { RootShell.read("$it/governor") != null }
    }

    private fun readThermalZones(): List<ThermalZone> {
        val base = "/sys/class/thermal"
        val zones = RootShell.listDir(base).filter { it.startsWith("thermal_zone") }
        val values = RootShell.readMany(
            zones.flatMap { zone ->
                listOf("$base/$zone/type", "$base/$zone/temp", "$base/$zone/mode", "$base/$zone/policy")
            }
        )
        return zones.map { zone ->
            val raw = values["$base/$zone/temp"]?.toDoubleOrNull()
            ThermalZone(
                name = zone,
                type = values["$base/$zone/type"],
                tempCelsius = raw?.let { if (it > 1000) it / 1000.0 else it },
                mode = values["$base/$zone/mode"],
                policy = values["$base/$zone/policy"]
            )
        }.sortedByDescending { it.tempCelsius ?: -1.0 }
    }

    private fun readCoolingDevices(): List<CoolingDevice> {
        val base = "/sys/class/thermal"
        val devices = RootShell.listDir(base).filter { it.startsWith("cooling_device") }
        val values = RootShell.readMany(
            devices.flatMap { device ->
                listOf("$base/$device/type", "$base/$device/cur_state", "$base/$device/max_state")
            }
        )
        return devices.map { device ->
            CoolingDevice(
                name = device,
                type = values["$base/$device/type"],
                curState = values["$base/$device/cur_state"],
                maxState = values["$base/$device/max_state"]
            )
        }
    }

    /**
     * Zones that report current/voltage/level instead of temperature on
     * this kernel (ibat, vbat, bcl, socd) and dead sensors (-273) must not
     * count as the hottest temperature.
     */
    fun isRealTemperatureZone(zone: ThermalZone): Boolean {
        val type = zone.type?.lowercase() ?: return false
        val temp = zone.tempCelsius ?: return false
        if (temp < 0.0 || temp > 120.0) return false
        val excluded = listOf("ibat", "vbat", "bcl", "socd", "wireless", "sdr", "mmw")
        return excluded.none { type.contains(it) }
    }

    private fun readThermalMessage(): Map<String, String?> {
        val base = "/sys/class/thermal/thermal_message"
        val names = listOf(
            "sconfig", "balance_mode", "temp_state", "cpu_limits",
            "board_sensor_temp", "display_therm_temp", "boost"
        )
        val values = RootShell.readMany(names.map { "$base/$it" })
        return names.associateWith { values["$base/$it"] }
    }

    private fun readMaxThermal(): Double? =
        readThermalZones().filter { isRealTemperatureZone(it) }
            .maxOfOrNull { it.tempCelsius ?: Double.NEGATIVE_INFINITY }
            ?.takeIf { it != Double.NEGATIVE_INFINITY }

    private fun splitWords(raw: String?): List<String> =
        raw?.split(Regex("\\s+"))?.filter { it.isNotBlank() } ?: emptyList()

    /**
     * Save the values present before the first tweak. Later changes never
     * overwrite this backup, so "Pulihkan" always returns to the real stock
     * values observed by the app.
     */
    fun ensureBackup(context: Context, state: KernelState) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.contains(KEY_BACKUP)) return
        val entries = mutableListOf<String>()
        state.policies.forEach { policy ->
            policy.governor?.let { entries.add("${policy.path}/scaling_governor=$it") }
            policy.minFreqKhz?.let { entries.add("${policy.path}/scaling_min_freq=$it") }
            policy.maxFreqKhz?.let { entries.add("${policy.path}/scaling_max_freq=$it") }
        }
        if (state.gpuPath != null && state.gpuGovernor != null) {
            entries.add("${state.gpuPath}/governor=${state.gpuGovernor}")
        }
        state.ioDevices.forEach { device ->
            device.currentScheduler?.let { entries.add("${device.path}=$it") }
        }
        state.swappiness?.let { entries.add("/proc/sys/vm/swappiness=$it") }
        prefs.edit().putString(KEY_BACKUP, entries.joinToString("\n")).apply()
    }

    fun hasBackup(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains(KEY_BACKUP)

    fun restore(context: Context): Int {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_BACKUP, null) ?: return 0
        var restored = 0
        // Restore max frequency before min frequency to avoid min > max rejects.
        val lines = raw.lines().filter { it.contains("=") }
            .sortedByDescending { it.contains("scaling_max_freq") }
        lines.forEach { line ->
            val path = line.substringBeforeLast("=")
            val value = line.substringAfterLast("=")
            if (RootShell.write(path, value)) restored++
        }
        return restored
    }

    fun setCpuGovernor(context: Context, state: KernelState, policy: CpuPolicy, governor: String): Boolean {
        if (governor !in policy.availableGovernors) return false
        ensureBackup(context, state)
        return RootShell.write("${policy.path}/scaling_governor", governor)
    }

    /**
     * Set min/max frequency for one cluster. Both values must come from the
     * kernel's own scaling_available_frequencies list, so the app can never
     * request an overclock the kernel does not expose.
     */
    fun setCpuFrequencies(
        context: Context,
        state: KernelState,
        policy: CpuPolicy,
        minKhz: Long,
        maxKhz: Long
    ): Boolean {
        if (minKhz !in policy.availableFreqsKhz) return false
        if (maxKhz !in policy.availableFreqsKhz) return false
        if (minKhz > maxKhz) return false
        AppLog.init(context)
        AppLog.log(
            "freq",
            "${policy.name}: minta ${minKhz / 1000}-${maxKhz / 1000} MHz, " +
                "sebelumnya ${policy.minFreqKhz?.div(1000)}-${policy.maxFreqKhz?.div(1000)} MHz, " +
                "governor=${policy.governor}"
        )
        ensureBackup(context, state)
        val currentMax = policy.maxFreqKhz ?: maxKhz
        val result = if (minKhz > currentMax) {
            // Raise the ceiling first so min never exceeds max mid-change.
            RootShell.write("${policy.path}/scaling_max_freq", maxKhz.toString()) &&
                RootShell.write("${policy.path}/scaling_min_freq", minKhz.toString())
        } else {
            RootShell.write("${policy.path}/scaling_min_freq", minKhz.toString()) &&
                RootShell.write("${policy.path}/scaling_max_freq", maxKhz.toString())
        }
        val readMin = RootShell.read("${policy.path}/scaling_min_freq")
        val readMax = RootShell.read("${policy.path}/scaling_max_freq")
        AppLog.log(
            "freq",
            "${policy.name}: hasil tulis=$result, readback min=$readMin max=$readMax"
        )
        return result
    }

    fun setGpuGovernor(context: Context, state: KernelState, governor: String): Boolean {
        val path = state.gpuPath ?: return false
        if (governor !in state.gpuAvailableGovernors) return false
        ensureBackup(context, state)
        return RootShell.write("$path/governor", governor)
    }

    fun setGpuFrequencies(
        context: Context,
        state: KernelState,
        minHz: Long,
        maxHz: Long
    ): Boolean {
        val path = state.gpuPath ?: return false
        if (minHz > maxHz) return false
        if (state.gpuAvailableFreqsHz.isNotEmpty() &&
            (minHz !in state.gpuAvailableFreqsHz || maxHz !in state.gpuAvailableFreqsHz)
        ) return false
        AppLog.init(context)
        ensureBackup(context, state)
        val currentMax = state.gpuMaxFreqHz ?: maxHz
        val result = if (minHz > currentMax) {
            RootShell.write("$path/max_freq", maxHz.toString()) &&
                RootShell.write("$path/min_freq", minHz.toString())
        } else {
            RootShell.write("$path/min_freq", minHz.toString()) &&
                RootShell.write("$path/max_freq", maxHz.toString())
        }
        AppLog.log(
            "gpu",
            "minta ${minHz / 1000000}-${maxHz / 1000000} MHz, tulis=$result, " +
                "readback min=${RootShell.read("$path/min_freq")} " +
                "max=${RootShell.read("$path/max_freq")}"
        )
        return result
    }

    fun setIoScheduler(context: Context, state: KernelState, device: IoDevice, scheduler: String): Boolean {
        if (scheduler !in device.availableSchedulers) return false
        ensureBackup(context, state)
        return RootShell.write(device.path, scheduler)
    }

    fun setSwappiness(context: Context, state: KernelState, value: Int): Boolean {
        if (value !in 0..100) return false
        ensureBackup(context, state)
        return RootShell.write("/proc/sys/vm/swappiness", value.toString())
    }

    fun applyProfile(context: Context, profile: Profile, providedState: KernelState? = null): Int {
        val state = providedState ?: load()
        if (!state.rootAvailable) return 0
        ensureBackup(context, state)
        var applied = 0

        state.policies.forEach { policy ->
            val governor = chooseGovernor(policy.availableGovernors, profile)
            if (governor != null &&
                RootShell.write("${policy.path}/scaling_governor", governor)
            ) applied++

            val freqs = policy.availableFreqsKhz
            if (freqs.isNotEmpty()) {
                val lowest = freqs.first()
                val targetMax = when (profile) {
                    Profile.BATTERY -> freqs[(freqs.size * 0.6).toInt().coerceIn(0, freqs.lastIndex)]
                    Profile.BALANCED, Profile.PERFORMANCE -> freqs.last()
                }
                // Lower min first when capping, raise max first when uncapping.
                if (profile == Profile.BATTERY) {
                    RootShell.write("${policy.path}/scaling_min_freq", lowest.toString())
                    if (RootShell.write("${policy.path}/scaling_max_freq", targetMax.toString())) applied++
                } else {
                    if (RootShell.write("${policy.path}/scaling_max_freq", targetMax.toString())) applied++
                    RootShell.write("${policy.path}/scaling_min_freq", lowest.toString())
                }
            }
        }

        val gpuPath = state.gpuPath
        if (gpuPath != null) {
            val gpuGovernor = chooseGpuGovernor(state.gpuAvailableGovernors, profile)
            if (gpuGovernor != null && RootShell.write("$gpuPath/governor", gpuGovernor)) applied++
        }

        val swappiness = when (profile) {
            Profile.BATTERY -> 80
            Profile.BALANCED -> 60
            Profile.PERFORMANCE -> 10
        }
        if (RootShell.write("/proc/sys/vm/swappiness", swappiness.toString())) applied++

        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_PROFILE, profile.name).apply()
        return applied
    }

    private fun chooseGovernor(available: List<String>, profile: Profile): String? {
        val preferences = when (profile) {
            Profile.BATTERY -> listOf("powersave", "schedutil", "walt", "conservative")
            Profile.BALANCED -> listOf("walt", "schedutil", "sched_pixel", "interactive", "ondemand")
            Profile.PERFORMANCE -> listOf("performance", "walt", "schedutil")
        }
        return preferences.firstOrNull { it in available }
    }

    private fun chooseGpuGovernor(available: List<String>, profile: Profile): String? {
        val preferences = when (profile) {
            Profile.BATTERY -> listOf("powersave", "simple_ondemand", "msm-adreno-tz")
            Profile.BALANCED -> listOf("msm-adreno-tz", "simple_ondemand", "powersave")
            Profile.PERFORMANCE -> listOf("performance", "msm-adreno-tz")
        }
        return preferences.firstOrNull { it in available }
    }

    /**
     * Frequency lock: HyperOS power/thermal services can rewrite
     * scaling_min/max_freq after a tweak, so the chosen limits are stored
     * and re-applied periodically by FrequencyLockService while enabled.
     */
    fun frequencyLockEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_FREQ_LOCK, false)

    fun setFrequencyLockEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_FREQ_LOCK, enabled).apply()
    }

    fun saveLockedFrequencies(context: Context, state: KernelState) {
        val lines = state.policies.mapNotNull { policy ->
            val min = policy.minFreqKhz ?: return@mapNotNull null
            val max = policy.maxFreqKhz ?: return@mapNotNull null
            "${policy.path}|$min|$max"
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_LOCKED_FREQS, lines.joinToString("\n")).apply()
    }

    private fun saveLockedMap(
        context: Context,
        map: Map<String, Pair<Long, Long>>
    ) {
        val lines = map.map { (path, freqs) -> "$path|${freqs.first}|${freqs.second}" }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_LOCKED_FREQS, lines.joinToString("\n")).apply()
    }

    fun updateLockedFrequency(context: Context, policyPath: String, minKhz: Long, maxKhz: Long) {
        val current = lockedFrequencies(context).toMutableMap()
        current[policyPath] = minKhz to maxKhz
        val lines = current.map { (path, freqs) -> "$path|${freqs.first}|${freqs.second}" }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_LOCKED_FREQS, lines.joinToString("\n")).apply()
    }

    fun lockedFrequencies(context: Context): Map<String, Pair<Long, Long>> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LOCKED_FREQS, null) ?: return emptyMap()
        val pathPattern = Regex("^/sys/devices/system/cpu/cpufreq/policy[0-9]+$")
        return raw.lines().mapNotNull { line ->
            val parts = line.split("|")
            if (parts.size != 3 || !pathPattern.matches(parts[0])) return@mapNotNull null
            val min = parts[1].toLongOrNull() ?: return@mapNotNull null
            val max = parts[2].toLongOrNull() ?: return@mapNotNull null
            if (min > max) null else parts[0] to (min to max)
        }.toMap()
    }

    fun applyLockedFrequencies(context: Context): Int {
        AppLog.init(context)
        var applied = 0
        lockedFrequencies(context).forEach { (path, freqs) ->
            val (minKhz, maxKhz) = freqs
            val beforeMin = RootShell.read("$path/scaling_min_freq")?.toLongOrNull()
            val beforeMax = RootShell.read("$path/scaling_max_freq")?.toLongOrNull()
            val currentMax = beforeMax
            val ok = if (beforeMin == minKhz && beforeMax == maxKhz) {
                true // already at target, avoid rewriting sysfs every 3s
            } else if (currentMax != null && minKhz > currentMax) {
                RootShell.write("$path/scaling_max_freq", maxKhz.toString()) &&
                    RootShell.write("$path/scaling_min_freq", minKhz.toString())
            } else {
                RootShell.write("$path/scaling_min_freq", minKhz.toString()) &&
                    RootShell.write("$path/scaling_max_freq", maxKhz.toString())
            }
            if (ok) applied++
            if (beforeMin != minKhz || beforeMax != maxKhz || !ok) {
                val afterMin = RootShell.read("$path/scaling_min_freq")
                val afterMax = RootShell.read("$path/scaling_max_freq")
                AppLog.log(
                    "lock",
                    "$path: sebelum=${beforeMin?.div(1000)}-${beforeMax?.div(1000)} MHz, " +
                        "target=${minKhz / 1000}-${maxKhz / 1000} MHz, " +
                        "tulis=$ok, sesudah=$afterMin-$afterMax"
                )
            }
        }
        return applied
    }

    /**
     * Full read-only diagnostic report of this device's kernel, so tweaks
     * can be tailored to the exact nodes the F7 kernel exposes. The user
     * reviews and shares this file voluntarily from the app.
     */
    fun collectDiagnostics(context: Context): String {
        AppLog.init(context)
        val state = load()
        val sb = StringBuilder()
        fun section(title: String) {
            sb.append("\n===== ").append(title).append(" =====\n")
        }
        sb.append("PureHos Engine - laporan diagnostik\n")
        section("Perangkat")
        sb.append("device=${state.device}\nrom=${state.romDisplay}\n")
        sb.append("kernel=${state.kernelVersion}\nroot=${state.rootAvailable}\n")
        sb.append("selinux=${state.selinux}\n")
        sb.append("frequencyLock=${frequencyLockEnabled(context)}\n")
        sb.append("locked=${lockedFrequencies(context)}\n")
        sb.append("applyOnBoot=${applyOnBoot(context)} lastProfile=${lastProfile(context)}\n")

        section("CPU policies")
        state.policies.forEach { policy ->
            sb.append("${policy.name} path=${policy.path}\n")
            sb.append("  governor=${policy.governor} available=${policy.availableGovernors}\n")
            sb.append("  min=${policy.minFreqKhz} max=${policy.maxFreqKhz}\n")
            sb.append("  freqs=${policy.availableFreqsKhz}\n")
            listOf(
                "scaling_cur_freq", "cpuinfo_min_freq", "cpuinfo_max_freq",
                "scaling_driver", "related_cpus", "affected_cpus",
                "scaling_governor", "scaling_min_freq", "scaling_max_freq"
            ).forEach { file ->
                sb.append("  $file=${RootShell.readDiagnostic("${policy.path}/$file")}\n")
            }
        }

        section("Per-CPU cpufreq")
        RootShell.listDir("/sys/devices/system/cpu")
            .filter { it.matches(Regex("cpu[0-9]+")) }
            .sortedBy { it.removePrefix("cpu").toIntOrNull() ?: 0 }
            .forEach { cpu ->
                val base = "/sys/devices/system/cpu/$cpu/cpufreq"
                sb.append(
                    "$cpu cur=${RootShell.readDiagnostic("$base/scaling_cur_freq")} " +
                        "min=${RootShell.readDiagnostic("$base/scaling_min_freq")} " +
                        "max=${RootShell.readDiagnostic("$base/scaling_max_freq")} " +
                        "gov=${RootShell.readDiagnostic("$base/scaling_governor")}\n"
                )
            }

        section("GPU")
        sb.append("gpuPath=${state.gpuPath} governor=${state.gpuGovernor} ")
        sb.append("available=${state.gpuAvailableGovernors}\n")
        state.gpuPath?.let { path ->
            listOf("cur_freq", "min_freq", "max_freq", "available_frequencies", "governor")
                .forEach { file ->
                    sb.append("  $file=${RootShell.readDiagnostic("$path/$file")}\n")
                }
        }
        listOf(
            "/sys/class/kgsl/kgsl-3d0/gpuclk",
            "/sys/class/kgsl/kgsl-3d0/max_gpuclk",
            "/sys/class/kgsl/kgsl-3d0/min_pwrlevel",
            "/sys/class/kgsl/kgsl-3d0/max_pwrlevel",
            "/sys/class/kgsl/kgsl-3d0/default_pwrlevel",
            "/sys/class/kgsl/kgsl-3d0/thermal_pwrlevel"
        ).forEach { path ->
            sb.append("$path=${RootShell.readDiagnostic(path)}\n")
        }

        section("Thermal zones")
        state.thermalZones.forEach { zone ->
            sb.append(
                "${zone.name} type=${zone.type} temp=${zone.tempCelsius} " +
                    "mode=${zone.mode} policy=${zone.policy}\n"
            )
        }
        section("Cooling devices")
        state.coolingDevices.forEach { device ->
            sb.append(
                "${device.name} type=${device.type} " +
                    "cur=${device.curState} max=${device.maxState}\n"
            )
        }

        section("I/O dan VM")
        state.ioDevices.forEach { device ->
            sb.append("${device.name} scheduler=${device.currentScheduler} available=${device.availableSchedulers}\n")
        }
        sb.append("swappiness=${state.swappiness}\n")
        val tweaks = readSystemTweaks()
        sb.append("systemTweaks=$tweaks\n")
        listOf(
            "/dev/cpuctl/top-app/cpu.uclamp.min",
            "/dev/cpuctl/top-app/cpu.uclamp.latency_sensitive",
            "/dev/stune/top-app/schedtune.boost",
            "/proc/sys/walt/sched_boost",
            "/sys/module/migt/parameters/frame_boost_enable",
            "/sys/class/touch/touch_dev/bump_sample_rate"
        ).forEach { node -> sb.append("$node=${RootShell.read(node)}\n") }
        sb.append("power_supply=${RootShell.listDir("/sys/class/power_supply")}\n")
        bypassCandidates.keys.forEach { node ->
            sb.append("$node=${RootShell.read(node)}\n")
        }
        val smartCharge = "/sys/class/xm_power/charger/smart_charge"
        sb.append("[$smartCharge]\n")
        RootShell.listDir(smartCharge).forEach { entry ->
            sb.append("$entry=${RootShell.read("$smartCharge/$entry")}\n")
        }
        for (psy in listOf("battery", "usb", "wireless")) {
            val dir = "/sys/class/power_supply/$psy"
            sb.append("[$dir]\n")
            RootShell.listDir(dir).forEach { entry ->
                sb.append("$entry=${RootShell.read("$dir/$entry")}\n")
            }
        }

        section("Sistem (root, read-only)")
        listOf(
            "uname -a",
            "cat /proc/version; cat /proc/cmdline",
            "getprop | grep -iE 'thermal|perf|power|hyperos|miui|build.version|ro.product|ro.board|ro.soc|ro.hardware'",
            "ps -A | grep -iE 'thermal|perf|power'",
            "ls -la /sys/class/thermal/ 2>/dev/null",
            "ls -la /sys/class/thermal/thermal_message/ 2>/dev/null; for f in /sys/class/thermal/thermal_message/*; do echo \"\$f = \$(cat \$f 2>/dev/null)\"; done",
            "ls -la /sys/devices/virtual/thermal/ 2>/dev/null",
            "magisk -v 2>/dev/null; ls /data/adb/modules 2>/dev/null"
        ).forEach { command ->
            sb.append("\n$ $command\n")
            sb.append(RootShell.execDiagnostic(command) ?: "(tidak terbaca)")
            sb.append("\n")
        }

        section("Log aplikasi")
        sb.append(AppLog.readAll().ifBlank { "(log kosong)" })
        // Redact device identifiers before the report leaves the phone.
        val redacted = sb.toString()
            .replace(Regex("""(?i)(imei[0-9]?\]: \[)[^]]+"""), "$1REDACTED")
            .replace(Regex("""(?i)(persist\.sys\.miui\.sno\]: \[)[^]]+"""), "$1REDACTED")
            .replace(Regex("""(?i)(serial[^]]*\]: \[)[^]]+"""), "$1REDACTED")
        AppLog.log("diag", "Laporan diagnostik dibuat (${redacted.length} karakter, identifier diredaksi)")
        return redacted

    }

    fun thermalGuardEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_THERMAL_GUARD, false)

    fun thermalGuardThreshold(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY_THERMAL_THRESHOLD, 45)

    fun setThermalGuard(context: Context, enabled: Boolean, thresholdC: Int, state: KernelState?) {
        val editor = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_THERMAL_GUARD, enabled)
            .putInt(KEY_THERMAL_THRESHOLD, thresholdC)
        if (enabled && state != null) {
            // Cap each cluster to about 60% of its kernel maximum when hot,
            // using only frequencies the kernel itself exposes.
            val caps = state.policies.mapNotNull { policy ->
                val freqs = policy.availableFreqsKhz
                if (freqs.isEmpty()) return@mapNotNull null
                val target = (freqs.last() * 0.6).toLong()
                val cap = freqs.lastOrNull { it <= target } ?: freqs.first()
                "${policy.path}|$cap"
            }
            editor.putString(KEY_THERMAL_CAPS, caps.joinToString("\n"))
        }
        editor.apply()
        AppLog.init(context)
        AppLog.log("thermal", "Thermal Guard enabled=$enabled threshold=${thresholdC}C")
    }

    private fun cpuThermCelsius(): Double? =
        readThermalZones().firstOrNull { it.type == "cpu_therm" }?.tempCelsius
            ?: readThermalZones().filter { isRealTemperatureZone(it) }
                .maxOfOrNull { it.tempCelsius ?: Double.NEGATIVE_INFINITY }
                ?.takeIf { it != Double.NEGATIVE_INFINITY }

    /**
     * Called by the lock service loop. When cpu_therm reaches the user
     * threshold, cluster maxima are capped; when it cools 3C below the
     * threshold, the locked frequencies are restored.
     */
    fun thermalGuardTick(context: Context) {
        if (!thermalGuardEnabled(context)) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val threshold = thermalGuardThreshold(context).toDouble()
        val temp = cpuThermCelsius() ?: return
        val active = prefs.getBoolean(KEY_THERMAL_ACTIVE, false)
        if (!active && temp >= threshold) {
            val caps = prefs.getString(KEY_THERMAL_CAPS, null)?.lines()
                ?.mapNotNull { line ->
                    val parts = line.split("|")
                    if (parts.size == 2) parts[0] to (parts[1].toLongOrNull() ?: return@mapNotNull null)
                    else null
                }?.toMap() ?: emptyMap()
            caps.forEach { (path, capKhz) ->
                val minKhz = RootShell.read("$path/scaling_min_freq")?.toLongOrNull()
                if (minKhz != null && minKhz > capKhz) {
                    RootShell.write("$path/scaling_min_freq", capKhz.toString())
                }
                RootShell.write("$path/scaling_max_freq", capKhz.toString())
            }
            prefs.edit().putBoolean(KEY_THERMAL_ACTIVE, true).apply()
            AppLog.init(context)
            AppLog.log("thermal", "cpu_therm=${"%.1f".format(temp)}C >= ${threshold}C, cap frekuensi aktif: $caps")
        } else if (active && temp <= threshold - 3.0) {
            prefs.edit().putBoolean(KEY_THERMAL_ACTIVE, false).apply()
            applyLockedFrequencies(context)
            AppLog.init(context)
            AppLog.log("thermal", "cpu_therm=${"%.1f".format(temp)}C sudah dingin, frekuensi terkunci dipulihkan")
        } else if (active) {
            // Keep caps enforced while hot, in case the ROM rewrites them.
            val caps = prefs.getString(KEY_THERMAL_CAPS, null)?.lines()
                ?.mapNotNull { line ->
                    val parts = line.split("|")
                    if (parts.size == 2) parts[0] to (parts[1].toLongOrNull() ?: return@mapNotNull null)
                    else null
                }?.toMap() ?: emptyMap()
            caps.forEach { (path, capKhz) ->
                val currentMax = RootShell.read("$path/scaling_max_freq")?.toLongOrNull()
                if (currentMax != null && currentMax > capKhz) {
                    RootShell.write("$path/scaling_max_freq", capKhz.toString())
                }
            }
        }
    }

    fun lastProfile(context: Context): Profile? {
        val name = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_PROFILE, null) ?: return null
        return Profile.entries.firstOrNull { it.name == name }
    }

    fun applyOnBoot(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_APPLY_ON_BOOT, false)

    fun setApplyOnBoot(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_APPLY_ON_BOOT, enabled).apply()
    }
}
