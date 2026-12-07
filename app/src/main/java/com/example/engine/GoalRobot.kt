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
    val statsProjectedTotalGoals: Double?,
    val statsOver25Pct: Int?,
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

    fun analyze(
        match: MatchRadarEntity,
        resultAnalysis: MatchResultAnalysis,
        mode: AnalysisMode,
    ): GoalAnalysis {
        val pH = resultAnalysis.trueHomePct / 100.0
        val pD = resultAnalysis.trueDrawPct / 100.0
        val pA = resultAnalysis.trueAwayPct / 100.0

        val remainingFraction = if (match.isLive && match.minute > 0) {
            ((90 - match.minute).coerceIn(4, 90)) / 90.0
        } else {
            1.0
        }
        val elapsedFraction = if (match.isLive && match.minute > 0) {
            (match.minute.coerceIn(5, 90)) / 90.0
        } else {
            1.0
        }

        // 1. Odds-based remaining lambda
        val oddsFullLambda = estimateFullMatchTotalLambda(
            over25Odd = match.currentOver25Odd,
            under25Odd = match.currentUnder25Odd,
            pHome = pH,
            pDraw = pD,
            pAway = pA,
        )
        val oddsRemainingPair = solveTeamLambdasFromTotal(
            match = match,
            targetRemainingTotal = (oddsFullLambda * remainingFraction).coerceIn(0.18, 4.40),
            pH = pH,
            pD = pD,
            pA = pA,
        )

        // 2. Stats-based remaining lambda (from xG, shots on target, total shots, dangerous attacks)
        val statsLambdas = if (match.hasStatsData) {
            estimateLambdasFromStats(match, elapsedFraction, remainingFraction)
        } else {
            null
        }

        val statsProjectedTotalGoals = statsLambdas?.let {
            match.homeScore + match.awayScore + it.first + it.second
        }
        val statsOver25Pct = statsLambdas?.let {
            computeOver25Probability(
                match.homeScore,
                match.awayScore,
                it.first,
                it.second,
            )
        }?.let { (it * 100.0).roundToInt().coerceIn(1, 99) }

        var lambdaH: Double
        var lambdaA: Double
        when (mode) {
            AnalysisMode.ODDS_ONLY -> {
                lambdaH = oddsRemainingPair.first
                lambdaA = oddsRemainingPair.second
            }
            AnalysisMode.STATS_ONLY -> {
                val sl = statsLambdas ?: oddsRemainingPair
                lambdaH = sl.first
                lambdaA = sl.second
            }
            AnalysisMode.FUSION_COMBINED -> {
                val sl = statsLambdas
                if (sl != null) {
                    val statsWeight = if (match.isLive && match.minute >= 20) 0.58 else 0.45
                    val oddsWeight = 1.0 - statsWeight
                    lambdaH = oddsRemainingPair.first * oddsWeight + sl.first * statsWeight
                    lambdaA = oddsRemainingPair.second * oddsWeight + sl.second * statsWeight
                } else {
                    lambdaH = oddsRemainingPair.first
                    lambdaA = oddsRemainingPair.second
                }
            }
        }

        // Live urgency when match is tight late
        val scoreDiff = abs(match.homeScore - match.awayScore)
        if (match.isLive && match.minute in 58..86 && scoreDiff <= 1) {
            lambdaH *= 1.09
            lambdaA *= 1.09
        }

        // Odds drop momentum
        lambdaH *= when {
            match.homeDropPercent >= 8.0 -> 1.14
            match.homeDropPercent >= 4.0 -> 1.06
            else -> 1.0
        }
        lambdaA *= when {
            match.awayDropPercent >= 8.0 -> 1.14
            match.awayDropPercent >= 4.0 -> 1.06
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
        if (match.homePressureAttack) lambdaH *= 1.20
        if (match.awayPressureAttack) lambdaA *= 1.20

        // Live auto-scan shot/attack momentum boost
        if (match.homeShotAttackMomentum >= 4.0) {
            lambdaH *= 1.0 + (match.homeShotAttackMomentum * 0.007).coerceAtMost(0.18)
        }
        if (match.awayShotAttackMomentum >= 4.0) {
            lambdaA *= 1.0 + (match.awayShotAttackMomentum * 0.007).coerceAtMost(0.18)
        }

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

        val homeScoresProb = if (match.homeScore >= 1) 1.0 else (1.0 - homeDist[0])
        val awayScoresProb = if (match.awayScore >= 1) 1.0 else (1.0 - awayDist[0])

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

        val dropBoost = if (match.hasSharpDropAlert) 6 else 0
        val fusionBoost = if (mode == AnalysisMode.FUSION_COMBINED) 4 else 0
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
                confidenceScore = (ouPct * 0.90 + 5 + dropBoost + fusionBoost).roundToInt().coerceIn(20, 96),
                valueNote = String.format(Locale.US, "Tahmini toplam %.2f gol", match.homeScore + match.awayScore + lambdaH + lambdaA),
            ),
            RankedPrediction(
                id = "goal_btts",
                robotName = "Gol Robotu (Poisson)",
                category = RobotCategory.GOALS,
                marketTitle = "Karşılıklı Gol",
                pickLabel = bttsPick,
                probabilityPct = bttsPct,
                confidenceScore = (bttsPct * 0.88 + 4 + dropBoost / 2 + fusionBoost).roundToInt().coerceIn(20, 95),
                valueNote = String.format(Locale.US, "λ Ev %.2f · λ Dep %.2f", lambdaH, lambdaA),
            ),
            RankedPrediction(
                id = "goal_home_scores",
                robotName = "Gol Robotu (Poisson)",
                category = RobotCategory.GOALS,
                marketTitle = "${match.homeTeam} Gol Atar",
                pickLabel = if (match.homeScore >= 1) "Ev Kalan Sürede Gol (%$homeGoalNextPct)" else "Ev Gol Atar (%$homeScoresPct)",
                probabilityPct = if (match.homeScore >= 1) homeGoalNextPct else homeScoresPct,
                confidenceScore = ((if (match.homeScore >= 1) homeGoalNextPct else homeScoresPct) * 0.86 + 5 + fusionBoost / 2).roundToInt().coerceIn(18, 94),
                valueNote = String.format(Locale.US, "Ev kalan gol beklentisi λ=%.2f", lambdaH),
            ),
            RankedPrediction(
                id = "goal_away_scores",
                robotName = "Gol Robotu (Poisson)",
                category = RobotCategory.GOALS,
                marketTitle = "${match.awayTeam} Gol Atar",
                pickLabel = if (match.awayScore >= 1) "Dep Kalan Sürede Gol (%$awayGoalNextPct)" else "Dep Gol Atar (%$awayScoresPct)",
                probabilityPct = if (match.awayScore >= 1) awayGoalNextPct else awayScoresPct,
                confidenceScore = ((if (match.awayScore >= 1) awayGoalNextPct else awayScoresPct) * 0.86 + 5 + fusionBoost / 2).roundToInt().coerceIn(18, 94),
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
            statsProjectedTotalGoals = statsProjectedTotalGoals,
            statsOver25Pct = statsOver25Pct,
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

    private fun estimateLambdasFromStats(
        match: MatchRadarEntity,
        elapsedFraction: Double,
        remainingFraction: Double,
    ): Pair<Double, Double> {
        val paceFactor = if (match.isLive && match.minute > 0) {
            (remainingFraction / elapsedFraction).coerceIn(0.12, 2.2)
        } else {
            1.0
        }

        fun teamAttackRate(
            xg: Double?,
            sot: Int?,
            shots: Int?,
            da: Int?,
            poss: Int?,
        ): Double {
            if (xg != null && xg > 0.0) {
                val baseXgPerMatch = if (match.isLive && match.minute > 0) xg * paceFactor else xg
                val sotAssist = (sot ?: 0) * 0.08 * paceFactor
                return (baseXgPerMatch * 0.78 + sotAssist).coerceIn(0.12, 3.20)
            }
            val sotTerm = (sot ?: 2) * 0.25
            val offTargetTerm = ((shots ?: 6) - (sot ?: 2)).coerceAtLeast(0) * 0.055
            val daTerm = (da ?: 25) * 0.012
            val possFactor = 0.85 + ((poss ?: 50) / 100.0) * 0.30
            val rawRate = (sotTerm + offTargetTerm + daTerm) * possFactor
            return if (match.isLive && match.minute > 0) {
                (rawRate * paceFactor).coerceIn(0.10, 3.00)
            } else {
                rawRate.coerceIn(0.45, 2.75)
            }
        }

        val lH = teamAttackRate(
            xg = match.homeXg,
            sot = match.homeShotsOnTarget,
            shots = match.homeShots,
            da = match.homeDangerousAttacks,
            poss = match.homePossessionPct,
        )
        val lA = teamAttackRate(
            xg = match.awayXg,
            sot = match.awayShotsOnTarget,
            shots = match.awayShots,
            da = match.awayDangerousAttacks,
            poss = match.awayPossessionPct,
        )
        return lH to lA
    }

    private fun computeOver25Probability(
        baseHome: Int,
        baseAway: Int,
        lambdaH: Double,
        lambdaA: Double,
    ): Double {
        val hDist = poissonDistribution(lambdaH.coerceIn(0.05, 4.0))
        val aDist = poissonDistribution(lambdaA.coerceIn(0.05, 4.0))
        var over25 = 0.0
        for (i in 0..MAX_POISSON_GOALS) {
            for (j in 0..MAX_POISSON_GOALS) {
                if (baseHome + baseAway + i + j >= 3) {
                    over25 += hDist[i] * aDist[j]
                }
            }
        }
        return over25
    }

    private fun solveTeamLambdasFromTotal(
        match: MatchRadarEntity,
        targetRemainingTotal: Double,
        pH: Double,
        pD: Double,
        pA: Double,
    ): Pair<Double, Double> {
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
        return (targetRemainingTotal * bestAlpha) to (targetRemainingTotal * (1.0 - bestAlpha))
    }

    private fun estimateFullMatchTotalLambda(
        over25Odd: Double?,
        under25Odd: Double?,
        pHome: Double,
        pDraw: Double,
        pAway: Double,
    ): Double {
        val targetOver25Prob: Double? = when {
            over25Odd != null && under25Odd != null && over25Odd in 1.08..6.0 && under25Odd in 1.08..6.0 -> {
                val pO = 1.0 / over25Odd
                val pU = 1.0 / under25Odd
                pO / (pO + pU)
            }
            over25Odd != null && over25Odd in 1.08..6.0 -> (1.0 / over25Odd) * 0.94
            under25Odd != null && under25Odd in 1.08..6.0 -> 1.0 - ((1.0 / under25Odd) * 0.94)
            else -> null
        }

        if (targetOver25Prob != null) {
            var bestLambda = 2.60
            var minDiff = Double.MAX_VALUE
            for (step in 10..48) {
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
