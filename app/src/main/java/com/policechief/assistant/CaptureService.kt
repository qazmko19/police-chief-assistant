package com.policechief.assistant

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

class CaptureService : Service() {
    companion object {
        const val START = "com.policechief.assistant.START"
        const val STOP = "com.policechief.assistant.STOP"
        const val RESULT_CODE = "result_code"
        const val RESULT_DATA = "result_data"
        private const val CHANNEL = "screen_capture"
        private const val NOTIFICATION = 101
    }

    private val handler = Handler(Looper.getMainLooper())
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var overlay: LinearLayout? = null
    private var overlayText: TextView? = null
    private var frameCount = 0L
    private var ending = false
    private val density by lazy { resources.displayMetrics.densityDpi }
    private val wm by lazy { requireNotNull(getSystemService(WindowManager::class.java)) }
    private val callback = object : MediaProjection.Callback() {
        override fun onStop() {
            stopSelf()
        }

        override fun onCapturedContentResize(width: Int, height: Int) {
            if (!ending && width > 0 && height > 0) {
                try {
                    resize(width, height)
                } catch (e: Exception) {
                    fail(e)
                }
            }
        }
    }
    private val tick = object : Runnable {
        override fun run() {
            if (ending) return
            CaptureState.frames = frameCount
            overlayText?.text = "PCA · $frameCount кадров\n${CaptureState.resolution}"
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            stopSelf(); return START_NOT_STICKY
        }
        if (projection != null) return START_NOT_STICKY
        if (intent?.action != START) {
            stopSelf(); return START_NOT_STICKY
        }
        try {
            startForeground(
                NOTIFICATION,
                notification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
            val data = intent.getParcelableExtra(RESULT_DATA, Intent::class.java)
                ?: error("Missing capture consent")
            projection =
                requireNotNull(getSystemService(MediaProjectionManager::class.java)).getMediaProjection(
                    intent.getIntExtra(RESULT_CODE, Activity.RESULT_CANCELED),
                    data
                ) ?: error("No projection")
            projection!!.registerCallback(callback, handler)
            val bounds = wm.maximumWindowMetrics.bounds
            val (w, h) = scaled(bounds.width(), bounds.height())
            reader = newReader(w, h)
            display = projection!!.createVirtualDisplay(
                "PoliceChiefCapture",
                w,
                h,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader!!.surface,
                null,
                handler
            ) ?: error("No virtual display")
            CaptureState.resolution = "$w × $h"
            CaptureState.status = "Захват активен"
            CaptureState.active = true
            frameCount = 0L
            if (Settings.canDrawOverlays(this)) {
                try {
                    showOverlay()
                } catch (_: Exception) {
                    CaptureState.status = "Захват активен (без плавающего окна)"
                }
            }
            handler.post(tick)
        } catch (e: Exception) {
            fail(e)
        }
        return START_NOT_STICKY
    }

    private fun scaled(width: Int, height: Int): Pair<Int, Int> {
        val factor = minOf(1.0, 960.0 / maxOf(width, height))
        return Pair(
            (width * factor).roundToInt().coerceAtLeast(1),
            (height * factor).roundToInt().coerceAtLeast(1)
        )
    }

    private fun newReader(w: Int, h: Int): ImageReader =
        ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2).apply {
            setOnImageAvailableListener({ source ->
                try {
                    source.acquireLatestImage()?.use { frameCount++ }
                } catch (_: IllegalStateException) {
                }
            }, handler)
        }

    private fun resize(width: Int, height: Int) {
        val vd = display ?: return
        val (w, h) = scaled(width, height)
        if (reader?.width == w && reader?.height == h) return
        val previous = reader
        val next = newReader(w, h)
        try {
            vd.resize(w, h, density)
            vd.surface = next.surface
            reader = next
            previous?.close()
            CaptureState.resolution = "$w × $h"
        } catch (e: Exception) {
            next.close(); throw e
        }
    }

