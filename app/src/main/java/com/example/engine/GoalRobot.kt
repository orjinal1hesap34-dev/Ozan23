package com.example.engine

import com.example.data.local.MatchRadarEntity
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt

data class GoalAnalysis(
    val lambdaHomeRemaining: Double,
    val lambdaAwayRemaining: Double,
    val projectedTotalGoals: Double,
    val over25Pct: Int,
    val under25Pct: Int,
    val bttsYesPct: Int,
    val bttsNoPct: Int,
    val homeScoresPct: Int,
    val awayScoresPct: Int,
    val homeThreePlusPct: Int,
    val awayThreePlusPct: Int,
    val predictions: List<RankedPrediction>,
)

object GoalRobot {

    private const val MAX_POISSON_GOALS = 8

    fun analyze(match: MatchRadarEntity, resultAnalysis: MatchResultAnalysis): GoalAnalysis {
        val pH = resultAnalysis.trueHomePct / 100.0
        val pD = resultAnalysis.trueDrawPct / 100.0
        val pA = resultAnalysis.trueAwayPct / 100.0

        val fullMatchLambdaTotal = estimateFullMatchTotalLambda(
            over25Odd = match.currentOver25Odd,
            pHome = pH,
            pDraw = pD,
            pAway = pA,
        )

        val remainingFraction = if (match.isLive && match.minute > 0) {
            ((90 - match.minute).coerceIn(4, 90)) / 90.0
        } else {
            1.0
        }

        val scoreDiff = abs(match.homeScore - match.awayScore)
        val liveUrgencyBoost = if (match.isLive && match.minute in 58..86 && scoreDiff <= 1) 1.12 else 1.0
        val targetRemainingTotal = (fullMatchLambdaTotal * remainingFraction * liveUrgencyBoost)
            .coerceIn(0.18, 4.40)

        var bestAlpha = 0.5
        var bestError = Double.MAX_VALUE
        for (step in 10..90 step 2) {
            val alpha = step / 100.0
            val lH = targetRemainingTotal * alpha
            val lA = targetRemainingTotal * (1.0 - alpha)
            val (simH, simD, simA) = simulateOutcomeProbs(match.homeScore, match.awayScore, lH, lA)
            val err = abs(simH - pH) + abs(simD - pD) + abs(simA - pA)
            if (err < bestError) {
                bestError = err
                bestAlpha = alpha
            }
        }

        var lambdaH = targetRemainingTotal * bestAlpha
        var lambdaA = targetRemainingTotal * (1.0 - bestAlpha)

        // Odds drop momentum
        lambdaH *= when {
            match.homeDropPercent >= 8.0 -> 1.15
            match.homeDropPercent >= 4.0 -> 1.07
            else -> 1.0
        }
        lambdaA *= when {
            match.awayDropPercent >= 8.0 -> 1.15
            match.awayDropPercent >= 4.0 -> 1.07
            else -> 1.0
        }
        if (match.drawDropPercent >= 8.0) {
            lambdaH *= 0.88
            lambdaA *= 0.88
        }

        // Tactical flags: Red cards, Injuries, Attacking pressure
        if (match.homeMissingOrRedCard) {
            lambdaH *= 0.70
            lambdaA *= 1.24
        }
        if (match.awayMissingOrRedCard) {
            lambdaA *= 0.70
            lambdaH *= 1.24
        }
        if (match.homeInjuryImpact) lambdaH *= 0.86
        if (match.awayInjuryImpact) lambdaA *= 0.86
        if (match.homePressureAttack) lambdaH *= 1.22
        if (match.awayPressureAttack) lambdaA *= 1.22

        lambdaH = lambdaH.coerceIn(0.05, 4.00)
        lambdaA = lambdaA.coerceIn(0.05, 4.00)

        val homeDist = poissonDistribution(lambdaH)
        val awayDist = poissonDistribution(lambdaA)

        var over25Prob = 0.0
        var bttsYesProb = 0.0
        for (gH in 0..MAX_POISSON_GOALS) {
            for (gA in 0..MAX_POISSON_GOALS) {
                val p = homeDist[gH] * awayDist[gA]
                val finalH = match.homeScore + gH
                val finalA = match.awayScore + gA
                if (finalH + finalA >= 3) over25Prob += p
                if (finalH >= 1 && finalA >= 1) bttsYesProb += p
            }
        }

        // Probability that Home / Away finishes with >= 1 goal (or scores next)
        val homeScoresProb = if (match.homeScore >= 1) 1.0 else (1.0 - homeDist[0])
        val awayScoresProb = if (match.awayScore >= 1) 1.0 else (1.0 - awayDist[0])

        // Probability that Home / Away reaches 3+ total goals (2.5 Üst individual team!)
        val homeNeed = (3 - match.homeScore).coerceAtLeast(0)
        val awayNeed = (3 - match.awayScore).coerceAtLeast(0)
        val homeThreePlusProb = if (homeNeed == 0) {
            1.0
        } else {
            (homeNeed..MAX_POISSON_GOALS).sumOf { homeDist[it] }
        }
        val awayThreePlusProb = if (awayNeed == 0) {
            1.0
        } else {
            (awayNeed..MAX_POISSON_GOALS).sumOf { awayDist[it] }
        }

        val over25Pct = (over25Prob * 100.0).roundToInt().coerceIn(1, 99)
        val under25Pct = (100 - over25Pct).coerceIn(1, 99)
        val bttsYesPct = (bttsYesProb * 100.0).roundToInt().coerceIn(1, 99)
        val bttsNoPct = (100 - bttsYesPct).coerceIn(1, 99)
        val homeScoresPct = (homeScoresProb * 100.0).roundToInt().coerceIn(1, 99)
        val awayScoresPct = (awayScoresProb * 100.0).roundToInt().coerceIn(1, 99)
        val homeThreePlusPct = (homeThreePlusProb * 100.0).roundToInt().coerceIn(1, 99)
        val awayThreePlusPct = (awayThreePlusProb * 100.0).roundToInt().coerceIn(1, 99)

        val dropBoost = if (match.hasSharpDropAlert) 7 else 0
        val ouPick = if (over25Pct >= 52) "2.5 ÜST" else "2.5 ALT"
        val ouPct = maxOf(over25Pct, under25Pct)
        val bttsPick = if (bttsYesPct >= 52) "KG VAR" else "KG YOK"
        val bttsPct = maxOf(bttsYesPct, bttsNoPct)

        val homeGoalNextPct = ((1.0 - homeDist[0]) * 100.0).roundToInt().coerceIn(1, 99)
        val awayGoalNextPct = ((1.0 - awayDist[0]) * 100.0).roundToInt().coerceIn(1, 99)

        val predictions = listOf(
            RankedPrediction(
                id = "goal_ou25",
                robotName = "Gol Robotu (Poisson)",
                category = RobotCategory.GOALS,
                marketTitle = "Toplam Gol 2.5",
                pickLabel = ouPick,
                probabilityPct = ouPct,
                confidenceScore = (ouPct * 0.90 + 6 + dropBoost).roundToInt().coerceIn(20, 96),
                valueNote = String.format(Locale.US, "Tahmini toplam %.2f gol", match.homeScore + match.awayScore + lambdaH + lambdaA),
            ),
            RankedPrediction(
                id = "goal_btts",
                robotName = "Gol Robotu (Poisson)",
                category = RobotCategory.GOALS,
                marketTitle = "Karşılıklı Gol",
                pickLabel = bttsPick,
                probabilityPct = bttsPct,
                confidenceScore = (bttsPct * 0.88 + 5 + dropBoost / 2).roundToInt().coerceIn(20, 95),
                valueNote = String.format(Locale.US, "λ Ev %.2f · λ Dep %.2f", lambdaH, lambdaA),
            ),
            RankedPrediction(
                id = "goal_home_scores",
                robotName = "Gol Robotu (Poisson)",
                category = RobotCategory.GOALS,
                marketTitle = "${match.homeTeam} Gol Atar",
                pickLabel = if (match.homeScore >= 1) "Ev Kalan Sürede Gol (%$homeGoalNextPct)" else "Ev Gol Atar (%$homeScoresPct)",
                probabilityPct = if (match.homeScore >= 1) homeGoalNextPct else homeScoresPct,
                confidenceScore = ((if (match.homeScore >= 1) homeGoalNextPct else homeScoresPct) * 0.86 + 6).roundToInt().coerceIn(18, 94),
                valueNote = String.format(Locale.US, "Ev kalan gol beklentisi λ=%.2f", lambdaH),
            ),
            RankedPrediction(
                id = "goal_away_scores",
                robotName = "Gol Robotu (Poisson)",
                category = RobotCategory.GOALS,
                marketTitle = "${match.awayTeam} Gol Atar",
                pickLabel = if (match.awayScore >= 1) "Dep Kalan Sürede Gol (%$awayGoalNextPct)" else "Dep Gol Atar (%$awayScoresPct)",
                probabilityPct = if (match.awayScore >= 1) awayGoalNextPct else awayScoresPct,
                confidenceScore = ((if (match.awayScore >= 1) awayGoalNextPct else awayScoresPct) * 0.86 + 6).roundToInt().coerceIn(18, 94),
                valueNote = String.format(Locale.US, "Dep kalan gol beklentisi λ=%.2f", lambdaA),
            ),
            RankedPrediction(
                id = "goal_home_3plus",
                robotName = "Gol Robotu (Poisson)",
                category = RobotCategory.GOALS,
                marketTitle = "${match.homeTeam} 2.5 Üst (3+ Gol)",
                pickLabel = if (homeThreePlusPct >= 45) "Ev 3+ Gol Olur (%$homeThreePlusPct)" else "Ev 3+ Gol Zor (%$homeThreePlusPct)",
                probabilityPct = maxOf(homeThreePlusPct, 100 - homeThreePlusPct),
                confidenceScore = (maxOf(homeThreePlusPct, 100 - homeThreePlusPct) * 0.84 + 4).roundToInt().coerceIn(18, 94),
                valueNote = "Mevcut ${match.homeScore} gol + kalan λ=${String.format(Locale.US, "%.2f", lambdaH)}",
            ),
            RankedPrediction(
                id = "goal_away_3plus",
                robotName = "Gol Robotu (Poisson)",
                category = RobotCategory.GOALS,
                marketTitle = "${match.awayTeam} 2.5 Üst (3+ Gol)",
                pickLabel = if (awayThreePlusPct >= 45) "Dep 3+ Gol Olur (%$awayThreePlusPct)" else "Dep 3+ Gol Zor (%$awayThreePlusPct)",
                probabilityPct = maxOf(awayThreePlusPct, 100 - awayThreePlusPct),
                confidenceScore = (maxOf(awayThreePlusPct, 100 - awayThreePlusPct) * 0.84 + 4).roundToInt().coerceIn(18, 94),
                valueNote = "Mevcut ${match.awayScore} gol + kalan λ=${String.format(Locale.US, "%.2f", lambdaA)}",
            ),
        )

        return GoalAnalysis(
            lambdaHomeRemaining = lambdaH,
            lambdaAwayRemaining = lambdaA,
            projectedTotalGoals = match.homeScore + match.awayScore + lambdaH + lambdaA,
            over25Pct = over25Pct,
            under25Pct = under25Pct,
            bttsYesPct = bttsYesPct,
            bttsNoPct = bttsNoPct,
            homeScoresPct = homeScoresPct,
            awayScoresPct = awayScoresPct,
            homeThreePlusPct = homeThreePlusPct,
            awayThreePlusPct = awayThreePlusPct,
            predictions = predictions,
        )
    }

