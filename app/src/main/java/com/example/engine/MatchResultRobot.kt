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
    val overroundMarginPct: Double,
    val drawValueScore: Int,
    val primaryPick: String,
    val confidenceScore: Int,
    val predictions: List<RankedPrediction>,
)

object MatchResultRobot {

    fun analyze(match: MatchRadarEntity): MatchResultAnalysis {
        val rawH = 1.0 / match.currentHomeOdd.coerceAtLeast(1.01)
        val rawD = 1.0 / match.currentDrawOdd.coerceAtLeast(1.01)
        val rawA = 1.0 / match.currentAwayOdd.coerceAtLeast(1.01)
        val sum = (rawH + rawD + rawA).coerceAtLeast(0.01)
        val marginPct = ((sum - 1.0) * 100.0).coerceAtLeast(0.0)

        var pH = rawH / sum
        var pD = rawD / sum
        var pA = rawA / sum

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

        val norm = (pH + pD + pA).coerceAtLeast(0.01)
        pH /= norm
        pD /= norm
        pA /= norm

        val trueHomePct = (pH * 100.0).roundToInt().coerceIn(1, 98)
        val trueDrawPct = (pD * 100.0).roundToInt().coerceIn(1, 98)
        val trueAwayPct = (100 - trueHomePct - trueDrawPct).coerceIn(1, 98)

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
        val bestConfidence = (bestPct * 0.82 + 18 + dropBonus + liveBonus).roundToInt().coerceIn(22, 95)

        val rankedList = buildList {
            add(
                RankedPrediction(
                    id = "ms_1",
                    robotName = "Maç Sonucu Robotu",
                    category = RobotCategory.MATCH_RESULT,
                    marketTitle = "Maç Sonucu 1",
                    pickLabel = "MS 1 · ${match.homeTeam}",
                    probabilityPct = trueHomePct,
                    confidenceScore = computeSideConfidence(trueHomePct, match.homeDropPercent, match.homePressureAttack),
                    valueNote = String.format(Locale.US, "Marjsız %%%d (Marj %%%.1f)", trueHomePct, marginPct),
                ),
            )
            add(
                RankedPrediction(
                    id = "ms_x",
                    robotName = "Maç Sonucu Robotu",
                    category = RobotCategory.MATCH_RESULT,
                    marketTitle = "Beraberlik (MS X)",
                    pickLabel = "MS X · Değer Skoru %$drawValueScore",
                    probabilityPct = trueDrawPct,
                    confidenceScore = maxOf(
                        computeSideConfidence(trueDrawPct, match.drawDropPercent, false),
                        (drawValueScore * 0.78).roundToInt(),
                    ).coerceIn(18, 92),
                    valueNote = "Beraberlik değer skoru $drawValueScore/100",
                ),
            )
            add(
                RankedPrediction(
                    id = "ms_2",
                    robotName = "Maç Sonucu Robotu",
                    category = RobotCategory.MATCH_RESULT,
                    marketTitle = "Maç Sonucu 2",
                    pickLabel = "MS 2 · ${match.awayTeam}",
                    probabilityPct = trueAwayPct,
                    confidenceScore = computeSideConfidence(trueAwayPct, match.awayDropPercent, match.awayPressureAttack),
                    valueNote = String.format(Locale.US, "Marjsız %%%d (Marj %%%.1f)", trueAwayPct, marginPct),
                ),
            )
        }

        return MatchResultAnalysis(
            rawImpliedHomePct = ((rawH / sum) * 100.0).roundToInt(),
            rawImpliedDrawPct = ((rawD / sum) * 100.0).roundToInt(),
            rawImpliedAwayPct = ((rawA / sum) * 100.0).roundToInt(),
            trueHomePct = trueHomePct,
            trueDrawPct = trueDrawPct,
            trueAwayPct = trueAwayPct,
            overroundMarginPct = marginPct,
            drawValueScore = drawValueScore,
            primaryPick = bestSide,
            confidenceScore = bestConfidence,
            predictions = rankedList,
        )
    }

    private fun computeSideConfidence(truePct: Int, dropPct: Double, pressure: Boolean): Int {
        val dropBoost = if (dropPct >= 8.0) 11 else if (dropPct >= 4.0) 5 else 0
        val pressureBoost = if (pressure) 5 else 0
        return (truePct * 0.85 + 14 + dropBoost + pressureBoost).roundToInt().coerceIn(15, 95)
    }
}
