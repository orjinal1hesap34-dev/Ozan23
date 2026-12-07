package com.example.data.local

import com.example.scanner.ScannedMatchData
import kotlinx.coroutines.flow.Flow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

data class MatchScanRecordResult(
    val match: MatchRadarEntity,
    val isFirstScan: Boolean,
    val maxDropPercent: Double,
    val sharpDropTriggered: Boolean,
)

class MatchRadarRepository(
    private val dao: MatchRadarDao,
) {
    val allMatches: Flow<List<MatchRadarEntity>> = dao.observeAllMatches()
    val oddsHistory: Flow<List<OddsHistoryEntity>> = dao.observeOddsHistory()

    suspend fun recordScannedMatch(scanned: ScannedMatchData): MatchScanRecordResult {
        val now = System.currentTimeMillis()
        val matchKey = buildDailyMatchKey(scanned.homeTeam, scanned.awayTeam, now)
        val existing = dao.getMatchByKey(matchKey)

        if (existing == null) {
            val newEntity = MatchRadarEntity(
                matchKey = matchKey,
                homeTeam = scanned.homeTeam,
                awayTeam = scanned.awayTeam,
                minute = scanned.minute,
                homeScore = scanned.homeScore,
                awayScore = scanned.awayScore,
                isLive = scanned.isLive,
                openingHomeOdd = scanned.homeOdd,
                openingDrawOdd = scanned.drawOdd,
                openingAwayOdd = scanned.awayOdd,
                previousHomeOdd = scanned.homeOdd,
                previousDrawOdd = scanned.drawOdd,
                previousAwayOdd = scanned.awayOdd,
                currentHomeOdd = scanned.homeOdd,
                currentDrawOdd = scanned.drawOdd,
                currentAwayOdd = scanned.awayOdd,
                openingOver25Odd = scanned.over25Odd,
                currentOver25Odd = scanned.over25Odd,
                cornerLine = scanned.cornerLine ?: 9.5,
                cornerOverOdd = scanned.cornerOverOdd,
                liveHomeCorners = scanned.liveHomeCorners,
                liveAwayCorners = scanned.liveAwayCorners,
                throwInLine = scanned.throwInLine ?: 39.5,
                throwInOverOdd = scanned.throwInOverOdd,
                redCardYesOdd = scanned.redCardYesOdd,
                liveYellowCards = scanned.liveYellowCards,
                homeDropPercent = 0.0,
                drawDropPercent = 0.0,
                awayDropPercent = 0.0,
                hasSharpDropAlert = false,
                rawScannedSnippet = scanned.rawSnippet,
                firstScannedAt = now,
                lastUpdatedAt = now,
                scanCount = 1,
            )
            dao.upsertMatch(newEntity)
            dao.insertHistory(
                OddsHistoryEntity(
                    matchKey = matchKey,
                    homeTeam = newEntity.homeTeam,
                    awayTeam = newEntity.awayTeam,
                    minute = newEntity.minute,
                    homeScore = newEntity.homeScore,
                    awayScore = newEntity.awayScore,
                    homeOdd = newEntity.currentHomeOdd,
                    drawOdd = newEntity.currentDrawOdd,
                    awayOdd = newEntity.currentAwayOdd,
                    maxDropPercent = 0.0,
                    isSharpDrop = false,
                    recordedAt = now,
                ),
            )
            return MatchScanRecordResult(
                match = newEntity,
                isFirstScan = true,
                maxDropPercent = 0.0,
                sharpDropTriggered = false,
            )
        }

        val oddsChanged =
            abs(existing.currentHomeOdd - scanned.homeOdd) >= 0.005 ||
                abs(existing.currentDrawOdd - scanned.drawOdd) >= 0.005 ||
                abs(existing.currentAwayOdd - scanned.awayOdd) >= 0.005

        val prevHome = if (oddsChanged) existing.currentHomeOdd else existing.previousHomeOdd
        val prevDraw = if (oddsChanged) existing.currentDrawOdd else existing.previousDrawOdd
        val prevAway = if (oddsChanged) existing.currentAwayOdd else existing.previousAwayOdd

        val homeDropFromOpen = calcDropPercent(existing.openingHomeOdd, scanned.homeOdd)
        val drawDropFromOpen = calcDropPercent(existing.openingDrawOdd, scanned.drawOdd)
        val awayDropFromOpen = calcDropPercent(existing.openingAwayOdd, scanned.awayOdd)

        val homeDropFromPrev = calcDropPercent(prevHome, scanned.homeOdd)
        val drawDropFromPrev = calcDropPercent(prevDraw, scanned.drawOdd)
        val awayDropFromPrev = calcDropPercent(prevAway, scanned.awayOdd)

        val effectiveHomeDrop = maxOf(homeDropFromOpen, homeDropFromPrev)
        val effectiveDrawDrop = maxOf(drawDropFromOpen, drawDropFromPrev)
        val effectiveAwayDrop = maxOf(awayDropFromOpen, awayDropFromPrev)

        val maxDrop = maxOf(effectiveHomeDrop, effectiveDrawDrop, effectiveAwayDrop)
        val sharpDrop = maxDrop >= SHARP_DROP_THRESHOLD_PERCENT

        val updated = existing.copy(
            minute = maxOf(existing.minute, scanned.minute),
            homeScore = scanned.homeScore,
            awayScore = scanned.awayScore,
            isLive = scanned.isLive || existing.isLive,
            previousHomeOdd = prevHome,
            previousDrawOdd = prevDraw,
            previousAwayOdd = prevAway,
            currentHomeOdd = scanned.homeOdd,
            currentDrawOdd = scanned.drawOdd,
            currentAwayOdd = scanned.awayOdd,
            openingOver25Odd = existing.openingOver25Odd ?: scanned.over25Odd,
            currentOver25Odd = scanned.over25Odd ?: existing.currentOver25Odd,
            cornerLine = scanned.cornerLine ?: existing.cornerLine,
            cornerOverOdd = scanned.cornerOverOdd ?: existing.cornerOverOdd,
            liveHomeCorners = scanned.liveHomeCorners ?: existing.liveHomeCorners,
            liveAwayCorners = scanned.liveAwayCorners ?: existing.liveAwayCorners,
            throwInLine = scanned.throwInLine ?: existing.throwInLine,
            throwInOverOdd = scanned.throwInOverOdd ?: existing.throwInOverOdd,
            redCardYesOdd = scanned.redCardYesOdd ?: existing.redCardYesOdd,
            liveYellowCards = maxOf(existing.liveYellowCards, scanned.liveYellowCards),
            homeDropPercent = effectiveHomeDrop,
            drawDropPercent = effectiveDrawDrop,
            awayDropPercent = effectiveAwayDrop,
            hasSharpDropAlert = sharpDrop || existing.hasSharpDropAlert,
            rawScannedSnippet = scanned.rawSnippet,
            lastUpdatedAt = now,
            scanCount = existing.scanCount + 1,
        )

        dao.upsertMatch(updated)
        dao.insertHistory(
            OddsHistoryEntity(
                matchKey = matchKey,
                homeTeam = updated.homeTeam,
                awayTeam = updated.awayTeam,
                minute = updated.minute,
                homeScore = updated.homeScore,
                awayScore = updated.awayScore,
                homeOdd = updated.currentHomeOdd,
                drawOdd = updated.currentDrawOdd,
                awayOdd = updated.currentAwayOdd,
                maxDropPercent = maxDrop,
                isSharpDrop = sharpDrop,
                recordedAt = now,
            ),
        )

        return MatchScanRecordResult(
            match = updated,
            isFirstScan = false,
            maxDropPercent = maxDrop,
            sharpDropTriggered = sharpDrop,
        )
    }

    suspend fun updateTacticalFlags(
        matchKey: String,
        homeRed: Boolean,
        awayRed: Boolean,
        homeInjury: Boolean,
        awayInjury: Boolean,
        homePressure: Boolean,
        awayPressure: Boolean,
    ) {
        dao.updateTacticalFlags(
            matchKey = matchKey,
            homeRed = homeRed,
            awayRed = awayRed,
            homeInjury = homeInjury,
            awayInjury = awayInjury,
            homePressure = homePressure,
            awayPressure = awayPressure,
        )
    }

    suspend fun deleteMatch(matchKey: String) {
        dao.deleteMatch(matchKey)
        dao.deleteHistoryForMatch(matchKey)
    }

    companion object {
        const val SHARP_DROP_THRESHOLD_PERCENT = 8.0

        fun calcDropPercent(baselineOdd: Double, currentOdd: Double): Double {
            if (baselineOdd <= 1.0 || currentOdd <= 1.0) return 0.0
            return ((baselineOdd - currentOdd) / baselineOdd) * 100.0
        }

        fun buildDailyMatchKey(homeTeam: String, awayTeam: String, timestampMs: Long): String {
            val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(timestampMs))
            return "${normalizeTeamName(homeTeam)}__vs__${normalizeTeamName(awayTeam)}__$day"
        }

        private fun normalizeTeamName(name: String): String {
            val tr = Locale.forLanguageTag("tr-TR")
            return name
                .lowercase(tr)
                .replace('ç', 'c')
                .replace('ğ', 'g')
                .replace('ı', 'i')
                .replace('ö', 'o')
                .replace('ş', 's')
                .replace('ü', 'u')
                .replace(Regex("[^a-z0-9]"), "")
        }
    }
}
