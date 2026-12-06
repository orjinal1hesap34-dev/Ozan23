package com.example

import com.example.data.local.MatchRadarEntity
import com.example.data.local.MatchRadarRepository
import com.example.engine.PredictionEngine
import com.example.scanner.ScreenScanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun parseScreenText_extractsTeamsMinuteScoreAndOdds() {
        val sample = """
            Canlı
            Galatasaray 2 - 1 Fenerbahçe
            67'
            MS1 1.65  MS0 3.80  MS2 4.90
            2.5 Üst 1.55
        """.trimIndent()

        val parsed = ScreenScanner.parseScreenText(sample)
        assertNotNull(parsed)
        assertEquals("Galatasaray", parsed?.homeTeam)
        assertEquals("Fenerbahçe", parsed?.awayTeam)
        assertEquals(67, parsed?.minute)
        assertEquals(2, parsed?.homeScore)
        assertEquals(1, parsed?.awayScore)
        assertEquals(1.65, parsed?.homeOdd ?: 0.0, 0.001)
        assertEquals(3.80, parsed?.drawOdd ?: 0.0, 0.001)
        assertEquals(4.90, parsed?.awayOdd ?: 0.0, 0.001)
        assertEquals(1.55, parsed?.over25Odd ?: 0.0, 0.001)
    }

    @Test
    fun calcDropPercent_flagsEightPercentDrop() {
        val drop = MatchRadarRepository.calcDropPercent(baselineOdd = 2.00, currentOdd = 1.80)
        assertEquals(10.0, drop, 0.01)
        assertTrue(drop >= MatchRadarRepository.SHARP_DROP_THRESHOLD_PERCENT)
    }

    @Test
    fun predictionEngine_reactsToRedCardImpact() {
        val base = MatchRadarEntity(
            matchKey = "test_key",
            homeTeam = "Beşiktaş",
            awayTeam = "Trabzonspor",
            minute = 55,
            homeScore = 1,
            awayScore = 1,
            isLive = true,
            openingHomeOdd = 2.10,
            openingDrawOdd = 3.40,
            openingAwayOdd = 3.20,
            previousHomeOdd = 2.10,
            previousDrawOdd = 3.40,
            previousAwayOdd = 3.20,
            currentHomeOdd = 1.88,
            currentDrawOdd = 3.50,
            currentAwayOdd = 3.60,
            homeDropPercent = 10.48,
            hasSharpDropAlert = true,
        )

        val baselinePred = PredictionEngine.analyze(base)
        val homeRedPred = PredictionEngine.analyze(base.copy(homeMissingOrRedCard = true))

        assertTrue(baselinePred.confidenceScore in 0..100)
        assertTrue(
            homeRedPred.expectedRemainingHomeGoals < baselinePred.expectedRemainingHomeGoals,
        )
        assertTrue(
            homeRedPred.expectedRemainingAwayGoals > baselinePred.expectedRemainingAwayGoals,
        )
    }
}
