package com.yanz.pocof7kerneltweak

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.foundation.clickable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import android.net.Uri
import android.provider.Settings
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.State
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF67E8F9),
                    onPrimary = Color(0xFF06202B),
                    secondary = Color(0xFFC4B5FD),
                    background = Color.Transparent,
                    surface = Color(0x14FFFFFF),
                    onSurface = Color(0xFFF4F7FF),
                    onBackground = Color(0xFFF4F7FF)
                )
            ) {
                LiquidGlassBackground {
                    KernelTweakScreen()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun KernelTweakScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<KernelState?>(null) }
    var loading by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmProfile by remember { mutableStateOf<Profile?>(null) }
    var activeProfile by remember {
        mutableStateOf(KernelRepository.lastProfile(context))
    }
    var swappiness by remember { mutableFloatStateOf(60f) }
    var applyOnBoot by remember { mutableStateOf(KernelRepository.applyOnBoot(context)) }
    val monitorSamplesState = remember { mutableStateOf<List<MonitorSample>>(emptyList()) }
    var monitoring by remember { mutableStateOf(true) }
    var monitorIntervalSec by remember { mutableStateOf(2) }
    var thermalGuard by remember {
        mutableStateOf(KernelRepository.thermalGuardEnabled(context))
    }
    var thermalThreshold by remember {
        mutableStateOf(KernelRepository.thermalGuardThreshold(context).toFloat())
    }
    var logText by remember { mutableStateOf("(log belum dimuat)") }
    var showLog by remember { mutableStateOf(false) }
    var showAllThermal by remember { mutableStateOf(false) }
    var updateInfo by remember { mutableStateOf<UpdateChecker.UpdateInfo?>(null) }
    var updateChecked by remember { mutableStateOf(false) }
    var systemTweaks by remember { mutableStateOf<SystemTweaks?>(null) }
    var panicSeconds by remember { mutableStateOf(10f) }
    var panicOnOops by remember { mutableStateOf(false) }
    var bypassCharging by remember { mutableStateOf(false) }
    var selectedNav by remember { mutableStateOf("Engine") }
    var gameMode by remember { mutableStateOf(KernelRepository.gameModeEnabled(context)) }
    var frameBoost by remember { mutableStateOf(KernelRepository.frameBoostEnabled(context)) }
    var thermalSconfig by remember { mutableStateOf(KernelRepository.thermalSconfig(context)) }
    var hudOn by remember { mutableStateOf(KernelRepository.hudEnabled(context)) }
    var gamePackageInput by remember { mutableStateOf("") }
    var gamePackages by remember { mutableStateOf(KernelRepository.gamePackages(context)) }
    var labStates by remember {
        mutableStateOf(
            listOf("gpu", "cpu", "core", "input", "io", "net", "vm", "touch")
                .associateWith { KernelRepository.labEnabled(context, it) }
        )
    }
    val scrollState = rememberScrollState()
    val sectionOffsets = remember { mutableStateMapOf<String, Int>() }
    var diagnosticFile by remember { mutableStateOf<File?>(null) }
    val clipboard = LocalClipboardManager.current
    var frequencyLock by remember {
        mutableStateOf(KernelRepository.frequencyLockEnabled(context))
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    fun setFrequencyLock(enabled: Boolean, currentState: KernelState?) {
        frequencyLock = enabled
        KernelRepository.setFrequencyLockEnabled(context, enabled)
        if (enabled) {
            if (currentState != null) {
                KernelRepository.saveLockedFrequencies(context, currentState)
            }
            if (Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            val intent = Intent(context, FrequencyLockService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            message = "Kunci frekuensi aktif. Batas frekuensi saat ini akan " +
                "dijaga tetap diterapkan, termasuk setelah keluar aplikasi."
        } else {
            context.stopService(Intent(context, FrequencyLockService::class.java))
            message = "Kunci frekuensi dimatikan."
        }
    }

    fun reload() {
        loading = true
        scope.launch {
            val loaded = withContext(Dispatchers.IO) { KernelRepository.load() }
            state = loaded
            loaded.swappiness?.let { swappiness = it.toFloat() }
            loading = false
        }
    }

    fun runAction(successMessage: String, action: () -> Boolean) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) { action() }
            message = if (ok) successMessage else "Gagal. Periksa izin root dan dukungan kernel."
            val loaded = withContext(Dispatchers.IO) { KernelRepository.load() }
            state = loaded
            loaded.swappiness?.let { swappiness = it.toFloat() }
        }
    }

    LaunchedEffect(Unit) {
        AppLog.init(context)
        AppLog.log("app", "Aplikasi dibuka")
        logText = AppLog.readLast(6000)
        reload()
        // Updating the APK kills the lock service while the toggle stays
        // on, so restart it whenever the app opens with the lock enabled.
        PureHosEngine.ensureLockServiceRunning(context)
    }

    LaunchedEffect(state) {
        if (state != null && systemTweaks == null) {
            val tweaks = withContext(Dispatchers.IO) {
                KernelRepository.readSystemTweaks()
            }
            systemTweaks = tweaks
            tweaks.panicSeconds?.let { panicSeconds = it.toFloat() }
            panicOnOops = tweaks.panicOnOops ?: false
            bypassCharging = tweaks.bypassActive
        }
    }

    LaunchedEffect(state, monitoring, monitorIntervalSec) {
        val current = state ?: return@LaunchedEffect
        if (!monitoring) return@LaunchedEffect
        while (true) {
            val sample = withContext(Dispatchers.IO) {
                KernelRepository.readMonitorSample(current)
            }
            monitorSamplesState.value = (monitorSamplesState.value + sample).takeLast(60)
            delay(monitorIntervalSec * 1000L)
        }
    }

    confirmProfile?.let { profile ->
        AlertDialog(
            onDismissRequest = { confirmProfile = null },
            title = { Text("Terapkan profil Performa?") },
            text = {
                Text(
                    "Governor performance dapat membuat Poco F7 lebih panas dan " +
                        "boros baterai. Nilai asli sudah dibackup sebelum perubahan " +
                        "pertama dan bisa dipulihkan dari aplikasi ini."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmProfile = null
                    val current = state
                    if (current != null) {
                        runAction("Profil ${profile.label} diterapkan.") {
                            val ok = KernelRepository.applyProfile(
                                context, profile, current
                            ) > 0
                            if (ok) activeProfile = profile
                            ok
                        }
                    }
                }) { Text("Terapkan") }
            },
            dismissButton = {
                TextButton(onClick = { confirmProfile = null }) { Text("Batal") }
            }
        )
    }

    Scaffold(
        containerColor = Color.Transparent,
        bottomBar = {
            FloatingGlassNavBar(
                selected = selectedNav,
                onSelect = { label ->
                    selectedNav = label
                    scope.launch {
                        scrollState.animateScrollTo(0)
                    }
                }
            )
        },
        topBar = {
            TopAppBar(
                title = { Text("PureHos Engine", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(scrollState)
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (loading && state == null) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(12.dp))
                        Text("Meminta akses root dan membaca kernel...")
                    }
            }

            message?.let { text ->
                Card { Text(text, Modifier.padding(16.dp)) }
            }

            state?.let { current ->
                    val engine = remember(current, frequencyLock, thermalGuard) {
                        PureHosEngine.status(context, current)
                    }
                    if (selectedNav == "Engine") {
                    SectionCard("PureHos Engine", Modifier.onGloballyPositioned { sectionOffsets["Engine"] = it.positionInParent().y.toInt() }) {
                        InfoRow("Engine", if (engine.rootActive) "Aktif" else "Menunggu root")
                        InfoRow("Mode", engine.mode)
                        InfoRow(
                            "Kunci frekuensi",
                            if (engine.frequencyLock) "Aktif" else "Mati"
                        )
                        InfoRow(
                            "Thermal Guard",
                            if (engine.thermalGuard) {
                                "Aktif pada ${engine.thermalThresholdC} °C"
                            } else {
                                "Mati"
                            }
                        )
                    }
                    }

                    if (selectedNav == "Engine") {
                    SectionCard("Status perangkat") {
                        InfoRow("Perangkat", current.device)
                        InfoRow("ROM", current.romDisplay)
                        InfoRow("Kernel", current.kernelVersion)
                        InfoRow("Root", if (current.rootAvailable) "Aktif" else "Tidak terdeteksi")
                        InfoRow("SELinux", current.selinux)
                        current.maxThermalCelsius?.let {
                            InfoRow("Suhu zona terpanas", "%.1f °C".format(it))
                        }
                        if (!current.rootAvailable) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Berikan izin root ke aplikasi ini di Magisk, KernelSU, " +
                                    "atau APatch, lalu tekan Muat ulang."
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { reload() }) { Text("Muat ulang") }
                    }
                    }

                    if (selectedNav == "Engine") {
                    MonitoringSection(
                        current = current,
                        samplesState = monitorSamplesState,
                        monitoring = monitoring,
                        monitorIntervalSec = monitorIntervalSec,
                        onMonitoringChange = { monitoring = it },
                        onIntervalChange = { monitorIntervalSec = it }
                    )
                    }

                    if (selectedNav == "Thermal") {
                    SectionCard("Thermal", Modifier.onGloballyPositioned { sectionOffsets["Thermal"] = it.positionInParent().y.toInt() }) {
                        Text(
                            "Zona thermal kernel kamu, diurutkan dari yang terpanas. " +
                                "Bagian ini read-only demi keamanan hardware; profil " +
                                "thermal akan disesuaikan setelah laporan diagnostik " +
                                "dari perangkatmu terbaca."
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "Thermal Guard",
                                modifier = Modifier.weight(1f),
                                fontWeight = FontWeight.Bold
                            )
                            Switch(
                                checked = thermalGuard,
                                enabled = current.rootAvailable,
                                onCheckedChange = { enabled ->
                                    thermalGuard = enabled
                                    KernelRepository.setThermalGuard(
                                        context, enabled,
                                        thermalThreshold.toInt(), current
                                    )
                                    if (enabled && !frequencyLock) {
                                        setFrequencyLock(true, current)
                                    }
                                    message = if (enabled) {
                                        "Thermal Guard aktif pada ${thermalThreshold.toInt()} °C " +
                                            "(sensor cpu_therm kernel kamu)."
                                    } else {
                                        "Thermal Guard dimatikan."
                                    }
                                }
                            )
                        }
                        Text(
                            "Bila cpu_therm mencapai ambang ini, maksimum tiap cluster " +
                                "dibatasi sekitar 60% sampai suhu turun 3 °C di bawah ambang. " +
                                "Membutuhkan Kunci frekuensi CPU, yang otomatis diaktifkan."
                        )
                        Text("Ambang: ${thermalThreshold.toInt()} °C")
                        Slider(
                            value = thermalThreshold,
                            onValueChange = { thermalThreshold = it },
                            onValueChangeFinished = {
                                if (thermalGuard) {
                                    KernelRepository.setThermalGuard(
                                        context, true,
                                        thermalThreshold.toInt(), current
                                    )
                                }
                            },
                            valueRange = 38f..55f,
                            steps = 16,
                            enabled = current.rootAvailable
                        )
                        val keySensors = listOf(
                            "cpu_therm", "batt_therm", "battery", "display_therm",
                            "charger_therm", "quiet_therm", "xo_therm", "wifi_therm"
                        )
                        Text("Sensor utama", fontWeight = FontWeight.Bold)
                        keySensors.forEach { type ->
                            val zone = current.thermalZones.firstOrNull { it.type == type }
                            if (zone != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(type, modifier = Modifier.weight(1f))
                                    Text(
                                        zone.tempCelsius?.let { "%.1f °C".format(it) } ?: "-",
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "mi_thermald: sconfig=${current.thermalMessage["sconfig"] ?: "-"}, " +
                                "balance_mode=${current.thermalMessage["balance_mode"] ?: "-"}, " +
                                "temp_state=${current.thermalMessage["temp_state"] ?: "-"}"
                        )
                        Spacer(Modifier.height(12.dp))
                        Text("Zona terpanas", fontWeight = FontWeight.Bold)
                        if (current.thermalZones.isEmpty()) {
                            Text("Tidak ada thermal zone yang terbaca.")
                        }
                        current.thermalZones
                            .filter { KernelRepository.isRealTemperatureZone(it) }
                            .take(if (showAllThermal) 74 else 8).forEach { zone ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "${zone.type ?: zone.name}",
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    zone.tempCelsius?.let { "%.1f °C".format(it) } ?: "-",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        OutlinedButton(onClick = { showAllThermal = !showAllThermal }) {
                            Text(
                                if (showAllThermal) "Tampilkan lebih sedikit"
                                else "Tampilkan semua zona & cooling device"
                            )
                        }
                        if (current.coolingDevices.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            Text("Cooling devices", fontWeight = FontWeight.Bold)
                            current.coolingDevices.take(if (showAllThermal) 67 else 8).forEach { device ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "${device.type ?: device.name}",
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text("${device.curState ?: "-"} / ${device.maxState ?: "-"}")
                                }
                            }
                        }
                    }
                    }

                    if (selectedNav == "Profil") {
                    SectionCard("Profil tweak", Modifier.onGloballyPositioned { sectionOffsets["Profil"] = it.positionInParent().y.toInt() }) {
                        Text(
                            "Profil hanya memakai governor dan frekuensi yang benar-benar " +
                                "disediakan kernel kamu. Tidak ada frekuensi yang di-hardcode."
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Profile.entries.forEach { profile ->
                                val selected = profile == activeProfile
                                val onClick = {
                                    if (profile == Profile.PERFORMANCE) {
                                        confirmProfile = profile
                                    } else {
                                        runAction("Profil ${profile.label} diterapkan.") {
                                            val ok = KernelRepository.applyProfile(
                                                context, profile, current
                                            ) > 0
                                            if (ok) activeProfile = profile
                                            ok
                                        }
                                    }
                                }
                                if (selected) {
                                    Button(
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(
                                            horizontal = 4.dp, vertical = 10.dp
                                        ),
                                        enabled = current.rootAvailable,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color(0xFF22D3EE),
                                            contentColor = Color(0xFF06202B)
                                        ),
                                        shape = RoundedCornerShape(50),
                                        onClick = onClick
                                    ) {
                                        Text(
                                            "✓ ${profile.label}",
                                            maxLines = 1,
                                            softWrap = false,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                } else {
                                    OutlinedButton(
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(
                                            horizontal = 4.dp, vertical = 10.dp
                                        ),
                                        enabled = current.rootAvailable,
                                        border = BorderStroke(
                                            1.dp, Color.White.copy(alpha = 0.35f)
                                        ),
                                        shape = RoundedCornerShape(50),
                                        onClick = onClick
                                    ) {
                                        Text(
                                            profile.label,
                                            maxLines = 1,
                                            softWrap = false,
                                            fontSize = 13.sp
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            activeProfile?.let {
                                "Profil aktif: ${it.label} ✓"
                            } ?: "Belum ada profil yang dipilih."
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(
                            enabled = current.rootAvailable && KernelRepository.hasBackup(context),
                            onClick = {
                                runAction("Nilai asli berhasil dipulihkan.") {
                                    KernelRepository.restore(context) > 0
                                }
                            }
                        ) { Text("Pulihkan nilai asli") }
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Terapkan profil terakhir saat boot", Modifier.weight(1f))
                            Switch(
                                checked = applyOnBoot,
                                onCheckedChange = { enabled ->
                                    if (enabled && KernelRepository.lastProfile(context) == null) {
                                        message = "Pilih satu profil dulu sebelum mengaktifkan ini."
                                    } else {
                                        applyOnBoot = enabled
                                        KernelRepository.setApplyOnBoot(context, enabled)
                                    }
                                }
                            )
                        }
                    }
                    }

                    if (selectedNav == "CPU") {
                    SectionCard("CPU cluster", Modifier.onGloballyPositioned { sectionOffsets["CPU"] = it.positionInParent().y.toInt() }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "Kunci frekuensi CPU",
                                modifier = Modifier.weight(1f),
                                fontWeight = FontWeight.Bold
                            )
                            Switch(
                                checked = frequencyLock,
                                enabled = current.rootAvailable,
                                onCheckedChange = { enabled ->
                                    setFrequencyLock(enabled, current)
                                }
                            )
                        }
                        Text(
                            "Aktifkan bila HyperOS mengembalikan frekuensi setelah " +
                                "diubah. Batas yang terkunci diterapkan ulang setiap " +
                                "3 detik oleh layanan latar depan. Geser slider lalu " +
                                "lepaskan untuk langsung menerapkan dan mengunci nilai baru."
                        )
                        OutlinedButton(
                            enabled = current.rootAvailable && frequencyLock,
                            onClick = {
                                KernelRepository.saveLockedFrequencies(context, current)
                                AppLog.log("lock", "Kunci diperbarui dari frekuensi saat ini")
                                message = "Kunci frekuensi diperbarui dari nilai saat ini."
                            }
                        ) { Text("Perbarui kunci dari frekuensi saat ini") }
                        Spacer(Modifier.height(12.dp))
                        if (current.policies.isEmpty()) {
                            Text("Tidak ada cpufreq policy yang terbaca dari kernel.")
                        }
                        current.policies.forEach { policy ->
                            Text(policy.name, fontWeight = FontWeight.Bold)
                            InfoRow("Governor", policy.governor ?: "-")
                            InfoRow(
                                "Frekuensi",
                                "${formatMhz(policy.minFreqKhz)} - ${formatMhz(policy.maxFreqKhz)}"
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                policy.availableGovernors.forEach { governor ->
                                    FilterChip(
                                        selected = governor == policy.governor,
                                        enabled = current.rootAvailable,
                                        onClick = {
                                            runAction("${policy.name}: governor $governor diterapkan.") {
                                                KernelRepository.setCpuGovernor(
                                                    context, current, policy, governor
                                                )
                                            }
                                        },
                                        label = { Text(governor) }
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            CpuFrequencyEditor(
                                policy = policy,
                                enabled = current.rootAvailable,
                                onApply = { minKhz, maxKhz ->
                                    scope.launch {
                                        val ok = withContext(Dispatchers.IO) {
                                            val applied = KernelRepository.setCpuFrequencies(
                                                context, current, policy, minKhz, maxKhz
                                            )
                                            if (applied && frequencyLock) {
                                                KernelRepository.updateLockedFrequency(
                                                    context, policy.path, minKhz, maxKhz
                                                )
                                            }
                                            applied
                                        }
                                        if (!ok) {
                                            message = "${policy.name}: gagal menulis " +
                                                "frekuensi. Periksa izin root."
                                        } else {
                                            message = "${policy.name}: frekuensi " +
                                                "${minKhz / 1000}-${maxKhz / 1000} MHz " +
                                                "diterapkan, memverifikasi..."
                                            // Verify after a delay: ROM power services
                                            // sometimes revert cpufreq limits.
                                            delay(2500)
                                            val verified = withContext(Dispatchers.IO) {
                                                KernelRepository.load()
                                            }
                                            state = verified
                                            val actual = verified.policies
                                                .firstOrNull { it.name == policy.name }
                                            message = when {
                                                actual == null ->
                                                    "${policy.name}: tidak terbaca saat verifikasi."
                                                actual.minFreqKhz == minKhz &&
                                                    actual.maxFreqKhz == maxKhz ->
                                                    "${policy.name}: terverifikasi tetap " +
                                                        "${minKhz / 1000}-${maxKhz / 1000} MHz."
                                                frequencyLock ->
                                                    "${policy.name}: HyperOS sempat mengubah " +
                                                        "frekuensi, kunci frekuensi akan " +
                                                        "mengembalikannya ke " +
                                                        "${minKhz / 1000}-${maxKhz / 1000} MHz."
                                                else ->
                                                    "${policy.name}: HyperOS mengembalikan " +
                                                        "frekuensi ke " +
                                                        "${formatMhz(actual.minFreqKhz)}-" +
                                                        "${formatMhz(actual.maxFreqKhz)}. " +
                                                        "Aktifkan Kunci frekuensi CPU di atas."
                                            }
                                        }
                                    }
                                }
                            )
                            Spacer(Modifier.height(16.dp))
                        }
                    }
                    }

                    if (selectedNav == "CPU") {
                    SectionCard("GPU") {
                        if (current.gpuPath == null) {
                            Text("Node devfreq GPU tidak ditemukan pada kernel ini.")
                        } else {
                            InfoRow("Node", current.gpuPath)
                            InfoRow("Governor", current.gpuGovernor ?: "-")
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                current.gpuAvailableGovernors.forEach { governor ->
                                    FilterChip(
                                        selected = governor == current.gpuGovernor,
                                        enabled = current.rootAvailable,
                                        onClick = {
                                            runAction("GPU governor $governor diterapkan.") {
                                                KernelRepository.setGpuGovernor(
                                                    context, current, governor
                                                )
                                            }
                                        },
                                        label = { Text(governor) }
                                    )
                                }
                            }
                        }
                        if (current.gpuAvailableFreqsHz.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            GpuFrequencyEditor(
                                freqsHz = current.gpuAvailableFreqsHz,
                                currentMinHz = current.gpuMinFreqHz,
                                currentMaxHz = current.gpuMaxFreqHz,
                                enabled = current.rootAvailable,
                                onApply = { minHz, maxHz ->
                                    runAction(
                                        "GPU: frekuensi ${minHz / 1000000}-" +
                                            "${maxHz / 1000000} MHz diterapkan."
                                    ) {
                                        KernelRepository.setGpuFrequencies(
                                            context, current, minHz, maxHz
                                        )
                                    }
                                }
                            )
                            Text(
                                "Catatan F7 kamu: thermal_pwrlevel membatasi GPU ke " +
                                    "763 MHz saat ini, jadi maksimum di atas itu bisa " +
                                    "ditahan mi_thermald sampai suhu turun."
                            )
                        }
                    }
                    }

                    if (selectedNav == "Profil") {
                    SectionCard("I/O scheduler") {
                        if (current.ioDevices.isEmpty()) {
                            Text("Tidak ada block device yang scheduler-nya terbaca.")
                        }
                        current.ioDevices.forEach { device ->
                            Text(device.name, fontWeight = FontWeight.Bold)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                device.availableSchedulers.forEach { scheduler ->
                                    FilterChip(
                                        selected = scheduler == device.currentScheduler,
                                        enabled = current.rootAvailable,
                                        onClick = {
                                            runAction("${device.name}: scheduler $scheduler diterapkan.") {
                                                KernelRepository.setIoScheduler(
                                                    context, current, device, scheduler
                                                )
                                            }
                                        },
                                        label = { Text(scheduler) }
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                        }
                    }

                                        SectionCard("Sistem & Daya") {
                        Text("Low Memory Killer", fontWeight = FontWeight.Bold)
                        Text(
                            "Mengatur tekanan memori bebas untuk lmkd Android. " +
                                "Saat ini min_free=${systemTweaks?.minFreeKb ?: "-"} KB, " +
                                "watermark=${systemTweaks?.watermarkScaleFactor ?: "-"}, " +
                                "vfs_cache_pressure=${systemTweaks?.vfsCachePressure ?: "-"}. " +
                                "Preset aktif: " +
                                (KernelRepository.lmkPreset(context) ?: "belum dipilih") +
                                ". HyperOS mengembalikan watermark, jadi preset " +
                                "dijaga ulang setiap 3 detik oleh layanan."
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("Ringan", "Seimbang", "Agresif").forEach { preset ->
                                OutlinedButton(
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(
                                        horizontal = 4.dp, vertical = 8.dp
                                    ),
                                    shape = RoundedCornerShape(50),
                                    enabled = current.rootAvailable,
                                    onClick = {
                                        val svc = Intent(
                                            context, FrequencyLockService::class.java
                                        )
                                        if (Build.VERSION.SDK_INT >=
                                            Build.VERSION_CODES.O
                                        ) {
                                            context.startForegroundService(svc)
                                        } else {
                                            context.startService(svc)
                                        }
                                        runAction(
                                            "LMK preset $preset diterapkan dan " +
                                                "dijaga layanan latar depan."
                                        ) {
                                            val ok = KernelRepository.applyLmkPreset(context, preset)
                                            systemTweaks =
                                                KernelRepository.readSystemTweaks()
                                            ok
                                        }
                                    }
                                ) {
                                    Text(preset, maxLines = 1, softWrap = false, fontSize = 13.sp)
                                }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Text("Kernel Panic", fontWeight = FontWeight.Bold)
                        Text(
                            "Reboot otomatis ${panicSeconds.toInt()} detik setelah " +
                                "kernel panic (0 = tidak reboot). Aplikasi ini tidak " +
                                "memicu panic sungguhan demi keamanan perangkat."
                        )
                        Slider(
                            value = panicSeconds,
                            onValueChange = { panicSeconds = it },
                            valueRange = 0f..60f,
                            steps = 59,
                            enabled = current.rootAvailable
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Panic saat oops", Modifier.weight(1f))
                            Switch(
                                checked = panicOnOops,
                                enabled = current.rootAvailable,
                                onCheckedChange = { panicOnOops = it }
                            )
                        }
                        Button(
                            enabled = current.rootAvailable,
                            onClick = {
                                runAction("Pengaturan kernel panic diterapkan.") {
                                    KernelRepository.setKernelPanic(
                                        panicSeconds.toInt(), panicOnOops
                                    )
                                }
                            }
                        ) { Text("Terapkan kernel panic") }
                        Spacer(Modifier.height(16.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Bypass Charging", fontWeight = FontWeight.Bold)
                                Text(
                                    systemTweaks?.bypassNode?.let {
                                        "Node: $it"
                                    } ?: "Node bypass tidak ditemukan di kernel ini. " +
                                        "Kirim laporan diagnostik agar bisa disesuaikan."
                                )
                            }
                            Switch(
                                checked = bypassCharging,
                                enabled = current.rootAvailable &&
                                    systemTweaks?.bypassNode != null,
                                onCheckedChange = { enabled ->
                                    bypassCharging = enabled
                                    runAction(
                                        if (enabled) "Bypass charging aktif."
                                        else "Bypass charging mati, pengisian normal."
                                    ) {
                                        KernelRepository.setBypassCharging(enabled)
                                    }
                                }
                            )
                        }
                    }
                    }

                    if (selectedNav == "Profil") {
                    SectionCard("Memori virtual") {
                        Text("vm.swappiness: ${swappiness.toInt()}")
                        Slider(
                            value = swappiness,
                            onValueChange = { swappiness = it },
                            valueRange = 0f..100f,
                            steps = 99,
                            enabled = current.rootAvailable
                        )
                        Button(
                            enabled = current.rootAvailable,
                            onClick = {
                                runAction("vm.swappiness diatur ke ${swappiness.toInt()}.") {
                                    KernelRepository.setSwappiness(
                                        context, current, swappiness.toInt()
                                    )
                                }
                            }
                        ) { Text("Terapkan swappiness") }
                    }
                    }

                    if (selectedNav == "Game") {
                    SectionCard("TurboPureHos Lab") {
                        Text(
                            "Menu lab eksklusif Snapdragon 8s Gen 4: tweak " +
                                "sistem dari proyek kernel publik (vtools, " +
                                "CoreFlow, Pentas, Adreno boost). Node yang " +
                                "tidak ada di kernel kamu dilewati dan " +
                                "tercatat di log."
                        )
                        Spacer(Modifier.height(8.dp))
                        listOf(
                            "gpu" to ("GPU Turbo Adreno" to
                                "bus_split off, idle timer GPU panjang"),
                            "cpu" to ("CPU Turbo WALT" to
                                "up_rate 0, down_rate 5 ms di semua cluster"),
                            "core" to ("Core Control Off" to
                                "semua core tetap online, tanpa hotplug"),
                            "input" to ("Input Boost" to
                                "walt sched_boost + uclamp sentuh"),
                            "io" to ("I/O Turbo UFS" to
                                "read_ahead 1024, nr_requests 256, add_random off"),
                            "net" to ("Network Turbo" to
                                "TCP BBR, fastopen, buffer 16 MB"),
                            "vm" to ("VM Turbo" to
                                "dirty ratio rendah, schedstats off"),
                            "touch" to ("Touch Turbo" to
                                "uclamp grup sentuh latency sensitive")
                        ).forEach { (key, texts) ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(texts.first, fontWeight = FontWeight.Bold)
                                    Text(texts.second)
                                }
                                Switch(
                                    checked = labStates[key] == true,
                                    enabled = current.rootAvailable,
                                    onCheckedChange = { enabled ->
                                        labStates = labStates + (key to enabled)
                                        runAction(
                                            "${texts.first} " +
                                                if (enabled) "aktif." else "mati."
                                        ) {
                                            KernelRepository.setLabToggle(
                                                context, key, enabled
                                            )
                                        }
                                    }
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }

                    SectionCard("Mode Game") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Mode Game", fontWeight = FontWeight.Bold)
                                Text(
                                    "Profil Performa + thermal gaming + frame boost " +
                                        "migt/metis, terinspirasi Pentas (Yasvara) " +
                                        "untuk onyx. Matikan untuk kembali ke Seimbang."
                                )
                            }
                            Switch(
                                checked = gameMode,
                                enabled = current.rootAvailable,
                                onCheckedChange = { enabled ->
                                    gameMode = enabled
                                    activeProfile = if (enabled) Profile.PERFORMANCE else Profile.BALANCED
                                    runAction(
                                        if (enabled) "Mode Game aktif."
                                        else "Mode Game mati, kembali Seimbang."
                                    ) {
                                        KernelRepository.applyGameMode(
                                            context, current, enabled
                                        )
                                    }
                                }
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Text("Profil thermal gaming (sconfig)", fontWeight = FontWeight.Bold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                0 to "Default",
                                19 to "Balanced Gaming",
                                18 to "Heavy Gaming",
                                6 to "Performance",
                                26 to "High FPS",
                                20 to "Genshin",
                                25 to "Honkai Star Rail"
                            ).forEach { (sconfig, label) ->
                                FilterChip(
                                    selected = thermalSconfig == sconfig,
                                    enabled = current.rootAvailable,
                                    onClick = {
                                        thermalSconfig = sconfig
                                        runAction("Thermal $label (sconfig $sconfig) diterapkan.") {
                                            KernelRepository.setThermalSconfig(
                                                context, sconfig
                                            )
                                        }
                                    },
                                    label = { Text(label) }
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Frame Boost Poco F7", fontWeight = FontWeight.Bold)
                                Text(
                                    "Terbukti di kernel DumpC2J kamu: walt " +
                                        "sched_boost + uclamp top-app 25% " +
                                        "latency sensitive + uclamp sentuh."
                                )
                            }
                            Switch(
                                checked = frameBoost,
                                enabled = current.rootAvailable,
                                onCheckedChange = { enabled ->
                                    frameBoost = enabled
                                    runAction(
                                        if (enabled) "Frame boost aktif."
                                        else "Frame boost mati."
                                    ) {
                                        KernelRepository.setFrameBoost(context, enabled)
                                    }
                                }
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("HUD melayang", fontWeight = FontWeight.Bold)
                                Text(
                                    "Pill kaca di atas game: CPU MHz, suhu, " +
                                        "baterai, watt. Perlu izin tampil di atas " +
                                        "aplikasi lain."
                                )
                            }
                            Switch(
                                checked = hudOn,
                                onCheckedChange = { enabled ->
                                    if (enabled &&
                                        !Settings.canDrawOverlays(context)
                                    ) {
                                        message = "Berikan izin tampil di atas " +
                                            "aplikasi lain, lalu aktifkan HUD lagi."
                                        context.startActivity(
                                            Intent(
                                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                Uri.parse("package:${context.packageName}")
                                            )
                                        )
                                    } else {
                                        hudOn = enabled
                                        KernelRepository.setHudEnabled(context, enabled)
                                        val intent = Intent(
                                            context, GameHudService::class.java
                                        )
                                        if (enabled) {
                                            context.startService(intent)
                                        } else {
                                            context.stopService(intent)
                                        }
                                    }
                                }
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Text("Daftar game", fontWeight = FontWeight.Bold)
                        Text(
                            "Simpan package game kamu, misalnya " +
                                "com.miHoYo.GenshinImpact. Daftar ini untuk " +
                                "profil per-game berikutnya."
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = gamePackageInput,
                                onValueChange = { gamePackageInput = it },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                label = { Text("Package game") }
                            )
                            Button(onClick = {
                                if (gamePackageInput.isNotBlank()) {
                                    KernelRepository.addGamePackage(
                                        context, gamePackageInput
                                    )
                                    gamePackages =
                                        KernelRepository.gamePackages(context)
                                    gamePackageInput = ""
                                }
                            }) { Text("Tambah") }
                        }
                        gamePackages.forEach { pkg ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(pkg, Modifier.weight(1f))
                                OutlinedButton(onClick = {
                                    KernelRepository.removeGamePackage(context, pkg)
                                    gamePackages =
                                        KernelRepository.gamePackages(context)
                                }) { Text("Hapus") }
                            }
                        }
                    }
                    }

                    if (selectedNav == "Log") {
                    SectionCard("Log & Diagnostik", Modifier.onGloballyPositioned { sectionOffsets["Log"] = it.positionInParent().y.toInt() }) {
                        Text(
                            "Untuk debugging langsung dari hape kamu: aktifkan kunci " +
                                "frekuensi, turunkan frekuensi, tunggu sekitar 10 detik, " +
                                "lalu buat laporan diagnostik dan bagikan file-nya ke " +
                                "chat Muse. Laporan berisi node kernel, thermal, GPU, " +
                                "dan log hasil penulisan frekuensi."
                        )
                        Spacer(Modifier.height(12.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                scope.launch {
                                    message = "Membuat laporan diagnostik..."
                                    val report = withContext(Dispatchers.IO) {
                                        KernelRepository.collectDiagnostics(context)
                                    }
                                    val file = File(
                                        context.cacheDir,
                                        "diagnostik-pocof7.txt"
                                    )
                                    withContext(Dispatchers.IO) {
                                        file.writeText(report)
                                    }
                                    diagnosticFile = file
                                    logText = AppLog.readLast(6000)
                                    message = "Laporan diagnostik siap (${report.length} " +
                                        "karakter). Tekan Bagikan laporan lalu kirim " +
                                        "file-nya ke chat Muse."
                                }
                            }) { Text("Buat laporan diagnostik") }
                            OutlinedButton(
                                enabled = diagnosticFile != null,
                                onClick = {
                                    val file = diagnosticFile ?: return@OutlinedButton
                                    val uri = FileProvider.getUriForFile(
                                        context,
                                        context.packageName + ".fileprovider",
                                        file
                                    )
                                    val share = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        putExtra(
                                            Intent.EXTRA_SUBJECT,
                                            "Diagnostik PureHos Engine"
                                        )
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(
                                        Intent.createChooser(share, "Bagikan laporan diagnostik")
                                    )
                                }
                            ) { Text("Bagikan laporan") }
                            OutlinedButton(onClick = {
                                clipboard.setText(AnnotatedString(AppLog.readAll()))
                                message = "Log disalin. Tempelkan ke chat Muse bila perlu."
                            }) { Text("Salin log") }
                            OutlinedButton(onClick = {
                                logText = AppLog.readLast(6000)
                            }) { Text("Muat ulang log") }
                            OutlinedButton(onClick = {
                                AppLog.clear()
                                AppLog.log("app", "Log dibersihkan oleh pengguna")
                                logText = AppLog.readLast(6000)
                            }) { Text("Hapus log") }
                        }
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(onClick = { showLog = !showLog }) {
                            Text(if (showLog) "Sembunyikan log" else "Tampilkan log")
                        }
                        if (showLog) {
                        Spacer(Modifier.height(8.dp))
                        Card {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .height(240.dp)
                                    .verticalScroll(rememberScrollState())
                                    .padding(12.dp)
                            ) {
                                Text(
                                    logText,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        }
                    }

                                        SectionCard("Pembaruan") {
                        InfoRow(
                            "Versi terpasang",
                            "v${UpdateChecker.currentVersionName(context)}"
                        )
                        val info = updateInfo
                        if (info != null &&
                            info.versionCode > UpdateChecker.currentVersionCode(context)
                        ) {
                            Text(
                                "Versi baru v${info.versionName} tersedia. ${info.notes}",
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = {
                                scope.launch {
                                    message = "Mengunduh PureHos Engine v${info.versionName}..."
                                    val result = withContext(Dispatchers.IO) {
                                        UpdateChecker.downloadAndInstall(context, info)
                                    }
                                    message = when (result) {
                                        "ok" -> "APK terunduh, konfirmasi install " +
                                            "di layar berikutnya."
                                        "not_ready" -> "Release v${info.versionName} " +
                                            "masih dibangun GitHub Actions. Tunggu " +
                                            "1-2 menit lalu tekan Unduh lagi."
                                        else -> "Unduhan gagal. Periksa koneksi " +
                                            "lalu coba lagi."
                                    }
                                }
                            }) { Text("Unduh & install v${info.versionName}") }
                        } else if (updateChecked) {
                            Text("Sudah versi terbaru dari repo GitHub.")
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = {
                            scope.launch {
                                message = "Memeriksa pembaruan di GitHub..."
                                val result = withContext(Dispatchers.IO) {
                                    UpdateChecker.check()
                                }
                                updateInfo = result
                                updateChecked = true
                                message = when {
                                    result == null ->
                                        "Gagal memeriksa pembaruan. Periksa koneksi internet."
                                    result.versionCode >
                                        UpdateChecker.currentVersionCode(context) ->
                                        "Pembaruan v${result.versionName} tersedia."
                                    else -> "Sudah versi terbaru."
                                }
                            }
                        }) { Text("Cek pembaruan") }
                        Text(
                            "Update tersinkron dari repo yansyah69/PureHos-Engine. " +
                                "Android tetap meminta konfirmasi sebelum install."
                        )
                    }
                    }

                    if (selectedNav == "Log") {
                    SectionCard("Keamanan") {
                        Text("Modul root terpasang", fontWeight = FontWeight.Bold)
                        val modules = remember(current) {
                            KernelRepository.installedModules()
                        }
                        if (modules.isEmpty()) {
                            Text("Tidak ada modul terbaca di /data/adb/modules.")
                        } else {
                            modules.forEach { module ->
                                InfoRow(module, "terpasang")
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Aplikasi ini sengaja tidak menonaktifkan thermal protection " +
                                "dan tidak menyediakan terminal root bebas. Semua penulisan " +
                                "dibatasi ke path sysfs/procfs yang divalidasi dan nilai yang " +
                                "didukung kernel."
                        )
                    }
                    }
            }
        }
    }
}

@Composable
private fun CpuFrequencyEditor(
    policy: CpuPolicy,
    enabled: Boolean,
    onApply: (minKhz: Long, maxKhz: Long) -> Unit
) {
    val freqs = policy.availableFreqsKhz
    if (freqs.size < 2) {
        Text("Daftar frekuensi kernel tidak tersedia untuk cluster ini.")
        return
    }
    fun nearestIndex(targetKhz: Long?): Int {
        if (targetKhz == null) return 0
        return freqs.indices.minByOrNull { kotlin.math.abs(freqs[it] - targetKhz) } ?: 0
    }
    var minIndex by remember(policy.name, policy.minFreqKhz) {
        mutableFloatStateOf(nearestIndex(policy.minFreqKhz).toFloat())
    }
    var maxIndex by remember(policy.name, policy.maxFreqKhz) {
        mutableFloatStateOf(nearestIndex(policy.maxFreqKhz).toFloat())
    }
    val selectedMin = freqs[minIndex.toInt().coerceIn(0, freqs.lastIndex)]
    val selectedMax = freqs[maxIndex.toInt().coerceIn(0, freqs.lastIndex)]

    Text("Editor frekuensi", fontWeight = FontWeight.Bold)
    Text("Minimum: ${selectedMin / 1000} MHz")
    Slider(
        value = minIndex,
        onValueChange = { value ->
            minIndex = value
            if (value > maxIndex) maxIndex = value
        },
        valueRange = 0f..freqs.lastIndex.toFloat(),
        steps = (freqs.size - 2).coerceAtLeast(0),
        enabled = enabled,
        onValueChangeFinished = { onApply(selectedMin, selectedMax) }
    )
    Text("Maksimum: ${selectedMax / 1000} MHz")
    Slider(
        value = maxIndex,
        onValueChange = { value ->
            maxIndex = value
            if (value < minIndex) minIndex = value
        },
        valueRange = 0f..freqs.lastIndex.toFloat(),
        steps = (freqs.size - 2).coerceAtLeast(0),
        enabled = enabled,
        onValueChangeFinished = { onApply(selectedMin, selectedMax) }
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Button(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
            enabled = enabled,
            onClick = { onApply(selectedMin, selectedMax) }
        ) { Text("Terapkan frekuensi", maxLines = 1, softWrap = false, fontSize = 13.sp) }
        OutlinedButton(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
            enabled = enabled,
            onClick = { onApply(freqs.first(), freqs.last()) }
        ) { Text("Frekuensi penuh", maxLines = 1, softWrap = false, fontSize = 13.sp) }
    }
    Text(
        "Pilihan hanya dari frekuensi yang disediakan kernel, " +
            "jadi tidak ada overclock di luar batas resmi kernel."
    )
}

private data class ChartSeries(
    val label: String,
    val color: Color,
    val values: List<Float?>,
    val currentText: String
)

@Composable
private fun LineChart(
    series: List<ChartSeries>,
    yMin: Float,
    yMax: Float,
    yUnit: String,
    chartHeightDp: Int = 180,
    maxPoints: Int = 60
) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.width(72.dp).height(chartHeightDp.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text("${yMax.toInt()} $yUnit")
            Text("${((yMin + yMax) / 2).toInt()} $yUnit")
            Text("${yMin.toInt()} $yUnit")
        }
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(chartHeightDp.dp)
        ) {
            val range = (yMax - yMin).coerceAtLeast(1f)
            // Horizontal grid lines.
            for (i in 0..4) {
                val y = size.height * i / 4f
                drawLine(
                    color = Color.Gray.copy(alpha = 0.35f),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1f
                )
            }
            series.forEach { item ->
                val offset = (maxPoints - item.values.size).coerceAtLeast(0)
                var path: Path? = null
                var lastPoint: Offset? = null
                item.values.forEachIndexed { index, value ->
                    if (value == null) {
                        path?.let {
                            drawPath(it, item.color, style = Stroke(width = 3f))
                        }
                        path = null
                        return@forEachIndexed
                    }
                    val x = if (maxPoints <= 1) {
                        size.width
                    } else {
                        size.width * (offset + index) / (maxPoints - 1)
                    }
                    val normalized = ((value - yMin) / range).coerceIn(0f, 1f)
                    val y = size.height * (1f - normalized)
                    val point = Offset(x, y)
                    if (path == null) {
                        path = Path().apply { moveTo(point.x, point.y) }
                    } else {
                        path?.lineTo(point.x, point.y)
                    }
                    lastPoint = point
                }
                path?.let { drawPath(it, item.color, style = Stroke(width = 3f)) }
                lastPoint?.let { drawCircle(item.color, radius = 5f, center = it) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChartLegend(series: List<ChartSeries>) {
    Spacer(Modifier.height(8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        series.forEach { item ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(10.dp)
                        .background(item.color, CircleShape)
                )
                Text(
                    " ${item.label}: ${item.currentText}",
                    modifier = Modifier.padding(end = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color.Black.copy(alpha = 0.42f)
        ),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(Modifier.padding(18.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, fontWeight = FontWeight.SemiBold)
        Text(value, modifier = Modifier.padding(start = 16.dp))
    }
}

private fun formatMhz(khz: Long?): String =
    if (khz == null) "-" else "${khz / 1000} MHz"


@Composable
private fun GpuFrequencyEditor(
    freqsHz: List<Long>,
    currentMinHz: Long?,
    currentMaxHz: Long?,
    enabled: Boolean,
    onApply: (Long, Long) -> Unit
) {
    var minIndex by remember(currentMinHz, freqsHz) {
        mutableFloatStateOf(
            freqsHz.indexOf(currentMinHz).takeIf { it >= 0 }?.toFloat() ?: 0f
        )
    }
    var maxIndex by remember(currentMaxHz, freqsHz) {
        mutableFloatStateOf(
            freqsHz.indexOf(currentMaxHz).takeIf { it >= 0 }?.toFloat()
                ?: freqsHz.lastIndex.toFloat()
        )
    }
    val selectedMin = freqsHz[minIndex.toInt().coerceIn(0, freqsHz.lastIndex)]
    val selectedMax = freqsHz[maxIndex.toInt().coerceIn(0, freqsHz.lastIndex)]
    Text("Editor frekuensi GPU", fontWeight = FontWeight.Bold)
    Text("Minimum: ${selectedMin / 1000000} MHz")
    Slider(
        value = minIndex,
        onValueChange = {
            minIndex = it
            if (it > maxIndex) maxIndex = it
        },
        valueRange = 0f..freqsHz.lastIndex.toFloat(),
        steps = (freqsHz.size - 2).coerceAtLeast(0),
        enabled = enabled,
        onValueChangeFinished = { onApply(selectedMin, selectedMax) }
    )
    Text("Maksimum: ${selectedMax / 1000000} MHz")
    Slider(
        value = maxIndex,
        onValueChange = {
            maxIndex = it
            if (it < minIndex) minIndex = it
        },
        valueRange = 0f..freqsHz.lastIndex.toFloat(),
        steps = (freqsHz.size - 2).coerceAtLeast(0),
        enabled = enabled,
        onValueChangeFinished = { onApply(selectedMin, selectedMax) }
    )
}


/**
 * Isolated so a new sample every 1-5 seconds recomposes only this card,
 * not the whole screen. That was the main source of scroll jank.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MonitoringSection(
    current: KernelState,
    samplesState: State<List<MonitorSample>>,
    monitoring: Boolean,
    monitorIntervalSec: Int,
    onMonitoringChange: (Boolean) -> Unit,
    onIntervalChange: (Int) -> Unit
) {
    val samples = samplesState.value
    SectionCard("Monitoring real-time") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Sampling otomatis", Modifier.weight(1f))
                            Switch(
                                checked = monitoring,
                                onCheckedChange = onMonitoringChange
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(1, 2, 5).forEach { seconds ->
                                FilterChip(
                                    selected = monitorIntervalSec == seconds,
                                    onClick = { onIntervalChange(seconds) },
                                    label = { Text("Setiap $seconds dtk") }
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        if (samples.isEmpty()) {
                            Text("Menunggu sampel pertama...")
                        } else {
                            val cpuColors = listOf(
                                Color(0xFF4FC3F7), Color(0xFF81C784),
                                Color(0xFFFFD54F), Color(0xFFBA68C8),
                                Color(0xFFFF8A65)
                            )
                            val cpuSeries = current.policies.mapIndexed { index, policy ->
                                ChartSeries(
                                    label = policy.name,
                                    color = cpuColors[index % cpuColors.size],
                                    values = samples.map {
                                        it.cpuFreqMhz[policy.name]?.toFloat()
                                    },
                                    currentText = samples.last()
                                        .cpuFreqMhz[policy.name]
                                        ?.let { "$it MHz" } ?: "-"
                                )
                            }
                            val cpuCeiling = current.policies
                                .mapNotNull { it.maxFreqKhz }
                                .maxOrNull()
                                ?.div(1000)
                                ?.toFloat()
                                ?: (cpuSeries.flatMap { it.values }
                                    .filterNotNull().maxOrNull() ?: 1000f)
                            Text("Frekuensi CPU", fontWeight = FontWeight.Bold)
                            LineChart(
                                series = cpuSeries,
                                yMin = 0f,
                                yMax = cpuCeiling.coerceAtLeast(100f),
                                yUnit = "MHz"
                            )
                            ChartLegend(cpuSeries)
                            Spacer(Modifier.height(16.dp))
                            val tempSeries = listOf(
                                ChartSeries(
                                    label = "Zona terpanas",
                                    color = Color(0xFFFF7043),
                                    values = samples.map {
                                        it.maxThermalCelsius?.toFloat()
                                    },
                                    currentText = samples.last().maxThermalCelsius
                                        ?.let { "%.1f °C".format(it) } ?: "-"
                                )
                            )
                            Text("Suhu", fontWeight = FontWeight.Bold)
                            LineChart(
                                series = tempSeries,
                                yMin = 20f,
                                yMax = 90f,
                                yUnit = "°C"
                            )
                            ChartLegend(tempSeries)
                            if (samples.any { it.gpuFreqMhz != null }) {
                                Spacer(Modifier.height(16.dp))
                                val gpuSeries = listOf(
                                    ChartSeries(
                                        label = "GPU",
                                        color = Color(0xFF4DB6AC),
                                        values = samples.map {
                                            it.gpuFreqMhz?.toFloat()
                                        },
                                        currentText = samples.last().gpuFreqMhz
                                            ?.let { "$it MHz" } ?: "-"
                                    )
                                )
                                Text("Frekuensi GPU", fontWeight = FontWeight.Bold)
                                LineChart(
                                    series = gpuSeries,
                                    yMin = 0f,
                                    yMax = (gpuSeries.first().values.filterNotNull()
                                        .maxOrNull() ?: 100f).coerceAtLeast(100f) * 1.2f,
                                    yUnit = "MHz",
                                    chartHeightDp = 120
                                )
                                ChartLegend(gpuSeries)
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Menampilkan ${samples.size} sampel terakhir " +
                                    "(maksimum 60). Skala suhu tetap 20-90 °C agar " +
                                    "kenaikan panas tidak terlihat berlebihan."
                            )
                        }
                    }
}


/**
 * Liquid-glass backdrop: deep gradient with soft cyan/violet/pink glows.
 * Cards above it use translucent white + a hairline border, which reads
 * as frosted glass without the cost of real backdrop blur while scrolling.
 */
@Composable
private fun LiquidGlassBackground(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF050816),
                        Color(0xFF0B1026),
                        Color(0xFF160B2E),
                        Color(0xFF050816)
                    )
                )
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF22D3EE).copy(alpha = 0.38f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.92f, size.height * 0.06f),
                    radius = size.width * 0.85f
                ),
                radius = size.width * 0.85f,
                center = Offset(size.width * 0.92f, size.height * 0.06f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF7C3AED).copy(alpha = 0.42f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.05f, size.height * 0.38f),
                    radius = size.width * 0.9f
                ),
                radius = size.width * 0.9f,
                center = Offset(size.width * 0.05f, size.height * 0.38f)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFEC4899).copy(alpha = 0.26f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.85f, size.height * 0.82f),
                    radius = size.width * 0.8f
                ),
                radius = size.width * 0.8f,
                center = Offset(size.width * 0.85f, size.height * 0.82f)
            )
        }
        content()
    }
}


@Composable
private fun FloatingGlassNavBar(
    selected: String,
    onSelect: (String) -> Unit
) {
    val items = listOf(
        "Engine" to "⌂",
        "Thermal" to "♨",
        "Profil" to "⚙",
        "Game" to "🎮",
        "CPU" to "▦",
        "Log" to "☰"
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .background(
                    Color.Black.copy(alpha = 0.55f),
                    RoundedCornerShape(50)
                )
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { (label, icon) ->
                val isSelected = label == selected
                Column(
                    modifier = Modifier
                        .background(
                            if (isSelected) {
                                Color(0xFFC4B5FD).copy(alpha = 0.9f)
                            } else {
                                Color.Transparent
                            },
                            RoundedCornerShape(50)
                        )
                        .clickable { onSelect(label) }
                        .padding(horizontal = 11.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        icon,
                        color = if (isSelected) Color(0xFF1E1B2E) else Color.White,
                        fontSize = 16.sp
                    )
                    Text(
                        label,
                        color = if (isSelected) Color(0xFF1E1B2E) else Color.White,
                        fontSize = 11.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}
