package com.example.engine

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt

object FusionLambda {

    const val MAX_GOAL_GRID = 8

    fun compute(
        odds: OddsSnapshot,
        stats: LiveStatsSnapshot,
        history: HistoryFormSnapshot,
        squadWeather: SquadAndWeatherContext,
        adjustment: SquadWeatherAdjustment,
        mode: AnalysisMode,
    ): FusionResult {
        var oddsTrueH = 0.35
        var oddsTrueD = 0.30
        var oddsTrueA = 0.35
        if (odds.hasOddsData && odds.currentHomeOdd != null && odds.currentDrawOdd != null && odds.currentAwayOdd != null) {
            val rH = 1.0 / odds.currentHomeOdd.coerceAtLeast(1.01)
            val rD = 1.0 / odds.currentDrawOdd.coerceAtLeast(1.01)
            val rA = 1.0 / odds.currentAwayOdd.coerceAtLeast(1.01)
            val sum = (rH + rD + rA).coerceAtLeast(0.01)
            oddsTrueH = rH / sum
            oddsTrueD = rD / sum
            oddsTrueA = rA / sum
        }

        val statsProbs = if (stats.hasStatsData) computeStatsOutcomeProbs(stats) else null
        val historyProbs = if (history.hasHistoryData) computeHistoryOutcomeProbs(history) else null

        var pH: Double
        var pD: Double
        var pA: Double

        when (mode) {
            AnalysisMode.ODDS_ONLY -> {
                pH = oddsTrueH; pD = oddsTrueD; pA = oddsTrueA
            }
            AnalysisMode.STATS_ONLY -> {
                val sp = statsProbs ?: Triple(0.36, 0.28, 0.36)
                pH = sp.first; pD = sp.second; pA = sp.third
            }
            AnalysisMode.HISTORY_ONLY -> {
                val hp = historyProbs ?: Triple(0.38, 0.28, 0.34)
                pH = hp.first; pD = hp.second; pA = hp.third
            }
            AnalysisMode.FUSION_COMBINED -> {
                var wO = if (odds.hasOddsData) (if (stats.isLive && stats.minute >= 20) 0.42 else 0.50) else 0.0
                var wS = if (statsProbs != null) (if (stats.isLive && stats.minute >= 20) 0.46 else 0.32) else 0.0
                var wH = if (historyProbs != null) (if (stats.isLive && stats.minute >= 35) 0.14 else 0.24) else 0.0
                val sum = (wO + wS + wH).coerceAtLeast(0.01)
                wO /= sum; wS /= sum; wH /= sum
                pH = oddsTrueH * wO + (statsProbs?.first ?: 0.0) * wS + (historyProbs?.first ?: 0.0) * wH
                pD = oddsTrueD * wO + (statsProbs?.second ?: 0.0) * wS + (historyProbs?.second ?: 0.0) * wH
                pA = oddsTrueA * wO + (statsProbs?.third ?: 0.0) * wS + (historyProbs?.third ?: 0.0) * wH
            }
        }

        pH *= adjustment.homeStrengthMult
        pA *= adjustment.awayStrengthMult
        if (adjustment.homeStrengthMult < 0.90 || adjustment.awayStrengthMult < 0.90) pD *= 1.06
        if (adjustment.weather == WeatherType.RAINY_HEAVY || adjustment.weather == WeatherType.SNOWY_COLD) {
            pD *= 1.06
        }

        if (squadWeather.homePressure) {
            pH *= 1.12; pA *= 0.92
        }
        if (squadWeather.awayPressure) {
            pA *= 1.12; pH *= 0.92
        }

        if (odds.oddsDropVelocityPct >= 3.5) {
            when (odds.oddsTrendTeam) {
                1 -> pH *= 1.07
                2 -> pA *= 1.07
                3 -> pD *= 1.07
            }
        }
        val momDiff = (stats.homeAttackMomentum - stats.awayAttackMomentum).coerceIn(-20.0, 20.0)
        if (momDiff >= 3.0) pH *= 1.0 + (momDiff * 0.005).coerceAtMost(0.10)
        if (momDiff <= -3.0) pA *= 1.0 + ((-momDiff) * 0.005).coerceAtMost(0.10)

        val pNorm = (pH + pD + pA).coerceAtLeast(0.01)
        pH /= pNorm; pD /= pNorm; pA /= pNorm

        val trueHomePct = (pH * 100.0).roundToInt().coerceIn(1, 98)
        val trueDrawPct = (pD * 100.0).roundToInt().coerceIn(1, 98)
        val trueAwayPct = (100 - trueHomePct - trueDrawPct).coerceIn(1, 98)

        val effectiveMinute = when (stats.period) {
            MatchPeriod.PRE_MATCH -> 0
            MatchPeriod.HALF_TIME -> 45
            MatchPeriod.FIRST_HALF -> stats.minute.coerceIn(1, 45)
            MatchPeriod.SECOND_HALF -> stats.minute.coerceIn(46, 89)
        }
        val remainingFraction = if (stats.isLive && effectiveMinute > 0) {
            ((90 - effectiveMinute).coerceIn(4, 90)) / 90.0
        } else {
            1.0
        }
        val elapsedFraction = if (stats.isLive && effectiveMinute > 0) {
            (effectiveMinute.coerceIn(5, 90)) / 90.0
        } else {
            1.0
        }

        val oddsFullTotal = estimateFullMatchTotalFromOdds(odds, pH, pD, pA)
        val oddsRemPair = solveTeamExpectations(
            baseHome = stats.homeGoals,
            baseAway = stats.awayGoals,
            targetRemainingTotal = (oddsFullTotal * remainingFraction).coerceIn(0.18, 4.40),
            pH = pH,
            pD = pD,
            pA = pA,
        )
        val statsRemPair = if (stats.hasStatsData) {
            estimateRemainingFromStats(stats, elapsedFraction, remainingFraction)
        } else {
            null
        }
        val historyRemPair = if (history.hasHistoryData) {
            estimateRemainingFromHistory(history, remainingFraction)
        } else {
            null
        }

        var lamH: Double
        var lamA: Double
        when (mode) {
            AnalysisMode.ODDS_ONLY -> {
                lamH = oddsRemPair.first; lamA = oddsRemPair.second
            }
            AnalysisMode.STATS_ONLY -> {
                val s = statsRemPair ?: oddsRemPair
                lamH = s.first; lamA = s.second
            }
            AnalysisMode.HISTORY_ONLY -> {
                val h = historyRemPair ?: oddsRemPair
                lamH = h.first; lamA = h.second
            }
            AnalysisMode.FUSION_COMBINED -> {
                var wO = if (odds.hasOddsData) (if (stats.isLive && effectiveMinute >= 20) 0.36 else 0.45) else 0.0
                var wS = if (statsRemPair != null) (if (stats.isLive && effectiveMinute >= 20) 0.48 else 0.35) else 0.0
                var wH = if (historyRemPair != null) (if (stats.isLive && effectiveMinute >= 35) 0.16 else 0.25) else 0.0
                val sum = (wO + wS + wH).coerceAtLeast(0.01)
                wO /= sum; wS /= sum; wH /= sum
                lamH = oddsRemPair.first * wO + (statsRemPair?.first ?: 0.0) * wS + (historyRemPair?.first ?: 0.0) * wH
                lamA = oddsRemPair.second * wO + (statsRemPair?.second ?: 0.0) * wS + (historyRemPair?.second ?: 0.0) * wH
            }
        }

        if (stats.recentShotsDelta >= 3) {
            val burstFactor = 1.0 + (stats.recentShotsDelta * 0.025).coerceAtMost(0.24)
            val hRatio = ((stats.homeShotsOnTarget ?: 1) + 1.0) /
                (((stats.homeShotsOnTarget ?: 1) + (stats.awayShotsOnTarget ?: 1)) + 2.0)
            lamH *= 1.0 + (burstFactor - 1.0) * (0.5 + hRatio * 0.6)
            lamA *= 1.0 + (burstFactor - 1.0) * (0.5 + (1.0 - hRatio) * 0.6)
        }

        val scoreDiff = abs(stats.homeGoals - stats.awayGoals)
        if (stats.period == MatchPeriod.SECOND_HALF && effectiveMinute >= 65) {
            when {
                stats.homeGoals < stats.awayGoals -> {
                    lamH *= 1.18
                    lamA *= 1.10
                }
                stats.awayGoals < stats.homeGoals -> {
                    lamA *= 1.18
                    lamH *= 1.10
                }
                scoreDiff == 0 -> {
                    lamH *= 1.08
                    lamA *= 1.08
                }
            }
        }

        if (odds.homeDropPct >= 8.0) lamH *= 1.14 else if (odds.homeDropPct >= 4.0) lamH *= 1.06
        if (odds.awayDropPct >= 8.0) lamA *= 1.14 else if (odds.awayDropPct >= 4.0) lamA *= 1.06
        if (odds.drawDropPct >= 8.0) {
            lamH *= 0.88; lamA *= 0.88
        }

        lamH *= adjustment.homeAttackMult * adjustment.awayConcedeMult * adjustment.shotAccuracyMult
        lamA *= adjustment.awayAttackMult * adjustment.homeConcedeMult * adjustment.shotAccuracyMult

        if (squadWeather.homePressure) lamH *= 1.20
        if (squadWeather.awayPressure) lamA *= 1.20

        if (stats.homeAttackMomentum >= 4.0) {
            lamH *= 1.0 + (stats.homeAttackMomentum * 0.007).coerceAtMost(0.18)
        }
        if (stats.awayAttackMomentum >= 4.0) {
            lamA *= 1.0 + (stats.awayAttackMomentum * 0.007).coerceAtMost(0.18)
        }

        lamH = lamH.coerceIn(0.05, 4.00)
        lamA = lamA.coerceIn(0.05, 4.00)

        val statsOver25Pct = statsRemPair?.let {
            val p = overNGoalsProb(3, stats.homeGoals, stats.awayGoals, it.first, it.second)
            (p * 100.0).roundToInt().coerceIn(1, 99)
        }

        val drawValueScore = ((trueDrawPct * 1.45) +
            (if (scoreDiff == 0 && stats.isLive && effectiveMinute >= 55) 18.0 else 0.0) +
            (if (odds.drawDropPct >= 8.0) 16.0 else if (odds.drawDropPct >= 4.0) 8.0 else 0.0) -
            (if (squadWeather.homePressure || squadWeather.awayPressure) 8.0 else 0.0))
            .roundToInt().coerceIn(10, 95)

        return FusionResult(
            oddsHomePct = oddsTrueH * 100.0,
            oddsDrawPct = oddsTrueD * 100.0,
            oddsAwayPct = oddsTrueA * 100.0,
            statsHomePct = statsProbs?.let { (it.first * 100.0).roundToInt() },
            statsDrawPct = statsProbs?.let { (it.second * 100.0).roundToInt() },
            statsAwayPct = statsProbs?.let { (it.third * 100.0).roundToInt() },
            trueHomePct = trueHomePct,
            trueDrawPct = trueDrawPct,
            trueAwayPct = trueAwayPct,
            lambdaHomeRemaining = lamH,
            lambdaAwayRemaining = lamA,
            statsOver25Pct = statsOver25Pct,
            drawValueScore = drawValueScore,
        )
    }

