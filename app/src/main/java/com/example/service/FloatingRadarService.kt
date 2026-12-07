package com.example.service

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.MatchRadarRepository
import com.example.data.local.OranRadarDatabase
import com.example.engine.MasterAnalyzer
import com.example.scanner.ScreenScanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

class FloatingRadarService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var windowManager: WindowManager
    private lateinit var repository: MatchRadarRepository
    private val screenScanner by lazy { ScreenScanner() }

    private var overlayView: View? = null
    private var hudTextView: TextView? = null
    private var scanButtonView: TextView? = null

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureWidth = 1080
    private var captureHeight = 1920
    private var captureDensity = 320

    private var isScanningNow = false

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            mainHandler.post {
                releaseProjectionResources()
                _hasProjectionPermission.value = false
                updateHud("Ekran yakalama durduruldu. Uygulamadan yeniden başlatın.", isAlert = true)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val db = OranRadarDatabase.getInstance(applicationContext)
        repository = MatchRadarRepository(db.matchRadarDao())
        resolveDisplayMetrics()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }

        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        val projectionData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_PROJECTION_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_PROJECTION_DATA)
        }

        if (resultCode == Activity.RESULT_OK && projectionData != null) {
            setupMediaProjection(resultCode, projectionData)
        }

        if (overlayView == null) {
            showFloatingOverlay()
        }
        _isRunning.value = true
        return START_STICKY
    }

    private fun resolveDisplayMetrics() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.maximumWindowMetrics.bounds
            captureWidth = bounds.width().coerceAtLeast(720)
            captureHeight = bounds.height().coerceAtLeast(1280)
            captureDensity = resources.configuration.densityDpi.coerceAtLeast(160)
        } else {
            val metrics = resources.displayMetrics
            captureWidth = metrics.widthPixels.coerceAtLeast(720)
            captureHeight = metrics.heightPixels.coerceAtLeast(1280)
            captureDensity = metrics.densityDpi.coerceAtLeast(160)
        }
    }

    private fun setupMediaProjection(resultCode: Int, data: Intent) {
        releaseProjectionResources()
        val projectionManager =
            getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = projectionManager.getMediaProjection(resultCode, data) ?: return
        projection.registerCallback(projectionCallback, mainHandler)

        val reader = ImageReader.newInstance(
            captureWidth,
            captureHeight,
            PixelFormat.RGBA_8888,
            2,
        )
        val display = projection.createVirtualDisplay(
            "OranRadarScreenCapture",
            captureWidth,
            captureHeight,
            captureDensity,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            mainHandler,
        )

        mediaProjection = projection
        imageReader = reader
        virtualDisplay = display
        _hasProjectionPermission.value = true
        updateHud("5'li Robot Hazır • Maç ekranında 'Tara'ya basın", isAlert = false)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showFloatingOverlay() {
        val dp = { value: Int ->
            TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value.toFloat(),
                resources.displayMetrics,
            ).toInt()
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EE131A22"))
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.parseColor("#00E676"))
            }
            elevation = dp(8).toFloat()
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val statusDot = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply {
                marginEnd = dp(8)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#00E676"))
            }
        }

        val scanButton = TextView(this).apply {
            text = getString(R.string.floating_scan_now)
            setTextColor(Color.parseColor("#0A0E12"))
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#00E676"))
                cornerRadius = dp(14).toFloat()
            }
            setOnClickListener { triggerScreenScan() }
        }
        scanButtonView = scanButton

        val openButton = TextView(this).apply {
            text = getString(R.string.floating_open_app)
            setTextColor(Color.parseColor("#F1F5F9"))
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10), dp(6), dp(10), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginStart = dp(6)
            }
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1A242E"))
                cornerRadius = dp(12).toFloat()
            }
            setOnClickListener {
                val launchIntent = Intent(this@FloatingRadarService, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                startActivity(launchIntent)
            }
        }

        val closeButton = TextView(this).apply {
            text = "✕"
            setTextColor(Color.parseColor("#94A3B8"))
            textSize = 13f
            setPadding(dp(10), dp(6), dp(6), dp(6))
            setOnClickListener { stopSelf() }
        }

        topRow.addView(statusDot)
        topRow.addView(scanButton)
        topRow.addView(openButton)
        topRow.addView(closeButton)

        val hudLabel = TextView(this).apply {
            text = "Oran Radar · 5'li Analiz"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 11f
            maxLines = 4
            setPadding(0, dp(6), 0, 0)
        }
        hudTextView = hudLabel

        container.addView(topRow)
        container.addView(hudLabel)

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(24)
            y = dp(180)
        }

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f

        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - initialTouchX).toInt()
                    params.y = initialY + (event.rawY - initialTouchY).toInt()
                    windowManager.updateViewLayout(container, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val moved = abs(event.rawX - initialTouchX) > 12 ||
                        abs(event.rawY - initialTouchY) > 12
                    if (!moved) {
                        hudLabel.visibility =
                            if (hudLabel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                    }
                    true
                }
                else -> false
            }
        }

        windowManager.addView(container, params)
        overlayView = container
    }

    private fun triggerScreenScan() {
        if (isScanningNow) return
        val reader = imageReader
        if (mediaProjection == null || reader == null) {
            updateHud("Ekran yakalama izni gerekli • 'Aç' ile izin verin", isAlert = true)
            return
        }

        isScanningNow = true
        scanButtonView?.text = "..."
        updateHud("Ekran okunuyor ve 5 robot çalışıyor...", isAlert = false)

        serviceScope.launch {
            try {
                overlayView?.visibility = View.INVISIBLE
                delay(120L)

                val bitmap = withContext(Dispatchers.Default) {
                    captureLatestBitmap(reader)
                }

                overlayView?.visibility = View.VISIBLE

                if (bitmap == null) {
                    updateHud("Kare alınamadı, lütfen tekrar deneyin.", isAlert = true)
                    return@launch
                }

                val scanResult = withContext(Dispatchers.Default) {
                    screenScanner.scanBitmap(bitmap)
                }
                bitmap.recycle()

                scanResult.fold(
                    onSuccess = { parsed ->
                        val saved = withContext(Dispatchers.IO) {
                            repository.recordScannedMatch(parsed)
                        }
                        val master = MasterAnalyzer.analyze(saved.match)
                        val top = master.topFeaturedPick
                        val dropTag = if (saved.sharpDropTriggered) {
                            String.format(Locale.US, "\n⚠️ %%%.1f KESKİN ORAN DÜŞÜŞÜ!", saved.maxDropPercent)
                        } else {
                            ""
                        }
                        val summary = "${saved.match.homeTeam} ${saved.match.homeScore}-${saved.match.awayScore} ${saved.match.awayTeam}\n" +
                            "Öne Çıkan: ${top.pickLabel} (Güven %${top.confidenceScore})\n" +
                            "Korner: ${master.corners.overPickLabel} · Taç: ${master.throwIns.pickLabel}$dropTag"
                        updateHud(summary, isAlert = saved.sharpDropTriggered)
                    },
                    onFailure = { error ->
                        updateHud(error.message ?: "Oran metni okunamadı.", isAlert = true)
                    },
                )
            } finally {
                overlayView?.visibility = View.VISIBLE
                scanButtonView?.text = getString(R.string.floating_scan_now)
                isScanningNow = false
            }
        }
    }

    private fun captureLatestBitmap(reader: ImageReader): Bitmap? {
        val image = reader.acquireLatestImage() ?: return null
        return image.use { img ->
            val plane = img.planes.firstOrNull() ?: return@use null
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * img.width
            val paddedBitmap = Bitmap.createBitmap(
                img.width + rowPadding / pixelStride,
                img.height,
                Bitmap.Config.ARGB_8888,
            )
            paddedBitmap.copyPixelsFromBuffer(buffer)
            val cropped = Bitmap.createBitmap(paddedBitmap, 0, 0, img.width, img.height)
            if (cropped !== paddedBitmap) {
                paddedBitmap.recycle()
            }
            cropped
        }
    }

    private fun updateHud(message: String, isAlert: Boolean) {
        _lastHudMessage.value = message
        hudTextView?.apply {
            visibility = View.VISIBLE
            text = message
            setTextColor(
                if (isAlert) Color.parseColor("#FFB300") else Color.parseColor("#E2E8F0"),
            )
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.service_notification_channel),
                NotificationManager.IMPORTANCE_LOW,
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openPendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, FloatingRadarService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.service_notification_title))
            .setContentText(getString(R.string.service_notification_body))
            .setContentIntent(openPendingIntent)
            .addAction(0, getString(R.string.floating_close), stopPendingIntent)
            .setOngoing(true)
            .build()
    }

    private fun releaseProjectionResources() {
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
        mediaProjection?.unregisterCallback(projectionCallback)
        mediaProjection?.stop()
        mediaProjection = null
    }

    override fun onDestroy() {
        super.onDestroy()
        _isRunning.value = false
        _hasProjectionPermission.value = false
        overlayView?.let {
            runCatching { windowManager.removeView(it) }
        }
        overlayView = null
        releaseProjectionResources()
        serviceScope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.example.action.START_FLOATING_RADAR"
        const val ACTION_STOP = "com.example.action.STOP_FLOATING_RADAR"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_PROJECTION_DATA = "extra_projection_data"

        private const val CHANNEL_ID = "oran_radar_floating_channel"
        private const val NOTIFICATION_ID = 2045

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _hasProjectionPermission = MutableStateFlow(false)
        val hasProjectionPermission: StateFlow<Boolean> = _hasProjectionPermission.asStateFlow()

        private val _lastHudMessage = MutableStateFlow<String?>(null)
        val lastHudMessage: StateFlow<String?> = _lastHudMessage.asStateFlow()

        fun startWithProjection(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, FloatingRadarService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_PROJECTION_DATA, data)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, FloatingRadarService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
