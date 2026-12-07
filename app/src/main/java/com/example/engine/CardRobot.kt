package com.example.engine

import com.example.data.local.MatchRadarEntity
import kotlin.math.abs
import kotlin.math.roundToInt

data class CardAnalysis(
    val redCardRiskPct: Int,
    val noRedCardPct: Int,
    val pickLabel: String,
    val intensityIndex: Int,
    val confidenceScore: Int,
    val predictions: List<RankedPrediction>,
)

object CardRobot {

    fun analyze(match: MatchRadarEntity): CardAnalysis {
        val baseFromOdd = if (match.redCardYesOdd != null && match.redCardYesOdd in 1.20..20.0) {
            ((1.0 / match.redCardYesOdd) * 0.90 * 100.0)
        } else {
            21.0
        }

        val scoreDiff = abs(match.homeScore - match.awayScore)
        val tensionScore = when {
            match.isLive && match.minute >= 65 && scoreDiff <= 1 -> 14.0
            match.isLive && scoreDiff == 0 -> 8.0
            else -> 3.0
        }
        val yellowCardBoost = (match.liveYellowCards * 4.5).coerceAtMost(24.0)
        val pressureBoost = (if (match.homePressureAttack) 4.0 else 0.0) +
            (if (match.awayPressureAttack) 4.0 else 0.0)
        val alreadyHasRedBoost = if (match.homeMissingOrRedCard || match.awayMissingOrRedCard) 12.0 else 0.0

        val redRiskPct = (baseFromOdd + tensionScore + yellowCardBoost + pressureBoost + alreadyHasRedBoost)
            .roundToInt()
            .coerceIn(6, 92)
        val noRedPct = 100 - redRiskPct

        val pickLabel = when {
            redRiskPct >= 52 -> "Kırmızı Kart Çıkar (%$redRiskPct)"
            else -> "Kırmızı Kart Çıkmaz (%$noRedPct)"
        }
        val intensity = ((tensionScore + yellowCardBoost + pressureBoost) * 2.1).roundToInt().coerceIn(15, 98)
        val bestPct = maxOf(redRiskPct, noRedPct)
        val confidence = (bestPct * 0.82 + 6 + if (match.redCardYesOdd != null) 5 else 0)
            .roundToInt().coerceIn(22, 92)

        val predictions = listOf(
            RankedPrediction(
                id = "card_red",
                robotName = "Kırmızı Kart Robotu",
                category = RobotCategory.CARD,
                marketTitle = "Kırmızı Kart Riski",
                pickLabel = pickLabel,
                probabilityPct = bestPct,
                confidenceScore = confidence,
                valueNote = "Sertlik endeksi $intensity/100 · Sarı kart: ${match.liveYellowCards}",
            ),
        )

        return CardAnalysis(
            redCardRiskPct = redRiskPct,
            noRedCardPct = noRedPct,
            pickLabel = pickLabel,
            intensityIndex = intensity,
            confidenceScore = confidence,
            predictions = predictions,
        )
    }
}
