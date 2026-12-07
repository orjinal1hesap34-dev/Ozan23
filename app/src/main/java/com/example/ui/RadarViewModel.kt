package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.MatchRadarEntity
import com.example.data.local.MatchRadarRepository
import com.example.data.local.MatchScanRecordResult
import com.example.data.local.OddsHistoryEntity
import com.example.data.local.OranRadarDatabase
import com.example.data.local.RadarSettings
import com.example.data.local.RadarSettingsRepository
import com.example.engine.FusionAnalysisResult
import com.example.engine.FusionAnalyzer
import com.example.scanner.DetectedScanType
import com.example.scanner.HybridScreenScanner
import com.example.scanner.OcrRecognitionHelper
import com.example.scanner.ScanSource
import com.example.scanner.ScanTargetMode
import com.example.service.FloatingRadarService
import com.example.service.RadarAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

enum class RadarTab {
    LIVE_RADAR,
    ODDS_CHANGES,
    SETTINGS,
}

enum class TacticalFlagType {
    HOME_INJURY,
    AWAY_INJURY,
    HOME_RED,
    AWAY_RED,
    HOME_PRESSURE,
    AWAY_PRESSURE,
}

data class MatchRadarUiItem(
    val entity: MatchRadarEntity,
    val analysis: FusionAnalysisResult,
)

data class RadarUiState(
    val selectedTab: RadarTab = RadarTab.LIVE_RADAR,
    val selectedScanMode: ScanTargetMode = ScanTargetMode.AUTO,
    val matches: List<MatchRadarUiItem> = emptyList(),
    val history: List<OddsHistoryEntity> = emptyList(),
    val sharpDropAlertCount: Int = 0,
    val settings: RadarSettings = RadarSettings(),
    val isAccessibilityConnected: Boolean = false,
    val isAutoScanRunning: Boolean = false,
    val isScanning: Boolean = false,
    val statusBanner: String? = null,
    val isErrorBanner: Boolean = false,
)

class RadarViewModel(application: Application) : AndroidViewModel(application) {

    private val database = OranRadarDatabase.getInstance(application)
    private val repository = MatchRadarRepository(database.matchRadarDao())
    private val settingsRepository = RadarSettingsRepository(application)
    private val ocrHelper by lazy { OcrRecognitionHelper() }

    private val selectedTab = MutableStateFlow(RadarTab.LIVE_RADAR)
    private val selectedScanMode = MutableStateFlow(ScanTargetMode.AUTO)
    private val isScanning = MutableStateFlow(false)
    private val bannerState = MutableStateFlow<Pair<String?, Boolean>>(null to false)

