package com.example.engine

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object CornerRobot {

    fun generatePicks(
        odds: OddsSnapshot,
        stats: LiveStatsSnapshot,
        history: HistoryFormSnapshot,
        fusion: FusionResult,
        adjustment: SquadWeatherAdjustment,
        squadWeather: SquadAndWeatherContext,
    ): CornerOutput {
        val line = odds.cornerLine.coerceIn(5.5, 14.5)
        val remRatio = if (stats.isLive && stats.minute > 0) ((90 - stats.minute).coerceIn(4, 90)) / 90.0 else 1.0
        val elRatio = if (stats.isLive && stats.minute > 0) (stats.minute.coerceIn(5, 90)) / 90.0 else 1.0
        val currCorners = (stats.homeCorners ?: 0) + (stats.awayCorners ?: 0)
        val expectedGoalsRem = (fusion.lambdaHomeRemaining + fusion.lambdaAwayRemaining).coerceIn(0.4, 3.8)

        var baseFull = 9.2 + expectedGoalsRem * 0.45
        if (odds.cornerOverOdd != null && odds.cornerOverOdd in 1.15..4.50) {
            val p = (1.0 / odds.cornerOverOdd) * 0.94
            baseFull = line + (p - 0.5) * 3.8
        }

        val histCombinedCorners: Double? = when {
            history.h2hAvgCorners != null && history.homeAvgCorners != null && history.awayAvgCorners != null ->
                history.h2hAvgCorners * 0.4 + (history.homeAvgCorners + history.awayAvgCorners) * 0.6
            history.homeAvgCorners != null && history.awayAvgCorners != null ->
                history.homeAvgCorners + history.awayAvgCorners
            history.h2hAvgCorners != null -> history.h2hAvgCorners
            else -> null
        }
        if (histCombinedCorners != null) {
            baseFull = baseFull * 0.55 + histCombinedCorners.coerceIn(5.0, 16.5) * 0.45
        }

        if (stats.hasStatsData) {
            val totalDa = (stats.homeDangerousAttacks ?: 0) + (stats.awayDangerousAttacks ?: 0)
            val totalShots = (stats.homeShots ?: 0) + (stats.awayShots ?: 0)
            if (stats.isLive && stats.minute >= 10) {
                val cornerPace = currCorners / elRatio
                val atkPace = (totalDa / elRatio) * 0.045 + (totalShots / elRatio) * 0.14
                val statsFull = (cornerPace * 0.65 + (6.8 + atkPace) * 0.35).coerceIn(5.5, 16.5)
                baseFull = baseFull * 0.45 + statsFull * 0.55
            } else if (totalDa > 0 || totalShots > 0) {
                baseFull = (baseFull + ((totalDa * 0.03 + totalShots * 0.09).coerceIn(0.0, 2.5)) - 0.8).coerceIn(6.5, 15.0)
            }
        }

        if (squadWeather.homePressure) baseFull += 1.4
        if (squadWeather.awayPressure) baseFull += 1.4
        if (stats.recentShotsDelta >= 3) baseFull += 0.8
        if (stats.isLive && abs(stats.homeGoals - stats.awayGoals) == 1 && stats.minute >= 60) baseFull += 1.1
        baseFull *= adjustment.cornerMult

        val projectedTotal = if (stats.homeCorners != null && stats.awayCorners != null) {
            currCorners + (baseFull * remRatio).coerceAtLeast(0.4)
        } else {
            baseFull
        }

        val overProb = (50.0 + (projectedTotal - line) * 14.0).roundToInt().coerceIn(8, 94)
        val isOver = overProb >= 52
        val overLabel = String.format(Locale.US, "%.1f Korner %s", line, if (isOver) "ÜST" else "ALT")
        val overBest = maxOf(overProb, 100 - overProb)

        var hPow = fusion.trueHomePct.toDouble() * adjustment.homeStrengthMult
        var aPow = fusion.trueAwayPct.toDouble() * adjustment.awayStrengthMult
        if (history.homeAvgCorners != null && history.awayAvgCorners != null) {
            hPow += history.homeAvgCorners * 4.5
            aPow += history.awayAvgCorners * 4.5
        }
        if (stats.hasStatsData) {
            hPow += (stats.homeCorners ?: 0) * 6.5 + (stats.homeDangerousAttacks ?: 0) * 0.45 + (stats.homeShots ?: 0) * 1.4
            aPow += (stats.awayCorners ?: 0) * 6.5 + (stats.awayDangerousAttacks ?: 0) * 0.45 + (stats.awayShots ?: 0) * 1.4
        }
        if (squadWeather.homePressure) hPow += 22.0
        if (squadWeather.awayPressure) aPow += 22.0
        if (stats.isLive && stats.homeGoals < stats.awayGoals) hPow += 14.0
        if (stats.isLive && stats.awayGoals < stats.homeGoals) aPow += 14.0

        val totPow = (hPow + aPow).coerceAtLeast(1.0)
        val homeShare = ((hPow / totPow) * 100.0).roundToInt().coerceIn(10, 90)
        val awayShare = 100 - homeShare
        val mostCornersPick = when {
            homeShare - awayShare >= 10 -> "${odds.homeTeam} Daha Çok Korner"
            awayShare - homeShare >= 10 -> "${odds.awayTeam} Daha Çok Korner"
            else -> "Korner Dağılımı Dengeli"
        }

        val statsBonus = if (stats.hasStatsData) 4 else 0
        val picks = listOf(
            PredictionPick(
                id = "corner_total",
                category = PickCategory.CORNER,
                robotName = "Korner Robotu",
                marketTitle = "Toplam Korner",
                pickLabel = overLabel,
                probabilityPct = overBest,
                confidenceScore = (overBest * 0.85 + 5 + statsBonus + if (odds.cornerOverOdd != null) 5 else 0)
                    .roundToInt().coerceIn(22, 94),
                plainReason = String.format(
                    Locale.US,
                    "Kanat atakları ve geçmiş korner ortalamalarına göre maçta yaklaşık %.1f korner bekleniyor.",
                    projectedTotal,
                ),
            ),
            PredictionPick(
                id = "corner_most",
                category = PickCategory.CORNER,
                robotName = "Korner Robotu",
                marketTitle = "Çok Korner Kullanan",
                pickLabel = mostCornersPick,
                probabilityPct = maxOf(homeShare, awayShare),
                confidenceScore = (maxOf(homeShare, awayShare) * 0.82 + 6 + statsBonus)
                    .roundToInt().coerceIn(20, 93),
                plainReason = "Topa sahip olma ve kanat hücumu baskısı ${if (homeShare >= awayShare) odds.homeTeam else odds.awayTeam} lehine korner üretiyor.",
            ),
        )

        return CornerOutput(
            projectedTotalCorners = projectedTotal,
            overProbPct = overBest,
            overPickLabel = overLabel,
            picks = picks,
        )
    }
}
