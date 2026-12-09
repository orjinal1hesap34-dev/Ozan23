package com.example.scanner

import android.graphics.Bitmap
import com.example.service.RadarAccessibilityService

enum class ScanSource(val badge: String) {
    ACCESSIBILITY("ACC"),
    OCR_MEDIA_PROJECTION("OCR"),
}

data class HybridScanOutput(
    val source: ScanSource,
    val rawText: String,
    val detectedType: DetectedScanType,
    val oddsData: ScannedOddsData? = null,
    val statsData: ScannedStatsData? = null,
    val historyData: ScannedHistoryData? = null,
)

class HybridScreenScanner(
    private val ocrHelper: OcrRecognitionHelper = OcrRecognitionHelper(),
) {

    suspend fun scanHybrid(
        mode: ScanTargetMode,
        preferAccessibility: Boolean = true,
        ocrBitmapProvider: suspend () -> Bitmap?,
    ): Result<HybridScanOutput> {
        // 1. Battery-friendly primary path: AccessibilityService node tree
        if (preferAccessibility && RadarAccessibilityService.isConnected.value) {
            val accText = RadarAccessibilityService.captureCurrentScreenText()
            if (!accText.isNullOrBlank()) {
                val parsed = parseTextForMode(accText, mode, ScanSource.ACCESSIBILITY)
                if (parsed != null) {
                    return Result.success(parsed)
                }
            }
        }

        // 2. Fallback path: MediaProjection bitmap + ML Kit OCR (handles WebView/Canvas apps)
        val bitmap = ocrBitmapProvider()
            ?: return Result.failure(
                IllegalStateException(
                    "Erişilebilirlik düğümü okunamadı ve MediaProjection ekran görüntüsü alınamadı.",
                ),
            )

        return try {
            val ocrText = ocrHelper.recognizeTextFromBitmap(bitmap)
            val parsed = parseTextForMode(ocrText, mode, ScanSource.OCR_MEDIA_PROJECTION)
            if (parsed != null) {
                Result.success(parsed)
            } else {
                val hint = when (mode) {
                    ScanTargetMode.ODDS -> "Ekranda okunabilir bahis oranları (MS 1-X-2) bulunamadı."
                    ScanTargetMode.STATS -> "Ekranda maç istatistikleri (Şut, Topla Oynama, Atak, Korner) bulunamadı."
                    ScanTargetMode.HISTORY -> "Ekranda geçmiş maç, form (G-B-M) veya H2H bilgisi bulunamadı."
                    ScanTargetMode.AUTO -> "Ekranda okunabilir oran, istatistik veya geçmiş verisi bulunamadı."
                }
                Result.failure(IllegalStateException(hint))
            }
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    companion object {
        fun parseTextForMode(
            rawText: String,
            mode: ScanTargetMode,
            source: ScanSource,
        ): HybridScanOutput? {
            if (rawText.isBlank()) return null

            val resolvedType = when (mode) {
                ScanTargetMode.ODDS -> DetectedScanType.ODDS
                ScanTargetMode.STATS -> DetectedScanType.STATS
                ScanTargetMode.HISTORY -> DetectedScanType.HISTORY
                ScanTargetMode.AUTO -> SmartScanClassifier.detectType(rawText)
            }

            return when (resolvedType) {
                DetectedScanType.BOTH -> {
                    val odds = OddsScannerRobot.parseOddsText(rawText)
                    val stats = StatsScannerRobot.parseStatsText(rawText)
                    val history = HistoryFormRobot.parseHistoryText(rawText)
                    if (odds != null || stats != null || history != null) {
                        HybridScanOutput(
                            source = source,
                            rawText = rawText,
                            detectedType = when {
                                listOfNotNull(odds, stats, history).size >= 2 -> DetectedScanType.BOTH
                                stats != null -> DetectedScanType.STATS
                                history != null -> DetectedScanType.HISTORY
                                else -> DetectedScanType.ODDS
                            },
                            oddsData = odds,
                            statsData = stats,
                            historyData = history,
                        )
                    } else {
                        null
                    }
                }
                DetectedScanType.STATS -> {
                    val stats = StatsScannerRobot.parseStatsText(rawText) ?: return null
                    HybridScanOutput(
                        source = source,
                        rawText = rawText,
                        detectedType = DetectedScanType.STATS,
                        statsData = stats,
                    )
                }
                DetectedScanType.HISTORY -> {
                    val history = HistoryFormRobot.parseHistoryText(rawText) ?: return null
                    HybridScanOutput(
                        source = source,
                        rawText = rawText,
                        detectedType = DetectedScanType.HISTORY,
                        historyData = history,
                    )
                }
                DetectedScanType.ODDS -> {
                    val odds = OddsScannerRobot.parseOddsText(rawText) ?: return null
                    HybridScanOutput(
                        source = source,
                        rawText = rawText,
                        detectedType = DetectedScanType.ODDS,
                        oddsData = odds,
                    )
                }
            }
        }
    }
}
