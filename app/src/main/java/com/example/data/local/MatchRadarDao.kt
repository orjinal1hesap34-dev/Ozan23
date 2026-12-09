package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MatchRadarDao {

    @Query("SELECT * FROM match_radars ORDER BY (hasOddsData AND hasStatsData) DESC, hasHistoryData DESC, hasSharpDropAlert DESC, lastUpdatedAt DESC")
    fun observeAllMatches(): Flow<List<MatchRadarEntity>>

    @Query("SELECT * FROM odds_history ORDER BY recordedAt DESC LIMIT 120")
    fun observeOddsHistory(): Flow<List<OddsHistoryEntity>>

    @Query("SELECT * FROM odds_history WHERE matchKey = :matchKey ORDER BY recordedAt DESC LIMIT :limit")
    suspend fun getRecentOddsHistoryForMatch(matchKey: String, limit: Int = 5): List<OddsHistoryEntity>

    @Query("SELECT * FROM stats_history WHERE matchKey = :matchKey ORDER BY recordedAt DESC LIMIT :limit")
    suspend fun getRecentStatsHistoryForMatch(matchKey: String, limit: Int = 5): List<StatsHistoryEntity>

    @Query("SELECT * FROM match_radars WHERE matchKey = :matchKey LIMIT 1")
    suspend fun getMatchByKey(matchKey: String): MatchRadarEntity?

    @Query("SELECT * FROM match_radars")
    suspend fun getAllMatchesOnce(): List<MatchRadarEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMatch(match: MatchRadarEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(history: OddsHistoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStatsHistory(history: StatsHistoryEntity)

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

    @Query(
        """
        UPDATE match_radars
        SET homeMissingAttacker = :homeAttacker,
            homeMissingPlaymaker = :homePlaymaker,
            homeMissingDefenseGk = :homeDefenseGk,
            awayMissingAttacker = :awayAttacker,
            awayMissingPlaymaker = :awayPlaymaker,
            awayMissingDefenseGk = :awayDefenseGk,
            weatherCondition = :weatherCondition,
            homeMissingOrRedCard = :homeRed,
            awayMissingOrRedCard = :awayRed,
            homeInjuryImpact = :homeInjury,
            awayInjuryImpact = :awayInjury,
            homePressureAttack = :homePressure,
            awayPressureAttack = :awayPressure
        WHERE matchKey = :matchKey
        """
    )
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
    )

    @Query("UPDATE match_radars SET matchPeriod = :matchPeriod WHERE matchKey = :matchKey")
    suspend fun updateMatchPeriod(matchKey: String, matchPeriod: String)

    @Query("DELETE FROM match_radars WHERE matchKey = :matchKey")
    suspend fun deleteMatch(matchKey: String)

    @Query("DELETE FROM odds_history WHERE matchKey = :matchKey")
    suspend fun deleteHistoryForMatch(matchKey: String)

    @Query("DELETE FROM stats_history WHERE matchKey = :matchKey")
    suspend fun deleteStatsHistoryForMatch(matchKey: String)
}
