package com.example.engine

import com.example.data.local.MatchRadarEntity
import java.util.Locale

data class MasterAnalysisResult(
    val matchResult: MatchResultAnalysis,
    val goals: GoalAnalysis,
    val corners: CornerAnalysis,
    val throwIns: ThrowInAnalysis,
    val cards: CardAnalysis,
    val topFeaturedPick: RankedPrediction,
    val allRankedPredictions: List<RankedPrediction>,
    val tacticalSummary: String,
)

object MasterAnalyzer {

    fun analyze(match: MatchRadarEntity): MasterAnalysisResult {
        val matchResult = MatchResultRobot.analyze(match)
        val goals = GoalRobot.analyze(match, matchResult)
        val corners = CornerRobot.analyze(match, matchResult, goals)
        val throwIns = ThrowInRobot.analyze(match, goals)
        val cards = CardRobot.analyze(match)

        val allRanked = (
            matchResult.predictions +
                goals.predictions +
                corners.predictions +
                throwIns.predictions +
                cards.predictions
            ).sortedWith(
            compareByDescending<RankedPrediction> { it.confidenceScore }
                .thenByDescending { it.probabilityPct },
        )

        val topPick = allRanked.first()
        val summary = buildSummary(match, topPick, goals)

        return MasterAnalysisResult(
            matchResult = matchResult,
            goals = goals,
            corners = corners,
            throwIns = throwIns,
            cards = cards,
            topFeaturedPick = topPick,
            allRankedPredictions = allRanked,
            tacticalSummary = summary,
        )
    }

    private fun buildSummary(
        match: MatchRadarEntity,
        topPick: RankedPrediction,
        goals: GoalAnalysis,
    ): String {
        val signals = mutableListOf<String>()
        if (match.hasSharpDropAlert) {
            val maxDrop = maxOf(match.homeDropPercent, match.drawDropPercent, match.awayDropPercent)
            signals += String.format(Locale.US, "%%%.1f keskin oran düşüşü", maxDrop)
        }
        if (match.homeMissingOrRedCard) signals += "${match.homeTeam} kırmızı/eksik"
        if (match.awayMissingOrRedCard) signals += "${match.awayTeam} kırmızı/eksik"
        if (match.homeInjuryImpact) signals += "${match.homeTeam} sakatlık"
        if (match.awayInjuryImpact) signals += "${match.awayTeam} sakatlık"
        if (match.homePressureAttack) signals += "${match.homeTeam} baskı/atak"
        if (match.awayPressureAttack) signals += "${match.awayTeam} baskı/atak"

        val prefix = if (signals.isNotEmpty()) "${signals.joinToString(", ")} etkisiyle " else ""
        return "${prefix}${topPick.robotName} tarafından '${topPick.pickLabel}' (%${topPick.confidenceScore} güven) öne çıkıyor; " +
            String.format(
                Locale.US,
                "kalan gol beklentisi λ=%.2f–%.2f.",
                goals.lambdaHomeRemaining,
                goals.lambdaAwayRemaining,
            )
    }
}
