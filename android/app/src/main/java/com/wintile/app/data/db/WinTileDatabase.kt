package com.wintile.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        SettingsEntity::class,
        GameSaveEntity::class,
        GameRecordEntity::class,
        LeaderboardEntity::class,
        GameSnapshotEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class WinTileDatabase : RoomDatabase() {
    abstract fun settingsDao(): SettingsDao
    abstract fun gameSaveDao(): GameSaveDao
    abstract fun statsDao(): StatsDao
    abstract fun snapshotDao(): SnapshotDao

    companion object {
        @Volatile
        private var INSTANCE: WinTileDatabase? = null

        fun getInstance(context: Context): WinTileDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    WinTileDatabase::class.java,
                    "wintile.db",
                ).build().also { INSTANCE = it }
            }
    }
}
