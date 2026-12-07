package com.example.engine

import com.example.data.local.MatchRadarEntity
import java.util.Locale
import kotlin.math.roundToInt

object FusionAnalyzer {

    fun analyze(match: MatchRadarEntity): FusionAnalysisResult {
        val mode = when {
            match.hasOddsData && match.hasStatsData -> AnalysisMode.FUSION_COMBINED
            match.hasStatsData -> AnalysisMode.STATS_ONLY
            else -> AnalysisMode.ODDS_ONLY
        }

        val matchResult = MatchResultRobot.analyze(match, mode)
        val goals = GoalRobot.analyze(match, matchResult, mode)
        val corners = CornerRobot.analyze(match, matchResult, goals, mode)
        val throwIns = ThrowInRobot.analyze(match, goals)
        val cards = CardRobot.analyze(match)

        val rawPredictions = matchResult.predictions +
            goals.predictions +
            corners.predictions +
            throwIns.predictions +
            cards.predictions

        val valueAlerts = if (mode == AnalysisMode.FUSION_COMBINED) {
            detectContradictionsAndValue(match, matchResult, goals, corners)
        } else {
            emptyList()
        }

        val boostMap = valueAlerts.associate { it.predictionId to it.edgePercent }
        val adjustedPredictions = rawPredictions.map { pred ->
            val edge = boostMap[pred.id]
            if (edge != null && edge > 0) {
                val boost = (edge / 2).coerceIn(5, 14)
                pred.copy(
                    confidenceScore = (pred.confidenceScore + boost).coerceIn(20, 98),
                    valueNote = "${pred.valueNote} · +%$edge Değer Çelişkisi",
                )
            } else {
                pred
            }
        }.sortedWith(
            compareByDescending<RankedPrediction> { it.confidenceScore }
                .thenByDescending { it.probabilityPct },
        )

        val topPick = adjustedPredictions.first()
        val summary = buildSummary(match, mode, topPick, goals, valueAlerts)

        return FusionAnalysisResult(
            mode = mode,
            matchResult = matchResult,
            goals = goals,
            corners = corners,
            throwIns = throwIns,
            cards = cards,
            topFeaturedPick = topPick,
            valueAlerts = valueAlerts,
            allRankedPredictions = adjustedPredictions,
            tacticalSummary = summary,
        )
    }

