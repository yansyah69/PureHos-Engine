package com.yanz.pocof7kerneltweak

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import kotlin.concurrent.thread

/**
 * Floating game HUD (Pentas-style Pantau widget): CPU MHz, temperature,
 * battery and wattage in a small glass pill over the running game.
 * Requires the draw-over-other-apps permission.
 */
class GameHudService : Service() {
    private var windowManager: WindowManager? = null
    private var hudView: TextView? = null
    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var running = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (hudView == null) {
            val view = TextView(this).apply {
                setTextColor(Color.WHITE)
                textSize = 12f
                setPadding(28, 14, 28, 14)
                background = GradientDrawable().apply {
                    cornerRadius = 60f
                    setColor(Color.argb(150, 10, 10, 24))
                    setStroke(2, Color.argb(90, 255, 255, 255))
                }
                text = "PureHos HUD"
            }
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = 24
                y = 120
            }
            // Drag to reposition; position persists across restarts.
            val prefs = getSharedPreferences("kernel_tweak", MODE_PRIVATE)
            params.x = prefs.getInt("hud_x", 24)
            params.y = prefs.getInt("hud_y", 120)
            var downX = 0f
            var downY = 0f
            var startX = 0
            var startY = 0
            view.setOnTouchListener { _, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX
                        downY = event.rawY
                        startX = params.x
                        startY = params.y
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = startX + (event.rawX - downX).toInt()
                        params.y = startY + (event.rawY - downY).toInt()
                        try {
                            windowManager?.updateViewLayout(view, params)
                        } catch (_: Exception) {
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        prefs.edit()
                            .putInt("hud_x", params.x)
                            .putInt("hud_y", params.y)
                            .apply()
                        true
                    }
                    else -> false
                }
            }
            windowManager = getSystemService(WindowManager::class.java)
            try {
                windowManager?.addView(view, params)
                hudView = view
            } catch (_: Exception) {
                stopSelf()
                return START_NOT_STICKY
            }
        }
        if (!running) {
            running = true
            thread(name = "game-hud") {
                while (running) {
                    val stats = try {
                        KernelRepository.readDeviceStats(applicationContext)
                    } catch (_: Exception) {
                        null
                    }
                    if (stats != null) {
                        val text = buildString {
                            append("CPU ${stats.cpuMaxMhz?.let { "$it MHz" } ?: "-"}")
                            append(" • ${stats.cpuTempCelsius?.let { "%.0f°C".format(it) } ?: "-"}")
                            append(" • ${stats.batteryPercent?.let { "$it%" } ?: "-"}")
                            append(" • ${stats.powerWatt?.let { "%.1fW".format(it) } ?: "-"}")
                        }
                        handler.post { hudView?.text = text }
                    }
                    try {
                        Thread.sleep(1000)
                    } catch (_: InterruptedException) {
                        break
                    }
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        hudView?.let { view ->
            try {
                windowManager?.removeView(view)
            } catch (_: Exception) {
            }
        }
        hudView = null
        super.onDestroy()
    }
}
