package com.stockfish.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class OverlayService : Service() {

    companion object {
        const val ACTION_START = "ACTION_START"
        const val ACTION_STOP = "ACTION_STOP"
        const val ACTION_CALIBRATE = "ACTION_CALIBRATE"
        const val EXTRA_RESULT_CODE = "EXTRA_RESULT_CODE"
        const val EXTRA_RESULT_DATA = "EXTRA_RESULT_DATA"
        private const val CHANNEL_ID = "sf_overlay_channel"
    }

    private lateinit var windowManager: WindowManager
    private var boardOverlay: BoardOverlayView? = null
    private var calibrationView: CalibrationOverlayView? = null
    private var floatingPill: LinearLayout? = null
    private var pillLabel: TextView? = null

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var scanJob: Job? = null
    private lateinit var engine: StockfishEngine

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        engine = StockfishEngine(this)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CALIBRATE -> {
                showCalibrationOverlay()
            }
            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, -1)
                @Suppress("DEPRECATION")
                val data: Intent? = intent.getParcelableExtra(EXTRA_RESULT_DATA)
                if (resultCode != -1 && data != null) {
                    startForeground(1, buildNotification())
                    startProjectionAndOverlay(resultCode, data)
                }
            }
            ACTION_STOP -> {
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun showCalibrationOverlay() {
        removeCalibrationOverlay()
        val metrics = resources.displayMetrics
        val size = metrics.widthPixels * 0.92f
        val left = (metrics.widthPixels - size) / 2f
        val top = (metrics.heightPixels - size) / 2f
        val saved = getBoardRect()

        val view = CalibrationOverlayView(this, saved ?: RectF(left, top, left + size, top + size)) { rect ->
            saveBoardRect(rect)
            removeCalibrationOverlay()
            boardOverlay?.let { updateBoardOverlayBounds(it, rect) }
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        calibrationView = view
        windowManager.addView(view, params)
    }

    private fun removeCalibrationOverlay() {
        calibrationView?.let { runCatching { windowManager.removeView(it) } }
        calibrationView = null
    }

    private fun startProjectionAndOverlay(resultCode: Int, data: Intent) {
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjection = mpm.getMediaProjection(resultCode, data)

        val metrics = resources.displayMetrics
        val w = metrics.widthPixels
        val h = metrics.heightPixels
        val dpi = metrics.densityDpi

        imageReader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        virtualDisplay = mediaProjection?.createVirtualDisplay(
            "StockfishCapture",
            w,
            h,
            dpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface,
            null,
            Handler(Looper.getMainLooper())
        )

        setupBoardOverlay()
        setupFloatingPill()
        startAutoLoop()
    }

    private fun setupBoardOverlay() {
        boardOverlay?.let { runCatching { windowManager.removeView(it) } }
        val rect = getBoardRect() ?: defaultBoardRect()
        val view = BoardOverlayView(this)
        val params = WindowManager.LayoutParams(
            rect.width().toInt(),
            rect.height().toInt(),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = rect.left.toInt()
            y = rect.top.toInt()
        }
        boardOverlay = view
        windowManager.addView(view, params)
    }

    private fun updateBoardOverlayBounds(view: View, rect: RectF) {
        val params = view.layoutParams as WindowManager.LayoutParams
        params.x = rect.left.toInt()
        params.y = rect.top.toInt()
        params.width = rect.width().toInt()
        params.height = rect.height().toInt()
        windowManager.updateViewLayout(view, params)
    }

    private fun setupFloatingPill() {
        floatingPill?.let { runCatching { windowManager.removeView(it) } }

        val pill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.argb(230, 24, 24, 27))
            setPadding(28, 16, 28, 16)
        }

        val label = TextView(this).apply {
            text = "SF: Klar"
            setTextColor(Color.rgb(248, 113, 113))
            textSize = 14f
        }
        pill.addView(label)
        pillLabel = label

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 120
        }

        var initX = 0
        var initY = 0
        var touchX = 0f
        var touchY = 0f

        pill.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = params.x
                    initY = params.y
                    touchX = ev.rawX
                    touchY = ev.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initX + (ev.rawX - touchX).toInt()
                    params.y = initY + (ev.rawY - touchY).toInt()
                    windowManager.updateViewLayout(pill, params)
                    true
                }
                else -> false
            }
        }

        floatingPill = pill
        windowManager.addView(pill, params)
    }

    private fun startAutoLoop() {
        scanJob?.cancel()
        val prefs = getSharedPreferences("sf_overlay", Context.MODE_PRIVATE)
        val colorMode = prefs.getString("color_mode", "w") ?: "w"
        val depth = prefs.getInt("depth", 13)
        val flipped = colorMode == "b"
        val detector = BoardDetector(flipped)

        scanJob = scope.launch {
            if (!engine.init()) {
                pillLabel?.text = "Mangler libstockfish.so"
                return@launch
            }

            while (isActive) {
                delay(350)
                val fullBmp = captureScreenBitmap() ?: continue
                val rect = getBoardRect() ?: defaultBoardRect()

                val left = rect.left.toInt().coerceIn(0, fullBmp.width - 10)
                val top = rect.top.toInt().coerceIn(0, fullBmp.height - 10)
                val size = rect.width().toInt().coerceAtMost(minOf(fullBmp.width - left, fullBmp.height - top))
                if (size < 64) {
                    fullBmp.recycle()
                    continue
                }

                val boardBmp = Bitmap.createBitmap(fullBmp, left, top, size, size)
                fullBmp.recycle()

                val update = detector.processBoardBitmap(boardBmp)
                boardBmp.recycle()

                if (update != null) {
                    val (fen, turn) = update
                    boardOverlay?.setMove(null, flipped)

                    if (colorMode != "both" && turn.toString() != colorMode) {
                        pillLabel?.text = "Venter på modstander..."
                        continue
                    }

                    pillLabel?.text = "Beregner..."
                    val bestMove = engine.findBestMove(fen, depth)
                    if (bestMove != null && bestMove != "(none)") {
                        pillLabel?.text = "Træk: $bestMove"
                        boardOverlay?.setMove(bestMove, flipped)
                    }
                }
            }
        }
    }

    private fun captureScreenBitmap(): Bitmap? {
        val image = imageReader?.acquireLatestImage() ?: return null
        return try {
            val plane = image.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * image.width

            val bmp = Bitmap.createBitmap(
                image.width + rowPadding / pixelStride,
                image.height,
                Bitmap.Config.ARGB_8888
            )
            bmp.copyPixelsFromBuffer(buffer)
            Bitmap.createBitmap(bmp, 0, 0, image.width, image.height)
        } catch (_: Exception) {
            null
        } finally {
            image.close()
        }
    }

    private fun defaultBoardRect(): RectF {
        val m = resources.displayMetrics
        val s = m.widthPixels * 0.94f
        val l = (m.widthPixels - s) / 2f
        val t = (m.heightPixels - s) / 2f
        return RectF(l, t, l + s, t + s)
    }

    private fun saveBoardRect(rect: RectF) {
        getSharedPreferences("sf_overlay", Context.MODE_PRIVATE).edit()
            .putFloat("board_l", rect.left)
            .putFloat("board_t", rect.top)
            .putFloat("board_r", rect.right)
            .putFloat("board_b", rect.bottom)
            .apply()
    }

    private fun getBoardRect(): RectF? {
        val p = getSharedPreferences("sf_overlay", Context.MODE_PRIVATE)
        if (!p.contains("board_l")) return null
        return RectF(
            p.getFloat("board_l", 0f),
            p.getFloat("board_t", 0f),
            p.getFloat("board_r", 0f),
            p.getFloat("board_b", 0f)
        )
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Stockfish Overlay",
            NotificationManager.IMPORTANCE_LOW
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Stockfish Overlay aktiv")
            .setContentText("Analyserer skakbrættet automatisk")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .build()
    }

    override fun onDestroy() {
        scanJob?.cancel()
        scope.cancel()
        engine.destroy()
        removeCalibrationOverlay()
        boardOverlay?.let { runCatching { windowManager.removeView(it) } }
        floatingPill?.let { runCatching { windowManager.removeView(it) } }
        virtualDisplay?.release()
        imageReader?.close()
        mediaProjection?.stop()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