    val uiState: StateFlow<RadarUiState> = combine(
        selectedTab,
        selectedScanMode,
        repository.allMatches,
        repository.oddsHistory,
        settingsRepository.settingsFlow,
        RadarAccessibilityService.isConnected,
        FloatingRadarService.isAutoScanRunning,
        isScanning,
        bannerState,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val tab = values[0] as RadarTab
        val scanMode = values[1] as ScanTargetMode
        @Suppress("UNCHECKED_CAST")
        val matches = values[2] as List<MatchRadarEntity>
        @Suppress("UNCHECKED_CAST")
        val history = values[3] as List<OddsHistoryEntity>
        val settings = values[4] as RadarSettings
        val accConnected = values[5] as Boolean
        val autoRunning = values[6] as Boolean
        val scanning = values[7] as Boolean
        @Suppress("UNCHECKED_CAST")
        val banner = values[8] as Pair<String?, Boolean>

        val uiItems = matches.map { entity ->
            MatchRadarUiItem(
                entity = entity,
                analysis = FusionAnalyzer.analyze(entity),
            )
        }
        val sharpCount = matches.count { it.hasSharpDropAlert }
        RadarUiState(
            selectedTab = tab,
            selectedScanMode = scanMode,
            matches = uiItems,
            history = history,
            sharpDropAlertCount = sharpCount,
            settings = settings,
            isAccessibilityConnected = accConnected || RadarAccessibilityService.isAccessibilityEnabledInSettings(getApplication()),
            isAutoScanRunning = autoRunning,
            isScanning = scanning,
            statusBanner = banner.first,
            isErrorBanner = banner.second,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = RadarUiState(),
    )

    fun selectTab(tab: RadarTab) {
        selectedTab.value = tab
    }

    fun selectScanMode(mode: ScanTargetMode) {
        selectedScanMode.value = mode
    }

    fun dismissBanner() {
        bannerState.value = null to false
    }

    fun scanImageUri(uri: Uri, targetMode: ScanTargetMode = selectedScanMode.value) {
        viewModelScope.launch {
            isScanning.value = true
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val text = ocrHelper.recognizeTextFromUri(getApplication(), uri)
                    processRecognizedText(text, targetMode, sourceLabel = "OCR")
                }
            }
            result.fold(
                onSuccess = { saved -> showSuccessBanner(saved) },
                onFailure = { error ->
                    bannerState.value =
                        (error.message ?: "Görsel taranırken hata oluştu.") to true
                },
            )
            isScanning.value = false
        }
    }

    fun scanRawText(rawText: String, targetMode: ScanTargetMode = selectedScanMode.value) {
        viewModelScope.launch {
            isScanning.value = true
            val result = withContext(Dispatchers.Default) {
                runCatching {
                    processRecognizedText(rawText, targetMode, sourceLabel = "METİN")
                }
            }
            result.fold(
                onSuccess = { saved -> showSuccessBanner(saved) },
                onFailure = { error ->
                    bannerState.value =
                        (error.message ?: "Metinde geçerli oran veya istatistik verisi bulunamadı.") to true
                },
            )
            isScanning.value = false
        }
    }

    private suspend fun processRecognizedText(
        rawText: String,
        targetMode: ScanTargetMode,
        sourceLabel: String,
    ): MatchScanRecordResult {
        val output = HybridScreenScanner.parseTextForMode(
            rawText = rawText,
            mode = targetMode,
            source = ScanSource.OCR_MEDIA_PROJECTION,
        ) ?: throw IllegalStateException(
            when (targetMode) {
                ScanTargetMode.STATS -> "İstatistik metni okunamadı (Şut, Topla Oynama, Korner, Atak veya xG gereklidir)."
                else -> "Metinde geçerli takım ve 1-X-2 oran üçlüsü bulunamadı."
            },
        )

        return withContext(Dispatchers.IO) {
            when (output.detectedType) {
                DetectedScanType.BOTH -> {
                    val oddsSaved = output.oddsData?.let { repository.recordOddsScan(it, sourceLabel) }
                    val statsSaved = output.statsData?.let { repository.recordStatsScan(it, sourceLabel) }
                    statsSaved ?: oddsSaved ?: throw IllegalStateException("Veri kaydedilemedi.")
                }
                DetectedScanType.STATS -> {
                    val stats = output.statsData ?: throw IllegalStateException("İstatistik ayrıştırılamadı.")
                    repository.recordStatsScan(stats, sourceLabel)
                }
                DetectedScanType.ODDS -> {
                    val odds = output.oddsData ?: throw IllegalStateException("Oran ayrıştırılamadı.")
                    repository.recordOddsScan(odds, sourceLabel)
                }
            }
        }
    }

    private fun showSuccessBanner(saved: MatchScanRecordResult) {
        val fusion = FusionAnalyzer.analyze(saved.match)
        val topPick = fusion.topFeaturedPick
        val message = when {
            fusion.valueAlerts.isNotEmpty() -> {
                "🔥 ${saved.match.homeTeam} - ${saved.match.awayTeam} Füzyon Çelişkisi: ${fusion.valueAlerts.first().title}"
            }
            saved.sharpDropTriggered -> String.format(
                Locale.US,
                "⚠️ %s - %s %%%.1f sert düşüş! Öneri: %s (%%%d)",
                saved.match.homeTeam,
                saved.match.awayTeam,
                saved.maxDropPercent,
                topPick.pickLabel,
                topPick.confidenceScore,
            )
            saved.mergedBothSources -> {
                "⚡ ${saved.match.homeTeam} - ${saved.match.awayTeam} Oran + İstatistik birleştirildi · Öneri: ${topPick.pickLabel} (%${topPick.confidenceScore})"
            }
            saved.match.hasStatsData -> {
                "📊 ${saved.match.homeTeam} - ${saved.match.awayTeam} İstatistik Bazlı analiz · Öneri: ${topPick.pickLabel} (%${topPick.confidenceScore})"
            }
            saved.isFirstScan -> {
                "${saved.match.homeTeam} - ${saved.match.awayTeam} açılış oranları kaydedildi · Öneri: ${topPick.pickLabel} (%${topPick.confidenceScore})"
            }
            else -> {
                "${saved.match.homeTeam} - ${saved.match.awayTeam} güncellendi · Öneri: ${topPick.pickLabel}"
            }
        }
        bannerState.value = message to false
    }

    fun toggleTacticalFlag(entity: MatchRadarEntity, flagType: TacticalFlagType) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.updateTacticalFlags(
                matchKey = entity.matchKey,
                homeRed = if (flagType == TacticalFlagType.HOME_RED) !entity.homeMissingOrRedCard else entity.homeMissingOrRedCard,
                awayRed = if (flagType == TacticalFlagType.AWAY_RED) !entity.awayMissingOrRedCard else entity.awayMissingOrRedCard,
                homeInjury = if (flagType == TacticalFlagType.HOME_INJURY) !entity.homeInjuryImpact else entity.homeInjuryImpact,
                awayInjury = if (flagType == TacticalFlagType.AWAY_INJURY) !entity.awayInjuryImpact else entity.awayInjuryImpact,
                homePressure = if (flagType == TacticalFlagType.HOME_PRESSURE) !entity.homePressureAttack else entity.homePressureAttack,
                awayPressure = if (flagType == TacticalFlagType.AWAY_PRESSURE) !entity.awayPressureAttack else entity.awayPressureAttack,
            )
        }
    }

    fun deleteMatch(matchKey: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteMatch(matchKey)
        }
    }

    fun setAutoScanEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAutoScanEnabled(enabled) }
    }

    fun setAutoScanInterval(seconds: Int) {
        viewModelScope.launch { settingsRepository.setAutoScanInterval(seconds) }
    }

    fun setSignalConfidenceThreshold(threshold: Int) {
        viewModelScope.launch { settingsRepository.setSignalConfidenceThreshold(threshold) }
    }

    fun setVibrationEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setVibrationEnabled(enabled) }
    }

    fun setSoundEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setSoundEnabled(enabled) }
    }

    fun setPreferAccessibility(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setPreferAccessibility(enabled) }
    }

    fun testAlerts() {
        val state = uiState.value.settings
        if (state.vibrationEnabled) {
            FloatingRadarService.triggerDeviceVibration(getApplication())
        }
        if (state.soundEnabled) {
            FloatingRadarService.triggerNotificationBeep()
        }
        bannerState.value = "Titreşim ve sesli uyarı testi tetiklendi." to false
    }
}
