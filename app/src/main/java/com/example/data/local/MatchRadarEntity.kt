package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "match_radars")
data class MatchRadarEntity(
    @PrimaryKey
    val matchKey: String,
    val homeTeam: String,
    val awayTeam: String,
    val minute: Int = 0,
    val homeScore: Int = 0,
    val awayScore: Int = 0,
    val isLive: Boolean = false,
    // Source tracking flags
    val hasOddsData: Boolean = false,
    val hasStatsData: Boolean = false,
    val lastScanSource: String = "MANUAL",
    // Opening / Previous / Current 1X2 Odds
    val openingHomeOdd: Double? = null,
    val openingDrawOdd: Double? = null,
    val openingAwayOdd: Double? = null,
    val previousHomeOdd: Double? = null,
    val previousDrawOdd: Double? = null,
    val previousAwayOdd: Double? = null,
    val currentHomeOdd: Double? = null,
    val currentDrawOdd: Double? = null,
    val currentAwayOdd: Double? = null,
    // Side Markets Odds
    val openingOver25Odd: Double? = null,
    val currentOver25Odd: Double? = null,
    val currentUnder25Odd: Double? = null,
    val bttsYesOdd: Double? = null,
    val bttsNoOdd: Double? = null,
    val cornerLine: Double = 9.5,
    val cornerOverOdd: Double? = null,
    val throwInLine: Double = 39.5,
    val throwInOverOdd: Double? = null,
    val redCardYesOdd: Double? = null,
    // Odds Drop & Trend Velocity Tracking (last 3-5 scans)
    val homeDropPercent: Double = 0.0,
    val drawDropPercent: Double = 0.0,
    val awayDropPercent: Double = 0.0,
    val hasSharpDropAlert: Boolean = false,
    val oddsDropVelocityPct: Double = 0.0,
    val oddsTrendTeam: Int = 0, // 0=neutral, 1=Home, 2=Away, 3=Draw
    // Scanned Match Statistics (from StatsScannerRobot)
    val homePossessionPct: Int? = null,
    val awayPossessionPct: Int? = null,
    val homeShots: Int? = null,
    val awayShots: Int? = null,
    val homeShotsOnTarget: Int? = null,
    val awayShotsOnTarget: Int? = null,
    val homeDangerousAttacks: Int? = null,
    val awayDangerousAttacks: Int? = null,
    val liveHomeCorners: Int? = null,
    val liveAwayCorners: Int? = null,
    val homeFouls: Int? = null,
    val awayFouls: Int? = null,
    val homeYellowCards: Int = 0,
    val awayYellowCards: Int = 0,
    val homeRedCards: Int = 0,
    val awayRedCards: Int = 0,
    val homeXg: Double? = null,
    val awayXg: Double? = null,
    val homeFormText: String? = null,
    val awayFormText: String? = null,
    // Attack / Shot Momentum across last 3-5 auto-scans
    val homeShotAttackMomentum: Double = 0.0,
    val awayShotAttackMomentum: Double = 0.0,
    val momentumSummary: String = "",
    // Manual Tactical Selectors
    val homeMissingOrRedCard: Boolean = false,
    val awayMissingOrRedCard: Boolean = false,
    val homeInjuryImpact: Boolean = false,
    val awayInjuryImpact: Boolean = false,
    val homePressureAttack: Boolean = false,
    val awayPressureAttack: Boolean = false,
    // Metadata
    val rawOddsSnippet: String = "",
    val rawStatsSnippet: String = "",
    val firstScannedAt: Long = System.currentTimeMillis(),
    val lastUpdatedAt: Long = System.currentTimeMillis(),
    val scanCount: Int = 1,
)