    private fun computeStatsOutcomeProbs(stats: LiveStatsSnapshot): Triple<Double, Double, Double> {
        var hPow = 10.0
        var aPow = 10.0
        if (stats.homePossessionPct != null && stats.awayPossessionPct != null) {
            hPow += (stats.homePossessionPct - 50) * 0.25
            aPow += (stats.awayPossessionPct - 50) * 0.25
        }
        hPow += (stats.homeShotsOnTarget ?: 0) * 2.6 + (stats.homeShots ?: 0) * 0.8 +
            (stats.homeDangerousAttacks ?: 0) * 0.22 + (stats.homeCorners ?: 0) * 1.1
        aPow += (stats.awayShotsOnTarget ?: 0) * 2.6 + (stats.awayShots ?: 0) * 0.8 +
            (stats.awayDangerousAttacks ?: 0) * 0.22 + (stats.awayCorners ?: 0) * 1.1
        if (stats.homeXg != null && stats.awayXg != null) {
            hPow += stats.homeXg * 7.5
            aPow += stats.awayXg * 7.5
        }
        if (stats.isLive) {
            val mw = (stats.minute / 90.0).coerceIn(0.15, 1.0)
            val sd = stats.homeGoals - stats.awayGoals
            if (sd > 0) hPow += sd * 11.0 * mw
            if (sd < 0) aPow += abs(sd) * 11.0 * mw
        }
        hPow = hPow.coerceAtLeast(2.0)
        aPow = aPow.coerceAtLeast(2.0)
        val total = hPow + aPow
        val shareDiff = abs(hPow - aPow) / total
        val dProb = (0.31 - shareDiff * 0.28).coerceIn(0.12, 0.34)
        val rem = 1.0 - dProb
        return Triple(rem * (hPow / total), dProb, rem * (aPow / total))
    }

