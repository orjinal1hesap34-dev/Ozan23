package com.example.engine

import com.example.data.local.MatchRadarEntity
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt

data class MatchPrediction(
    val impliedHomePct: Int,
    val impliedDrawPct: Int,
    val impliedAwayPct: Int,
    val expectedRemainingHomeGoals: Double,
    val expectedRemainingAwayGoals: Double,
    val projectedTotalGoals: Double,
    val whoScoresLabel: String,
    val nextGoalHomePct: Int,
    val nextGoalAwayPct: Int,
    val noMoreGoalsPct: Int,
    val overUnder25Label: String,
    val over25Pct: Int,
    val bttsLabel: String,
    val bttsYesPct: Int,
    val confidenceScore: Int,
    val tacticalSummary: String,
)

object PredictionEngine {

    private const val MAX_POISSON_GOALS = 7

    fun analyze(match: MatchRadarEntity): MatchPrediction {
        val rawH = 1.0 / match.currentHomeOdd.coerceAtLeast(1.01)
        val rawD = 1.0 / match.currentDrawOdd.coerceAtLeast(1.01)
        val rawA = 1.0 / match.currentAwayOdd.coerceAtLeast(1.01)
        val overround = (rawH + rawD + rawA).coerceAtLeast(0.01)

        val pHome = rawH / overround
        val pDraw = rawD / overround
        val pAway = rawA / overround

        val fullMatchLambdaTotal = estimateFullMatchTotalLambda(
            over25Odd = match.currentOver25Odd,
            pHome = pHome,
            pDraw = pDraw,
            pAway = pAway,
        )

        val remainingFraction = if (match.isLive && match.minute > 0) {
            ((90 - match.minute).coerceIn(4, 90)) / 90.0
        } else {
            1.0
        }

        val scoreDiff = abs(match.homeScore - match.awayScore)
        val liveUrgencyBoost = if (match.isLive && match.minute in 58..86 && scoreDiff <= 1) {
            1.12
        } else {
            1.0
        }

        val targetRemainingTotal = (fullMatchLambdaTotal * remainingFraction * liveUrgencyBoost)
            .coerceIn(0.18, 4.20)

        // Calibrate (lambdaH, lambdaA) so Poisson 1X2 distribution aligns with live market odds
        var bestAlpha = 0.5
        var bestError = Double.MAX_VALUE
        for (step in 10..90 step 2) {
            val alpha = step / 100.0
            val lH = targetRemainingTotal * alpha
            val lA = targetRemainingTotal * (1.0 - alpha)
            val (simH, simD, simA) = simulateOutcomeProbs(
                baseHome = match.homeScore,
                baseAway = match.awayScore,
                lambdaH = lH,
                lambdaA = lA,
            )
            val err = abs(simH - pHome) + abs(simD - pDraw) + abs(simA - pAway)
            if (err < bestError) {
                bestError = err
                bestAlpha = alpha
            }
        }

        var lambdaH = targetRemainingTotal * bestAlpha
        var lambdaA = targetRemainingTotal * (1.0 - bestAlpha)

        // Apply odds drop momentum (smart money signal)
        lambdaH *= when {
            match.homeDropPercent >= 8.0 -> 1.16
            match.homeDropPercent >= 4.0 -> 1.07
            else -> 1.0
        }
        lambdaA *= when {
            match.awayDropPercent >= 8.0 -> 1.16
            match.awayDropPercent >= 4.0 -> 1.07
            else -> 1.0
        }
        if (match.drawDropPercent >= 8.0) {
            lambdaH *= 0.88
            lambdaA *= 0.88
        }

        // Apply user's one-tap tactical flags (Red Card / Missing / Key Injury)
        if (match.homeMissingOrRedCard) {
            lambdaH *= 0.72
            lambdaA *= 1.22
        }
        if (match.awayMissingOrRedCard) {
            lambdaA *= 0.72
            lambdaH *= 1.22
        }
        if (match.keyInjuryImpact) {
            lambdaH *= 0.90
            lambdaA *= 0.90
        }

        lambdaH = lambdaH.coerceIn(0.05, 3.80)
        lambdaA = lambdaA.coerceIn(0.05, 3.80)

        val homeDist = poissonDistribution(lambdaH)
        val awayDist = poissonDistribution(lambdaA)

        var over25Prob = 0.0
        var bttsYesProb = 0.0
        var noMoreGoalsProb = homeDist[0] * awayDist[0]

        for (gH in 0..MAX_POISSON_GOALS) {
            for (gA in 0..MAX_POISSON_GOALS) {
                val p = homeDist[gH] * awayDist[gA]
                val finalH = match.homeScore + gH
                val finalA = match.awayScore + gA
                if (finalH + finalA >= 3) over25Prob += p
                if (finalH >= 1 && finalA >= 1) bttsYesProb += p
            }
        }

        val totalLambda = lambdaH + lambdaA
        val anyGoalProb = (1.0 - noMoreGoalsProb).coerceIn(0.0, 1.0)
        val nextGoalHomeProb = if (totalLambda > 0.0) anyGoalProb * (lambdaH / totalLambda) else 0.0
        val nextGoalAwayProb = if (totalLambda > 0.0) anyGoalProb * (lambdaA / totalLambda) else 0.0

        val over25Pct = (over25Prob * 100.0).roundToInt().coerceIn(1, 99)
        val bttsYesPct = (bttsYesProb * 100.0).roundToInt().coerceIn(1, 99)
        val nextHomePct = (nextGoalHomeProb * 100.0).roundToInt().coerceIn(0, 99)
        val nextAwayPct = (nextGoalAwayProb * 100.0).roundToInt().coerceIn(0, 99)
        val noGoalPct = (100 - nextHomePct - nextAwayPct).coerceIn(0, 99)

        val whoScoresLabel = when {
            noGoalPct >= 52 -> "Gol Beklentisi Düşük (Kısır)"
            nextHomePct - nextAwayPct >= 12 -> "${match.homeTeam} Gol Atar"
            nextAwayPct - nextHomePct >= 12 -> "${match.awayTeam} Gol Atar"
            else -> "Karşılıklı Gol Baskısı"
        }

        val overUnderLabel = if (over25Pct >= 52) "ÜST 2.5" else "ALT 2.5"
        val bttsLabel = if (bttsYesPct >= 52) "KG VAR" else "KG YOK"

        val confidence = computeConfidenceScore(
            match = match,
            pHome = pHome,
            pDraw = pDraw,
            pAway = pAway,
            over25Prob = over25Prob,
            bttsYesProb = bttsYesProb,
            nextHomeProb = nextGoalHomeProb,
            nextAwayProb = nextGoalAwayProb,
        )

        val tacticalSummary = buildTacticalSummary(
            match = match,
            lambdaH = lambdaH,
            lambdaA = lambdaA,
            overUnderLabel = overUnderLabel,
            over25Pct = over25Pct,
            whoScoresLabel = whoScoresLabel,
        )

        return MatchPrediction(
            impliedHomePct = (pHome * 100.0).roundToInt(),
            impliedDrawPct = (pDraw * 100.0).roundToInt(),
            impliedAwayPct = (pAway * 100.0).roundToInt(),
            expectedRemainingHomeGoals = lambdaH,
            expectedRemainingAwayGoals = lambdaA,
            projectedTotalGoals = match.homeScore + match.awayScore + lambdaH + lambdaA,
            whoScoresLabel = whoScoresLabel,
            nextGoalHomePct = nextHomePct,
            nextGoalAwayPct = nextAwayPct,
            noMoreGoalsPct = noGoalPct,
            overUnder25Label = overUnderLabel,
            over25Pct = if (over25Pct >= 52) over25Pct else 100 - over25Pct,
            bttsLabel = bttsLabel,
            bttsYesPct = if (bttsYesPct >= 52) bttsYesPct else 100 - bttsYesPct,
            confidenceScore = confidence,
            tacticalSummary = tacticalSummary,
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
            for (step in 12..46) {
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

        // Draw probability inversely tracks expected total goals; imbalance raises scoring expectation
        val imbalance = abs(pHome - pAway)
        val drawFactor = (0.32 - pDraw).coerceIn(-0.12, 0.16)
        return (2.52 + (drawFactor * 3.1) + (imbalance * 0.45)).coerceIn(1.95, 3.65)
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

    private fun computeConfidenceScore(
        match: MatchRadarEntity,
        pHome: Double,
        pDraw: Double,
        pAway: Double,
        over25Prob: Double,
        bttsYesProb: Double,
        nextHomeProb: Double,
        nextAwayProb: Double,
    ): Int {
        val ouEdge = abs(over25Prob - 0.5) * 2.0
        val bttsEdge = abs(bttsYesProb - 0.5) * 2.0
        val sideEdge = maxOf(pHome, pDraw, pAway)
        val nextGoalEdge = abs(nextHomeProb - nextAwayProb)

        var score = 44.0 + (ouEdge * 22.0) + (bttsEdge * 12.0) + (sideEdge * 18.0) + (nextGoalEdge * 14.0)

        if (match.hasSharpDropAlert) score += 10.0
        if (match.scanCount >= 2) score += 4.0
        if (match.isLive && match.minute in 20..82) score += 4.0
        if (match.homeMissingOrRedCard || match.awayMissingOrRedCard) score += 3.0
        if (match.keyInjuryImpact) score -= 6.0

        return score.roundToInt().coerceIn(18, 96)
    }

    private fun buildTacticalSummary(
        match: MatchRadarEntity,
        lambdaH: Double,
        lambdaA: Double,
        overUnderLabel: String,
        over25Pct: Int,
        whoScoresLabel: String,
    ): String {
        val parts = mutableListOf<String>()
        if (match.hasSharpDropAlert) {
            val maxDrop = maxOf(match.homeDropPercent, match.drawDropPercent, match.awayDropPercent)
            parts += String.format(java.util.Locale.US, "%%%.1f sert oran düşüşü tespit edildi", maxDrop)
        }
        if (match.homeMissingOrRedCard) {
            parts += "${match.homeTeam} eksik/kırmızı cezası uygulandı"
        }
        if (match.awayMissingOrRedCard) {
            parts += "${match.awayTeam} eksik/kırmızı cezası uygulandı"
        }
        if (match.keyInjuryImpact) {
            parts += "kritik sakatlık faktörü hücum λ değerini düşürdü"
        }
        parts += String.format(
            java.util.Locale.US,
            "kalan beklenti λ=%.2f–%.2f ile %s (%%%d) ve %s öne çıkıyor",
            lambdaH,
            lambdaA,
            overUnderLabel,
            over25Pct,
            whoScoresLabel,
        )
        return parts.joinToString("; ").replaceFirstChar { it.uppercase() } + "."
    }
}
