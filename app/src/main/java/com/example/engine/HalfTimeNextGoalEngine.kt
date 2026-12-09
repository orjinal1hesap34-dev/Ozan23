package com.example.engine

import java.util.Locale
import kotlin.math.exp
import kotlin.math.roundToInt

object HalfTimeNextGoalEngine {

    fun generatePicks(
        odds: OddsSnapshot,
        stats: LiveStatsSnapshot,
        fusion: FusionResult,
        squadWeather: SquadAndWeatherContext,
    ): List<PredictionPick> {
        return when (stats.period) {
            MatchPeriod.PRE_MATCH -> emptyList()
            MatchPeriod.FIRST_HALF -> buildFirstHalfPick(odds, stats, fusion, squadWeather)
            MatchPeriod.HALF_TIME, MatchPeriod.SECOND_HALF -> buildSecondHalfPick(odds, stats, fusion, squadWeather)
        }
    }

    private fun buildFirstHalfPick(
        odds: OddsSnapshot,
        stats: LiveStatsSnapshot,
        fusion: FusionResult,
        squadWeather: SquadAndWeatherContext,
    ): List<PredictionPick> {
        val minsLeftInFirstHalf = (45 - stats.minute).coerceIn(2, 44)
        val firstHalfRatio = (minsLeftInFirstHalf / 45.0).coerceIn(0.06, 0.98)
        val totalFullRem = (fusion.lambdaHomeRemaining + fusion.lambdaAwayRemaining).coerceAtLeast(0.20)
        val hShare = fusion.lambdaHomeRemaining / totalFullRem
        val aShare = fusion.lambdaAwayRemaining / totalFullRem

        val scale = firstHalfRatio * 0.92 * if (stats.recentShotsDelta >= 3) 1.14 else 1.0
        var hRate1H = (fusion.lambdaHomeRemaining * scale * (0.85 + hShare * 0.30)).coerceIn(0.04, 1.45)
        var aRate1H = (fusion.lambdaAwayRemaining * scale * (0.85 + aShare * 0.30)).coerceIn(0.04, 1.45)

        // 1st-half shots on target, dangerous attacks, and live corner pressure
        val hSot = stats.homeShotsOnTarget ?: 0
        val aSot = stats.awayShotsOnTarget ?: 0
        val hCorners = stats.homeCorners ?: 0
        val aCorners = stats.awayCorners ?: 0
        val hDa = stats.homeDangerousAttacks ?: 0
        val aDa = stats.awayDangerousAttacks ?: 0

        if (hSot > aSot) hRate1H *= 1.0 + ((hSot - aSot) * 0.05).coerceAtMost(0.20)
        if (aSot > hSot) aRate1H *= 1.0 + ((aSot - hSot) * 0.05).coerceAtMost(0.20)
        if (hCorners >= aCorners + 2) hRate1H *= 1.0 + ((hCorners - aCorners) * 0.035).coerceAtMost(0.16)
        if (aCorners >= hCorners + 2) aRate1H *= 1.0 + ((aCorners - hCorners) * 0.035).coerceAtMost(0.16)
        if (hDa >= aDa + 8) hRate1H *= 1.08
        if (aDa >= hDa + 8) aRate1H *= 1.08

        // 1st-half odds drops & manual tactical pressure
        if (odds.homeDropPct >= 8.0) hRate1H *= 1.15 else if (odds.homeDropPct >= 4.0) hRate1H *= 1.07
        if (odds.awayDropPct >= 8.0) aRate1H *= 1.15 else if (odds.awayDropPct >= 4.0) aRate1H *= 1.07
        if (odds.drawDropPct >= 8.0) {
            hRate1H *= 0.88
            aRate1H *= 0.88
        }
        if (squadWeather.homePressure) hRate1H *= 1.18
        if (squadWeather.awayPressure) aRate1H *= 1.18

        val noMoreProb = exp(-(hRate1H + aRate1H)).coerceIn(0.16, 0.86)
        val someGoalProb = 1.0 - noMoreProb
        val rateSum = (hRate1H + aRate1H).coerceAtLeast(0.05)
        val hNextProb = someGoalProb * (hRate1H / rateSum)
        val aNextProb = someGoalProb * (aRate1H / rateSum)

        val hPct = (hNextProb * 100.0).roundToInt().coerceIn(5, 85)
        val aPct = (aNextProb * 100.0).roundToInt().coerceIn(5, 85)
        val noGoalPct = (100 - hPct - aPct).coerceIn(10, 90)
        val breakdown = "${odds.homeTeam} %$hPct · ${odds.awayTeam} %$aPct · Gol Olmaz %$noGoalPct"

        val hCue = buildFirstHalfTeamCue(odds.homeTeam, hSot, hCorners, odds.homeDropPct, squadWeather.homePressure)
        val aCue = buildFirstHalfTeamCue(odds.awayTeam, aSot, aCorners, odds.awayDropPct, squadWeather.awayPressure)

        val (bestLabel, bestPct, bestReason) = listOf(
            Triple(
                "1. Yarıda Sıradaki Golü ${odds.homeTeam} Atar",
                hPct,
                "İlk yarı bitimine $minsLeftInFirstHalf dakika varken $hCue ($breakdown).",
            ),
            Triple(
                "1. Yarıda Sıradaki Golü ${odds.awayTeam} Atar",
                aPct,
                "İlk yarı bitimine $minsLeftInFirstHalf dakika varken $aCue ($breakdown).",
            ),
            Triple(
                "1. Yarıda Başka Gol Olmaz",
                noGoalPct,
                "İlk yarıda kalan $minsLeftInFirstHalf dakikada oyun dengede ilerliyor ve devrenin mevcut skorla bitmesi ağır basıyor ($breakdown).",
            ),
        ).maxBy { it.second }

        return listOf(
            PredictionPick(
                id = "ht_1st_next_goal",
                category = PickCategory.HALF_TIME_NEXT_GOAL,
                robotName = "Devre & Sıradaki Gol Motoru",
                marketTitle = "1. Yarıda Sıradaki Gol",
                pickLabel = bestLabel,
                probabilityPct = bestPct,
                confidenceScore = (bestPct * 0.88 + 12 +
                    (if (stats.recentShotsDelta >= 3) 4 else 0) +
                    (if (odds.sharpDropAlert) 3 else 0))
                    .roundToInt().coerceIn(22, 92),
                plainReason = bestReason,
            ),
        )
    }

