package com.example.engine

import java.util.Locale
import kotlin.math.roundToInt

object MatchResultRobot {

    fun generatePicks(
        odds: OddsSnapshot,
        stats: LiveStatsSnapshot,
        fusion: FusionResult,
        squadWeather: SquadAndWeatherContext,
        mode: AnalysisMode,
    ): List<PredictionPick> {
        val fusionBonus = if (mode == AnalysisMode.FUSION_COMBINED) 4 else 0
        val homeConf = sideConfidence(fusion.trueHomePct, odds.homeDropPct, squadWeather.homePressure, fusionBonus)
        val awayConf = sideConfidence(fusion.trueAwayPct, odds.awayDropPct, squadWeather.awayPressure, fusionBonus)
        val drawConf = maxOf(
            sideConfidence(fusion.trueDrawPct, odds.drawDropPct, false, fusionBonus),
            (fusion.drawValueScore * 0.78).roundToInt(),
        ).coerceIn(18, 92)

        val homeReason = buildSideReason(
            teamName = odds.homeTeam,
            oppName = odds.awayTeam,
            pct = fusion.trueHomePct,
            dropPct = odds.homeDropPct,
            hasPressure = squadWeather.homePressure,
            sotSelf = stats.homeShotsOnTarget,
            sotOpp = stats.awayShotsOnTarget,
            isAhead = stats.homeGoals > stats.awayGoals,
            mode = mode,
        )
        val awayReason = buildSideReason(
            teamName = odds.awayTeam,
            oppName = odds.homeTeam,
            pct = fusion.trueAwayPct,
            dropPct = odds.awayDropPct,
            hasPressure = squadWeather.awayPressure,
            sotSelf = stats.awayShotsOnTarget,
            sotOpp = stats.homeShotsOnTarget,
            isAhead = stats.awayGoals > stats.homeGoals,
            mode = mode,
        )
        val drawReason = buildDrawReason(odds, stats, fusion)

        return listOf(
            PredictionPick(
                id = "ms_1",
                category = PickCategory.MATCH_RESULT,
                robotName = "Maç Sonucu Robotu",
                marketTitle = "Maç Sonucu 1",
                pickLabel = "MS 1 · ${odds.homeTeam}",
                probabilityPct = fusion.trueHomePct,
                confidenceScore = homeConf,
                plainReason = homeReason,
            ),
            PredictionPick(
                id = "ms_x",
                category = PickCategory.MATCH_RESULT,
                robotName = "Maç Sonucu Robotu",
                marketTitle = "Maç Sonucu Beraberlik",
                pickLabel = "MS X · Beraberlik",
                probabilityPct = fusion.trueDrawPct,
                confidenceScore = drawConf,
                plainReason = drawReason,
            ),
            PredictionPick(
                id = "ms_2",
                category = PickCategory.MATCH_RESULT,
                robotName = "Maç Sonucu Robotu",
                marketTitle = "Maç Sonucu 2",
                pickLabel = "MS 2 · ${odds.awayTeam}",
                probabilityPct = fusion.trueAwayPct,
                confidenceScore = awayConf,
                plainReason = awayReason,
            ),
        )
    }

    private fun sideConfidence(pct: Int, dropPct: Double, pressure: Boolean, fusionBonus: Int): Int {
        val dropBonus = if (dropPct >= 8.0) 11 else if (dropPct >= 4.0) 5 else 0
        val pressureBonus = if (pressure) 5 else 0
        return (pct * 0.84 + 13 + dropBonus + pressureBonus + fusionBonus).roundToInt().coerceIn(15, 95)
    }

    private fun buildSideReason(
        teamName: String,
        oppName: String,
        pct: Int,
        dropPct: Double,
        hasPressure: Boolean,
        sotSelf: Int?,
        sotOpp: Int?,
        isAhead: Boolean,
        mode: AnalysisMode,
    ): String {
        val cues = mutableListOf<String>()
        if (dropPct >= 8.0) {
            cues += String.format(Locale.US, "oranında %%%.1f belirgin düşüş var", dropPct)
        } else if (dropPct >= 4.0) {
            cues += String.format(Locale.US, "oranı %%%.1f geriledi", dropPct)
        }
        if (sotSelf != null && sotOpp != null && sotSelf > sotOpp) {
            cues += "isabetli şutlarda $sotSelf-$sotOpp üstünlük kurdu"
        }
        if (hasPressure) {
            cues += "rakip kaleye yoğun baskı kuruyor"
        }
        if (isAhead) {
            cues += "skorda önde olmanın avantajını elinde tutuyor"
        }
        if (cues.isEmpty()) {
            cues += when (mode) {
                AnalysisMode.HISTORY_ONLY -> "son maç formu ve karşılıklı geçmiş verileri öne çıkıyor"
                AnalysisMode.STATS_ONLY -> "saha içi hücum verilerinde $oppName karşısında daha etkili görünüyor"
                else -> "güncel oran dengesi ve takım gücü %$pct ihtimalle galibiyete yakın duruyor"
            }
        }
        return "$teamName tarafında ${cues.joinToString(", ")}."
    }

    private fun buildDrawReason(
        odds: OddsSnapshot,
        stats: LiveStatsSnapshot,
        fusion: FusionResult,
    ): String {
        return when {
            odds.drawDropPct >= 8.0 -> String.format(
                Locale.US,
                "Beraberlik oranı %%%.1f düştü ve iki takım arasında denge korunuyor.",
                odds.drawDropPct,
            )
            stats.isLive && stats.homeGoals == stats.awayGoals && stats.minute >= 60 ->
                "Skor ${stats.homeGoals}-${stats.awayGoals} dengede ilerliyor ve maç sonuna yaklaşıldıkça eşitlik ihtimali güçleniyor."
            else ->
                "İki takımın güç dengesi birbirine yakın (%${fusion.trueDrawPct} eşitlik ihtimali)."
        }
    }
}
