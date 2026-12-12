package com.yanz.pocof7kerneltweak

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter

/**
 * PureHos Engine root layer.
 *
 * One persistent `su` session is reused for every read/write instead of
 * spawning a new root process per sysfs file. On a device with 74 thermal
 * zones and 67 cooling devices that is the difference between hundreds of
 * process spawns and a handful of round-trips per refresh.
 *
 * The whitelist is unchanged: the UI never supplies arbitrary shell
 * commands, only validated sysfs/procfs paths and simple values.
 */
object RootShell {
    private val allowedPath = Regex("^/(sys|proc/sys|dev/cpuctl|dev/stune|data/adb/modules)/[A-Za-z0-9_./-]+$")
    private val allowedValue = Regex("^[A-Za-z0-9_.-]+$")
    private const val MARKER = "__PUREHOS_END__"
    private const val TIMEOUT_MS = 15000L

    private var process: Process? = null
    private var writer: BufferedWriter? = null
    private var reader: BufferedReader? = null
    private var cachedRoot: Boolean? = null

    @Synchronized
    fun isRootAvailable(): Boolean {
        cachedRoot?.let { return it }
        val result = execRootLocked("id")?.contains("uid=0") == true
        cachedRoot = result
        return result
    }

    fun selinuxStatus(): String = execRoot("getenforce")?.trim() ?: "tidak diketahui"

    fun read(path: String): String? {
        if (!allowedPath.matches(path) || path.contains("..")) return null
        try {
            val file = File(path)
            if (file.canRead()) return file.readText().trim()
        } catch (_: Exception) {
            // Fall through to root read.
        }
        return execRoot("cat '$path' 2>/dev/null")?.trim()?.ifEmpty { null }
    }

    /**
     * Reads many files in a single root round-trip. Missing files map to
     * null. Used for thermal zones, cooling devices and cpufreq policies.
     */
    fun readMany(paths: List<String>): Map<String, String?> {
        val valid = paths.filter { allowedPath.matches(it) && !it.contains("..") }
        if (valid.isEmpty()) return emptyMap()
        // Fast path: plain file reads when the kernel allows them.
        val result = mutableMapOf<String, String?>()
        val needRoot = mutableListOf<String>()
        valid.forEach { path ->
            try {
                val file = File(path)
                if (file.canRead()) {
                    result[path] = file.readText().trim().ifEmpty { null }
                } else {
                    needRoot.add(path)
                }
            } catch (_: Exception) {
                needRoot.add(path)
            }
        }
        if (needRoot.isNotEmpty()) {
            val command = needRoot.joinToString("; ") { path ->
                "echo '==$path'; cat '$path' 2>/dev/null; echo"
            }
            val output = execRoot(command)
            var currentPath: String? = null
            val buffer = StringBuilder()
            fun flush() {
                val path = currentPath ?: return
                result[path] = buffer.toString().trim().ifEmpty { null }
                buffer.clear()
            }
            output?.lines()?.forEach { line ->
                if (line.startsWith("==/")) {
                    flush()
                    currentPath = line.removePrefix("==")
                } else if (currentPath != null) {
                    if (buffer.isNotEmpty()) buffer.append("\n")
                    buffer.append(line)
                }
            }
            flush()
            needRoot.forEach { if (it !in result) result[it] = null }
        }
        return result
    }

    fun write(path: String, value: String): Boolean {
        if (!allowedPath.matches(path) || path.contains("..")) return false
        if (!allowedValue.matches(value)) return false
        val result = execRoot("printf %s '$value' > '$path' && cat '$path'")?.trim()
            ?: return false
        // Scheduler files read back like "[mq-deadline] none", so contains()
        // is the correct check there as well as for exact-value files.
        return result == value || result.contains(value)
    }

    fun listDir(path: String): List<String> {
        if (!allowedPath.matches(path) || path.contains("..")) return emptyList()
        try {
            val names = File(path).list()?.toList()
            if (!names.isNullOrEmpty()) return names.sorted()
        } catch (_: Exception) {
            // Fall through to root listing.
        }
        return execRoot("ls -1 '$path' 2>/dev/null")
            ?.lines()
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.sorted()
            ?: emptyList()
    }

    /**
     * Read-only diagnostics. Paths are restricted to /sys and /proc, and
     * commands are fixed strings chosen by the app, never user input.
     */
    fun readDiagnostic(path: String): String? {
        val allowed = Regex("^/(sys|proc)/[A-Za-z0-9_./-]+$")
        if (!allowed.matches(path) || path.contains("..")) return null
        try {
            val file = File(path)
            if (file.canRead()) return file.readText().trim()
        } catch (_: Exception) {
        }
        return execRoot("cat '$path' 2>/dev/null")?.trim()?.ifEmpty { null }
    }

    fun execDiagnostic(command: String): String? {
        val allowedCommands = setOf(
            "uname -a",
            "getprop | grep -iE 'thermal|perf|power|hyperos|miui|build.version|ro.product|ro.board|ro.soc|ro.hardware'",
            "ps -A | grep -iE 'thermal|perf|power'",
            "ls -la /sys/class/thermal/ 2>/dev/null",
            "ls -la /sys/class/thermal/thermal_message/ 2>/dev/null; for f in /sys/class/thermal/thermal_message/*; do echo \"\$f = \$(cat \$f 2>/dev/null)\"; done",
            "ls -la /sys/devices/virtual/thermal/ 2>/dev/null",
            "magisk -v 2>/dev/null; ls /data/adb/modules 2>/dev/null",
            "cat /proc/version; cat /proc/cmdline"
        )
        if (command !in allowedCommands) return null
        return execRoot(command)?.trim()
    }

    @Synchronized
    private fun execRoot(command: String): String? = execRootLocked(command)

    /**
     * Runs one command in the persistent su session. Caller must hold the
     * RootShell lock (all public entry points are synchronized through
     * execRoot/isRootAvailable or single-threaded UI/service loops that
     * funnel into execRoot).
     */
    private fun execRootLocked(command: String): String? {
        repeat(2) { attempt ->
            try {
                ensureSession()
                val w = writer ?: return null
                val r = reader ?: return null
                w.write(command)
                w.newLine()
                w.write("echo $MARKER\$?")
                w.newLine()
                w.flush()
                val output = StringBuilder()
                val deadline = System.currentTimeMillis() + TIMEOUT_MS
                while (System.currentTimeMillis() < deadline) {
                    if (!r.ready()) {
                        Thread.sleep(5)
                        continue
                    }
                    val line = r.readLine() ?: break
                    if (line.startsWith(MARKER)) {
                        val exit = line.removePrefix(MARKER).trim().toIntOrNull() ?: -1
                        return if (exit == 0) output.toString() else null
                    }
                    if (output.isNotEmpty()) output.append("\n")
                    output.append(line)
                }
                // Timed out or stream closed: drop the session and retry once.
                closeSession()
                if (attempt == 1) return null
            } catch (_: Exception) {
                closeSession()
                if (attempt == 1) return null
            }
        }
        return null
    }

    private fun ensureSession() {
        val current = process
        if (current != null && current.isAlive && writer != null && reader != null) return
        closeSession()
        val started = ProcessBuilder("su")
            .redirectErrorStream(true)
            .start()
        process = started
        writer = BufferedWriter(OutputStreamWriter(started.outputStream))
        reader = BufferedReader(InputStreamReader(started.inputStream))
    }

    private fun closeSession() {
        try { writer?.close() } catch (_: Exception) { }
        try { reader?.close() } catch (_: Exception) { }
        try { process?.destroy() } catch (_: Exception) { }
        writer = null
        reader = null
        process = null
    }
}