    private fun detectContradictionsAndValue(
        match: MatchRadarEntity,
        matchResult: MatchResultAnalysis,
        goals: GoalAnalysis,
        corners: CornerAnalysis,
    ): List<FusionValueAlert> {
        val alerts = mutableListOf<FusionValueAlert>()

        // 1. Check 1X2 Stats dominance vs implied odd probability (1 / odd)
        val statsH = matchResult.statsHomePct
        val statsA = matchResult.statsAwayPct
        val oddH = match.currentHomeOdd
        val oddA = match.currentAwayOdd

        if (statsH != null && oddH != null && oddH >= 1.50) {
            val oddImpliedHomePct = ((1.0 / oddH) * 100.0).roundToInt()
            val edge = statsH - oddImpliedHomePct
            if (edge >= 12) {
                alerts += FusionValueAlert(
                    predictionId = "ms_1",
                    title = "${match.homeTeam} Baskın · Oran Yüksek (${String.format(Locale.US, "%.2f", oddH)})",
                    detail = "İstatistik gücü %$statsH iken oranın zımni olasılığı %$oddImpliedHomePct (+%$edge değer farkı).",
                    edgePercent = edge,
                )
            }
        }

        if (statsA != null && oddA != null && oddA >= 1.50) {
            val oddImpliedAwayPct = ((1.0 / oddA) * 100.0).roundToInt()
            val edge = statsA - oddImpliedAwayPct
            if (edge >= 12) {
                alerts += FusionValueAlert(
                    predictionId = "ms_2",
                    title = "${match.awayTeam} Baskın · Oran Yüksek (${String.format(Locale.US, "%.2f", oddA)})",
                    detail = "İstatistik gücü %$statsA iken oranın zımni olasılığı %$oddImpliedAwayPct (+%$edge değer farkı).",
                    edgePercent = edge,
                )
            }
        }

        // 2. Check Goals Tempo (xG / Shots on Target) vs 2.5 Over/Under odds
        val statsOver25 = goals.statsOver25Pct
        val overOdd = match.currentOver25Odd
        val underOdd = match.currentUnder25Odd
        if (statsOver25 != null && overOdd != null && overOdd >= 1.40) {
            val oddOverImplied = ((1.0 / overOdd) * 100.0).roundToInt()
            val edge = statsOver25 - oddOverImplied
            if (edge >= 12) {
                alerts += FusionValueAlert(
                    predictionId = "goal_ou25",
                    title = "Gol Temposu Yüksek · 2.5 Üst Değerli (${String.format(Locale.US, "%.2f", overOdd)})",
                    detail = "Şut/xG verisi %$statsOver25 Üst üretiyor; oran zımni olasılığı %$oddOverImplied (+%$edge fırsat).",
                    edgePercent = edge,
                )
            }
        } else if (statsOver25 != null && underOdd != null && underOdd >= 1.40) {
            val statsUnder = 100 - statsOver25
            val oddUnderImplied = ((1.0 / underOdd) * 100.0).roundToInt()
            val edge = statsUnder - oddUnderImplied
            if (edge >= 12) {
                alerts += FusionValueAlert(
                    predictionId = "goal_ou25",
                    title = "Kısır Maç · 2.5 Alt Değerli (${String.format(Locale.US, "%.2f", underOdd)})",
                    detail = "İstatistikler %$statsUnder Alt gösteriyor; oran zımni olasılığı %$oddUnderImplied (+%$edge fırsat).",
                    edgePercent = edge,
                )
            }
        }

        // 3. Check Corner Pressure vs Corner Odd
        val cornerOdd = match.cornerOverOdd
        if (cornerOdd != null && cornerOdd >= 1.45 && corners.overPickLabel.contains("ÜST")) {
            val oddCornerImplied = ((1.0 / cornerOdd) * 100.0).roundToInt()
            val edge = corners.overProbPct - oddCornerImplied
            if (edge >= 12) {
                alerts += FusionValueAlert(
                    predictionId = "corner_total",
                    title = "Korner Baskısı Değerli (${String.format(Locale.US, "%.2f", cornerOdd)})",
                    detail = "Canlı atak/korner temposu %${corners.overProbPct} Üst üretiyor (oran zımnisi %$oddCornerImplied).",
                    edgePercent = edge,
                )
            }
        }

        return alerts.sortedByDescending { it.edgePercent }
    }

    private fun buildSummary(
        match: MatchRadarEntity,
        mode: AnalysisMode,
        topPick: RankedPrediction,
        goals: GoalAnalysis,
        valueAlerts: List<FusionValueAlert>,
    ): String {
        val signals = mutableListOf<String>()
        if (valueAlerts.isNotEmpty()) {
            signals += "${valueAlerts.size} değerli çelişki"
        }
        val momentumNote = if (match.momentumSummary.isNotBlank()) " · İvme: ${match.momentumSummary}" else ""
        if (match.hasSharpDropAlert) {
            val maxDrop = maxOf(match.homeDropPercent, match.drawDropPercent, match.awayDropPercent)
            signals += String.format(Locale.US, "%%%.1f keskin oran düşüşü", maxDrop)
        }
        if (match.oddsDropVelocityPct >= 3.5) {
            signals += String.format(Locale.US, "%%%.1f hızlı düşüş ivmesi", match.oddsDropVelocityPct)
        }
        if (match.homeShotAttackMomentum >= 6.0) signals += "${match.homeTeam} yoğun atak ivmesi"
        if (match.awayShotAttackMomentum >= 6.0) signals += "${match.awayTeam} yoğun atak ivmesi"
        if (match.homeMissingOrRedCard) signals += "${match.homeTeam} kırmızı/eksik"
        if (match.awayMissingOrRedCard) signals += "${match.awayTeam} kırmızı/eksik"
        if (match.homeInjuryImpact) signals += "${match.homeTeam} sakatlık"
        if (match.awayInjuryImpact) signals += "${match.awayTeam} sakatlık"
        if (match.homePressureAttack) signals += "${match.homeTeam} baskı/atak"
        if (match.awayPressureAttack) signals += "${match.awayTeam} baskı/atak"

        val prefix = if (signals.isNotEmpty()) "${signals.joinToString(", ")} · " else ""
        return "[${mode.displayName}] ${prefix}${topPick.robotName}: '${topPick.pickLabel}' (%${topPick.confidenceScore} güven); " +
            String.format(
                Locale.US,
                "kalan gol beklentisi λ=%.2f–%.2f%s.",
                goals.lambdaHomeRemaining,
                goals.lambdaAwayRemaining,
                momentumNote,
            )
    }
}
