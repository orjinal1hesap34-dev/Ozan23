package com.example.engine

import com.example.data.local.MatchRadarEntity
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class ThrowInAnalysis(
    val throwInLine: Double,
    val projectedThrowIns: Double,
    val pickLabel: String,
    val probabilityPct: Int,
    val confidenceScore: Int,
    val predictions: List<RankedPrediction>,
)

object ThrowInRobot {

    fun analyze(match: MatchRadarEntity, goalAnalysis: GoalAnalysis): ThrowInAnalysis {
        val line = match.throwInLine.coerceIn(32.5, 48.5)
        var projected = 38.8

        if (match.throwInOverOdd != null && match.throwInOverOdd in 1.15..4.50) {
            val oddProb = (1.0 / match.throwInOverOdd) * 0.93
            projected = line + ((oddProb - 0.5) * 6.0)
        }

        // Contested possession (~50-50), fouls & high dangerous attack counts raise sideline clearances
        if (match.hasStatsData) {
            val possDiff = abs((match.homePossessionPct ?: 50) - (match.awayPossessionPct ?: 50))
            if (possDiff <= 12) projected += 1.4
            val totalFouls = (match.homeFouls ?: 0) + (match.awayFouls ?: 0)
            if (totalFouls >= 16) projected += 1.2
            val totalDa = (match.homeDangerousAttacks ?: 0) + (match.awayDangerousAttacks ?: 0)
            if (totalDa >= 60) projected += 1.4
        }

        val scoreDiff = abs(match.homeScore - match.awayScore)
        if (scoreDiff == 1 && match.isLive && match.minute >= 50) projected += 2.2
        if (scoreDiff == 0 && match.isLive && match.minute >= 65) projected += 1.5
        if (match.homePressureAttack) projected += 1.6
        if (match.awayPressureAttack) projected += 1.6
        if (goalAnalysis.projectedTotalGoals >= 2.8) projected += 1.2

        val diff = projected - line
        val overPct = (50.0 + diff * 8.5).roundToInt().coerceIn(15, 91)
        val underPct = 100 - overPct
        val isOver = overPct >= 52
        val pickLabel = if (isOver) {
            String.format(Locale.US, "%.1f Taç ÜST", line)
        } else {
            String.format(Locale.US, "%.1f Taç ALT", line)
        }
        val bestPct = maxOf(overPct, underPct)
        val confidence = (bestPct * 0.80 + 7 +
            (if (match.throwInOverOdd != null) 6 else 0) +
            (if (match.hasStatsData) 3 else 0))
            .roundToInt().coerceIn(20, 90)

        val predictions = listOf(
            RankedPrediction(
                id = "throwin_total",
                robotName = "Taç Robotu",
                category = RobotCategory.THROW_IN,
                marketTitle = "Toplam Taç Atışı",
                pickLabel = pickLabel,
                probabilityPct = bestPct,
                confidenceScore = confidence,
                valueNote = String.format(Locale.US, "Tempo & kanat baskısı beklentisi %.1f taç", projected),
            ),
        )

        return ThrowInAnalysis(
            throwInLine = line,
            projectedThrowIns = projected,
            pickLabel = pickLabel,
            probabilityPct = bestPct,
            confidenceScore = confidence,
            predictions = predictions,
        )
    }
}
