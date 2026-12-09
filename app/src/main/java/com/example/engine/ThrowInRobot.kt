package com.example.engine

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object ThrowInRobot {

    fun generatePicks(
        odds: OddsSnapshot,
        stats: LiveStatsSnapshot,
        projectedGoals: Double,
        adjustment: SquadWeatherAdjustment,
        squadWeather: SquadAndWeatherContext,
    ): ThrowInOutput {
        val line = odds.throwInLine.coerceIn(32.5, 48.5)
        var projected = 38.8
        if (odds.throwInOverOdd != null && odds.throwInOverOdd in 1.15..4.50) {
            val p = (1.0 / odds.throwInOverOdd) * 0.93
            projected = line + (p - 0.5) * 6.0
        }
        if (stats.hasStatsData) {
            val possDiff = abs((stats.homePossessionPct ?: 50) - (stats.awayPossessionPct ?: 50))
            if (possDiff <= 12) projected += 1.4
            if ((stats.homeFouls ?: 0) + (stats.awayFouls ?: 0) >= 16) projected += 1.2
            if ((stats.homeDangerousAttacks ?: 0) + (stats.awayDangerousAttacks ?: 0) >= 60) projected += 1.4
        }
        val scoreDiff = abs(stats.homeGoals - stats.awayGoals)
        if (scoreDiff == 1 && stats.isLive && stats.minute >= 50) projected += 2.2
        if (scoreDiff == 0 && stats.isLive && stats.minute >= 65) projected += 1.5
        if (squadWeather.homePressure) projected += 1.6
        if (squadWeather.awayPressure) projected += 1.6
        if (projectedGoals >= 2.8) projected += 1.2
        projected *= adjustment.throwInMult

        val overPct = (50.0 + (projected - line) * 8.5).roundToInt().coerceIn(15, 91)
        val bestPct = maxOf(overPct, 100 - overPct)
        val isOver = overPct >= 52
        val label = String.format(Locale.US, "%.1f Taç %s", line, if (isOver) "ÜST" else "ALT")
        val weatherDesc = if (adjustment.weather != WeatherType.NORMAL) {
            " ${adjustment.weather.label} koşulları topun sık sık kenara çıkmasına neden oluyor."
        } else {
            ""
        }

        val pick = PredictionPick(
            id = "throwin_total",
            category = PickCategory.THROW_IN,
            robotName = "Taç Robotu",
            marketTitle = "Toplam Taç Atışı",
            pickLabel = label,
            probabilityPct = bestPct,
            confidenceScore = (bestPct * 0.80 + 7 +
                (if (odds.throwInOverOdd != null) 6 else 0) +
                (if (stats.hasStatsData) 3 else 0) +
                (if (adjustment.weather != WeatherType.NORMAL) 3 else 0))
                .roundToInt().coerceIn(20, 91),
            plainReason = String.format(
                Locale.US,
                "Orta saha mücadelesi ve kenar baskısı yaklaşık %.1f taç atışı bekliyor.%s",
                projected,
                weatherDesc,
            ),
        )
        return ThrowInOutput(projectedThrowIns = projected, picks = listOf(pick))
    }
}
