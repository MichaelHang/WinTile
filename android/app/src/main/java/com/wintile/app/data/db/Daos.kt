package com.wintile.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface SettingsDao {
    @Query("SELECT * FROM settings WHERE id = 1")
    fun observe(): Flow<SettingsEntity?>

    @Query("SELECT * FROM settings WHERE id = 1")
    suspend fun get(): SettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SettingsEntity)

    @Query("DELETE FROM settings")
    suspend fun clear()
}

@Dao
interface GameSaveDao {
    @Query("SELECT * FROM game_save WHERE id = 1")
    suspend fun get(): GameSaveEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: GameSaveEntity)

    @Query("DELETE FROM game_save")
    suspend fun clear()
}

@Dao
interface StatsDao {
    @Transaction
    suspend fun addRecordAndTrim(record: GameRecordEntity) {
        insertRecord(record)
        trimRecords()
    }

    @Insert
    suspend fun insertRecord(record: GameRecordEntity)

    /** Keep only the most recent 1000 records (mirrors statsStore.ts slice(-1000)) */
    @Query(
        "DELETE FROM game_records WHERE id NOT IN " +
            "(SELECT id FROM game_records ORDER BY timestamp DESC, id DESC LIMIT 1000)"
    )
    suspend fun trimRecords()

    @Query("SELECT * FROM game_records ORDER BY timestamp DESC, id DESC LIMIT 20")
    suspend fun recentRecords(): List<GameRecordEntity>

    @Query("SELECT * FROM game_records ORDER BY timestamp DESC, id DESC LIMIT 1000")
    suspend fun allRecords(): List<GameRecordEntity>

    @Query("SELECT COUNT(*) FROM game_records")
    suspend fun recordCount(): Int

    @Upsert
    suspend fun upsertLeaderboard(entry: LeaderboardEntity)

    @Query("SELECT * FROM leaderboard ORDER BY highScore DESC LIMIT 10")
    suspend fun leaderboard(): List<LeaderboardEntity>

    @Query("DELETE FROM game_records")
    suspend fun clearRecords()

    @Query("DELETE FROM leaderboard")
    suspend fun clearLeaderboard()
}

@Dao
interface SnapshotDao {
    @Query("SELECT * FROM game_snapshot WHERE id = 1")
    suspend fun get(): GameSnapshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: GameSnapshotEntity)

    @Query("DELETE FROM game_snapshot")
    suspend fun clear()
}
