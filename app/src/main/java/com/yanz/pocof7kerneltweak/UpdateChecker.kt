package com.yanz.pocof7kerneltweak

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

/**
 * In-app updates synced with the GitHub repository.
 *
 * Every release updates version.json in the repo and publishes the APK as
 * a GitHub Release asset. The app reads that file, compares versionCode,
 * and can download + hand the APK to the system installer. Android still
 * asks the user to confirm the install; silent updates are not possible
 * for a regular app.
 */
object UpdateChecker {
    private const val VERSION_URL =
        "https://raw.githubusercontent.com/yansyah69/PureHos-Engine/main/version.json"

    data class UpdateInfo(
        val versionName: String,
        val versionCode: Int,
        val apkUrl: String,
        val notes: String
    )

    fun currentVersionCode(context: Context): Int = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            info.longVersionCode.toInt()
        } else {
            @Suppress("DEPRECATION") info.versionCode
        }
    } catch (_: Exception) {
        0
    }

    fun currentVersionName(context: Context): String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
    } catch (_: Exception) {
        "?"
    }

    /** Blocking network call; run on IO dispatcher. */
    fun check(): UpdateInfo? {
        return try {
            val connection = URL(VERSION_URL).openConnection() as HttpURLConnection
            connection.connectTimeout = 10000
            connection.readTimeout = 10000
            connection.setRequestProperty("Cache-Control", "no-cache")
            val text = connection.inputStream.bufferedReader().readText()
            connection.disconnect()
            val json = JSONObject(text)
            UpdateInfo(
                versionName = json.getString("versionName"),
                versionCode = json.getInt("versionCode"),
                apkUrl = json.getString("apkUrl"),
                notes = json.optString("notes", "")
            )
        } catch (e: Exception) {
            AppLog.log("update", "Cek pembaruan gagal: ${e.message}")
            null
        }
    }

    /** Downloads the APK to cache and opens the system installer. IO only. */
    fun downloadAndInstall(context: Context, info: UpdateInfo): String {
        return try {
            val dir = File(context.cacheDir, "updates").apply { mkdirs() }
            val apk = File(dir, "PureHosEngine-v${info.versionName}.apk")
            val connection = URL(info.apkUrl).openConnection() as HttpURLConnection
            connection.connectTimeout = 15000
            connection.readTimeout = 60000
            connection.instanceFollowRedirects = true
            if (connection.responseCode == 404) return "not_ready"
            if (connection.responseCode !in 200..299) return "failed"
            connection.inputStream.use { input ->
                apk.outputStream().use { output -> input.copyTo(output) }
            }
            connection.disconnect()
            AppLog.init(context)
            AppLog.log("update", "APK v${info.versionName} terunduh (${apk.length()} byte)")
            val uri = FileProvider.getUriForFile(
                context, context.packageName + ".fileprovider", apk
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            "ok"
        } catch (e: Exception) {
            AppLog.init(context)
            AppLog.log("update", "Unduh pembaruan gagal: ${e.message}")
            "failed"
        }
    }
}
