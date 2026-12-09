package com.example.engine

import java.util.Locale
import kotlin.math.roundToInt

object FusionAnalyzer {

    fun analyze(
        odds: OddsSnapshot,
        stats: LiveStatsSnapshot,
        history: HistoryFormSnapshot,
        squadWeather: SquadAndWeatherContext,
    ): MasterDecisionReport {
        val activeSourceCount = listOf(odds.hasOddsData, stats.hasStatsData, history.hasHistoryData).count { it }
        val mode = when {
            activeSourceCount >= 2 -> AnalysisMode.FUSION_COMBINED
            stats.hasStatsData -> AnalysisMode.STATS_ONLY
            history.hasHistoryData -> AnalysisMode.HISTORY_ONLY
            else -> AnalysisMode.ODDS_ONLY
        }

        val adjustment = SquadAndWeatherEngine.evaluate(odds.homeTeam, odds.awayTeam, squadWeather)

        val fusion = FusionLambda.compute(
            odds = odds,
            stats = stats,
            history = history,
            squadWeather = squadWeather,
            adjustment = adjustment,
            mode = mode,
        )

        val matchResultPicks = MatchResultRobot.generatePicks(
            odds = odds,
            stats = stats,
            fusion = fusion,
            squadWeather = squadWeather,
            mode = mode,
        )

        val goalOutput = GoalRobot.generatePicks(
            odds = odds,
            stats = stats,
            fusion = fusion,
            mode = mode,
        )

        val halfTimeNextGoalPicks = HalfTimeNextGoalEngine.generatePicks(
            odds = odds,
            stats = stats,
            fusion = fusion,
            squadWeather = squadWeather,
        )

        val cornerOutput = CornerRobot.generatePicks(
            odds = odds,
            stats = stats,
            history = history,
            fusion = fusion,
            adjustment = adjustment,
            squadWeather = squadWeather,
        )

        val throwInOutput = ThrowInRobot.generatePicks(
            odds = odds,
            stats = stats,
            projectedGoals = goalOutput.projectedTotalGoals,
            adjustment = adjustment,
            squadWeather = squadWeather,
        )

        val cardOutput = CardRobot.generatePicks(
            odds = odds,
            stats = stats,
            adjustment = adjustment,
            squadWeather = squadWeather,
        )

        val valueOpportunities = if (mode == AnalysisMode.FUSION_COMBINED && odds.hasOddsData && stats.hasStatsData) {
            detectValueOpportunities(odds, fusion, goalOutput, cornerOutput)
                .filter { LiveMarketFilter.isPickActive(stats, it.predictionId, "") }
        } else {
            emptyList()
        }

        val edgeBoostById = valueOpportunities.associate { it.predictionId to it.edgePercent }
        val combinedRawPicks = (
            matchResultPicks +
                halfTimeNextGoalPicks +
                goalOutput.picks +
                cornerOutput.picks +
                throwInOutput.picks +
                cardOutput.picks
            ).map { pick ->
            val edge = edgeBoostById[pick.id]
            if (edge != null && edge > 0) {
                val boost = (edge / 2).coerceIn(4, 12)
                pick.copy(
                    confidenceScore = (pick.confidenceScore + boost).coerceIn(20, 98),
                    plainReason = "${pick.plainReason} Açıklanan oran, saha içi istatistiklere göre +%$edge daha değerli görünüyor.",
                )
            } else {
                pick
            }
        }.sortedWith(
            compareByDescending<PredictionPick> { it.confidenceScore }
                .thenByDescending { it.probabilityPct },
        )

        val filtered = LiveMarketFilter.filter(
            homeTeam = odds.homeTeam,
            awayTeam = odds.awayTeam,
            stats = stats,
            picks = combinedRawPicks,
        )

        val topPick = filtered.activePicks.first()
        val summary = buildPlainSummary(
            odds = odds,
            stats = stats,
            mode = mode,
            adjustment = adjustment,
            topPick = topPick,
            projectedTotalGoals = goalOutput.projectedTotalGoals,
            valueOpportunities = valueOpportunities,
        )

        return MasterDecisionReport(
            homeTeam = odds.homeTeam,
            awayTeam = odds.awayTeam,
            period = stats.period,
            minute = stats.minute,
            homeGoals = stats.homeGoals,
            awayGoals = stats.awayGoals,
            analysisMode = mode,
            sharpDropAlert = odds.sharpDropAlert,
            sharpDropSummary = odds.sharpDropTargetLabel,
            trueHomePct = fusion.trueHomePct,
            trueDrawPct = fusion.trueDrawPct,
            trueAwayPct = fusion.trueAwayPct,
            expectedRemainingHomeGoals = fusion.lambdaHomeRemaining,
            expectedRemainingAwayGoals = fusion.lambdaAwayRemaining,
            projectedTotalGoals = goalOutput.projectedTotalGoals,
            projectedTotalCorners = cornerOutput.projectedTotalCorners,
            projectedThrowIns = throwInOutput.projectedThrowIns,
            homeThreePlusPct = goalOutput.homeThreePlusPct,
            awayThreePlusPct = goalOutput.awayThreePlusPct,
            showHomeThreePlus = stats.homeGoals < 3,
            showAwayThreePlus = stats.awayGoals < 3,
            redCardRiskPct = cardOutput.redCardRiskPct,
            squadWeatherAdjustment = adjustment,
            valueOpportunities = valueOpportunities,
            topRecommendation = topPick,
            allActivePicks = filtered.activePicks,
            hiddenRealizedMarkets = filtered.hiddenMarkets,
            plainSummary = summary,
        )
    }

