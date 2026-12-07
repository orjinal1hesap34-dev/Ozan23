package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MatchRadarDao {

    @Query("SELECT * FROM match_radars ORDER BY hasSharpDropAlert DESC, lastUpdatedAt DESC")
    fun observeAllMatches(): Flow<List<MatchRadarEntity>>

    @Query("SELECT * FROM odds_history ORDER BY recordedAt DESC LIMIT 120")
    fun observeOddsHistory(): Flow<List<OddsHistoryEntity>>

    @Query("SELECT * FROM match_radars WHERE matchKey = :matchKey LIMIT 1")
    suspend fun getMatchByKey(matchKey: String): MatchRadarEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMatch(match: MatchRadarEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(history: OddsHistoryEntity)

    @Query(
        """
        UPDATE match_radars
        SET homeMissingOrRedCard = :homeRed,
            awayMissingOrRedCard = :awayRed,
            homeInjuryImpact = :homeInjury,
            awayInjuryImpact = :awayInjury,
            homePressureAttack = :homePressure,
            awayPressureAttack = :awayPressure
        WHERE matchKey = :matchKey
        """
    )
    suspend fun updateTacticalFlags(
        matchKey: String,
        homeRed: Boolean,
        awayRed: Boolean,
        homeInjury: Boolean,
        awayInjury: Boolean,
        homePressure: Boolean,
        awayPressure: Boolean,
    )

    @Query("DELETE FROM match_radars WHERE matchKey = :matchKey")
    suspend fun deleteMatch(matchKey: String)

    @Query("DELETE FROM odds_history WHERE matchKey = :matchKey")
    suspend fun deleteHistoryForMatch(matchKey: String)
}
