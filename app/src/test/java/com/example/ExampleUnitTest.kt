package com.example

import com.example.data.local.MatchRadarEntity
import com.example.data.local.MatchRadarRepository
import com.example.engine.MasterAnalyzer
import com.example.scanner.ScreenScanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun parseScreenText_extractsTeamsMinuteScoreOddsAndSideMarkets() {
        val sample = """
            Canlı
            Galatasaray 2 - 1 Fenerbahçe
            67'
            MS1 1.65  MS0 3.80  MS2 4.90
            2.5 Üst 1.55
            Korner 9.5 Üst 1.85
            Kornerler: 5 - 3
            Taç 39.5 Üst 1.80
            Kırmızı Kart Var 4.10
            Sarı Kart: 3 - 2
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
        assertEquals(9.5, parsed?.cornerLine ?: 0.0, 0.001)
        assertEquals(1.85, parsed?.cornerOverOdd ?: 0.0, 0.001)
        assertEquals(5, parsed?.liveHomeCorners)
        assertEquals(3, parsed?.liveAwayCorners)
        assertEquals(39.5, parsed?.throwInLine ?: 0.0, 0.001)
        assertEquals(4.10, parsed?.redCardYesOdd ?: 0.0, 0.001)
        assertEquals(5, parsed?.liveYellowCards)
    }

    @Test
    fun calcDropPercent_flagsEightPercentDrop() {
        val drop = MatchRadarRepository.calcDropPercent(baselineOdd = 2.00, currentOdd = 1.80)
        assertEquals(10.0, drop, 0.01)
        assertTrue(drop >= MatchRadarRepository.SHARP_DROP_THRESHOLD_PERCENT)
    }

    @Test
    fun masterAnalyzer_runsAllFiveRobotsAndRanksByConfidence() {
        val base = MatchRadarEntity(
            matchKey = "test_key",
            homeTeam = "Beşiktaş",
            awayTeam = "Trabzonspor",
            minute = 55,
            homeScore = 2,
            awayScore = 1,
            isLive = true,
            openingHomeOdd = 2.10,
            openingDrawOdd = 3.40,
            openingAwayOdd = 3.20,
            previousHomeOdd = 2.10,
            previousDrawOdd = 3.40,
            previousAwayOdd = 3.20,
            currentHomeOdd = 1.85,
            currentDrawOdd = 3.50,
            currentAwayOdd = 3.90,
            liveHomeCorners = 5,
            liveAwayCorners = 4,
            liveYellowCards = 4,
            homeDropPercent = 11.9,
            hasSharpDropAlert = true,
        )

        val master = MasterAnalyzer.analyze(base)
        assertEquals(100, master.matchResult.trueHomePct + master.matchResult.trueDrawPct + master.matchResult.trueAwayPct)
        assertTrue(master.allRankedPredictions.size >= 11)
        assertEquals(master.allRankedPredictions.first().id, master.topFeaturedPick.id)
        assertTrue(master.topFeaturedPick.confidenceScore in 0..100)

        val homeRedMaster = MasterAnalyzer.analyze(base.copy(homeMissingOrRedCard = true))
        assertTrue(homeRedMaster.goals.lambdaHomeRemaining < master.goals.lambdaHomeRemaining)
        assertTrue(homeRedMaster.goals.lambdaAwayRemaining > master.goals.lambdaAwayRemaining)
        assertTrue(homeRedMaster.cards.redCardRiskPct > master.cards.redCardRiskPct)
    }
}
