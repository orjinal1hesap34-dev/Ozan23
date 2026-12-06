package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "odds_history")
data class OddsHistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val matchKey: String,
    val homeTeam: String,
    val awayTeam: String,
    val minute: Int,
    val homeScore: Int,
    val awayScore: Int,
    val homeOdd: Double,
    val drawOdd: Double,
    val awayOdd: Double,
    val maxDropPercent: Double,
    val isSharpDrop: Boolean,
    val recordedAt: Long = System.currentTimeMillis(),
)
