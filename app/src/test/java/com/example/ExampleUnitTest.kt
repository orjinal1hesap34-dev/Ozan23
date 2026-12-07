package com.example

import com.example.data.local.MatchRadarEntity
import com.example.data.local.MatchRadarRepository
import com.example.engine.AnalysisMode
import com.example.engine.FusionAnalyzer
import com.example.scanner.DetectedScanType
import com.example.scanner.OddsScannerRobot
import com.example.scanner.SmartScanClassifier
import com.example.scanner.StatsScannerRobot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun oddsScannerRobot_extractsTeamsMinuteScoreOddsAndSideMarkets() {
        val sample = """
            Canlı
            Galatasaray 2 - 1 Fenerbahçe
            67'
            MS1 1.65  MS0 3.80  MS2 4.90
            2.5 Üst 1.55  2.5 Alt 2.25
            KG Var 1.60  KG Yok 2.15
            Korner 9.5 Üst 1.85
            Taç 39.5 Üst 1.80
            Kırmızı Kart Var 4.10
        """.trimIndent()

        val parsed = OddsScannerRobot.parseOddsText(sample)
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
        assertEquals(2.25, parsed?.under25Odd ?: 0.0, 0.001)
        assertEquals(1.60, parsed?.bttsYesOdd ?: 0.0, 0.001)
        assertEquals(9.5, parsed?.cornerLine ?: 0.0, 0.001)
        assertEquals(1.85, parsed?.cornerOverOdd ?: 0.0, 0.001)
        assertEquals(39.5, parsed?.throwInLine ?: 0.0, 0.001)
        assertEquals(4.10, parsed?.redCardYesOdd ?: 0.0, 0.001)
        assertEquals(DetectedScanType.ODDS, SmartScanClassifier.detectType(sample))
    }

    @Test
    fun statsScannerRobot_extractsPossessionShotsAttacksCornersFoulsCardsXgAndForm() {
        val statsSample = """
            Canlı İstatistikler
            Galatasaray 1 - 1 Fenerbahçe
            58'
            Topla Oynama: %64 - %36
            Toplam Şut: 16 - 5
            İsabetli Şut: 8 - 2
            Tehlikeli Atak: 62 - 21
            Korner: 8 - 2
            Faul: 12 - 15
            Sarı Kart: 2 - 3
            Kırmızı Kart: 0 - 0
            xG: 2.15 - 0.55
            Son 5 Maç: G-G-B-G-G / M-B-G-M-B
        """.trimIndent()

        val parsed = StatsScannerRobot.parseStatsText(statsSample)
        assertNotNull(parsed)
        assertEquals("Galatasaray", parsed?.homeTeam)
        assertEquals("Fenerbahçe", parsed?.awayTeam)
        assertEquals(58, parsed?.minute)
        assertEquals(64, parsed?.homePossessionPct)
        assertEquals(36, parsed?.awayPossessionPct)
        assertEquals(16, parsed?.homeShots)
        assertEquals(5, parsed?.awayShots)
        assertEquals(8, parsed?.homeShotsOnTarget)
        assertEquals(2, parsed?.awayShotsOnTarget)
        assertEquals(62, parsed?.homeDangerousAttacks)
        assertEquals(21, parsed?.awayDangerousAttacks)
        assertEquals(8, parsed?.liveHomeCorners)
        assertEquals(2, parsed?.liveAwayCorners)
        assertEquals(12, parsed?.homeFouls)
        assertEquals(15, parsed?.awayFouls)
        assertEquals(2, parsed?.homeYellowCards)
        assertEquals(3, parsed?.awayYellowCards)
        assertEquals(2.15, parsed?.homeXg ?: 0.0, 0.01)
        assertEquals(0.55, parsed?.awayXg ?: 0.0, 0.01)
        assertEquals("G-G-B-G-G", parsed?.homeFormText)
        assertEquals("M-B-G-M-B", parsed?.awayFormText)
        assertEquals(DetectedScanType.STATS, SmartScanClassifier.detectType(statsSample))
    }

    @Test
    fun calcDropPercent_flagsEightPercentDrop() {
        val drop = MatchRadarRepository.calcDropPercent(baselineOdd = 2.00, currentOdd = 1.80)
        assertEquals(10.0, drop, 0.01)
        assertTrue(drop >= MatchRadarRepository.SHARP_DROP_THRESHOLD_PERCENT)
    }

    @Test
    fun fusionAnalyzer_handlesOddsOnlyStatsOnlyAndDetectsContradictionInCombinedMode() {
        val oddsOnly = MatchRadarEntity(
            matchKey = "odds_only",
            homeTeam = "Beşiktaş",
            awayTeam = "Trabzonspor",
            minute = 55,
            homeScore = 2,
            awayScore = 1,
            isLive = true,
            hasOddsData = true,
            hasStatsData = false,
            openingHomeOdd = 2.10,
            openingDrawOdd = 3.40,
            openingAwayOdd = 3.20,
            currentHomeOdd = 1.85,
            currentDrawOdd = 3.50,
            currentAwayOdd = 3.90,
            homeDropPercent = 11.9,
            hasSharpDropAlert = true,
        )
        val oddsRes = FusionAnalyzer.analyze(oddsOnly)
        assertEquals(AnalysisMode.ODDS_ONLY, oddsRes.mode)
        assertEquals(100, oddsRes.matchResult.trueHomePct + oddsRes.matchResult.trueDrawPct + oddsRes.matchResult.trueAwayPct)
        assertTrue(oddsRes.allRankedPredictions.size >= 11)

        val statsOnly = MatchRadarEntity(
            matchKey = "stats_only",
            homeTeam = "Arsenal",
            awayTeam = "Chelsea",
            minute = 60,
            homeScore = 0,
            awayScore = 0,
            isLive = true,
            hasOddsData = false,
            hasStatsData = true,
            homePossessionPct = 66,
            awayPossessionPct = 34,
            homeShots = 17,
            awayShots = 4,
            homeShotsOnTarget = 8,
            awayShotsOnTarget = 1,
            homeDangerousAttacks = 68,
            awayDangerousAttacks = 19,
            liveHomeCorners = 9,
            liveAwayCorners = 2,
            homeXg = 2.35,
            awayXg = 0.42,
        )
        val statsRes = FusionAnalyzer.analyze(statsOnly)
        assertEquals(AnalysisMode.STATS_ONLY, statsRes.mode)
        assertTrue(statsRes.matchResult.trueHomePct > statsRes.matchResult.trueAwayPct)

        // Combined mode where Home strongly dominates stats yet Home odd is still 2.40 (implied ~41.7%)
        val fusionMatch = statsOnly.copy(
            matchKey = "fusion_test",
            hasOddsData = true,
            openingHomeOdd = 2.40,
            openingDrawOdd = 3.20,
            openingAwayOdd = 3.10,
            currentHomeOdd = 2.40,
            currentDrawOdd = 3.20,
            currentAwayOdd = 3.10,
            currentOver25Odd = 2.25,
            cornerOverOdd = 2.10,
        )
        val fusionRes = FusionAnalyzer.analyze(fusionMatch)
        assertEquals(AnalysisMode.FUSION_COMBINED, fusionRes.mode)
        assertTrue("Expected contradiction value alert", fusionRes.valueAlerts.isNotEmpty())
        assertTrue(fusionRes.goals.homeThreePlusPct in 1..99)
        assertTrue(fusionRes.goals.awayThreePlusPct in 1..99)

        val momentumBoosted = FusionAnalyzer.analyze(
            fusionMatch.copy(
                homeShotAttackMomentum = 18.0,
                oddsDropVelocityPct = 7.5,
                oddsTrendTeam = 1,
                momentumSummary = "MS1 -%7.5 son tarama hızı",
            ),
        )
        assertTrue(momentumBoosted.goals.lambdaHomeRemaining > fusionRes.goals.lambdaHomeRemaining)
        assertTrue(momentumBoosted.tacticalSummary.contains("İvme:"))

        val hybridParsed = com.example.scanner.HybridScreenScanner.parseTextForMode(
            rawText = "Galatasaray 1 - 0 Fenerbahçe\n62'\nMS1 1.75 MS0 3.50 MS2 4.60",
            mode = com.example.scanner.ScanTargetMode.AUTO,
            source = com.example.scanner.ScanSource.ACCESSIBILITY,
        )
        assertNotNull(hybridParsed)
        assertEquals(com.example.scanner.ScanSource.ACCESSIBILITY, hybridParsed?.source)
        assertEquals(1.75, hybridParsed?.oddsData?.homeOdd ?: 0.0, 0.001)
    }

    @Test
    fun radarSettings_defaultsToManualScanOnly() {
        val defaults = com.example.data.local.RadarSettings()
        assertEquals(false, defaults.autoScanEnabled)
        assertEquals(5, defaults.autoScanIntervalSec)
        assertEquals(true, defaults.soundEnabled)
        assertEquals(true, defaults.vibrationEnabled)
        assertEquals(true, defaults.preferAccessibility)
    }
}
