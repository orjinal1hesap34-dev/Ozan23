package com.example.data.local

import com.example.scanner.ScannedHistoryData
import com.example.scanner.ScannedOddsData
import com.example.scanner.ScannedStatsData
import kotlinx.coroutines.flow.Flow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

data class MatchScanRecordResult(
    val match: MatchRadarEntity,
    val isFirstScan: Boolean,
    val mergedBothSources: Boolean,
    val maxDropPercent: Double,
    val sharpDropTriggered: Boolean,
)

class MatchRadarRepository(
    private val dao: MatchRadarDao,
) {
    val allMatches: Flow<List<MatchRadarEntity>> = dao.observeAllMatches()
    val oddsHistory: Flow<List<OddsHistoryEntity>> = dao.observeOddsHistory()

    suspend fun recordOddsScan(
        scanned: ScannedOddsData,
        sourceLabel: String = "MANUAL",
    ): MatchScanRecordResult {
        val now = System.currentTimeMillis()
        val matchKey = findMatchingKeyOrCreate(scanned.homeTeam, scanned.awayTeam, now)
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
                matchPeriod = scanned.matchPeriod,
                hasOddsData = true,
                hasStatsData = false,
                lastScanSource = sourceLabel,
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
                currentUnder25Odd = scanned.under25Odd,
                bttsYesOdd = scanned.bttsYesOdd,
                bttsNoOdd = scanned.bttsNoOdd,
                cornerLine = scanned.cornerLine ?: 9.5,
                cornerOverOdd = scanned.cornerOverOdd,
                throwInLine = scanned.throwInLine ?: 39.5,
                throwInOverOdd = scanned.throwInOverOdd,
                redCardYesOdd = scanned.redCardYesOdd,
                rawOddsSnippet = scanned.rawSnippet,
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
                    homeOdd = scanned.homeOdd,
                    drawOdd = scanned.drawOdd,
                    awayOdd = scanned.awayOdd,
                    maxDropPercent = 0.0,
                    isSharpDrop = false,
                    recordedAt = now,
                ),
            )
            return MatchScanRecordResult(
                match = newEntity,
                isFirstScan = true,
                mergedBothSources = false,
                maxDropPercent = 0.0,
                sharpDropTriggered = false,
            )
        }

        val hadNoOddsBefore = !existing.hasOddsData
        val openH = existing.openingHomeOdd ?: scanned.homeOdd
        val openD = existing.openingDrawOdd ?: scanned.drawOdd
        val openA = existing.openingAwayOdd ?: scanned.awayOdd

        val currH = existing.currentHomeOdd ?: scanned.homeOdd
        val currD = existing.currentDrawOdd ?: scanned.drawOdd
        val currA = existing.currentAwayOdd ?: scanned.awayOdd

        val oddsChanged = !hadNoOddsBefore && (
            abs(currH - scanned.homeOdd) >= 0.005 ||
                abs(currD - scanned.drawOdd) >= 0.005 ||
                abs(currA - scanned.awayOdd) >= 0.005
            )

        val prevHome = if (hadNoOddsBefore) scanned.homeOdd else if (oddsChanged) currH else (existing.previousHomeOdd ?: currH)
        val prevDraw = if (hadNoOddsBefore) scanned.drawOdd else if (oddsChanged) currD else (existing.previousDrawOdd ?: currD)
        val prevAway = if (hadNoOddsBefore) scanned.awayOdd else if (oddsChanged) currA else (existing.previousAwayOdd ?: currA)

        val effectiveHomeDrop = maxOf(
            calcDropPercent(openH, scanned.homeOdd),
            calcDropPercent(prevHome, scanned.homeOdd),
        )
        val effectiveDrawDrop = maxOf(
            calcDropPercent(openD, scanned.drawOdd),
            calcDropPercent(prevDraw, scanned.drawOdd),
        )
        val effectiveAwayDrop = maxOf(
            calcDropPercent(openA, scanned.awayOdd),
            calcDropPercent(prevAway, scanned.awayOdd),
        )

        val maxDrop = maxOf(effectiveHomeDrop, effectiveDrawDrop, effectiveAwayDrop)
        val sharpDrop = !hadNoOddsBefore && maxDrop >= SHARP_DROP_THRESHOLD_PERCENT

        val recentHistory = dao.getRecentOddsHistoryForMatch(matchKey, limit = 5)
        val latestRecord = recentHistory.firstOrNull()
        val shouldInsertHistory = hadNoOddsBefore ||
            oddsChanged ||
            latestRecord == null ||
            (now - latestRecord.recordedAt >= AUTO_SCAN_HISTORY_DEDUP_MS)

        if (shouldInsertHistory) {
            dao.insertHistory(
                OddsHistoryEntity(
                    matchKey = matchKey,
                    homeTeam = if (existing.homeTeam == "Ev Sahibi" && scanned.homeTeam != "Ev Sahibi") scanned.homeTeam else existing.homeTeam,
                    awayTeam = if (existing.awayTeam == "Deplasman" && scanned.awayTeam != "Deplasman") scanned.awayTeam else existing.awayTeam,
                    minute = maxOf(existing.minute, scanned.minute),
                    homeScore = maxOf(existing.homeScore, scanned.homeScore),
                    awayScore = maxOf(existing.awayScore, scanned.awayScore),
                    homeOdd = scanned.homeOdd,
                    drawOdd = scanned.drawOdd,
                    awayOdd = scanned.awayOdd,
                    maxDropPercent = maxDrop,
                    isSharpDrop = sharpDrop,
                    recordedAt = now,
                ),
            )
        }

        val updatedHistoryWindow = dao.getRecentOddsHistoryForMatch(matchKey, limit = 5)
        val (velocityPct, trendTeam) = computeOddsTrend(updatedHistoryWindow, scanned.homeOdd, scanned.drawOdd, scanned.awayOdd)

        val mergedHome = if (existing.homeTeam == "Ev Sahibi" && scanned.homeTeam != "Ev Sahibi") scanned.homeTeam else existing.homeTeam
        val mergedAway = if (existing.awayTeam == "Deplasman" && scanned.awayTeam != "Deplasman") scanned.awayTeam else existing.awayTeam
        val momentumText = buildMomentumSummary(
            homeTeam = mergedHome,
            awayTeam = mergedAway,
            velocityPct = velocityPct,
            trendTeam = trendTeam,
            homeMom = existing.homeShotAttackMomentum,
            awayMom = existing.awayShotAttackMomentum,
        )

        val updated = existing.copy(
            homeTeam = mergedHome,
            awayTeam = mergedAway,
            minute = maxOf(existing.minute, scanned.minute),
            homeScore = maxOf(existing.homeScore, scanned.homeScore),
            awayScore = maxOf(existing.awayScore, scanned.awayScore),
            isLive = scanned.isLive || existing.isLive,
            matchPeriod = resolveMatchPeriod(existing.matchPeriod, scanned.matchPeriod, maxOf(existing.minute, scanned.minute)),
            hasOddsData = true,
            lastScanSource = sourceLabel,
            openingHomeOdd = openH,
            openingDrawOdd = openD,
            openingAwayOdd = openA,
            previousHomeOdd = prevHome,
            previousDrawOdd = prevDraw,
            previousAwayOdd = prevAway,
            currentHomeOdd = scanned.homeOdd,
            currentDrawOdd = scanned.drawOdd,
            currentAwayOdd = scanned.awayOdd,
            openingOver25Odd = existing.openingOver25Odd ?: scanned.over25Odd,
            currentOver25Odd = scanned.over25Odd ?: existing.currentOver25Odd,
            currentUnder25Odd = scanned.under25Odd ?: existing.currentUnder25Odd,
            bttsYesOdd = scanned.bttsYesOdd ?: existing.bttsYesOdd,
            bttsNoOdd = scanned.bttsNoOdd ?: existing.bttsNoOdd,
            cornerLine = scanned.cornerLine ?: existing.cornerLine,
            cornerOverOdd = scanned.cornerOverOdd ?: existing.cornerOverOdd,
            throwInLine = scanned.throwInLine ?: existing.throwInLine,
            throwInOverOdd = scanned.throwInOverOdd ?: existing.throwInOverOdd,
            redCardYesOdd = scanned.redCardYesOdd ?: existing.redCardYesOdd,
            homeDropPercent = effectiveHomeDrop,
            drawDropPercent = effectiveDrawDrop,
            awayDropPercent = effectiveAwayDrop,
            hasSharpDropAlert = sharpDrop || existing.hasSharpDropAlert,
            oddsDropVelocityPct = velocityPct,
            oddsTrendTeam = trendTeam,
            momentumSummary = momentumText,
            rawOddsSnippet = scanned.rawSnippet,
            lastUpdatedAt = now,
            scanCount = existing.scanCount + 1,
        )

        dao.upsertMatch(updated)

        return MatchScanRecordResult(
            match = updated,
            isFirstScan = hadNoOddsBefore && !existing.hasStatsData,
            mergedBothSources = updated.hasOddsData && updated.hasStatsData,
            maxDropPercent = maxDrop,
            sharpDropTriggered = sharpDrop,
        )
    }

    suspend fun recordStatsScan(
        scanned: ScannedStatsData,
        sourceLabel: String = "MANUAL",
    ): MatchScanRecordResult {
        val now = System.currentTimeMillis()
        val matchKey = findMatchingKeyOrCreate(scanned.homeTeam, scanned.awayTeam, now)
        val existing = dao.getMatchByKey(matchKey)

        val statsSnap = StatsHistoryEntity(
            matchKey = matchKey,
            minute = maxOf(existing?.minute ?: 0, scanned.minute),
            homeScore = maxOf(existing?.homeScore ?: 0, scanned.homeScore),
            awayScore = maxOf(existing?.awayScore ?: 0, scanned.awayScore),
            homeShots = scanned.homeShots ?: existing?.homeShots ?: 0,
            awayShots = scanned.awayShots ?: existing?.awayShots ?: 0,
            homeShotsOnTarget = scanned.homeShotsOnTarget ?: existing?.homeShotsOnTarget ?: 0,
            awayShotsOnTarget = scanned.awayShotsOnTarget ?: existing?.awayShotsOnTarget ?: 0,
            homeDangerousAttacks = scanned.homeDangerousAttacks ?: existing?.homeDangerousAttacks ?: 0,
            awayDangerousAttacks = scanned.awayDangerousAttacks ?: existing?.awayDangerousAttacks ?: 0,
            liveHomeCorners = scanned.liveHomeCorners ?: existing?.liveHomeCorners ?: 0,
            liveAwayCorners = scanned.liveAwayCorners ?: existing?.liveAwayCorners ?: 0,
            homeXg = scanned.homeXg ?: existing?.homeXg,
            awayXg = scanned.awayXg ?: existing?.awayXg,
            recordedAt = now,
        )

        val recentStats = dao.getRecentStatsHistoryForMatch(matchKey, limit = 5)
        val latestStats = recentStats.firstOrNull()
        val statsChanged = latestStats == null ||
            latestStats.homeShots != statsSnap.homeShots ||
            latestStats.awayShots != statsSnap.awayShots ||
            latestStats.homeShotsOnTarget != statsSnap.homeShotsOnTarget ||
            latestStats.awayShotsOnTarget != statsSnap.awayShotsOnTarget ||
            latestStats.homeDangerousAttacks != statsSnap.homeDangerousAttacks ||
            latestStats.awayDangerousAttacks != statsSnap.awayDangerousAttacks ||
            latestStats.liveHomeCorners != statsSnap.liveHomeCorners ||
            latestStats.liveAwayCorners != statsSnap.liveAwayCorners

        if (statsChanged || (now - latestStats.recordedAt >= AUTO_SCAN_HISTORY_DEDUP_MS)) {
            dao.insertStatsHistory(statsSnap)
        }

        val statsWindow = dao.getRecentStatsHistoryForMatch(matchKey, limit = 8)
        val (homeMom, awayMom) = computeStatsMomentum(statsWindow)
        val computedShotsDelta = computeRecentShotsDelta(statsWindow, now)
        val resolvedMinute = maxOf(existing?.minute ?: 0, scanned.minute)
        val resolvedPeriod = resolveMatchPeriod(existing?.matchPeriod, scanned.matchPeriod, resolvedMinute)

        if (existing == null) {
            val momentumText = buildMomentumSummary(
                homeTeam = scanned.homeTeam,
                awayTeam = scanned.awayTeam,
                velocityPct = 0.0,
                trendTeam = 0,
                homeMom = homeMom,
                awayMom = awayMom,
            )
            val newEntity = MatchRadarEntity(
                matchKey = matchKey,
                homeTeam = scanned.homeTeam,
                awayTeam = scanned.awayTeam,
                minute = scanned.minute,
                homeScore = scanned.homeScore,
                awayScore = scanned.awayScore,
                isLive = scanned.isLive,
                matchPeriod = resolvedPeriod,
                hasOddsData = false,
                hasStatsData = true,
                lastScanSource = sourceLabel,
                homePossessionPct = scanned.homePossessionPct,
                awayPossessionPct = scanned.awayPossessionPct,
                homeShots = scanned.homeShots,
                awayShots = scanned.awayShots,
                homeShotsOnTarget = scanned.homeShotsOnTarget,
                awayShotsOnTarget = scanned.awayShotsOnTarget,
                homeDangerousAttacks = scanned.homeDangerousAttacks,
                awayDangerousAttacks = scanned.awayDangerousAttacks,
                liveHomeCorners = scanned.liveHomeCorners,
                liveAwayCorners = scanned.liveAwayCorners,
                homeFouls = scanned.homeFouls,
                awayFouls = scanned.awayFouls,
                homeYellowCards = scanned.homeYellowCards,
                awayYellowCards = scanned.awayYellowCards,
                homeRedCards = scanned.homeRedCards,
                awayRedCards = scanned.awayRedCards,
                homeXg = scanned.homeXg,
                awayXg = scanned.awayXg,
                homeFormText = scanned.homeFormText,
                awayFormText = scanned.awayFormText,
                recentShotsDelta = computedShotsDelta,
                homeShotAttackMomentum = homeMom,
                awayShotAttackMomentum = awayMom,
                momentumSummary = momentumText,
                homeMissingOrRedCard = scanned.homeRedCards > 0,
                awayMissingOrRedCard = scanned.awayRedCards > 0,
                rawStatsSnippet = scanned.rawSnippet,
                firstScannedAt = now,
                lastUpdatedAt = now,
                scanCount = 1,
            )
            dao.upsertMatch(newEntity)
            return MatchScanRecordResult(
                match = newEntity,
                isFirstScan = true,
                mergedBothSources = false,
                maxDropPercent = 0.0,
                sharpDropTriggered = false,
            )
        }

        val mergedHome = if (existing.homeTeam == "Ev Sahibi" && scanned.homeTeam != "Ev Sahibi") scanned.homeTeam else existing.homeTeam
        val mergedAway = if (existing.awayTeam == "Deplasman" && scanned.awayTeam != "Deplasman") scanned.awayTeam else existing.awayTeam
        val momentumText = buildMomentumSummary(
            homeTeam = mergedHome,
            awayTeam = mergedAway,
            velocityPct = existing.oddsDropVelocityPct,
            trendTeam = existing.oddsTrendTeam,
            homeMom = homeMom,
            awayMom = awayMom,
        )

        val updated = existing.copy(
            homeTeam = mergedHome,
            awayTeam = mergedAway,
            minute = resolvedMinute,
            homeScore = maxOf(existing.homeScore, scanned.homeScore),
            awayScore = maxOf(existing.awayScore, scanned.awayScore),
            isLive = scanned.isLive || existing.isLive,
            matchPeriod = resolvedPeriod,
            hasStatsData = true,
            lastScanSource = sourceLabel,
            homePossessionPct = scanned.homePossessionPct ?: existing.homePossessionPct,
            awayPossessionPct = scanned.awayPossessionPct ?: existing.awayPossessionPct,
            homeShots = scanned.homeShots ?: existing.homeShots,
            awayShots = scanned.awayShots ?: existing.awayShots,
            homeShotsOnTarget = scanned.homeShotsOnTarget ?: existing.homeShotsOnTarget,
            awayShotsOnTarget = scanned.awayShotsOnTarget ?: existing.awayShotsOnTarget,
            homeDangerousAttacks = scanned.homeDangerousAttacks ?: existing.homeDangerousAttacks,
            awayDangerousAttacks = scanned.awayDangerousAttacks ?: existing.awayDangerousAttacks,
            liveHomeCorners = scanned.liveHomeCorners ?: existing.liveHomeCorners,
            liveAwayCorners = scanned.liveAwayCorners ?: existing.liveAwayCorners,
            homeFouls = scanned.homeFouls ?: existing.homeFouls,
            awayFouls = scanned.awayFouls ?: existing.awayFouls,
            homeYellowCards = maxOf(existing.homeYellowCards, scanned.homeYellowCards),
            awayYellowCards = maxOf(existing.awayYellowCards, scanned.awayYellowCards),
            homeRedCards = maxOf(existing.homeRedCards, scanned.homeRedCards),
            awayRedCards = maxOf(existing.awayRedCards, scanned.awayRedCards),
            homeXg = scanned.homeXg ?: existing.homeXg,
            awayXg = scanned.awayXg ?: existing.awayXg,
            homeFormText = scanned.homeFormText ?: existing.homeFormText,
            awayFormText = scanned.awayFormText ?: existing.awayFormText,
            recentShotsDelta = if (statsWindow.size >= 2) computedShotsDelta else existing.recentShotsDelta,
            homeShotAttackMomentum = homeMom,
            awayShotAttackMomentum = awayMom,
            momentumSummary = momentumText,
            homeMissingOrRedCard = existing.homeMissingOrRedCard || scanned.homeRedCards > 0,
            awayMissingOrRedCard = existing.awayMissingOrRedCard || scanned.awayRedCards > 0,
            rawStatsSnippet = scanned.rawSnippet,
            lastUpdatedAt = now,
            scanCount = existing.scanCount + 1,
        )
        dao.upsertMatch(updated)

        return MatchScanRecordResult(
            match = updated,
            isFirstScan = !existing.hasOddsData && !existing.hasStatsData,
            mergedBothSources = updated.hasOddsData && updated.hasStatsData,
            maxDropPercent = maxOf(updated.homeDropPercent, updated.drawDropPercent, updated.awayDropPercent),
            sharpDropTriggered = updated.hasSharpDropAlert,
        )
    }

    private fun computeOddsTrend(
        recentDesc: List<OddsHistoryEntity>,
        currentHome: Double,
        currentDraw: Double,
        currentAway: Double,
    ): Pair<Double, Int> {
        if (recentDesc.size < 2) return 0.0 to 0
        val oldest = recentDesc.last()
        val dropH = calcDropPercent(oldest.homeOdd, currentHome)
        val dropD = calcDropPercent(oldest.drawOdd, currentDraw)
        val dropA = calcDropPercent(oldest.awayOdd, currentAway)
        val maxVal = maxOf(dropH, dropD, dropA)
        if (maxVal < 1.5) return 0.0 to 0
        val team = when (maxVal) {
            dropH -> 1
            dropA -> 2
            else -> 3
        }
        return maxVal to team
    }

    private fun computeStatsMomentum(recentDesc: List<StatsHistoryEntity>): Pair<Double, Double> {
        if (recentDesc.size < 2) return 0.0 to 0.0
        val newest = recentDesc.first()
        val oldest = recentDesc.last()

        val dShotH = (newest.homeShots - oldest.homeShots).coerceAtLeast(0)
        val dShotA = (newest.awayShots - oldest.awayShots).coerceAtLeast(0)
        val dSotH = (newest.homeShotsOnTarget - oldest.homeShotsOnTarget).coerceAtLeast(0)
        val dSotA = (newest.awayShotsOnTarget - oldest.awayShotsOnTarget).coerceAtLeast(0)
        val dDaH = (newest.homeDangerousAttacks - oldest.homeDangerousAttacks).coerceAtLeast(0)
        val dDaA = (newest.awayDangerousAttacks - oldest.awayDangerousAttacks).coerceAtLeast(0)
        val dCorH = (newest.liveHomeCorners - oldest.liveHomeCorners).coerceAtLeast(0)
        val dCorA = (newest.liveAwayCorners - oldest.liveAwayCorners).coerceAtLeast(0)

        val homeMom = (dSotH * 3.5 + dShotH * 1.4 + dCorH * 1.8 + dDaH * 0.35).coerceIn(0.0, 40.0)
        val awayMom = (dSotA * 3.5 + dShotA * 1.4 + dCorA * 1.8 + dDaA * 0.35).coerceIn(0.0, 40.0)
        return homeMom to awayMom
    }

    private fun computeRecentShotsDelta(
        recentDesc: List<StatsHistoryEntity>,
        nowMs: Long,
    ): Int {
        if (recentDesc.size < 2) return 0
        val newest = recentDesc.first()
        val windowCutoffMs = nowMs - 15 * 60_000L
        val baseline = recentDesc.lastOrNull {
            it.recordedAt >= windowCutoffMs || (newest.minute - it.minute) in 1..15
        } ?: recentDesc.last()
        val newestTotal = newest.homeShots + newest.awayShots
        val baseTotal = baseline.homeShots + baseline.awayShots
        return (newestTotal - baseTotal).coerceAtLeast(0)
    }

    private fun resolveMatchPeriod(
        existingPeriod: String?,
        scannedPeriod: String,
        minute: Int,
    ): String {
        val rank = { code: String? ->
            when (code) {
                "SECOND_HALF" -> 3
                "HALF_TIME" -> 2
                "FIRST_HALF" -> 1
                else -> 0
            }
        }
        val fromMinute = when {
            minute >= 46 -> "SECOND_HALF"
            minute in 1..44 -> "FIRST_HALF"
            else -> "PRE_MATCH"
        }
        return listOfNotNull(existingPeriod, scannedPeriod, fromMinute)
            .maxByOrNull { rank(it) } ?: "PRE_MATCH"
    }

    private fun buildMomentumSummary(
        homeTeam: String,
        awayTeam: String,
        velocityPct: Double,
        trendTeam: Int,
        homeMom: Double,
        awayMom: Double,
    ): String {
        val parts = mutableListOf<String>()
        if (velocityPct >= 2.0) {
            val label = when (trendTeam) {
                1 -> "MS1 ($homeTeam)"
                2 -> "MS2 ($awayTeam)"
                3 -> "MSX"
                else -> "Oran"
            }
            parts += String.format(Locale.US, "%s -%%%.1f son tarama hızı", label, velocityPct)
        }
        if (homeMom >= 3.0 || awayMom >= 3.0) {
            if (homeMom >= awayMom + 1.5) {
                parts += String.format(Locale.US, "%s şut/atak ivmesi (+%.1f)", homeTeam, homeMom)
            } else if (awayMom >= homeMom + 1.5) {
                parts += String.format(Locale.US, "%s şut/atak ivmesi (+%.1f)", awayTeam, awayMom)
            } else {
                parts += "Karşılıklı yüksek tempo ivmesi"
            }
        }
        return parts.joinToString(" · ")
    }

    private suspend fun findMatchingKeyOrCreate(
        homeTeam: String,
        awayTeam: String,
        timestampMs: Long,
    ): String {
        val exactKey = buildDailyMatchKey(homeTeam, awayTeam, timestampMs)
        if (dao.getMatchByKey(exactKey) != null) return exactKey

        val normH = normalizeTeamName(homeTeam)
        val normA = normalizeTeamName(awayTeam)
        if (normH.length < 3 || normA.length < 3) return exactKey

        val daySuffix = "__${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(timestampMs))}"
        val existingToday = dao.getAllMatchesOnce().filter { it.matchKey.endsWith(daySuffix) }
        val fuzzyMatch = existingToday.firstOrNull { candidate ->
            val ch = normalizeTeamName(candidate.homeTeam)
            val ca = normalizeTeamName(candidate.awayTeam)
            (ch.contains(normH) || normH.contains(ch)) &&
                (ca.contains(normA) || normA.contains(ca))
        }
        return fuzzyMatch?.matchKey ?: exactKey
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

    suspend fun recordHistoryScan(
        scanned: ScannedHistoryData,
        sourceLabel: String = "MANUAL",
    ): MatchScanRecordResult {
        val now = System.currentTimeMillis()
        val matchKey = findMatchingKeyOrCreate(scanned.homeTeam, scanned.awayTeam, now)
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
                matchPeriod = resolveMatchPeriod(null, scanned.matchPeriod, scanned.minute),
                hasOddsData = false,
                hasStatsData = false,
                hasHistoryData = true,
                lastScanSource = sourceLabel,
                homeFormText = scanned.homeFormText,
                awayFormText = scanned.awayFormText,
                homeRecentMatchesCount = scanned.homeRecentMatchesCount,
                homeFormPoints = scanned.homeFormPoints,
                awayRecentMatchesCount = scanned.awayRecentMatchesCount,
                awayFormPoints = scanned.awayFormPoints,
                homeAvgGoalsScored = scanned.homeAvgGoalsScored,
                homeAvgGoalsConceded = scanned.homeAvgGoalsConceded,
                awayAvgGoalsScored = scanned.awayAvgGoalsScored,
                awayAvgGoalsConceded = scanned.awayAvgGoalsConceded,
                homeAvgCorners = scanned.homeAvgCorners,
                awayAvgCorners = scanned.awayAvgCorners,
                h2hAvgCorners = scanned.h2hAvgCorners,
                h2hMatchesCount = scanned.h2hMatchesCount,
                h2hHomeWins = scanned.h2hHomeWins,
                h2hDraws = scanned.h2hDraws,
                h2hAwayWins = scanned.h2hAwayWins,
                h2hAvgTotalGoals = scanned.h2hAvgTotalGoals,
                h2hBttsRatePct = scanned.h2hBttsRatePct,
                historySummaryText = scanned.summaryText,
                homeMissingAttacker = scanned.homeAttackerMissingHint,
                homeMissingPlaymaker = scanned.homePlaymakerMissingHint,
                homeMissingDefenseGk = scanned.homeDefenseGkMissingHint,
                awayMissingAttacker = scanned.awayAttackerMissingHint,
                awayMissingPlaymaker = scanned.awayPlaymakerMissingHint,
                awayMissingDefenseGk = scanned.awayDefenseGkMissingHint,
                weatherCondition = scanned.detectedWeatherCode ?: "NORMAL",
                homeInjuryImpact = (scanned.homeAttackerMissingHint + scanned.homePlaymakerMissingHint + scanned.homeDefenseGkMissingHint) > 0,
                awayInjuryImpact = (scanned.awayAttackerMissingHint + scanned.awayPlaymakerMissingHint + scanned.awayDefenseGkMissingHint) > 0,
                rawHistorySnippet = scanned.rawSnippet,
                firstScannedAt = now,
                lastUpdatedAt = now,
                scanCount = 1,
            )
            dao.upsertMatch(newEntity)
            return MatchScanRecordResult(
                match = newEntity,
                isFirstScan = true,
                mergedBothSources = false,
                maxDropPercent = 0.0,
                sharpDropTriggered = false,
            )
        }

        val mergedHome = if (existing.homeTeam == "Ev Sahibi" && scanned.homeTeam != "Ev Sahibi") scanned.homeTeam else existing.homeTeam
        val mergedAway = if (existing.awayTeam == "Deplasman" && scanned.awayTeam != "Deplasman") scanned.awayTeam else existing.awayTeam
        val resolvedHistMinute = maxOf(existing.minute, scanned.minute)
        val updated = existing.copy(
            homeTeam = mergedHome,
            awayTeam = mergedAway,
            minute = resolvedHistMinute,
            homeScore = maxOf(existing.homeScore, scanned.homeScore),
            awayScore = maxOf(existing.awayScore, scanned.awayScore),
            isLive = scanned.isLive || existing.isLive,
            matchPeriod = resolveMatchPeriod(existing.matchPeriod, scanned.matchPeriod, resolvedHistMinute),
            hasHistoryData = true,
            lastScanSource = sourceLabel,
            homeFormText = scanned.homeFormText ?: existing.homeFormText,
            awayFormText = scanned.awayFormText ?: existing.awayFormText,
            homeRecentMatchesCount = maxOf(existing.homeRecentMatchesCount, scanned.homeRecentMatchesCount),
            homeFormPoints = maxOf(existing.homeFormPoints, scanned.homeFormPoints),
            awayRecentMatchesCount = maxOf(existing.awayRecentMatchesCount, scanned.awayRecentMatchesCount),
            awayFormPoints = maxOf(existing.awayFormPoints, scanned.awayFormPoints),
            homeAvgGoalsScored = scanned.homeAvgGoalsScored ?: existing.homeAvgGoalsScored,
            homeAvgGoalsConceded = scanned.homeAvgGoalsConceded ?: existing.homeAvgGoalsConceded,
            awayAvgGoalsScored = scanned.awayAvgGoalsScored ?: existing.awayAvgGoalsScored,
            awayAvgGoalsConceded = scanned.awayAvgGoalsConceded ?: existing.awayAvgGoalsConceded,
            homeAvgCorners = scanned.homeAvgCorners ?: existing.homeAvgCorners,
            awayAvgCorners = scanned.awayAvgCorners ?: existing.awayAvgCorners,
            h2hAvgCorners = scanned.h2hAvgCorners ?: existing.h2hAvgCorners,
            h2hMatchesCount = maxOf(existing.h2hMatchesCount, scanned.h2hMatchesCount),
            h2hHomeWins = if (scanned.h2hMatchesCount > 0) scanned.h2hHomeWins else existing.h2hHomeWins,
            h2hDraws = if (scanned.h2hMatchesCount > 0) scanned.h2hDraws else existing.h2hDraws,
            h2hAwayWins = if (scanned.h2hMatchesCount > 0) scanned.h2hAwayWins else existing.h2hAwayWins,
            h2hAvgTotalGoals = scanned.h2hAvgTotalGoals ?: existing.h2hAvgTotalGoals,
            h2hBttsRatePct = scanned.h2hBttsRatePct ?: existing.h2hBttsRatePct,
            historySummaryText = scanned.summaryText.ifBlank { existing.historySummaryText },
            homeMissingAttacker = maxOf(existing.homeMissingAttacker, scanned.homeAttackerMissingHint),
            homeMissingPlaymaker = maxOf(existing.homeMissingPlaymaker, scanned.homePlaymakerMissingHint),
            homeMissingDefenseGk = maxOf(existing.homeMissingDefenseGk, scanned.homeDefenseGkMissingHint),
            awayMissingAttacker = maxOf(existing.awayMissingAttacker, scanned.awayAttackerMissingHint),
            awayMissingPlaymaker = maxOf(existing.awayMissingPlaymaker, scanned.awayPlaymakerMissingHint),
            awayMissingDefenseGk = maxOf(existing.awayMissingDefenseGk, scanned.awayDefenseGkMissingHint),
            weatherCondition = scanned.detectedWeatherCode ?: existing.weatherCondition,
            homeInjuryImpact = existing.homeInjuryImpact || (scanned.homeAttackerMissingHint + scanned.homePlaymakerMissingHint + scanned.homeDefenseGkMissingHint) > 0,
            awayInjuryImpact = existing.awayInjuryImpact || (scanned.awayAttackerMissingHint + scanned.awayPlaymakerMissingHint + scanned.awayDefenseGkMissingHint) > 0,
            rawHistorySnippet = scanned.rawSnippet,
            lastUpdatedAt = now,
            scanCount = existing.scanCount + 1,
        )
        dao.upsertMatch(updated)

        return MatchScanRecordResult(
            match = updated,
            isFirstScan = !existing.hasOddsData && !existing.hasStatsData && !existing.hasHistoryData,
            mergedBothSources = updated.hasOddsData && (updated.hasStatsData || updated.hasHistoryData),
            maxDropPercent = maxOf(updated.homeDropPercent, updated.drawDropPercent, updated.awayDropPercent),
            sharpDropTriggered = updated.hasSharpDropAlert,
        )
    }

    suspend fun updateSquadWeatherAndTactics(
        matchKey: String,
        homeAttacker: Int,
        homePlaymaker: Int,
        homeDefenseGk: Int,
        awayAttacker: Int,
        awayPlaymaker: Int,
        awayDefenseGk: Int,
        weatherCondition: String,
        homeRed: Boolean,
        awayRed: Boolean,
        homeInjury: Boolean,
        awayInjury: Boolean,
        homePressure: Boolean,
        awayPressure: Boolean,
    ) {
        dao.updateSquadWeatherAndTactics(
            matchKey = matchKey,
            homeAttacker = homeAttacker.coerceIn(0, 3),
            homePlaymaker = homePlaymaker.coerceIn(0, 3),
            homeDefenseGk = homeDefenseGk.coerceIn(0, 3),
            awayAttacker = awayAttacker.coerceIn(0, 3),
            awayPlaymaker = awayPlaymaker.coerceIn(0, 3),
            awayDefenseGk = awayDefenseGk.coerceIn(0, 3),
            weatherCondition = weatherCondition,
            homeRed = homeRed,
            awayRed = awayRed,
            homeInjury = homeInjury,
            awayInjury = awayInjury,
            homePressure = homePressure,
            awayPressure = awayPressure,
        )
    }

    suspend fun updateMatchPeriod(matchKey: String, matchPeriod: String) {
        dao.updateMatchPeriod(matchKey, matchPeriod)
    }

    suspend fun deleteMatch(matchKey: String) {
        dao.deleteMatch(matchKey)
        dao.deleteHistoryForMatch(matchKey)
        dao.deleteStatsHistoryForMatch(matchKey)
    }

    companion object {
        const val SHARP_DROP_THRESHOLD_PERCENT = 8.0
        private const val AUTO_SCAN_HISTORY_DEDUP_MS = 15_000L

        fun calcDropPercent(baselineOdd: Double, currentOdd: Double): Double {
            if (baselineOdd <= 1.0 || currentOdd <= 1.0) return 0.0
            return ((baselineOdd - currentOdd) / baselineOdd) * 100.0
        }

        fun buildDailyMatchKey(homeTeam: String, awayTeam: String, timestampMs: Long): String {
            val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(timestampMs))
            return "${normalizeTeamName(homeTeam)}__vs__${normalizeTeamName(awayTeam)}__$day"
        }

        fun normalizeTeamName(name: String): String {
            val sb = StringBuilder(name.length)
            for (ch in name) {
                sb.append(
                    when (ch) {
                        'ç', 'Ç' -> 'c'
                        'ğ', 'Ğ' -> 'g'
                        'ı', 'İ', 'I' -> 'i'
                        'ö', 'Ö' -> 'o'
                        'ş', 'Ş' -> 's'
                        'ü', 'Ü' -> 'u'
                        else -> ch.lowercaseChar()
                    },
                )
            }
            return sb.toString()
                .replace(Regex("[^a-z0-9]"), "")
                .removeSuffix("fk")
                .removeSuffix("sk")
                .removeSuffix("fc")
                .removeSuffix("as")
        }
    }
}
