package com.example.engine

import com.example.data.local.MatchRadarEntity
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class MatchResultAnalysis(
    val rawImpliedHomePct: Int,
    val rawImpliedDrawPct: Int,
    val rawImpliedAwayPct: Int,
    val trueHomePct: Int,
    val trueDrawPct: Int,
    val trueAwayPct: Int,
    val statsHomePct: Int?,
    val statsDrawPct: Int?,
    val statsAwayPct: Int?,
    val overroundMarginPct: Double,
    val drawValueScore: Int,
    val primaryPick: String,
    val confidenceScore: Int,
    val predictions: List<RankedPrediction>,
)

object MatchResultRobot {

    fun analyze(match: MatchRadarEntity, mode: AnalysisMode): MatchResultAnalysis {
        val oddH = match.currentHomeOdd
        val oddD = match.currentDrawOdd
        val oddA = match.currentAwayOdd
        val has1X2Odds = match.hasOddsData && oddH != null && oddD != null && oddA != null

        var oddsTrueH = 0.34
        var oddsTrueD = 0.32
        var oddsTrueA = 0.34
        var marginPct = 0.0

        if (has1X2Odds && oddH != null && oddD != null && oddA != null) {
            val rawH = 1.0 / oddH.coerceAtLeast(1.01)
            val rawD = 1.0 / oddD.coerceAtLeast(1.01)
            val rawA = 1.0 / oddA.coerceAtLeast(1.01)
            val sum = (rawH + rawD + rawA).coerceAtLeast(0.01)
            marginPct = ((sum - 1.0) * 100.0).coerceAtLeast(0.0)
            oddsTrueH = rawH / sum
            oddsTrueD = rawD / sum
            oddsTrueA = rawA / sum
        }

        val statsProbs = if (match.hasStatsData) computeStatsProbs(match) else null

        var pH: Double
        var pD: Double
        var pA: Double

        when (mode) {
            AnalysisMode.ODDS_ONLY -> {
                pH = oddsTrueH
                pD = oddsTrueD
                pA = oddsTrueA
            }
            AnalysisMode.STATS_ONLY -> {
                val sp = statsProbs ?: Triple(0.36, 0.28, 0.36)
                pH = sp.first
                pD = sp.second
                pA = sp.third
            }
            AnalysisMode.FUSION_COMBINED -> {
                val sp = statsProbs
                if (sp != null && has1X2Odds) {
                    val statsWeight = if (match.isLive && match.minute >= 25) 0.58 else 0.44
                    val oddsWeight = 1.0 - statsWeight
                    pH = oddsTrueH * oddsWeight + sp.first * statsWeight
                    pD = oddsTrueD * oddsWeight + sp.second * statsWeight
                    pA = oddsTrueA * oddsWeight + sp.third * statsWeight
                } else {
                    pH = oddsTrueH
                    pD = oddsTrueD
                    pA = oddsTrueA
                }
            }
        }

        // Apply tactical flags (red cards, injuries, live attacking pressure)
        if (match.homeMissingOrRedCard) {
            pH *= 0.70
            pA *= 1.24
            pD *= 1.08
        }
        if (match.awayMissingOrRedCard) {
            pA *= 0.70
            pH *= 1.24
            pD *= 1.08
        }
        if (match.homeInjuryImpact) {
            pH *= 0.88
            pA *= 1.08
            pD *= 1.05
        }
        if (match.awayInjuryImpact) {
            pA *= 0.88
            pH *= 1.08
            pD *= 1.05
        }
        if (match.homePressureAttack) {
            pH *= 1.12
            pA *= 0.92
        }
        if (match.awayPressureAttack) {
            pA *= 1.12
            pH *= 0.92
        }

        // Apply auto-scan momentum & recent odds-drop velocity
        if (match.oddsDropVelocityPct >= 3.5) {
            when (match.oddsTrendTeam) {
                1 -> pH *= 1.07
                2 -> pA *= 1.07
                3 -> pD *= 1.07
            }
        }
        if (match.homeShotAttackMomentum >= 5.0 || match.awayShotAttackMomentum >= 5.0) {
            val momDiff = (match.homeShotAttackMomentum - match.awayShotAttackMomentum).coerceIn(-20.0, 20.0)
            if (momDiff >= 3.0) {
                pH *= 1.0 + (momDiff * 0.005).coerceAtMost(0.10)
            } else if (momDiff <= -3.0) {
                pA *= 1.0 + ((-momDiff) * 0.005).coerceAtMost(0.10)
            }
        }

        val norm = (pH + pD + pA).coerceAtLeast(0.01)
        pH /= norm
        pD /= norm
        pA /= norm

        val trueHomePct = (pH * 100.0).roundToInt().coerceIn(1, 98)
        val trueDrawPct = (pD * 100.0).roundToInt().coerceIn(1, 98)
        val trueAwayPct = (100 - trueHomePct - trueDrawPct).coerceIn(1, 98)

        val rawImpliedHome = if (has1X2Odds) (oddsTrueH * 100.0).roundToInt() else trueHomePct
        val rawImpliedDraw = if (has1X2Odds) (oddsTrueD * 100.0).roundToInt() else trueDrawPct
        val rawImpliedAway = if (has1X2Odds) (100 - rawImpliedHome - rawImpliedDraw).coerceIn(1, 98) else trueAwayPct

        val scoreDiff = abs(match.homeScore - match.awayScore)
        val drawValueBase = (trueDrawPct * 1.45) +
            (if (scoreDiff == 0 && match.isLive && match.minute >= 55) 18.0 else 0.0) +
            (if (match.drawDropPercent >= 8.0) 16.0 else if (match.drawDropPercent >= 4.0) 8.0 else 0.0) -
            (if (match.homePressureAttack || match.awayPressureAttack) 8.0 else 0.0)
        val drawValueScore = drawValueBase.roundToInt().coerceIn(10, 95)

        val (bestSide, bestPct, bestDrop) = listOf(
            Triple("MS 1 (${match.homeTeam})", trueHomePct, match.homeDropPercent),
            Triple("MS X (Beraberlik)", trueDrawPct, match.drawDropPercent),
            Triple("MS 2 (${match.awayTeam})", trueAwayPct, match.awayDropPercent),
        ).maxBy { it.second }

        val dropBonus = if (bestDrop >= 8.0) 11 else if (bestDrop >= 4.0) 5 else 0
        val liveBonus = if (match.isLive && match.minute >= 60 && scoreDiff >= 1) 5 else 0
        val fusionBonus = if (mode == AnalysisMode.FUSION_COMBINED) 4 else 0
        val bestConfidence = (bestPct * 0.82 + 16 + dropBonus + liveBonus + fusionBonus)
            .roundToInt().coerceIn(22, 95)

        val noteSourceTag = when (mode) {
            AnalysisMode.ODDS_ONLY -> String.format(Locale.US, "Marjsız %%%d (Marj %%%.1f)", trueHomePct, marginPct)
            AnalysisMode.STATS_ONLY -> "İstatistik Baskı Gücü %$trueHomePct"
            AnalysisMode.FUSION_COMBINED -> "Oran + İstatistik Füzyonu %$trueHomePct"
        }

        val rankedList = listOf(
            RankedPrediction(
                id = "ms_1",
                robotName = "Maç Sonucu Robotu",
                category = RobotCategory.MATCH_RESULT,
                marketTitle = "Maç Sonucu 1",
                pickLabel = "MS 1 · ${match.homeTeam}",
                probabilityPct = trueHomePct,
                confidenceScore = computeSideConfidence(trueHomePct, match.homeDropPercent, match.homePressureAttack, fusionBonus),
                valueNote = noteSourceTag,
            ),
            RankedPrediction(
                id = "ms_x",
                robotName = "Maç Sonucu Robotu",
                category = RobotCategory.MATCH_RESULT,
                marketTitle = "Beraberlik (MS X)",
                pickLabel = "MS X · Değer Skoru %$drawValueScore",
                probabilityPct = trueDrawPct,
                confidenceScore = maxOf(
                    computeSideConfidence(trueDrawPct, match.drawDropPercent, false, fusionBonus),
                    (drawValueScore * 0.78).roundToInt(),
                ).coerceIn(18, 92),
                valueNote = "Beraberlik değer skoru $drawValueScore/100",
            ),
            RankedPrediction(
                id = "ms_2",
                robotName = "Maç Sonucu Robotu",
                category = RobotCategory.MATCH_RESULT,
                marketTitle = "Maç Sonucu 2",
                pickLabel = "MS 2 · ${match.awayTeam}",
                probabilityPct = trueAwayPct,
                confidenceScore = computeSideConfidence(trueAwayPct, match.awayDropPercent, match.awayPressureAttack, fusionBonus),
                valueNote = when (mode) {
                    AnalysisMode.ODDS_ONLY -> String.format(Locale.US, "Marjsız %%%d (Marj %%%.1f)", trueAwayPct, marginPct)
                    AnalysisMode.STATS_ONLY -> "İstatistik Baskı Gücü %$trueAwayPct"
                    AnalysisMode.FUSION_COMBINED -> "Oran + İstatistik Füzyonu %$trueAwayPct"
                },
            ),
        )

        return MatchResultAnalysis(
            rawImpliedHomePct = rawImpliedHome,
            rawImpliedDrawPct = rawImpliedDraw,
            rawImpliedAwayPct = rawImpliedAway,
            trueHomePct = trueHomePct,
            trueDrawPct = trueDrawPct,
            trueAwayPct = trueAwayPct,
            statsHomePct = statsProbs?.let { (it.first * 100.0).roundToInt() },
            statsDrawPct = statsProbs?.let { (it.second * 100.0).roundToInt() },
            statsAwayPct = statsProbs?.let { (it.third * 100.0).roundToInt() },
            overroundMarginPct = marginPct,
            drawValueScore = drawValueScore,
            primaryPick = bestSide,
            confidenceScore = bestConfidence,
            predictions = rankedList,
        )
    }

