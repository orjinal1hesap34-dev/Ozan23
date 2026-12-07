package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "match_radars")
data class MatchRadarEntity(
    @PrimaryKey
    val matchKey: String,
    val homeTeam: String,
    val awayTeam: String,
    val minute: Int,
    val homeScore: Int,
    val awayScore: Int,
    val isLive: Boolean,
    val openingHomeOdd: Double,
    val openingDrawOdd: Double,
    val openingAwayOdd: Double,
    val previousHomeOdd: Double,
    val previousDrawOdd: Double,
    val previousAwayOdd: Double,
    val currentHomeOdd: Double,
    val currentDrawOdd: Double,
    val currentAwayOdd: Double,
    val openingOver25Odd: Double? = null,
    val currentOver25Odd: Double? = null,
    val cornerLine: Double = 9.5,
    val cornerOverOdd: Double? = null,
    val liveHomeCorners: Int? = null,
    val liveAwayCorners: Int? = null,
    val throwInLine: Double = 39.5,
    val throwInOverOdd: Double? = null,
    val redCardYesOdd: Double? = null,
    val liveYellowCards: Int = 0,
    val homeDropPercent: Double = 0.0,
    val drawDropPercent: Double = 0.0,
    val awayDropPercent: Double = 0.0,
    val hasSharpDropAlert: Boolean = false,
    val homeMissingOrRedCard: Boolean = false,
    val awayMissingOrRedCard: Boolean = false,
    val homeInjuryImpact: Boolean = false,
    val awayInjuryImpact: Boolean = false,
    val homePressureAttack: Boolean = false,
    val awayPressureAttack: Boolean = false,
    val rawScannedSnippet: String = "",
    val firstScannedAt: Long = System.currentTimeMillis(),
    val lastUpdatedAt: Long = System.currentTimeMillis(),
    val scanCount: Int = 1,
)