    private fun computeHistoryOutcomeProbs(history: HistoryFormSnapshot): Triple<Double, Double, Double> {
        var hPow = 11.2
        var aPow = 10.0
        val hNorm = if (history.homeRecentMatchesCount > 0) (history.homeFormPoints.toDouble() / history.homeRecentMatchesCount) * 5.0 else history.homeFormPoints.toDouble()
        val aNorm = if (history.awayRecentMatchesCount > 0) (history.awayFormPoints.toDouble() / history.awayRecentMatchesCount) * 5.0 else history.awayFormPoints.toDouble()
        hPow += hNorm * 1.1
        aPow += aNorm * 1.1
        if (history.homeAvgGoalsScored != null) hPow += history.homeAvgGoalsScored * 3.8
        if (history.awayAvgGoalsScored != null) aPow += history.awayAvgGoalsScored * 3.8
        if (history.homeAvgGoalsConceded != null) aPow += history.homeAvgGoalsConceded * 2.2
        if (history.awayAvgGoalsConceded != null) hPow += history.awayAvgGoalsConceded * 2.2

        var dBias = 0.27
        if (history.h2hMatchesCount > 0) {
            val tot = history.h2hMatchesCount.toDouble().coerceAtLeast(1.0)
            hPow += (history.h2hHomeWins / tot) * 9.0
            aPow += (history.h2hAwayWins / tot) * 9.0
            dBias = dBias * 0.65 + (history.h2hDraws / tot) * 0.35
        }
        val total = (hPow + aPow).coerceAtLeast(1.0)
        val shareDiff = abs(hPow - aPow) / total
        val dProb = (dBias - shareDiff * 0.22).coerceIn(0.13, 0.35)
        val rem = 1.0 - dProb
        return Triple(rem * (hPow / total), dProb, rem * (aPow / total))
    }

