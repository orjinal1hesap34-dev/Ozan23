package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.MatchRadarEntity
import com.example.data.local.MatchRadarRepository
import com.example.data.local.OddsHistoryEntity
import com.example.data.local.OranRadarDatabase
import com.example.engine.MasterAnalysisResult
import com.example.engine.MasterAnalyzer
import com.example.scanner.ScreenScanner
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
    val analysis: MasterAnalysisResult,
)

data class RadarUiState(
    val selectedTab: RadarTab = RadarTab.LIVE_RADAR,
    val matches: List<MatchRadarUiItem> = emptyList(),
    val history: List<OddsHistoryEntity> = emptyList(),
    val sharpDropAlertCount: Int = 0,
    val isScanning: Boolean = false,
    val statusBanner: String? = null,
    val isErrorBanner: Boolean = false,
)

class RadarViewModel(application: Application) : AndroidViewModel(application) {

    private val database = OranRadarDatabase.getInstance(application)
    private val repository = MatchRadarRepository(database.matchRadarDao())
    private val scanner by lazy { ScreenScanner() }

    private val selectedTab = MutableStateFlow(RadarTab.LIVE_RADAR)
    private val isScanning = MutableStateFlow(false)
    private val bannerState = MutableStateFlow<Pair<String?, Boolean>>(null to false)

    val uiState: StateFlow<RadarUiState> = combine(
        selectedTab,
        repository.allMatches,
        repository.oddsHistory,
        isScanning,
        bannerState,
    ) { tab, matches, history, scanning, banner ->
        val uiItems = matches.map { entity ->
            MatchRadarUiItem(
                entity = entity,
                analysis = MasterAnalyzer.analyze(entity),
            )
        }
        val sharpCount = matches.count { it.hasSharpDropAlert }
        RadarUiState(
            selectedTab = tab,
            matches = uiItems,
            history = history,
            sharpDropAlertCount = sharpCount,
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

    fun dismissBanner() {
        bannerState.value = null to false
    }

    fun scanImageUri(uri: Uri) {
        viewModelScope.launch {
            isScanning.value = true
            val result = withContext(Dispatchers.IO) {
                scanner.scanImageUri(getApplication(), uri)
            }
            result.fold(
                onSuccess = { parsed ->
                    val saved = withContext(Dispatchers.IO) {
                        repository.recordScannedMatch(parsed)
                    }
                    val topPick = MasterAnalyzer.analyze(saved.match).topFeaturedPick
                    val message = if (saved.isFirstScan) {
                        "${saved.match.homeTeam} - ${saved.match.awayTeam} açılış oranları kaydedildi · Öneri: ${topPick.pickLabel} (%${topPick.confidenceScore})"
                    } else if (saved.sharpDropTriggered) {
                        String.format(
                            Locale.US,
                            "⚠️ %s - %s %%%.1f sert düşüş! Öneri: %s (%%%d)",
                            saved.match.homeTeam,
                            saved.match.awayTeam,
                            saved.maxDropPercent,
                            topPick.pickLabel,
                            topPick.confidenceScore,
                        )
                    } else {
                        "${saved.match.homeTeam} - ${saved.match.awayTeam} güncellendi · Öneri: ${topPick.pickLabel}"
                    }
                    bannerState.value = message to false
                },
                onFailure = { error ->
                    bannerState.value =
                        (error.message ?: "Görsel taranırken hata oluştu.") to true
                },
            )
            isScanning.value = false
        }
    }

    fun scanRawText(rawText: String) {
        viewModelScope.launch {
            isScanning.value = true
            val parsed = withContext(Dispatchers.Default) {
                ScreenScanner.parseScreenText(rawText)
            }
            if (parsed == null) {
                bannerState.value =
                    "Metinde geçerli takım ve 1-X-2 oran üçlüsü bulunamadı." to true
                isScanning.value = false
                return@launch
            }
            val saved = withContext(Dispatchers.IO) {
                repository.recordScannedMatch(parsed)
            }
            val topPick = MasterAnalyzer.analyze(saved.match).topFeaturedPick
            val message = if (saved.isFirstScan) {
                "${saved.match.homeTeam} - ${saved.match.awayTeam} kaydedildi · En Güvenli: ${topPick.pickLabel} (%${topPick.confidenceScore})"
            } else if (saved.sharpDropTriggered) {
                String.format(
                    Locale.US,
                    "⚠️ %s - %s %%%.1f sert düşüş! En Güvenli: %s (%%%d)",
                    saved.match.homeTeam,
                    saved.match.awayTeam,
                    saved.maxDropPercent,
                    topPick.pickLabel,
                    topPick.confidenceScore,
                )
            } else {
                "${saved.match.homeTeam} - ${saved.match.awayTeam} güncellendi · En Güvenli: ${topPick.pickLabel}"
            }
            bannerState.value = message to false
            isScanning.value = false
        }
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
}