    private fun buildSecondHalfPick(
        odds: OddsSnapshot,
        stats: LiveStatsSnapshot,
        fusion: FusionResult,
        squadWeather: SquadAndWeatherContext,
    ): List<PredictionPick> {
        // 1st half is strictly closed; only 2nd half predictions are produced.
        val effectiveMin = if (stats.period == MatchPeriod.HALF_TIME) 45 else stats.minute.coerceIn(46, 89)
        val isLateFatigue = effectiveMin >= 65
        val trailingHome = stats.homeGoals < stats.awayGoals
        val trailingAway = stats.awayGoals < stats.homeGoals
        val homeRed = squadWeather.homeRedCard || stats.homeRedCards > 0
        val awayRed = squadWeather.awayRedCard || stats.awayRedCards > 0

        var hRate2H = fusion.lambdaHomeRemaining
        var aRate2H = fusion.lambdaAwayRemaining

        if (isLateFatigue) {
            when {
                trailingHome -> {
                    hRate2H *= 1.22
                    aRate2H *= 1.12
                }
                trailingAway -> {
                    aRate2H *= 1.22
                    hRate2H *= 1.12
                }
                else -> {
                    hRate2H *= 1.10
                    aRate2H *= 1.10
                }
            }
        }
        if (homeRed && !awayRed) aRate2H *= 1.18
        if (awayRed && !homeRed) hRate2H *= 1.18
        if (stats.recentShotsDelta >= 4) {
            val hSot = stats.homeShotsOnTarget ?: 0
            val aSot = stats.awayShotsOnTarget ?: 0
            if (hSot >= aSot) hRate2H *= 1.10 else aRate2H *= 1.10
        }
        if (odds.homeDropPct >= 8.0) hRate2H *= 1.10
        if (odds.awayDropPct >= 8.0) aRate2H *= 1.10

        val noMoreProb = exp(-(hRate2H + aRate2H)).coerceIn(0.08, 0.84)
        val someGoalProb = 1.0 - noMoreProb
        val rateSum = (hRate2H + aRate2H).coerceAtLeast(0.05)
        val hNextProb = someGoalProb * (hRate2H / rateSum)
        val aNextProb = someGoalProb * (aRate2H / rateSum)

        val hPct = (hNextProb * 100.0).roundToInt().coerceIn(5, 86)
        val aPct = (aNextProb * 100.0).roundToInt().coerceIn(5, 86)
        val noGoalPct = (100 - hPct - aPct).coerceIn(8, 88)
        val breakdown = "${odds.homeTeam} %$hPct · ${odds.awayTeam} %$aPct · Gol Olmaz %$noGoalPct"

        val cues = mutableListOf<String>()
        if (isLateFatigue) cues += "65. dakika sonrası yorgunluk savunma boşluklarını artırıyor"
        if (trailingHome) cues += "geride olan ${odds.homeTeam} risk alarak yükleniyor"
        if (trailingAway) cues += "geride olan ${odds.awayTeam} risk alarak yükleniyor"
        if (homeRed) cues += "${odds.homeTeam} kırmızı kartla 10 kişi oynuyor"
        if (awayRed) cues += "${odds.awayTeam} kırmızı kartla 10 kişi oynuyor"
        if (stats.recentShotsDelta >= 3) cues += "son bölümde +${stats.recentShotsDelta} şutluk baskı var"
        if (odds.homeDropPct >= 8.0) cues += String.format(Locale.US, "${odds.homeTeam} oranı %%%.1f düştü", odds.homeDropPct)
        if (odds.awayDropPct >= 8.0) cues += String.format(Locale.US, "${odds.awayTeam} oranı %%%.1f düştü", odds.awayDropPct)
        val cueText = if (cues.isNotEmpty()) " ${cues.joinToString(", ")}." else ""

        val (bestLabel, bestPct, bestReason) = listOf(
            Triple(
                "2. Yarıda Sıradaki Golü ${odds.homeTeam} Atar",
                hPct,
                "${odds.homeTeam} ikinci yarıda sıradaki golü atmaya en yakın taraf.$cueText ($breakdown)",
            ),
            Triple(
                "2. Yarıda Sıradaki Golü ${odds.awayTeam} Atar",
                aPct,
                "${odds.awayTeam} ikinci yarıda yakaladığı ataklarla sıradaki golü bulmaya en yakın taraf.$cueText ($breakdown)",
            ),
            Triple(
                "2. Yarıda Başka Gol Olmaz",
                noGoalPct,
                "İkinci yarıda kalan sürede skorun korunması ve yeni gol çıkmaması ihtimali öne çıkıyor ($breakdown).",
            ),
        ).maxBy { it.second }

        return listOf(
            PredictionPick(
                id = "ht_2nd_next_goal",
                category = PickCategory.HALF_TIME_NEXT_GOAL,
                robotName = "Devre & Sıradaki Gol Motoru",
                marketTitle = "2. Yarıda Sıradaki Gol",
                pickLabel = bestLabel,
                probabilityPct = bestPct,
                confidenceScore = (bestPct * 0.89 + 11 +
                    (if (isLateFatigue) 4 else 0) +
                    (if (homeRed || awayRed) 2 else 0))
                    .roundToInt().coerceIn(22, 93),
                plainReason = bestReason,
            ),
        )
    }

    private fun buildFirstHalfTeamCue(
        teamName: String,
        sot: Int,
        corners: Int,
        dropPct: Double,
        pressure: Boolean,
    ): String {
        val cues = mutableListOf<String>()
        if (sot > 0) cues += "$sot isabetli şut üretti"
        if (corners >= 2) cues += "$corners kornerle baskıyı artırdı"
        if (dropPct >= 4.0) cues += String.format(Locale.US, "oranı %%%.1f geriledi", dropPct)
        if (pressure) cues += "rakip sahada yoğun baskı kuruyor"
        return if (cues.isNotEmpty()) {
            "$teamName ${cues.joinToString(", ")}; sıradaki gol ihtimali güçlü"
        } else {
            "$teamName hücum ritmi ve yarı sonu temposuyla gol bulmaya en yakın taraf"
        }
    }
}