    private fun estimateRemainingFromStats(
        stats: LiveStatsSnapshot,
        elapsedFraction: Double,
        remainingFraction: Double,
    ): Pair<Double, Double> {
        val pace = if (stats.isLive && stats.minute > 0) {
            (remainingFraction / elapsedFraction).coerceIn(0.12, 2.2)
        } else {
            1.0
        }
        fun teamRate(xg: Double?, sot: Int?, shots: Int?, da: Int?, poss: Int?): Double {
            if (xg != null && xg > 0.0) {
                val base = if (stats.isLive && stats.minute > 0) xg * pace else xg
                return (base * 0.78 + (sot ?: 0) * 0.08 * pace).coerceIn(0.12, 3.20)
            }
            val sotTerm = (sot ?: 2) * 0.25
            val offTarget = ((shots ?: 6) - (sot ?: 2)).coerceAtLeast(0) * 0.055
            val daTerm = (da ?: 25) * 0.012
            val possFactor = 0.85 + ((poss ?: 50) / 100.0) * 0.30
            val raw = (sotTerm + offTarget + daTerm) * possFactor
            return if (stats.isLive && stats.minute > 0) (raw * pace).coerceIn(0.10, 3.00) else raw.coerceIn(0.45, 2.75)
        }
        return teamRate(stats.homeXg, stats.homeShotsOnTarget, stats.homeShots, stats.homeDangerousAttacks, stats.homePossessionPct) to
            teamRate(stats.awayXg, stats.awayShotsOnTarget, stats.awayShots, stats.awayDangerousAttacks, stats.awayPossessionPct)
    }

    private fun estimateRemainingFromHistory(
        history: HistoryFormSnapshot,
        remainingFraction: Double,
    ): Pair<Double, Double> {
        val hAtt = history.homeAvgGoalsScored ?: 1.35
        val aCon = history.awayAvgGoalsConceded ?: 1.25
        val aAtt = history.awayAvgGoalsScored ?: 1.15
        val hCon = history.homeAvgGoalsConceded ?: 1.15
        var fullH = (hAtt * 0.58 + aCon * 0.42).coerceIn(0.40, 3.20)
        var fullA = (aAtt * 0.58 + hCon * 0.42).coerceIn(0.35, 3.00)
        val h2hTotal = history.h2hAvgTotalGoals
        if (h2hTotal != null && h2hTotal in 0.5..6.5) {
            val cur = (fullH + fullA).coerceAtLeast(0.5)
            val ratio = (cur * 0.65 + h2hTotal * 0.35) / cur
            fullH *= ratio; fullA *= ratio
        }
        return (fullH * remainingFraction).coerceIn(0.10, 3.20) to
            (fullA * remainingFraction).coerceIn(0.10, 3.00)
    }

