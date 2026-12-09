package com.example.engine

import java.util.Locale

enum class MatchPeriod(val code: String, val label: String) {
    PRE_MATCH("PRE_MATCH", "Maç Öncesi"),
    FIRST_HALF("FIRST_HALF", "1. Yarı"),
    HALF_TIME("HALF_TIME", "Devre Arası"),
    SECOND_HALF("SECOND_HALF", "2. Yarı");

    companion object {
        fun fromCode(code: String?, minute: Int = 0): MatchPeriod {
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) }?.let { explicit ->
                return when {
                    explicit == FIRST_HALF && minute >= 46 -> SECOND_HALF
                    explicit == PRE_MATCH && minute in 1..45 -> FIRST_HALF
                    explicit == PRE_MATCH && minute >= 46 -> SECOND_HALF
                    else -> explicit
                }
            }
            return when {
                minute >= 46 -> SECOND_HALF
                minute in 1..45 -> FIRST_HALF
                else -> PRE_MATCH
            }
        }
    }
}

enum class WeatherType(
    val code: String,
    val label: String,
    val shortTag: String,
) {
    NORMAL("NORMAL", "Normal / Açık", "Normal"),
    RAINY_HEAVY("RAINY_HEAVY", "Yoğun Yağmur / Ağır Zemin", "Yağmurlu"),
    WINDY("WINDY", "Şiddetli Rüzgar", "Rüzgarlı"),
    SNOWY_COLD("SNOWY_COLD", "Kar / Soğuk", "Karlı");

    companion object {
        fun fromCode(code: String?): WeatherType = when (code?.uppercase(Locale.US)) {
            "RAINY_HEAVY", "RAIN_MUD" -> RAINY_HEAVY
            "WINDY", "STRONG_WIND" -> WINDY
            "SNOWY_COLD", "SNOW_COLD" -> SNOWY_COLD
            else -> NORMAL
        }
    }
}

enum class AnalysisMode(val displayName: String) {
    ODDS_ONLY("Sadece Oran"),
    STATS_ONLY("Sadece İstatistik"),
    HISTORY_ONLY("Geçmiş & Form"),
    FUSION_COMBINED("Birleşik Çoklu Analiz"),
}

enum class PickCategory(val displayName: String) {
    MATCH_RESULT("Maç Sonucu"),
    HALF_TIME_NEXT_GOAL("Devre & Sıradaki Gol"),
    GOALS("Gol & 3+ Gol"),
    CORNER("Korner"),
    THROW_IN("Taç"),
    CARD("Kart"),
}

