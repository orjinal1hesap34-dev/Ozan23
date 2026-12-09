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
import android.media.AudioManager
import android.media.ImageReader
import android.media.ToneGenerator
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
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
import com.example.data.local.MatchScanRecordResult
import com.example.data.local.OranRadarDatabase
import com.example.data.local.RadarSettings
import com.example.data.local.RadarSettingsRepository
import com.example.engine.MasterDecisionEngine
import com.example.scanner.DetectedScanType
import com.example.scanner.HybridScreenScanner
import com.example.scanner.OcrRecognitionHelper
import com.example.scanner.ScanTargetMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

class FloatingRadarService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private lateinit var windowManager: WindowManager
    private lateinit var repository: MatchRadarRepository
    private lateinit var settingsRepository: RadarSettingsRepository
    private val ocrHelper by lazy { OcrRecognitionHelper() }
    private val hybridScanner by lazy { HybridScreenScanner(ocrHelper) }

    @Volatile
    private var currentSettings = RadarSettings()

    private var overlayContainer: LinearLayout? = null
    private var statusDotView: View? = null
    private var hudTextView: TextView? = null
    private var scanOddsButtonView: TextView? = null
    private var scanStatsButtonView: TextView? = null
    private var scanHistoryButtonView: TextView? = null
    private var autoScanButtonView: TextView? = null

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureWidth = 1080
    private var captureHeight = 1920
    private var captureDensity = 320

    private var isScanningNow = false
    private var autoScanJob: Job? = null
    private var lastAlertSignature: String = ""
    private var lastAlertTimestampMs: Long = 0L

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            mainHandler.post {
                releaseProjectionResources()
                _hasProjectionPermission.value = false
                if (!RadarAccessibilityService.isConnected.value) {
                    stopAutoScan()
                }
                updateHud(
                    message = "Ekran yakalama durdu • Accessibility aktifse tarama devam edebilir.",
                    balloonColorHex = COLOR_AMBER,
                )
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val db = OranRadarDatabase.getInstance(applicationContext)
        repository = MatchRadarRepository(db.matchRadarDao())
        settingsRepository = RadarSettingsRepository(applicationContext)

        serviceScope.launch {
            settingsRepository.settingsFlow.collect { loaded ->
                currentSettings = loaded
                if (!loaded.autoScanEnabled && autoScanJob?.isActive == true) {
                    stopAutoScan()
                }
                refreshAutoScanButtonLabel()
            }
        }

        resolveDisplayMetrics()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopAutoScan()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE_AUTOSCAN -> {
                toggleAutoScan()
                return START_STICKY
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

        if (overlayContainer == null) {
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
        val accNote = if (RadarAccessibilityService.isConnected.value) "ACC+OCR" else "OCR"
        updateHud("Manuel Radar Hazır ($accNote)", COLOR_EMERALD)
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
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F0111820"))
                cornerRadius = dp(18).toFloat()
                setStroke(dp(2), Color.parseColor(COLOR_EMERALD))
            }
            elevation = dp(8).toFloat()
        }
        overlayContainer = container

        // Row 1: Primary 3 manual scan buttons ([Oran Tara] [İstatistik Tara] [Geçmiş Tara])
        val scanRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val statusDot = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(9), dp(9)).apply {
                marginEnd = dp(6)
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor(COLOR_EMERALD))
            }
        }
        statusDotView = statusDot

        val scanOddsButton = TextView(this).apply {
            text = getString(R.string.floating_scan_odds)
            setTextColor(Color.parseColor("#0A0E12"))
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(6), dp(8), dp(6))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(COLOR_EMERALD))
                cornerRadius = dp(10).toFloat()
            }
            setOnClickListener { triggerHybridScan(ScanTargetMode.ODDS, isAuto = false) }
        }
        scanOddsButtonView = scanOddsButton

        val scanStatsButton = TextView(this).apply {
            text = getString(R.string.floating_scan_stats)
            setTextColor(Color.parseColor("#0A0E12"))
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(6), dp(8), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginStart = dp(5)
            }
            background = GradientDrawable().apply {
                setColor(Color.parseColor(COLOR_CYAN))
                cornerRadius = dp(10).toFloat()
            }
            setOnClickListener { triggerHybridScan(ScanTargetMode.STATS, isAuto = false) }
        }
        scanStatsButtonView = scanStatsButton

        val scanHistoryButton = TextView(this).apply {
            text = getString(R.string.floating_scan_history)
            setTextColor(Color.parseColor("#0A0E12"))
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(6), dp(8), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginStart = dp(5)
            }
            background = GradientDrawable().apply {
                setColor(Color.parseColor(COLOR_AMBER))
                cornerRadius = dp(10).toFloat()
            }
            setOnClickListener { triggerHybridScan(ScanTargetMode.HISTORY, isAuto = false) }
        }
        scanHistoryButtonView = scanHistoryButton

        scanRow.addView(statusDot)
        scanRow.addView(scanOddsButton)
        scanRow.addView(scanStatsButton)
        scanRow.addView(scanHistoryButton)

        // Row 2: Optional Auto-Scan toggle (visible ONLY when enabled in Settings) + Open App + Close
        val controlRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(5), 0, 0)
        }

        val autoScanButton = TextView(this).apply {
            text = getString(R.string.floating_autoscan_start)
            setTextColor(Color.parseColor("#F1F5F9"))
            textSize = 10.5f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(8), dp(5), dp(8), dp(5))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginEnd = dp(5)
            }
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E293B"))
                cornerRadius = dp(9).toFloat()
            }
            visibility = if (currentSettings.autoScanEnabled) View.VISIBLE else View.GONE
            setOnClickListener { toggleAutoScan() }
        }
        autoScanButtonView = autoScanButton

        val openButton = TextView(this).apply {
            text = getString(R.string.floating_open_app)
            setTextColor(Color.parseColor("#F1F5F9"))
            textSize = 10.5f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1A242E"))
                cornerRadius = dp(9).toFloat()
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
            textSize = 12f
            setPadding(dp(10), dp(5), dp(4), dp(5))
            setOnClickListener {
                stopAutoScan()
                stopSelf()
            }
        }

        controlRow.addView(autoScanButton)
        controlRow.addView(openButton)
        controlRow.addView(closeButton)

        val hudLabel = TextView(this).apply {
            text = "Manuel Radar · Oran, İstatistik veya Geçmiş Tara'ya basın"
            setTextColor(Color.parseColor("#CBD5E1"))
            textSize = 11f
            maxLines = 4
            setPadding(0, dp(5), 0, 0)
        }
        hudTextView = hudLabel

        container.addView(scanRow)
        container.addView(controlRow)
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
            x = dp(12)
            y = dp(170)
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
    }

    private fun toggleAutoScan() {
        if (autoScanJob?.isActive == true) {
            stopAutoScan()
        } else {
            startAutoScan()
        }
    }

    private fun startAutoScan() {
        if (!currentSettings.autoScanEnabled) {
            updateHud("Otomatik tarama Ayarlar'dan kapalı. Yalnızca manuel tarama aktif.", COLOR_AMBER)
            return
        }
        if (autoScanJob?.isActive == true) return
        val hasAcc = RadarAccessibilityService.isConnected.value
        val hasProj = mediaProjection != null && imageReader != null
        if (!hasAcc && !hasProj) {
            updateHud("Oto-Tarama için Accessibility veya Ekran Yakalama izni gerekli.", COLOR_AMBER)
            return
        }

        _isAutoScanRunning.value = true
        refreshAutoScanButtonLabel()
        updateHud(
            "Oto-Tarama Aktif (${currentSettings.autoScanIntervalSec}sn aralık)...",
            COLOR_CYAN,
        )

        autoScanJob = serviceScope.launch {
            while (isActive) {
                triggerHybridScan(ScanTargetMode.AUTO, isAuto = true)
                val intervalMs = currentSettings.autoScanIntervalSec.coerceIn(5, 30) * 1000L
                delay(intervalMs)
            }
        }
    }

    private fun stopAutoScan() {
        autoScanJob?.cancel()
        autoScanJob = null
        _isAutoScanRunning.value = false
        refreshAutoScanButtonLabel()
        if (_isRunning.value) {
            updateHud("Oto-Tarama durduruldu · Manuel mod aktif.", COLOR_SLATE)
        }
    }

    private fun refreshAutoScanButtonLabel() {
        val btn = autoScanButtonView ?: return
        btn.visibility = if (currentSettings.autoScanEnabled) View.VISIBLE else View.GONE
        val running = autoScanJob?.isActive == true
        if (running) {
            btn.text = getString(R.string.floating_autoscan_running, currentSettings.autoScanIntervalSec)
            btn.setTextColor(Color.parseColor("#0A0E12"))
            (btn.background as? GradientDrawable)?.setColor(Color.parseColor(COLOR_AMBER))
        } else {
            btn.text = getString(R.string.floating_autoscan_start)
            btn.setTextColor(Color.parseColor("#F1F5F9"))
            (btn.background as? GradientDrawable)?.setColor(Color.parseColor("#1E293B"))
        }
    }

    private fun triggerHybridScan(mode: ScanTargetMode, isAuto: Boolean) {
        if (isScanningNow) return
        val hasAcc = currentSettings.preferAccessibility && RadarAccessibilityService.isConnected.value
        val reader = imageReader
        if (!hasAcc && (mediaProjection == null || reader == null)) {
            if (!isAuto) {
                updateHud("İzin gerekli • Accessibility açın veya 'Aç' ile yakalama başlatın.", COLOR_AMBER)
            }
            return
        }

        isScanningNow = true
        if (!isAuto) {
            when (mode) {
                ScanTargetMode.STATS -> scanStatsButtonView?.text = "..."
                ScanTargetMode.HISTORY -> scanHistoryButtonView?.text = "..."
                else -> scanOddsButtonView?.text = "..."
            }
            updateHud("Hibrit okuyucu taranıyor...", COLOR_CYAN)
        }

        serviceScope.launch {
            try {
                val scanResult = hybridScanner.scanHybrid(
                    mode = mode,
                    preferAccessibility = currentSettings.preferAccessibility,
                    ocrBitmapProvider = {
                        val activeReader = imageReader ?: return@scanHybrid null
                        if (mediaProjection == null) return@scanHybrid null
                        withContext(Dispatchers.Main.immediate) {
                            overlayContainer?.visibility = View.INVISIBLE
                        }
                        delay(110L)
                        val captured = withContext(Dispatchers.Default) {
                            captureLatestBitmap(activeReader)
                        }
                        withContext(Dispatchers.Main.immediate) {
                            overlayContainer?.visibility = View.VISIBLE
                        }
                        captured
                    },
                )

                scanResult.fold(
                    onSuccess = { output ->
                        val saved: MatchScanRecordResult? = withContext(Dispatchers.IO) {
                            val srcLabel = output.source.badge
                            when (output.detectedType) {
                                DetectedScanType.BOTH -> {
                                    val oRes = output.oddsData?.let { repository.recordOddsScan(it, srcLabel) }
                                    val sRes = output.statsData?.let { repository.recordStatsScan(it, srcLabel) }
                                    val hRes = output.historyData?.let { repository.recordHistoryScan(it, srcLabel) }
                                    hRes ?: sRes ?: oRes
                                }
                                DetectedScanType.HISTORY -> output.historyData?.let {
                                    repository.recordHistoryScan(it, srcLabel)
                                }
                                DetectedScanType.STATS -> output.statsData?.let {
                                    repository.recordStatsScan(it, srcLabel)
                                }
                                DetectedScanType.ODDS -> output.oddsData?.let {
                                    repository.recordOddsScan(it, srcLabel)
                                }
                            }
                        }

                        if (saved == null) {
                            if (!isAuto) updateHud("Okunan metin ayrıştırılamadı.", COLOR_AMBER)
                            return@launch
                        }

                        val report = MasterDecisionEngine.analyze(saved.match)
                        val top = report.topRecommendation
                        val isHighSignal = top.confidenceScore >= currentSettings.signalConfidenceThreshold ||
                            report.valueOpportunities.isNotEmpty()
                        val isSharpDrop = saved.sharpDropTriggered || report.sharpDropAlert

                        val balloonColor = when {
                            saved.sharpDropTriggered -> COLOR_CRIMSON
                            isHighSignal -> COLOR_EMERALD
                            isAuto -> COLOR_CYAN
                            else -> COLOR_EMERALD
                        }

                        val alertLines = mutableListOf<String>()
                        if (saved.sharpDropTriggered) {
                            alertLines += String.format(Locale.US, "⚠️ %%%.1f KESKİN DÜŞÜŞ!", saved.maxDropPercent)
                        }
                        if (report.valueOpportunities.isNotEmpty()) {
                            alertLines += "🔥 ${report.valueOpportunities.first().title}"
                        }
                        if (saved.match.momentumSummary.isNotBlank()) {
                            alertLines += "⚡ ${saved.match.momentumSummary}"
                        }
                        val extra = if (alertLines.isNotEmpty()) "\n${alertLines.joinToString("\n")}" else ""

                        val hudText = "${saved.match.homeTeam} ${saved.match.homeScore}-${saved.match.awayScore} ${saved.match.awayTeam} [${report.period.label} · ${output.source.badge}]\n" +
                            "Öneri: ${top.pickLabel} (%${top.confidenceScore})$extra"
                        updateHud(hudText, balloonColor)

                        if (saved.sharpDropTriggered || (isHighSignal && (report.valueOpportunities.isNotEmpty() || !isAuto || saved.isFirstScan || isSharpDrop))) {
                            val sig = "${saved.match.matchKey}_${top.id}_${saved.sharpDropTriggered}_${report.valueOpportunities.size}"
                            triggerAlertWithCooldown(sig)
                        }
                    },
                    onFailure = { error ->
                        if (!isAuto) {
                            updateHud(error.message ?: "Ekran metni okunamadı.", COLOR_AMBER)
                        } else {
                            updateHud("Oto-Tarama (${currentSettings.autoScanIntervalSec}sn) · Maç verisi bekleniyor...", COLOR_CYAN)
                        }
                    },
                )
            } finally {
                overlayContainer?.visibility = View.VISIBLE
                scanOddsButtonView?.text = getString(R.string.floating_scan_odds)
                scanStatsButtonView?.text = getString(R.string.floating_scan_stats)
                scanHistoryButtonView?.text = getString(R.string.floating_scan_history)
                isScanningNow = false
            }
        }
    }

    private fun triggerAlertWithCooldown(signature: String) {
        val now = System.currentTimeMillis()
        if (signature == lastAlertSignature && now - lastAlertTimestampMs < ALERT_COOLDOWN_MS) {
            return
        }
        lastAlertSignature = signature
        lastAlertTimestampMs = now

        if (currentSettings.vibrationEnabled) {
            triggerDeviceVibration(applicationContext)
        }
        if (currentSettings.soundEnabled) {
            triggerNotificationBeep()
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

    private fun updateHud(message: String, balloonColorHex: String) {
        _lastHudMessage.value = message
        val parsedColor = Color.parseColor(balloonColorHex)
        val strokePx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            2f,
            resources.displayMetrics,
        ).toInt()
        (overlayContainer?.background as? GradientDrawable)?.setStroke(strokePx, parsedColor)
        (statusDotView?.background as? GradientDrawable)?.setColor(parsedColor)
        hudTextView?.apply {
            visibility = View.VISIBLE
            text = message
            setTextColor(
                when (balloonColorHex) {
                    COLOR_CRIMSON -> Color.parseColor("#FF8FA3")
                    COLOR_AMBER -> Color.parseColor("#FFB300")
                    else -> Color.parseColor("#E2E8F0")
                },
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
        stopAutoScan()
        super.onDestroy()
        _isRunning.value = false
        _hasProjectionPermission.value = false
        _isAutoScanRunning.value = false
        overlayContainer?.let {
            runCatching { windowManager.removeView(it) }
        }
        overlayContainer = null
        releaseProjectionResources()
        serviceScope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.example.action.START_FLOATING_RADAR"
        const val ACTION_STOP = "com.example.action.STOP_FLOATING_RADAR"
        const val ACTION_TOGGLE_AUTOSCAN = "com.example.action.TOGGLE_AUTOSCAN"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_PROJECTION_DATA = "extra_projection_data"

        private const val CHANNEL_ID = "oran_radar_floating_channel"
        private const val NOTIFICATION_ID = 2045
        private const val ALERT_COOLDOWN_MS = 25_000L

        private const val COLOR_EMERALD = "#00E676"
        private const val COLOR_CYAN = "#00D4FF"
        private const val COLOR_AMBER = "#FFB300"
        private const val COLOR_CRIMSON = "#FF4D6D"
        private const val COLOR_SLATE = "#64748B"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _isAutoScanRunning = MutableStateFlow(false)
        val isAutoScanRunning: StateFlow<Boolean> = _isAutoScanRunning.asStateFlow()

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

        fun triggerDeviceVibration(context: Context) {
            runCatching {
                val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                    manager?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION")
                    context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                }
                if (vibrator != null && vibrator.hasVibrator()) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        vibrator.vibrate(
                            VibrationEffect.createWaveform(longArrayOf(0, 180, 90, 220), -1),
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        vibrator.vibrate(250L)
                    }
                }
            }
        }

        fun triggerNotificationBeep() {
            runCatching {
                val toneGen = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 75)
                toneGen.startTone(ToneGenerator.TONE_PROP_BEEP2, 240)
                Handler(Looper.getMainLooper()).postDelayed({
                    runCatching { toneGen.release() }
                }, 350L)
            }
        }
    }
}
