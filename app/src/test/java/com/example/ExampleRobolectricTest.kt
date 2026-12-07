package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.MatchRadarRepository
import com.example.data.local.OranRadarDatabase
import com.example.scanner.ScannedOddsData
import com.example.scanner.ScannedStatsData
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Oran Radar", appName)
    }

    @Test
    fun `repository merges odds and stats scans and triggers 8 percent drop alert`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OranRadarDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = MatchRadarRepository(db.matchRadarDao())

            val opening = repo.recordOddsScan(
                ScannedOddsData(
                    homeTeam = "Galatasaray",
                    awayTeam = "Fenerbahçe",
                    minute = 0,
                    homeScore = 0,
                    awayScore = 0,
                    isLive = false,
                    homeOdd = 2.00,
                    drawOdd = 3.50,
                    awayOdd = 3.60,
                ),
            )
            assertTrue(opening.isFirstScan)
            assertFalse(opening.sharpDropTriggered)
            assertFalse(opening.mergedBothSources)
            assertEquals(2.00, opening.match.openingHomeOdd ?: 0.0, 0.001)

            val statsScan = repo.recordStatsScan(
                ScannedStatsData(
                    homeTeam = "GALATASARAY",
                    awayTeam = "Fenerbahce",
                    minute = 52,
                    homeScore = 1,
                    awayScore = 0,
                    isLive = true,
                    homePossessionPct = 62,
                    awayPossessionPct = 38,
                    homeShotsOnTarget = 7,
                    awayShotsOnTarget = 2,
                ),
            )
            assertTrue(statsScan.mergedBothSources)
            assertTrue(statsScan.match.hasOddsData)
            assertTrue(statsScan.match.hasStatsData)
            assertEquals(62, statsScan.match.homePossessionPct)

            val rescan = repo.recordOddsScan(
                ScannedOddsData(
                    homeTeam = "GALATASARAY",
                    awayTeam = "Fenerbahce",
                    minute = 62,
                    homeScore = 1,
                    awayScore = 1,
                    isLive = true,
                    homeOdd = 1.80,
                    drawOdd = 3.60,
                    awayOdd = 4.20,
                ),
            )
            assertFalse(rescan.isFirstScan)
            assertTrue(rescan.sharpDropTriggered)
            assertTrue(rescan.mergedBothSources)
            assertEquals(10.0, rescan.maxDropPercent, 0.1)
            assertEquals(2.00, rescan.match.openingHomeOdd ?: 0.0, 0.001)
            assertEquals(1.80, rescan.match.currentHomeOdd ?: 0.0, 0.001)
            assertTrue(rescan.match.hasSharpDropAlert)
        } finally {
            db.close()
        }
    }
}