    private fun estimateFullMatchTotalLambda(
        over25Odd: Double?,
        pHome: Double,
        pDraw: Double,
        pAway: Double,
    ): Double {
        if (over25Odd != null && over25Odd in 1.10..5.00) {
            val targetOver25Prob = (1.0 / over25Odd) * 0.94
            var bestLambda = 2.60
            var minDiff = Double.MAX_VALUE
            for (step in 12..48) {
                val cand = step / 10.0
                val pOver = 1.0 - exp(-cand) * (1.0 + cand + (cand * cand) / 2.0)
                val diff = abs(pOver - targetOver25Prob)
                if (diff < minDiff) {
                    minDiff = diff
                    bestLambda = cand
                }
            }
            return bestLambda
        }
        val imbalance = abs(pHome - pAway)
        val drawFactor = (0.32 - pDraw).coerceIn(-0.12, 0.16)
        return (2.52 + (drawFactor * 3.1) + (imbalance * 0.45)).coerceIn(1.95, 3.70)
    }

    private fun simulateOutcomeProbs(
        baseHome: Int,
        baseAway: Int,
        lambdaH: Double,
        lambdaA: Double,
    ): Triple<Double, Double, Double> {
        val hDist = poissonDistribution(lambdaH)
        val aDist = poissonDistribution(lambdaA)
        var winH = 0.0
        var draw = 0.0
        var winA = 0.0
        for (i in 0..MAX_POISSON_GOALS) {
            for (j in 0..MAX_POISSON_GOALS) {
                val p = hDist[i] * aDist[j]
                val fh = baseHome + i
                val fa = baseAway + j
                when {
                    fh > fa -> winH += p
                    fh == fa -> draw += p
                    else -> winA += p
                }
            }
        }
        return Triple(winH, draw, winA)
    }

    private fun poissonDistribution(lambda: Double): DoubleArray {
        val result = DoubleArray(MAX_POISSON_GOALS + 1)
        val baseExp = exp(-lambda)
        var factorial = 1.0
        var sum = 0.0
        for (k in 0..MAX_POISSON_GOALS) {
            if (k > 0) factorial *= k.toDouble()
            val p = baseExp * lambda.pow(k) / factorial
            result[k] = p
            sum += p
        }
        if (sum > 0.0) {
            for (k in 0..MAX_POISSON_GOALS) result[k] /= sum
        }
        return result
    }
}