data class OddsSnapshot(
    val homeTeam: String,
    val awayTeam: String,
    val openingHomeOdd: Double? = null,
    val openingDrawOdd: Double? = null,
    val openingAwayOdd: Double? = null,
    val previousHomeOdd: Double? = null,
    val previousDrawOdd: Double? = null,
    val previousAwayOdd: Double? = null,
    val currentHomeOdd: Double? = null,
    val currentDrawOdd: Double? = null,
    val currentAwayOdd: Double? = null,
    val over25Odd: Double? = null,
    val under25Odd: Double? = null,
    val bttsYesOdd: Double? = null,
    val bttsNoOdd: Double? = null,
    val cornerLine: Double = 9.5,
    val cornerOverOdd: Double? = null,
    val throwInLine: Double = 39.5,
    val throwInOverOdd: Double? = null,
    val redCardYesOdd: Double? = null,
    val oddsDropVelocityPct: Double = 0.0,
    val oddsTrendTeam: Int = 0,
    val hasOddsData: Boolean = currentHomeOdd != null && currentDrawOdd != null && currentAwayOdd != null,
) {
    val homeDropPct: Double
        get() = maxOf(
            calcDropPct(openingHomeOdd, currentHomeOdd),
            calcDropPct(previousHomeOdd, currentHomeOdd),
        )

    val drawDropPct: Double
        get() = maxOf(
            calcDropPct(openingDrawOdd, currentDrawOdd),
            calcDropPct(previousDrawOdd, currentDrawOdd),
        )

    val awayDropPct: Double
        get() = maxOf(
            calcDropPct(openingAwayOdd, currentAwayOdd),
            calcDropPct(previousAwayOdd, currentAwayOdd),
        )

    val maxDropPct: Double
        get() = maxOf(homeDropPct, drawDropPct, awayDropPct)

    val sharpDropAlert: Boolean
        get() = hasOddsData && maxDropPct >= 8.0

    val sharpDropTargetLabel: String?
        get() = when {
            !sharpDropAlert -> null
            homeDropPct == maxDropPct -> "MS 1 ($homeTeam) -%${String.format(Locale.US, "%.1f", homeDropPct)}"
            awayDropPct == maxDropPct -> "MS 2 ($awayTeam) -%${String.format(Locale.US, "%.1f", awayDropPct)}"
            else -> "MS X (Beraberlik) -%${String.format(Locale.US, "%.1f", drawDropPct)}"
        }

    companion object {
        private fun calcDropPct(baseline: Double?, current: Double?): Double {
            if (baseline == null || current == null || baseline <= 1.0 || current <= 1.0) return 0.0
            return ((baseline - current) / baseline * 100.0).coerceAtLeast(0.0)
        }
    }
}

data class LiveStatsSnapshot(
    val period: MatchPeriod = MatchPeriod.PRE_MATCH,
    val minute: Int = 0,
    val homeGoals: Int = 0,
    val awayGoals: Int = 0,
    val homeShots: Int? = null,
    val awayShots: Int? = null,
    val homeShotsOnTarget: Int? = null,
    val awayShotsOnTarget: Int? = null,
    val homeDangerousAttacks: Int? = null,
    val awayDangerousAttacks: Int? = null,
    val homeCorners: Int? = null,
    val awayCorners: Int? = null,
    val homeFouls: Int? = null,
    val awayFouls: Int? = null,
    val homeYellowCards: Int = 0,
    val awayYellowCards: Int = 0,
    val homeRedCards: Int = 0,
    val awayRedCards: Int = 0,
    val homePossessionPct: Int? = null,
    val awayPossessionPct: Int? = null,
    val homeXg: Double? = null,
    val awayXg: Double? = null,
    val recentShotsDelta: Int = 0,
    val homeAttackMomentum: Double = 0.0,
    val awayAttackMomentum: Double = 0.0,
    val hasStatsData: Boolean = false,
) {
    val isLive: Boolean
        get() = period != MatchPeriod.PRE_MATCH || minute > 0
}

data class HistoryFormSnapshot(
    val homeAvgGoalsScored: Double? = null,
    val homeAvgGoalsConceded: Double? = null,
    val awayAvgGoalsScored: Double? = null,
    val awayAvgGoalsConceded: Double? = null,
    val h2hAvgTotalGoals: Double? = null,
    val h2hBttsRatePct: Int? = null,
    val homeAvgCorners: Double? = null,
    val awayAvgCorners: Double? = null,
    val h2hAvgCorners: Double? = null,
    val homeFormPoints: Int = 0,
    val awayFormPoints: Int = 0,
    val homeRecentMatchesCount: Int = 0,
    val awayRecentMatchesCount: Int = 0,
    val homeFormText: String? = null,
    val awayFormText: String? = null,
    val h2hMatchesCount: Int = 0,
    val h2hHomeWins: Int = 0,
    val h2hDraws: Int = 0,
    val h2hAwayWins: Int = 0,
    val hasHistoryData: Boolean = false,
)

