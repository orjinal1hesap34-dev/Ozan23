package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "stats_history")
data class StatsHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val matchKey: String,
    val minute: Int,
    val homeScore: Int,
    val awayScore: Int,
    val homeShots: Int,
    val awayShots: Int,
    val homeShotsOnTarget: Int,
    val awayShotsOnTarget: Int,
    val homeDangerousAttacks: Int,
    val awayDangerousAttacks: Int,
    val liveHomeCorners: Int,
    val liveAwayCorners: Int,
    val homeXg: Double?,
    val awayXg: Double?,
    val recordedAt: Long = System.currentTimeMillis(),
)
