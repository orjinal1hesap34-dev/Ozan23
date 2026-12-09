package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        MatchRadarEntity::class,
        OddsHistoryEntity::class,
        StatsHistoryEntity::class,
    ],
    version = 6,
    exportSchema = false,
)
abstract class OranRadarDatabase : RoomDatabase() {

    abstract fun matchRadarDao(): MatchRadarDao

    companion object {
        @Volatile
        private var INSTANCE: OranRadarDatabase? = null

        fun getInstance(context: Context): OranRadarDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    OranRadarDatabase::class.java,
                    "oran_radar_db",
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