data class SquadAndWeatherContext(
    val homeMissingScorer: Int = 0,
    val homeMissingPlaymaker: Int = 0,
    val homeMissingDefenseGk: Int = 0,
    val awayMissingScorer: Int = 0,
    val awayMissingPlaymaker: Int = 0,
    val awayMissingDefenseGk: Int = 0,
    val homeRedCard: Boolean = false,
    val awayRedCard: Boolean = false,
    val homeInjuryFlag: Boolean = false,
    val awayInjuryFlag: Boolean = false,
    val homePressure: Boolean = false,
    val awayPressure: Boolean = false,
    val weather: WeatherType = WeatherType.NORMAL,
)

data class SquadWeatherAdjustment(
    val weather: WeatherType,
    val homeAttackMult: Double,
    val awayAttackMult: Double,
    val homeConcedeMult: Double,
    val awayConcedeMult: Double,
    val homeStrengthMult: Double,
    val awayStrengthMult: Double,
    val tempoMult: Double,
    val cornerMult: Double,
    val throwInMult: Double,
    val cardRiskAddPct: Double,
    val foulBoostCount: Double,
    val shotAccuracyMult: Double,
    val plainNotes: List<String>,
) {
    val summaryText: String
        get() = plainNotes.joinToString(" · ")
}

data class PredictionPick(
    val id: String,
    val category: PickCategory,
    val robotName: String,
    val marketTitle: String,
    val pickLabel: String,
    val probabilityPct: Int,
    val confidenceScore: Int,
    val plainReason: String,
)

data class ValueOpportunity(
    val predictionId: String,
    val title: String,
    val plainDetail: String,
    val edgePercent: Int,
)

data class FusionResult(
    val oddsHomePct: Double,
    val oddsDrawPct: Double,
    val oddsAwayPct: Double,
    val statsHomePct: Int?,
    val statsDrawPct: Int?,
    val statsAwayPct: Int?,
    val trueHomePct: Int,
    val trueDrawPct: Int,
    val trueAwayPct: Int,
    val lambdaHomeRemaining: Double,
    val lambdaAwayRemaining: Double,
    val statsOver25Pct: Int?,
    val drawValueScore: Int,
)

data class GoalOutput(
    val projectedTotalGoals: Double,
    val statsOver25Pct: Int?,
    val homeThreePlusPct: Int,
    val awayThreePlusPct: Int,
    val picks: List<PredictionPick>,
)

data class CornerOutput(
    val projectedTotalCorners: Double,
    val overProbPct: Int,
    val overPickLabel: String,
    val picks: List<PredictionPick>,
)

data class ThrowInOutput(
    val projectedThrowIns: Double,
    val picks: List<PredictionPick>,
)

data class CardOutput(
    val redCardRiskPct: Int,
    val picks: List<PredictionPick>,
)

data class FilterOutput(
    val activePicks: List<PredictionPick>,
    val hiddenMarkets: List<String>,
)

data class MasterDecisionReport(
    val homeTeam: String,
    val awayTeam: String,
    val period: MatchPeriod,
    val minute: Int,
    val homeGoals: Int,
    val awayGoals: Int,
    val analysisMode: AnalysisMode,
    val sharpDropAlert: Boolean,
    val sharpDropSummary: String?,
    val trueHomePct: Int,
    val trueDrawPct: Int,
    val trueAwayPct: Int,
    val expectedRemainingHomeGoals: Double,
    val expectedRemainingAwayGoals: Double,
    val projectedTotalGoals: Double,
    val projectedTotalCorners: Double,
    val projectedThrowIns: Double,
    val homeThreePlusPct: Int,
    val awayThreePlusPct: Int,
    val showHomeThreePlus: Boolean,
    val showAwayThreePlus: Boolean,
    val redCardRiskPct: Int,
    val squadWeatherAdjustment: SquadWeatherAdjustment,
    val valueOpportunities: List<ValueOpportunity>,
    val topRecommendation: PredictionPick,
    val allActivePicks: List<PredictionPick>,
    val hiddenRealizedMarkets: List<String>,
    val plainSummary: String,
)
