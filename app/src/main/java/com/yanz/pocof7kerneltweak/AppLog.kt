package com.yanz.pocof7kerneltweak

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Persistent in-app log so kernel behaviour on the real device can be shared. */
object AppLog {
    private var logFile: File? = null
    private val formatter = SimpleDateFormat("HH:mm:ss", Locale.US)

    @Synchronized
    fun init(context: Context) {
        if (logFile == null) {
            logFile = File(context.filesDir, "app.log")
        }
    }

    @Synchronized
    fun log(tag: String, message: String) {
        val file = logFile ?: return
        try {
            if (file.exists() && file.length() > 512 * 1024) {
                val tail = file.readText().takeLast(128 * 1024)
                file.writeText(tail)
            }
            file.appendText("${formatter.format(Date())} [$tag] $message\n")
        } catch (_: Exception) {
            // Logging must never crash the tweak tool.
        }
    }

    @Synchronized
    fun readLast(maxChars: Int = 12000): String {
        val file = logFile ?: return "(log belum siap)"
        return try {
            if (!file.exists()) "(log kosong)"
            else file.readText().takeLast(maxChars).ifBlank { "(log kosong)" }
        } catch (e: Exception) {
            "(gagal membaca log: ${e.message})"
        }
    }

    @Synchronized
    fun readAll(): String {
        val file = logFile ?: return ""
        return try {
            if (file.exists()) file.readText() else ""
        } catch (_: Exception) {
            ""
        }
    }

    @Synchronized
    fun clear() {
        try {
            logFile?.writeText("")
        } catch (_: Exception) {
        }
    }
}