    private fun detectValueOpportunities(
        odds: OddsSnapshot,
        fusion: FusionResult,
        goalOutput: GoalOutput,
        cornerOutput: CornerOutput,
    ): List<ValueOpportunity> {
        val alerts = mutableListOf<ValueOpportunity>()
        val statsH = fusion.statsHomePct
        val statsA = fusion.statsAwayPct
        val oddH = odds.currentHomeOdd
        val oddA = odds.currentAwayOdd

        if (statsH != null && oddH != null && oddH >= 1.50) {
            val oddPct = ((1.0 / oddH) * 100.0).roundToInt()
            val edge = statsH - oddPct
            if (edge >= 12) {
                alerts += ValueOpportunity(
                    predictionId = "ms_1",
                    title = "${odds.homeTeam} Baskın · Oran Yüksek (${String.format(Locale.US, "%.2f", oddH)})",
                    plainDetail = "Saha istatistikleri ${odds.homeTeam} tarafını %$statsH güçlü gösterirken verilen oran %$oddPct ihtimal veriyor.",
                    edgePercent = edge,
                )
            }
        }
        if (statsA != null && oddA != null && oddA >= 1.50) {
            val oddPct = ((1.0 / oddA) * 100.0).roundToInt()
            val edge = statsA - oddPct
            if (edge >= 12) {
                alerts += ValueOpportunity(
                    predictionId = "ms_2",
                    title = "${odds.awayTeam} Baskın · Oran Yüksek (${String.format(Locale.US, "%.2f", oddA)})",
                    plainDetail = "Saha istatistikleri ${odds.awayTeam} tarafını %$statsA güçlü gösterirken verilen oran %$oddPct ihtimal veriyor.",
                    edgePercent = edge,
                )
            }
        }
        val statsOver25 = goalOutput.statsOver25Pct
        val overOdd = odds.over25Odd
        if (statsOver25 != null && overOdd != null && overOdd >= 1.40) {
            val oddPct = ((1.0 / overOdd) * 100.0).roundToInt()
            val edge = statsOver25 - oddPct
            if (edge >= 12) {
                alerts += ValueOpportunity(
                    predictionId = "goal_ou25",
                    title = "Gol Temposu Yüksek · 2.5 Üst Değerli (${String.format(Locale.US, "%.2f", overOdd)})",
                    plainDetail = "Şut ve atak verileri %$statsOver25 ihtimalle 3+ gol gösterirken oran %$oddPct seviyesinde kalmış.",
                    edgePercent = edge,
                )
            }
        }
        val cornerOdd = odds.cornerOverOdd
        if (cornerOdd != null && cornerOdd >= 1.45 && cornerOutput.overPickLabel.contains("ÜST")) {
            val oddPct = ((1.0 / cornerOdd) * 100.0).roundToInt()
            val edge = cornerOutput.overProbPct - oddPct
            if (edge >= 12) {
                alerts += ValueOpportunity(
                    predictionId = "corner_total",
                    title = "Korner Baskısı Değerli (${String.format(Locale.US, "%.2f", cornerOdd)})",
                    plainDetail = "Kanat atakları korner üst ihtimalini %${cornerOutput.overProbPct} gösterirken oran %$oddPct seviyesinde.",
                    edgePercent = edge,
                )
            }
        }
        return alerts.sortedByDescending { it.edgePercent }
    }

    private fun buildPlainSummary(
        odds: OddsSnapshot,
        stats: LiveStatsSnapshot,
        mode: AnalysisMode,
        adjustment: SquadWeatherAdjustment,
        topPick: PredictionPick,
        projectedTotalGoals: Double,
        valueOpportunities: List<ValueOpportunity>,
    ): String {
        val highlights = mutableListOf<String>()
        if (odds.sharpDropAlert && odds.sharpDropTargetLabel != null) {
            highlights += "${odds.sharpDropTargetLabel} sert oran düşüşü"
        }
        if (valueOpportunities.isNotEmpty()) {
            highlights += "${valueOpportunities.size} değerli oran fırsatı"
        }
        if (stats.recentShotsDelta >= 3) {
            highlights += "son bölümde +${stats.recentShotsDelta} şutluk tempo artışı"
        }
        if (adjustment.plainNotes.isNotEmpty()) {
            highlights += adjustment.plainNotes.first()
        }
        val prefix = if (highlights.isNotEmpty()) "${highlights.joinToString(" · ")} · " else ""
        return "[${mode.displayName} · ${stats.period.label}] $prefix" +
            String.format(
                Locale.US,
                "Öne çıkan tercih: %s (%%%d güven). Maç geneli beklentisi %.1f gol.",
                topPick.pickLabel,
                topPick.confidenceScore,
                projectedTotalGoals,
            )
    }
}