    private fun notification(): Notification {
        requireNotNull(getSystemService(NotificationManager::class.java)).createNotificationChannel(
            NotificationChannel(CHANNEL, "Захват экрана", NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this,
            1,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stop = PendingIntent.getService(
            this,
            2,
            Intent(this, CaptureService::class.java).setAction(STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return Notification.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentTitle("Police Chief Assistant").setContentText("Активен захват экрана")
            .setContentIntent(open).setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Стоп", stop).build()).build()
    }

    private fun showOverlay() {
        val pad = (8 * resources.displayMetrics.density).roundToInt()
        val prefs = getSharedPreferences("overlay_settings", MODE_PRIVATE)
        var collapsed = false

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                setColor(Color.argb(235, 24, 34, 50))
                cornerRadius = pad.toFloat()
            }
        }

        val label = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 12f
            text = "PCA · захват"
            gravity = Gravity.CENTER
            setPadding(pad, pad, pad, pad)
        }

        val stopButton = Button(this).apply {
            text = "Стоп"
            textSize = 12f
            setOnClickListener { stopSelf() }
        }

        panel.addView(label)
        panel.addView(stopButton)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = prefs.getInt("x", pad)
            y = prefs.getInt("y", pad * 8)
        }

        fun savePosition() {
            prefs.edit()
                .putInt("x", params.x)
                .putInt("y", params.y)
                .apply()
        }

        fun clampPosition() {
            val bounds = wm.currentWindowMetrics.bounds

            params.x = params.x.coerceIn(
                0, (bounds.width() - panel.width).coerceAtLeast(0)
            )

            params.y = params.y.coerceIn(
                0, (bounds.height() - panel.height).coerceAtLeast(0)
            )
        }

        label.setOnClickListener {
            collapsed = !collapsed

            if (collapsed) {
                overlayText = null
                label.text = "PCA"
                stopButton.visibility = android.view.View.GONE
            } else {
                label.text = "PCA · $frameCount кадров\n${CaptureState.resolution}"
                overlayText = label
                stopButton.visibility = android.view.View.VISIBLE
            }
        }

        val touchSlop = android.view.ViewConfiguration
            .get(this).scaledTouchSlop

        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        var dragging = false

        label.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    dragging = false
                    true
                }

                android.view.MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - touchX
                    val dy = event.rawY - touchY

                    if (
                        kotlin.math.abs(dx) > touchSlop ||
                        kotlin.math.abs(dy) > touchSlop
                    ) {
                        dragging = true
                    }

                    if (dragging) {
                        params.x = startX - dx.toInt()
                        params.y = startY + dy.toInt()
                        clampPosition()
                        wm.updateViewLayout(panel, params)
                    }
                    true
                }

                android.view.MotionEvent.ACTION_UP -> {
                    if (dragging) {
                        savePosition()
                    } else {
                        view.performClick()
                    }
                    true
                }

                android.view.MotionEvent.ACTION_CANCEL -> {
                    if (dragging) savePosition()
                    true
                }

                else -> false
            }
        }

        panel.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val oldX = params.x
            val oldY = params.y

            clampPosition()

            if (oldX != params.x || oldY != params.y) {
                wm.updateViewLayout(panel, params)
                savePosition()
            }
        }

        wm.addView(panel, params)
        overlay = panel
        overlayText = label
    }


    private fun fail(e: Exception) {
        CaptureState.status = "Ошибка захвата: ${e.javaClass.simpleName}"
        stopSelf()
    }

    override fun onDestroy() {
        ending = true
        handler.removeCallbacksAndMessages(null)
        overlay?.let { runCatching { wm.removeView(it) } }
        overlay = null
        overlayText = null
        runCatching { display?.release() }
        runCatching { reader?.close() }
        projection?.let { p -> runCatching { p.unregisterCallback(callback) }; runCatching { p.stop() } }
        display = null; reader = null; projection = null
        CaptureState.frames = frameCount
        CaptureState.active = false
        if (!CaptureState.status.startsWith("Ошибка")) CaptureState.status = "Захват остановлен"
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
