package com.example.engine

import kotlin.math.abs
import kotlin.math.roundToInt

object CardRobot {

    fun generatePicks(
        odds: OddsSnapshot,
        stats: LiveStatsSnapshot,
        adjustment: SquadWeatherAdjustment,
        squadWeather: SquadAndWeatherContext,
    ): CardOutput {
        val baseFromOdd = if (odds.redCardYesOdd != null && odds.redCardYesOdd in 1.20..20.0) {
            (1.0 / odds.redCardYesOdd) * 0.90 * 100.0
        } else {
            20.0
        }
        val scoreDiff = abs(stats.homeGoals - stats.awayGoals)
        val tension = when {
            stats.isLive && stats.minute >= 65 && scoreDiff <= 1 -> 14.0
            stats.isLive && scoreDiff == 0 -> 8.0
            else -> 3.0
        }
        val totalYellows = stats.homeYellowCards + stats.awayYellowCards
        val totalReds = stats.homeRedCards + stats.awayRedCards
        val totalFouls = (stats.homeFouls ?: 0) + (stats.awayFouls ?: 0)

        val yellowBoost = (totalYellows * 4.6).coerceAtMost(25.0)
        val foulBoost = ((totalFouls + adjustment.foulBoostCount) * 0.65).coerceAtMost(20.0)
        val pressureBoost = (if (squadWeather.homePressure) 4.0 else 0.0) + (if (squadWeather.awayPressure) 4.0 else 0.0)
        val redAlreadyBoost = if (squadWeather.homeRedCard || squadWeather.awayRedCard || totalReds > 0) 14.0 else 0.0

        val redRiskPct = (baseFromOdd + tension + yellowBoost + foulBoost + pressureBoost + redAlreadyBoost + adjustment.cardRiskAddPct)
            .roundToInt().coerceIn(6, 94)
        val noRedPct = 100 - redRiskPct
        val bestPct = maxOf(redRiskPct, noRedPct)
        val label = if (redRiskPct >= 52) "Kırmızı Kart Çıkar (%$redRiskPct)" else "Kırmızı Kart Çıkmaz (%$noRedPct)"

        val reason = if (redRiskPct >= 52) {
            "Maçtaki $totalFouls faul, $totalYellows sarı kart ve yakın skor gerginliği kırmızı kart riskini ciddi ölçüde yükseltiyor."
        } else {
            "Mevcut faul ve kart temposu maçın kırmızı kartsız tamamlanma ihtimalini %$noRedPct ile öne çıkarıyor."
        }

        val pick = PredictionPick(
            id = "card_red",
            category = PickCategory.CARD,
            robotName = "Kart Robotu",
            marketTitle = "Kırmızı Kart Riski",
            pickLabel = label,
            probabilityPct = bestPct,
            confidenceScore = (bestPct * 0.82 + 6 +
                (if (odds.redCardYesOdd != null) 5 else 0) +
                (if (totalFouls > 0 || totalYellows > 0) 4 else 0))
                .roundToInt().coerceIn(22, 93),
            plainReason = reason,
        )
        return CardOutput(redCardRiskPct = redRiskPct, picks = listOf(pick))
    }
}
