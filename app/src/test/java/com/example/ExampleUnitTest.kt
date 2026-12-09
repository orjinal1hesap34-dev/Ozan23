package com.example

import com.example.data.local.MatchRadarEntity
import com.example.data.local.MatchRadarRepository
import com.example.data.local.RadarSettings
import com.example.engine.AnalysisMode
import com.example.engine.HistoryFormSnapshot
import com.example.engine.LiveStatsSnapshot
import com.example.engine.MasterDecisionEngine
import com.example.engine.MatchPeriod
import com.example.engine.OddsSnapshot
import com.example.engine.SquadAndWeatherContext
import com.example.engine.WeatherType
import com.example.scanner.DetectedScanType
import com.example.scanner.HistoryFormRobot
import com.example.scanner.HybridScreenScanner
import com.example.scanner.OcrTextParsers
import com.example.scanner.OddsScannerRobot
import com.example.scanner.ScanSource
import com.example.scanner.ScanTargetMode
import com.example.scanner.SmartScanClassifier
import com.example.scanner.StatsScannerRobot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class ExampleUnitTest {

    @Test
    fun oddsScannerRobot_extractsTeamsMinuteScoreOddsAndPeriod() {
        val sample = """
            Canlı 2. Yarı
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
        assertEquals("SECOND_HALF", parsed?.matchPeriod)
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

        assertEquals("FIRST_HALF", OcrTextParsers.extractMatchPeriod("28' 1. yari 1 - 0", 28))
        assertEquals("FIRST_HALF", OcrTextParsers.extractMatchPeriod("1.Y 24' 0 - 0", 24))
        assertEquals(45, OcrTextParsers.extractMinute("45+2' 1.Y 1 - 0"))
        assertEquals("FIRST_HALF", OcrTextParsers.extractMatchPeriod("45+2' 1.Y 1 - 0", 45))
        assertEquals("HALF_TIME", OcrTextParsers.extractMatchPeriod("devre arasi 1 - 0", 45))
        assertEquals("HALF_TIME", OcrTextParsers.extractMatchPeriod("iy 1 - 0", 45))
        assertEquals("SECOND_HALF", OcrTextParsers.extractMatchPeriod("2.Y 67' 2 - 1", 67))
        assertEquals("PRE_MATCH", OcrTextParsers.extractMatchPeriod("bugun 20:00", 0))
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
        assertEquals("SECOND_HALF", parsed?.matchPeriod)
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
    fun historyFormRobot_parsesFormGoalAndCornerAveragesH2hAndWeather() {
        val historySample = """
            Galatasaray - Fenerbahçe
            Son 5 Maç Form: G-G-B-G-G / M-B-G-M-B
            İç Saha Gol Ort: 2.30 / 0.80
            Deplasman Gol Ort: 1.40 / 1.10
            Korner Ort: 6.40 - 4.30
            H2H Korner Ort: 10.80
            Aralarındaki Maçlar
            Galatasaray 2 - 1 Fenerbahçe
            Fenerbahçe 1 - 1 Galatasaray
            Galatasaray 3 - 0 Fenerbahçe
            Hava: Yoğun Yağmur ve ağır zemin
            Deplasman As Golcü Sakat
        """.trimIndent()

        val parsed = HistoryFormRobot.parseHistoryText(historySample)
        assertNotNull(parsed)
        assertEquals("G-G-B-G-G", parsed?.homeFormText)
        assertEquals("M-B-G-M-B", parsed?.awayFormText)
        assertEquals(2.30, parsed?.homeAvgGoalsScored ?: 0.0, 0.01)
        assertEquals(0.80, parsed?.homeAvgGoalsConceded ?: 0.0, 0.01)
        assertEquals(6.40, parsed?.homeAvgCorners ?: 0.0, 0.01)
        assertEquals(4.30, parsed?.awayAvgCorners ?: 0.0, 0.01)
        assertEquals(10.80, parsed?.h2hAvgCorners ?: 0.0, 0.01)
        assertEquals(3, parsed?.h2hMatchesCount)
        assertEquals("RAINY_HEAVY", parsed?.detectedWeatherCode)
        assertEquals(1, parsed?.awayAttackerMissingHint)
    }

    @Test
    fun masterDecisionEngine_handlesFusionSharpDropRecentShotsAndHybridScan() {
        val oddsOnly = MatchRadarEntity(
            matchKey = "odds_only",
            homeTeam = "Beşiktaş",
            awayTeam = "Trabzonspor",
            minute = 55,
            homeScore = 2,
            awayScore = 1,
            isLive = true,
            matchPeriod = "SECOND_HALF",
            hasOddsData = true,
            openingHomeOdd = 2.10,
            openingDrawOdd = 3.40,
            openingAwayOdd = 3.20,
            currentHomeOdd = 1.85,
            currentDrawOdd = 3.50,
            currentAwayOdd = 3.90,
            homeDropPercent = 11.9,
            hasSharpDropAlert = true,
        )
        val oddsRes = MasterDecisionEngine.analyze(oddsOnly)
        assertEquals(AnalysisMode.ODDS_ONLY, oddsRes.analysisMode)
        assertTrue(oddsRes.sharpDropAlert)
        assertEquals(100, oddsRes.trueHomePct + oddsRes.trueDrawPct + oddsRes.trueAwayPct)
        assertTrue(oddsRes.allActivePicks.size >= 8)

        val statsOnly = MatchRadarEntity(
            matchKey = "stats_only",
            homeTeam = "Arsenal",
            awayTeam = "Chelsea",
            minute = 60,
            homeScore = 0,
            awayScore = 0,
            isLive = true,
            matchPeriod = "SECOND_HALF",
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
        val statsRes = MasterDecisionEngine.analyze(statsOnly)
        assertEquals(AnalysisMode.STATS_ONLY, statsRes.analysisMode)
        assertTrue(statsRes.trueHomePct > statsRes.trueAwayPct)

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
        val fusionRes = MasterDecisionEngine.analyze(fusionMatch)
        assertEquals(AnalysisMode.FUSION_COMBINED, fusionRes.analysisMode)
        assertTrue("Expected value opportunity", fusionRes.valueOpportunities.isNotEmpty())
        assertTrue(fusionRes.homeThreePlusPct in 1..99)
        assertTrue(fusionRes.awayThreePlusPct in 1..99)

        val shotsBurstRes = MasterDecisionEngine.analyze(
            fusionMatch.copy(recentShotsDelta = 6),
        )
        assertTrue(
            shotsBurstRes.expectedRemainingHomeGoals > fusionRes.expectedRemainingHomeGoals,
        )

        val hybridParsed = HybridScreenScanner.parseTextForMode(
            rawText = "Galatasaray 1 - 0 Fenerbahçe\n62'\nMS1 1.75 MS0 3.50 MS2 4.60",
            mode = ScanTargetMode.AUTO,
            source = ScanSource.ACCESSIBILITY,
        )
        assertNotNull(hybridParsed)
        assertEquals(ScanSource.ACCESSIBILITY, hybridParsed?.source)
        assertEquals(1.75, hybridParsed?.oddsData?.homeOdd ?: 0.0, 0.001)
    }

    @Test
    fun halfTimeNextGoalEngine_strictlySeparatesFirstHalfAndSecondHalf() {
        val odds = OddsSnapshot(
            homeTeam = "Galatasaray",
            awayTeam = "Fenerbahçe",
            openingHomeOdd = 2.00,
            openingDrawOdd = 3.40,
            openingAwayOdd = 3.60,
            currentHomeOdd = 1.80,
            currentDrawOdd = 3.40,
            currentAwayOdd = 4.10,
        )
        val history = HistoryFormSnapshot(
            homeAvgGoalsScored = 2.1,
            awayAvgGoalsScored = 1.4,
            homeAvgCorners = 6.2,
            awayAvgCorners = 4.6,
            hasHistoryData = true,
        )

        // 1st Half: ONLY "1. Yarıda" picks allowed, zero "2. Yarıda"
        val firstHalfReport = MasterDecisionEngine.analyze(
            odds = odds,
            stats = LiveStatsSnapshot(
                period = MatchPeriod.FIRST_HALF,
                minute = 28,
                homeGoals = 1,
                awayGoals = 0,
                homeShots = 9,
                awayShots = 3,
                homeShotsOnTarget = 4,
                awayShotsOnTarget = 1,
                recentShotsDelta = 4,
                hasStatsData = true,
            ),
            history = history,
            squadWeather = SquadAndWeatherContext(homePressure = true),
        )
        assertTrue(
            "1. Yarıda pick must appear during FIRST_HALF",
            firstHalfReport.allActivePicks.any { it.pickLabel.startsWith("1. Yarıda") },
        )
        assertFalse(
            "2. Yarıda pick must NOT appear during FIRST_HALF",
            firstHalfReport.allActivePicks.any { it.pickLabel.startsWith("2. Yarıda") },
        )

        // Half-Time & Second Half (68' late fatigue + trailing home): 1st half completely closed
        listOf(
            LiveStatsSnapshot(period = MatchPeriod.HALF_TIME, minute = 45, homeGoals = 0, awayGoals = 1, hasStatsData = true),
            LiveStatsSnapshot(period = MatchPeriod.SECOND_HALF, minute = 72, homeGoals = 0, awayGoals = 1, homeShots = 14, awayShots = 6, recentShotsDelta = 5, hasStatsData = true),
        ).forEach { stats ->
            val report = MasterDecisionEngine.analyze(
                odds = odds,
                stats = stats,
                history = history,
                squadWeather = SquadAndWeatherContext(homePressure = true),
            )
            assertFalse(
                "No pick starting with '1. Yarıda' may appear in ${stats.period}",
                report.allActivePicks.any {
                    it.pickLabel.startsWith("1. Yarıda") || it.marketTitle.startsWith("1. Yarıda")
                },
            )
            assertTrue(
                "2. Yarıda pick must appear in ${stats.period}",
                report.allActivePicks.any { it.pickLabel.startsWith("2. Yarıda") },
            )
        }

        // Verify 1st-half corner pressure + sharp odds drop affects 1st-half next goal probability
        val calm1H = MasterDecisionEngine.analyze(
            odds = odds.copy(openingHomeOdd = 2.00, currentHomeOdd = 2.00),
            stats = LiveStatsSnapshot(
                period = MatchPeriod.FIRST_HALF,
                minute = 25,
                homeCorners = 1,
                awayCorners = 1,
                homeShotsOnTarget = 1,
                awayShotsOnTarget = 1,
                hasStatsData = true,
            ),
            history = history,
            squadWeather = SquadAndWeatherContext(),
        )
        val pressing1H = MasterDecisionEngine.analyze(
            odds = odds, // 10% drop on home
            stats = LiveStatsSnapshot(
                period = MatchPeriod.FIRST_HALF,
                minute = 25,
                homeCorners = 7,
                awayCorners = 0,
                homeShotsOnTarget = 5,
                awayShotsOnTarget = 0,
                recentShotsDelta = 4,
                hasStatsData = true,
            ),
            history = history,
            squadWeather = SquadAndWeatherContext(homePressure = true),
        )
        val calm1HPick = calm1H.allActivePicks.first { it.id == "ht_1st_next_goal" }
        val pressing1HPick = pressing1H.allActivePicks.first { it.id == "ht_1st_next_goal" }
        assertTrue(pressing1HPick.pickLabel.contains("Galatasaray"))
        assertTrue(pressing1HPick.confidenceScore >= calm1HPick.confidenceScore)

        // Verify 2nd-half red card + 65+ fatigue shifts next goal edge to 11-man side
        val red2HReport = MasterDecisionEngine.analyze(
            odds = odds,
            stats = LiveStatsSnapshot(
                period = MatchPeriod.SECOND_HALF,
                minute = 74,
                homeGoals = 1,
                awayGoals = 1,
                awayRedCards = 1,
                recentShotsDelta = 5,
                hasStatsData = true,
            ),
            history = history,
            squadWeather = SquadAndWeatherContext(awayRedCard = true, homePressure = true),
        )
        val red2HPick = red2HReport.allActivePicks.first { it.id == "ht_2nd_next_goal" }
        assertTrue(red2HPick.pickLabel.contains("Galatasaray"))
    }

    @Test
    fun liveMarketFilter_hidesRealizedGoalBttsAndPlainReasonHasZeroJargon() {
        val bannedTerms = listOf(
            "poisson", "lambda", "λ", "marj", "overround",
            "xg", "zımni", "zimni", "implied", "regresyon", "füzyon",
        )

        val oneOne = MatchRadarEntity(
            matchKey = "filter_1_1",
            homeTeam = "Galatasaray",
            awayTeam = "Beşiktaş",
            minute = 64,
            homeScore = 1,
            awayScore = 1,
            isLive = true,
            matchPeriod = "SECOND_HALF",
            hasOddsData = true,
            openingHomeOdd = 2.10,
            openingDrawOdd = 3.10,
            openingAwayOdd = 3.40,
            currentHomeOdd = 2.10,
            currentDrawOdd = 3.10,
            currentAwayOdd = 3.40,
        )
        val res11 = MasterDecisionEngine.analyze(oneOne)
        val ids11 = res11.allActivePicks.map { it.id }.toSet()
        assertTrue("1.5 Gol should be hidden at 1-1", "goal_ou15" !in ids11)
        assertTrue("KG should be hidden at 1-1", "goal_btts" !in ids11)
        assertTrue("Home scores hidden at 1-1", "goal_home_scores" !in ids11)
        assertTrue("Away scores hidden at 1-1", "goal_away_scores" !in ids11)
        assertTrue("2.5 Gol visible at 1-1", "goal_ou25" in ids11)
        assertTrue("3.5 Gol visible at 1-1", "goal_ou35" in ids11)
        assertTrue(res11.topRecommendation.id in ids11)

        // Jargon check across every pick's plainReason, valueOpportunities, squad notes, and plainSummary
        val allTexts = res11.allActivePicks.map { it.plainReason } +
            res11.valueOpportunities.flatMap { listOf(it.title, it.plainDetail) } +
            res11.squadWeatherAdjustment.plainNotes +
            res11.plainSummary +
            res11.analysisMode.displayName
        for (text in allTexts) {
            val lower = text.lowercase(Locale("tr", "TR"))
            for (term in bannedTerms) {
                assertFalse("Banned jargon '$term' found in: $text", lower.contains(term))
            }
        }

        val threeZero = oneOne.copy(homeScore = 3, awayScore = 0)
        val res30 = MasterDecisionEngine.analyze(threeZero)
        val ids30 = res30.allActivePicks.map { it.id }.toSet()
        assertTrue("1.5 Gol hidden at 3-0", "goal_ou15" !in ids30)
        assertTrue("2.5 Gol hidden at 3-0", "goal_ou25" !in ids30)
        assertTrue("Home 3+ hidden at 3-0", "goal_home_3plus" !in ids30)
        assertTrue("Home scores hidden at 3-0", "goal_home_scores" !in ids30)
        assertTrue("Away scores still visible at 3-0", "goal_away_scores" in ids30)
        assertTrue("KG still visible at 3-0", "goal_btts" in ids30)
        assertTrue("3.5 Gol still visible at 3-0", "goal_ou35" in ids30)
        assertEquals(false, res30.showHomeThreePlus)
        assertEquals(true, res30.showAwayThreePlus)
    }

    @Test
    fun squadAndWeatherEngine_appliesWeatherAndAbsenceMultipliers() {
        val base = MatchRadarEntity(
            matchKey = "sw_test",
            homeTeam = "Ev",
            awayTeam = "Dep",
            hasOddsData = true,
            openingHomeOdd = 2.00,
            openingDrawOdd = 3.30,
            openingAwayOdd = 3.60,
            currentHomeOdd = 2.00,
            currentDrawOdd = 3.30,
            currentAwayOdd = 3.60,
        )
        val normalReport = MasterDecisionEngine.analyze(base)
        val rainReport = MasterDecisionEngine.analyze(
            base.copy(
                homeMissingAttacker = 1,
                homeMissingDefenseGk = 1,
                weatherCondition = WeatherType.RAINY_HEAVY.code,
            ),
        )
        assertTrue(rainReport.expectedRemainingHomeGoals < normalReport.expectedRemainingHomeGoals)
        assertTrue(rainReport.projectedThrowIns > normalReport.projectedThrowIns)
        assertTrue(rainReport.redCardRiskPct > normalReport.redCardRiskPct)
    }

    @Test
    fun radarSettings_defaultsToManualScanOnly() {
        val defaults = RadarSettings()
        assertEquals(false, defaults.autoScanEnabled)
        assertEquals(5, defaults.autoScanIntervalSec)
        assertEquals(true, defaults.soundEnabled)
        assertEquals(true, defaults.vibrationEnabled)
        assertEquals(true, defaults.preferAccessibility)
    }
}