    private fun computeStatsProbs(match: MatchRadarEntity): Triple<Double, Double, Double> {
        var homePower = 10.0
        var awayPower = 10.0

        val possH = match.homePossessionPct
        val possA = match.awayPossessionPct
        if (possH != null && possA != null) {
            homePower += (possH - 50) * 0.25
            awayPower += (possA - 50) * 0.25
        }

        val sotH = match.homeShotsOnTarget ?: 0
        val sotA = match.awayShotsOnTarget ?: 0
        homePower += sotH * 2.6
        awayPower += sotA * 2.6

        val shH = match.homeShots ?: 0
        val shA = match.awayShots ?: 0
        homePower += shH * 0.8
        awayPower += shA * 0.8

        val daH = match.homeDangerousAttacks ?: 0
        val daA = match.awayDangerousAttacks ?: 0
        homePower += daH * 0.22
        awayPower += daA * 0.22

        val corH = match.liveHomeCorners ?: 0
        val corA = match.liveAwayCorners ?: 0
        homePower += corH * 1.1
        awayPower += corA * 1.1

        if (match.homeXg != null && match.awayXg != null) {
            homePower += match.homeXg * 7.5
            awayPower += match.awayXg * 7.5
        }

        homePower += parseFormPoints(match.homeFormText) * 0.85
        awayPower += parseFormPoints(match.awayFormText) * 0.85

        // Incorporate live scoreboard lead scaled by elapsed minute
        if (match.isLive) {
            val minuteWeight = (match.minute / 90.0).coerceIn(0.15, 1.0)
            val scoreDiff = match.homeScore - match.awayScore
            if (scoreDiff > 0) homePower += scoreDiff * 11.0 * minuteWeight
            if (scoreDiff < 0) awayPower += abs(scoreDiff) * 11.0 * minuteWeight
        }

        homePower = homePower.coerceAtLeast(2.0)
        awayPower = awayPower.coerceAtLeast(2.0)
        val total = homePower + awayPower
        val shareDiff = abs(homePower - awayPower) / total

        val drawProb = (0.31 - shareDiff * 0.28).coerceIn(0.12, 0.34)
        val remainingProb = 1.0 - drawProb
        val hProb = remainingProb * (homePower / total)
        val aProb = remainingProb * (awayPower / total)
        return Triple(hProb, drawProb, aProb)
    }

    private fun parseFormPoints(formText: String?): Double {
        if (formText.isNullOrBlank()) return 0.0
        var pts = 0.0
        for (ch in formText.uppercase()) {
            pts += when (ch) {
                'G', 'W' -> 3.0
                'B', 'D' -> 1.0
                else -> 0.0
            }
        }
        return pts
    }

    private fun computeSideConfidence(
        truePct: Int,
        dropPct: Double,
        pressure: Boolean,
        fusionBonus: Int,
    ): Int {
        val dropBoost = if (dropPct >= 8.0) 11 else if (dropPct >= 4.0) 5 else 0
        val pressureBoost = if (pressure) 5 else 0
        return (truePct * 0.84 + 13 + dropBoost + pressureBoost + fusionBonus).roundToInt().coerceIn(15, 95)
    }
}
