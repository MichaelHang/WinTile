package com.wintile.app.data

import com.wintile.core.AIDifficulty
import com.wintile.core.AnimationSpeed
import com.wintile.core.PlayerNames

// ============================================================
// Domain models for the data layer (mirror the web store shapes)
// ============================================================

/** port of settingsStore.ts AppSettings + DEFAULT_SETTINGS */
data class AppSettings(
    val aiDifficulty: AIDifficulty,
    val soundEnabled: Boolean,
    val animationSpeed: AnimationSpeed,
    val baseScore: Int,
    val initialScore: Int,
    val playerNames: PlayerNames,
) {
    companion object {
        // Canonical default settings — single source of truth.
        val DEFAULT = AppSettings(
            aiDifficulty = AIDifficulty.MEDIUM,
            soundEnabled = true,
            animationSpeed = AnimationSpeed.NORMAL,
            baseScore = 10,
            initialScore = 1000,
            playerNames = PlayerNames(
                human = "你",
                ai1 = "AI 东",
                ai2 = "AI 北",
                ai3 = "AI 西",
            ),
        )
    }
}

/** port of statsStore.ts GameRecord */
data class GameRecord(
    val timestamp: Long,
    val winnerIndex: Int,
    val winnerName: String,
    val winForm: String, // 'standard' | 'sevenPairs'
    val fanType: String, // e.g., '爆头', '财飘', '杠开', '清一色', etc.
    val fanCount: Int,
    val isSelfDraw: Boolean,
    val isDealer: Boolean,
    val scores: List<Int>,
    val playerNames: List<String>,
)

/** port of statsStore.ts PlayerStats */
data class PlayerStats(
    val totalGames: Int = 0,
    val wins: Int = 0,
    val losses: Int = 0,
    val selfDrawWins: Int = 0,
    val discardWins: Int = 0,
    val totalFan: Int = 0,
    val maxFan: Int = 0,
    val winForms: Map<String, Int> = emptyMap(), // win form distribution
    val fanTypes: Map<String, Int> = emptyMap(), // fan type distribution
)

/** port of statsStore.ts LeaderboardEntry */
data class LeaderboardEntry(
    val playerName: String,
    val highScore: Int,
    val timestamp: Long,
)

/** port of statsStore.ts getOverallStats() return shape */
data class OverallStats(
    val totalGames: Int,
    val playerStats: Map<String, PlayerStats>,
    val recentGames: List<GameRecord>, // Last 20 games, newest first
)

/** port of persistStore.ts SavedGameData */
data class SavedGameData(
    val playerScores: List<Int>,
    val winCounts: List<Int>,
    val dealerIndex: Int,
    val laoCount: Int,
    val lastSaved: Long,
) {
    companion object {
        val DEFAULT = SavedGameData(
            playerScores = listOf(1000, 1000, 1000, 1000),
            winCounts = listOf(0, 0, 0, 0),
            dealerIndex = 0,
            laoCount = 1,
            lastSaved = 0,
        )
    }
}