    private fun estimateFullMatchTotalFromOdds(
        odds: OddsSnapshot,
        pH: Double,
        pD: Double,
        pA: Double,
    ): Double {
        val over = odds.over25Odd
        val under = odds.under25Odd
        val targetOverProb: Double? = when {
            over != null && under != null && over in 1.08..6.0 && under in 1.08..6.0 -> {
                val pO = 1.0 / over
                val pU = 1.0 / under
                pO / (pO + pU)
            }
            over != null && over in 1.08..6.0 -> (1.0 / over) * 0.94
            under != null && under in 1.08..6.0 -> 1.0 - ((1.0 / under) * 0.94)
            else -> null
        }
        if (targetOverProb != null) {
            var best = 2.60
            var minDiff = Double.MAX_VALUE
            for (step in 10..48) {
                val cand = step / 10.0
                val pOver = 1.0 - exp(-cand) * (1.0 + cand + (cand * cand) / 2.0)
                val diff = abs(pOver - targetOverProb)
                if (diff < minDiff) {
                    minDiff = diff; best = cand
                }
            }
            return best
        }
        val imbalance = abs(pH - pA)
        val drawFactor = (0.32 - pD).coerceIn(-0.12, 0.16)
        return (2.52 + drawFactor * 3.1 + imbalance * 0.45).coerceIn(1.95, 3.70)
    }

    private fun solveTeamExpectations(
        baseHome: Int,
        baseAway: Int,
        targetRemainingTotal: Double,
        pH: Double,
        pD: Double,
        pA: Double,
    ): Pair<Double, Double> {
        var bestAlpha = 0.5
        var bestErr = Double.MAX_VALUE
        for (step in 10..90 step 2) {
            val alpha = step / 100.0
            val lH = targetRemainingTotal * alpha
            val lA = targetRemainingTotal * (1.0 - alpha)
            val (sH, sD, sA) = simulateOutcomes(baseHome, baseAway, lH, lA)
            val err = abs(sH - pH) + abs(sD - pD) + abs(sA - pA)
            if (err < bestErr) {
                bestErr = err; bestAlpha = alpha
            }
        }
        return (targetRemainingTotal * bestAlpha) to (targetRemainingTotal * (1.0 - bestAlpha))
    }

    private fun simulateOutcomes(
        baseHome: Int,
        baseAway: Int,
        lamH: Double,
        lamA: Double,
    ): Triple<Double, Double, Double> {
        val hD = poissonGrid(lamH)
        val aD = poissonGrid(lamA)
        var wH = 0.0; var d = 0.0; var wA = 0.0
        for (i in 0..MAX_GOAL_GRID) {
            for (j in 0..MAX_GOAL_GRID) {
                val p = hD[i] * aD[j]
                val fh = baseHome + i
                val fa = baseAway + j
                when {
                    fh > fa -> wH += p
                    fh == fa -> d += p
                    else -> wA += p
                }
            }
        }
        return Triple(wH, d, wA)
    }

    fun overNGoalsProb(
        targetGoals: Int,
        baseHome: Int,
        baseAway: Int,
        lamH: Double,
        lamA: Double,
    ): Double {
        val hD = poissonGrid(lamH.coerceIn(0.05, 4.0))
        val aD = poissonGrid(lamA.coerceIn(0.05, 4.0))
        var sum = 0.0
        for (i in 0..MAX_GOAL_GRID) {
            for (j in 0..MAX_GOAL_GRID) {
                if (baseHome + baseAway + i + j >= targetGoals) sum += hD[i] * aD[j]
            }
        }
        return sum
    }

    fun poissonGrid(rate: Double): DoubleArray {
        val safeRate = rate.coerceIn(0.01, 6.0)
        val result = DoubleArray(MAX_GOAL_GRID + 1)
        val baseExp = exp(-safeRate)
        var fact = 1.0
        var total = 0.0
        for (k in 0..MAX_GOAL_GRID) {
            if (k > 0) fact *= k.toDouble()
            val p = baseExp * safeRate.pow(k) / fact
            result[k] = p
            total += p
        }
        if (total > 0.0) {
            for (k in 0..MAX_GOAL_GRID) result[k] /= total
        }
        return result
    }
}
