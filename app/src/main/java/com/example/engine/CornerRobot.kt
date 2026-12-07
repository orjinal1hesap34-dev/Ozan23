package com.example.engine

import com.example.data.local.MatchRadarEntity
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class CornerAnalysis(
    val cornerLine: Double,
    val projectedTotalCorners: Double,
    val overPickLabel: String,
    val overProbPct: Int,
    val mostCornersPick: String,
    val homeCornerSharePct: Int,
    val awayCornerSharePct: Int,
    val predictions: List<RankedPrediction>,
)

object CornerRobot {

    fun analyze(
        match: MatchRadarEntity,
        resultAnalysis: MatchResultAnalysis,
        goalAnalysis: GoalAnalysis,
        mode: AnalysisMode,
    ): CornerAnalysis {
        val line = match.cornerLine.coerceIn(5.5, 14.5)
        val remainingRatio = if (match.isLive && match.minute > 0) {
            ((90 - match.minute).coerceIn(4, 90)) / 90.0
        } else {
            1.0
        }
        val elapsedRatio = if (match.isLive && match.minute > 0) {
            (match.minute.coerceIn(5, 90)) / 90.0
        } else {
            1.0
        }

        val currentTotalCorners = (match.liveHomeCorners ?: 0) + (match.liveAwayCorners ?: 0)
        val expectedGoalIntensity = (goalAnalysis.lambdaHomeRemaining + goalAnalysis.lambdaAwayRemaining)
            .coerceIn(0.4, 3.8)

        var baseFullMatchCorners = 9.2 + (expectedGoalIntensity * 0.45)
        if (match.cornerOverOdd != null && match.cornerOverOdd in 1.15..4.50) {
            val oddImplied = (1.0 / match.cornerOverOdd) * 0.94
            baseFullMatchCorners = line + ((oddImplied - 0.5) * 3.8)
        }

        // Stats corner & wing attack pace adjustment
        if (match.hasStatsData) {
            val totalDa = (match.homeDangerousAttacks ?: 0) + (match.awayDangerousAttacks ?: 0)
            val totalShots = (match.homeShots ?: 0) + (match.awayShots ?: 0)
            if (match.isLive && match.minute >= 10) {
                val cornerPace = currentTotalCorners / elapsedRatio
                val attackPace = (totalDa / elapsedRatio) * 0.045 + (totalShots / elapsedRatio) * 0.14
                val statsFullEstimate = (cornerPace * 0.65 + (6.8 + attackPace) * 0.35).coerceIn(5.5, 16.5)
                baseFullMatchCorners = if (mode == AnalysisMode.STATS_ONLY) {
                    statsFullEstimate
                } else {
                    baseFullMatchCorners * 0.45 + statsFullEstimate * 0.55
                }
            } else if (totalDa > 0 || totalShots > 0) {
                val attackAdd = ((totalDa * 0.03) + (totalShots * 0.09)).coerceIn(0.0, 2.5)
                baseFullMatchCorners = (baseFullMatchCorners + attackAdd - 0.8).coerceIn(6.5, 15.0)
            }
        }

        if (match.homePressureAttack) baseFullMatchCorners += 1.4
        if (match.awayPressureAttack) baseFullMatchCorners += 1.4
        if (match.homeShotAttackMomentum + match.awayShotAttackMomentum >= 8.0) {
            baseFullMatchCorners += 0.9
        }
        if (match.isLive && abs(match.homeScore - match.awayScore) == 1 && match.minute >= 60) {
            baseFullMatchCorners += 1.1
        }

        val projectedRemaining = (baseFullMatchCorners * remainingRatio).coerceAtLeast(0.4)
        val projectedTotal = if (match.liveHomeCorners != null && match.liveAwayCorners != null) {
            currentTotalCorners + projectedRemaining
        } else {
            baseFullMatchCorners
        }

        val edge = projectedTotal - line
        val overProb = (50.0 + edge * 14.0).roundToInt().coerceIn(8, 94)
        val underProb = 100 - overProb
        val isOver = overProb >= 52
        val overPickLabel = if (isOver) {
            String.format(Locale.US, "%.1f Korner ÜST", line)
        } else {
            String.format(Locale.US, "%.1f Korner ALT", line)
        }

        // Team corner dominance combining result share + live corners + dangerous attacks + shots + momentum
        var homePower = resultAnalysis.trueHomePct.toDouble()
        var awayPower = resultAnalysis.trueAwayPct.toDouble()
        if (match.hasStatsData) {
            homePower += (match.liveHomeCorners ?: 0) * 6.5
            awayPower += (match.liveAwayCorners ?: 0) * 6.5
            homePower += (match.homeDangerousAttacks ?: 0) * 0.45
            awayPower += (match.awayDangerousAttacks ?: 0) * 0.45
            homePower += (match.homeShots ?: 0) * 1.4
            awayPower += (match.awayShots ?: 0) * 1.4
            homePower += match.homeShotAttackMomentum * 0.9
            awayPower += match.awayShotAttackMomentum * 0.9
        }
        if (match.homePressureAttack) homePower += 22.0
        if (match.awayPressureAttack) awayPower += 22.0
        if (match.homeScore < match.awayScore && match.isLive) homePower += 14.0
        if (match.awayScore < match.homeScore && match.isLive) awayPower += 14.0
        if (match.homeMissingOrRedCard) homePower *= 0.72
        if (match.awayMissingOrRedCard) awayPower *= 0.72

        val totalPower = (homePower + awayPower).coerceAtLeast(1.0)
        val homeShare = ((homePower / totalPower) * 100.0).roundToInt().coerceIn(10, 90)
        val awayShare = 100 - homeShare

        val mostCornersPick = when {
            homeShare - awayShare >= 10 -> "${match.homeTeam} Daha Çok Korner"
            awayShare - homeShare >= 10 -> "${match.awayTeam} Daha Çok Korner"
            else -> "Korner Dağılımı Dengeli"
        }

        val statsBonus = if (match.hasStatsData) 4 else 0
        val ouConfidence = (maxOf(overProb, underProb) * 0.85 + 5 + statsBonus + if (match.cornerOverOdd != null) 5 else 0)
            .roundToInt().coerceIn(22, 94)
        val teamConfidence = (maxOf(homeShare, awayShare) * 0.82 + 6 + statsBonus).roundToInt().coerceIn(20, 93)

        val predictions = listOf(
            RankedPrediction(
                id = "corner_total",
                robotName = "Korner Robotu",
                category = RobotCategory.CORNER,
                marketTitle = "Toplam Korner",
                pickLabel = overPickLabel,
                probabilityPct = maxOf(overProb, underProb),
                confidenceScore = ouConfidence,
                valueNote = String.format(Locale.US, "Beklenti %.1f korner (Çizgi %.1f)", projectedTotal, line),
            ),
            RankedPrediction(
                id = "corner_most",
                robotName = "Korner Robotu",
                category = RobotCategory.CORNER,
                marketTitle = "Çok Korner Kullanan",
                pickLabel = mostCornersPick,
                probabilityPct = maxOf(homeShare, awayShare),
                confidenceScore = teamConfidence,
                valueNote = "Ev %$homeShare · Dep %$awayShare kanat baskısı",
            ),
        )

        return CornerAnalysis(
            cornerLine = line,
            projectedTotalCorners = projectedTotal,
            overPickLabel = overPickLabel,
            overProbPct = maxOf(overProb, underProb),
            mostCornersPick = mostCornersPick,
            homeCornerSharePct = homeShare,
            awayCornerSharePct = awayShare,
            predictions = predictions,
        )
    }
}
