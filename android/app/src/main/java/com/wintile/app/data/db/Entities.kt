package com.wintile.app.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// ============================================================
// Room entities — port of the 4 localStorage stores + snapshot
// ============================================================

/** 应用设置（单行）— port of settingsStore.ts `wintile_app_settings` */
@Entity(tableName = "settings")
data class SettingsEntity(
    @PrimaryKey val id: Int = 1,
    val aiDifficulty: String,
    val animationSpeed: String,
    val soundEnabled: Boolean,
    val baseScore: Int,
    val initialScore: Int,
    val nameHuman: String,
    val nameAi1: String,
    val nameAi2: String,
    val nameAi3: String,
)

/** 跨局累计存档（单行）— port of persistStore.ts `wintile_game_save` */
@Entity(tableName = "game_save")
data class GameSaveEntity(
    @PrimaryKey val id: Int = 1,
    val playerScores: List<Int>,
    val winCounts: List<Int>,
    val dealerIndex: Int,
    val laoCount: Int,
    val lastSaved: Long,
)

/** 每次胡牌追加一条战绩，保留最近 1000 条 — port of statsStore.ts `wintile_stats` */
@Entity(tableName = "game_records", indices = [Index("timestamp")])
data class GameRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    val winnerIndex: Int,
    val winnerName: String,
    val winForm: String,
    val fanType: String,
    val fanCount: Int,
    val isSelfDraw: Boolean,
    val isDealer: Boolean,
    val scores: List<Int>,
    val playerNames: List<String>,
)

/** 排行榜（每人一行，最高分）— port of statsStore.ts `wintile_leaderboard` */
@Entity(tableName = "leaderboard")
data class LeaderboardEntity(
    @PrimaryKey val playerName: String,
    val highScore: Int,
    val timestamp: Long,
)

/** 完整牌局快照（单行，整存整取；stateJson 为文档列） */
@Entity(tableName = "game_snapshot")
data class GameSnapshotEntity(
    @PrimaryKey val id: Int = 1,
    val dealerIndex: Int,
    val laoCount: Int,
    val turnCount: Int,
    val savedAt: Long,
    val stateJson: String,
)
