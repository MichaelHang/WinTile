package com.wintile.app.data

import com.wintile.app.data.db.GameRecordEntity
import com.wintile.app.data.db.GameSaveEntity
import com.wintile.app.data.db.GameSnapshotEntity
import com.wintile.app.data.db.LeaderboardEntity
import com.wintile.app.data.db.SettingsEntity
import com.wintile.app.data.db.WinTileDatabase
import com.wintile.core.GameState
import com.wintile.core.PlayerState
import com.wintile.core.WinForm
import com.wintile.core.WinResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

// ============================================================
// Repositories — port of the web stores' public APIs
// (settingsStore / persistStore / statsStore + new snapshot)
// ============================================================

/** port of settingsStore.ts */
class SettingsRepository(private val db: WinTileDatabase) {

    private fun toDomain(e: SettingsEntity): AppSettings = AppSettings(
        aiDifficulty = runCatching { com.wintile.core.AIDifficulty.valueOf(e.aiDifficulty) }
            .getOrDefault(AppSettings.DEFAULT.aiDifficulty),
        soundEnabled = e.soundEnabled,
        animationSpeed = runCatching { com.wintile.core.AnimationSpeed.valueOf(e.animationSpeed) }
            .getOrDefault(AppSettings.DEFAULT.animationSpeed),
        baseScore = e.baseScore,
        initialScore = e.initialScore,
        playerNames = com.wintile.core.PlayerNames(
            human = e.nameHuman.ifBlank { AppSettings.DEFAULT.playerNames.human },
            ai1 = e.nameAi1.ifBlank { AppSettings.DEFAULT.playerNames.ai1 },
            ai2 = e.nameAi2.ifBlank { AppSettings.DEFAULT.playerNames.ai2 },
            ai3 = e.nameAi3.ifBlank { AppSettings.DEFAULT.playerNames.ai3 },
        ),
    )

    private fun toEntity(s: AppSettings): SettingsEntity = SettingsEntity(
        aiDifficulty = s.aiDifficulty.name,
        animationSpeed = s.animationSpeed.name,
        soundEnabled = s.soundEnabled,
        baseScore = s.baseScore,
        initialScore = s.initialScore,
        nameHuman = s.playerNames.human,
        nameAi1 = s.playerNames.ai1,
        nameAi2 = s.playerNames.ai2,
        nameAi3 = s.playerNames.ai3,
    )

    fun observe(): Flow<AppSettings> =
        db.settingsDao().observe().map { it?.let(::toDomain) ?: AppSettings.DEFAULT }.flowOn(Dispatchers.IO)

    suspend fun get(): AppSettings = withContext(Dispatchers.IO) {
        db.settingsDao().get()?.let(::toDomain) ?: AppSettings.DEFAULT
    }

    /** update(partial) semantics: apply transform to current settings and persist */
    suspend fun update(transform: (AppSettings) -> AppSettings) = withContext(Dispatchers.IO) {
        val current = db.settingsDao().get()?.let(::toDomain) ?: AppSettings.DEFAULT
        db.settingsDao().upsert(toEntity(transform(current)))
    }
}

/** port of persistStore.ts */
class SaveRepository(private val db: WinTileDatabase) {

    suspend fun load(): SavedGameData = withContext(Dispatchers.IO) {
        db.gameSaveDao().get()?.toDomain() ?: SavedGameData.DEFAULT
    }

    /** Quick save — just update scores and win counts */
    suspend fun saveScoresAndWins(
        scores: List<Int>,
        winCounts: List<Int>,
        dealerIndex: Int,
        laoCount: Int,
    ) = withContext(Dispatchers.IO) {
        val existing = db.gameSaveDao().get()?.toDomain() ?: SavedGameData.DEFAULT
        db.gameSaveDao().upsert(
            GameSaveEntity(
                playerScores = scores,
                winCounts = winCounts,
                dealerIndex = dealerIndex,
                laoCount = laoCount,
                lastSaved = System.currentTimeMillis(),
            )
        )
    }

    suspend fun clear() = withContext(Dispatchers.IO) { db.gameSaveDao().clear() }

    private fun GameSaveEntity.toDomain() = SavedGameData(
        playerScores = playerScores.ifSize(4) ?: SavedGameData.DEFAULT.playerScores,
        winCounts = winCounts.ifSize(4) ?: SavedGameData.DEFAULT.winCounts,
        dealerIndex = dealerIndex,
        laoCount = laoCount,
        lastSaved = lastSaved,
    )

    private fun List<Int>.ifSize(n: Int): List<Int>? = if (size == n) this else null
}

/** port of statsStore.ts (records + leaderboard) */
class StatsRepository(private val db: WinTileDatabase) {

    // === Fan helpers (ported from statsStore.ts) ===

    private fun getFanTypeName(result: WinResult): String {
        val types = mutableListOf<String>()

        if (result.isBaoTou) types.add("爆头")
        if (result.isCaiPiao) types.add("财飘(${result.piaoCount})")
        if (result.isGangKai) types.add("杠开")
        if (result.isGangBao) types.add("杠爆")
        if (result.isQingYiSe) types.add("清一色")
        if (result.isHunYiSe) types.add("混一色")
        if (result.isZiYiSe) types.add("字一色")
        if (result.isLuxury) types.add("豪华(${result.luxuryCount})")

        return if (types.isNotEmpty()) types.joinToString("+") else "平胡"
    }

    private fun calculateFan(result: WinResult): Int {
        var fan = 1

        if (result.form == WinForm.SEVEN_PAIRS) fan *= 2
        if (result.isBaoTou) fan *= 2
        if (result.isCaiPiao) fan *= Math.pow(2.0, (result.piaoCount + 1).toDouble()).toInt()
        if (result.isGangKai) fan *= Math.pow(2.0, result.gangCount.toDouble()).toInt()
        if (result.isQingYiSe) fan *= 2
        if (result.isZiYiSe) fan *= 4
        if (result.isLuxury) fan *= Math.pow(2.0, result.luxuryCount.toDouble()).toInt()

        return fan
    }

    // === Public API ===

    /** Record a game result + update leaderboard */
    suspend fun recordGame(
        winnerIndex: Int,
        winResult: WinResult,
        players: List<PlayerState>,
        isSelfDraw: Boolean,
    ) = withContext(Dispatchers.IO) {
        val record = GameRecord(
            timestamp = System.currentTimeMillis(),
            winnerIndex = winnerIndex,
            winnerName = players[winnerIndex].name,
            winForm = when (winResult.form) {
                WinForm.SEVEN_PAIRS -> "sevenPairs"
                WinForm.STANDARD -> "standard"
            },
            fanType = getFanTypeName(winResult),
            fanCount = calculateFan(winResult),
            isSelfDraw = isSelfDraw,
            isDealer = players[winnerIndex].isDealer,
            scores = players.map { it.score },
            playerNames = players.map { it.name },
        )

        db.statsDao().addRecordAndTrim(record.toEntity())
        updateLeaderboard(players)
    }

    /** Update leaderboard with current scores */
    private suspend fun updateLeaderboard(players: List<PlayerState>) {
        val leaderboard = db.statsDao().leaderboard()
        val timestamp = System.currentTimeMillis()

        for (player in players) {
            val existing = leaderboard.find { it.playerName == player.name }
            if (existing == null || player.score > existing.highScore) {
                db.statsDao().upsertLeaderboard(
                    LeaderboardEntity(
                        playerName = player.name,
                        highScore = player.score,
                        timestamp = timestamp,
                    )
                )
            }
        }
    }

    /** Get statistics for a specific player */
    suspend fun getPlayerStats(playerName: String): PlayerStats = withContext(Dispatchers.IO) {
        var stats = PlayerStats()

        for (record in db.statsDao().allRecords().map { it.toDomain() }) {
            val playerIndex = record.playerNames.indexOf(playerName)
            if (playerIndex == -1) continue

            stats = stats.copy(
                totalGames = stats.totalGames + 1,
            )

            if (record.winnerIndex == playerIndex) {
                stats = stats.copy(
                    wins = stats.wins + 1,
                    totalFan = stats.totalFan + record.fanCount,
                    maxFan = maxOf(stats.maxFan, record.fanCount),
                    selfDrawWins = stats.selfDrawWins + if (record.isSelfDraw) 1 else 0,
                    discardWins = stats.discardWins + if (!record.isSelfDraw) 1 else 0,
                    winForms = stats.winForms + (record.winForm to (stats.winForms[record.winForm] ?: 0) + 1),
                    fanTypes = stats.fanTypes + (record.fanType to (stats.fanTypes[record.fanType] ?: 0) + 1),
                )
            } else {
                stats = stats.copy(losses = stats.losses + 1)
            }
        }

        stats
    }

    /** Get overall statistics for all players */
    suspend fun getOverallStats(): OverallStats = withContext(Dispatchers.IO) {
        val records = db.statsDao().allRecords().map { it.toDomain() }

        val playerNames = records.flatMap { it.playerNames }.toSet()

        val playerStats = playerNames.associateWith { getPlayerStats(it) }

        OverallStats(
            totalGames = records.size,
            playerStats = playerStats,
            recentGames = records.take(20), // newest first (allRecords is DESC)
        )
    }

    /** Get leaderboard */
    suspend fun getLeaderboard(): List<LeaderboardEntry> = withContext(Dispatchers.IO) {
        db.statsDao().leaderboard().map { LeaderboardEntry(it.playerName, it.highScore, it.timestamp) }
    }

    /** Get win rate */
    fun getWinRate(stats: PlayerStats): Int {
        if (stats.totalGames == 0) return 0
        return Math.round(stats.wins.toDouble() / stats.totalGames * 100).toInt()
    }

    /** Get average fan for wins */
    fun getAverageFan(stats: PlayerStats): Double {
        if (stats.wins == 0) return 0.0
        return Math.round(stats.totalFan.toDouble() / stats.wins * 10) / 10.0
    }

    /** Clear all statistics */
    suspend fun clearAllStats() = withContext(Dispatchers.IO) {
        db.statsDao().clearRecords()
        db.statsDao().clearLeaderboard()
    }

    private fun GameRecordEntity.toDomain() = GameRecord(
        timestamp = timestamp,
        winnerIndex = winnerIndex,
        winnerName = winnerName,
        winForm = winForm,
        fanType = fanType,
        fanCount = fanCount,
        isSelfDraw = isSelfDraw,
        isDealer = isDealer,
        scores = scores,
        playerNames = playerNames,
    )

    private fun GameRecord.toEntity() = GameRecordEntity(
        timestamp = timestamp,
        winnerIndex = winnerIndex,
        winnerName = winnerName,
        winForm = winForm,
        fanType = fanType,
        fanCount = fanCount,
        isSelfDraw = isSelfDraw,
        isDealer = isDealer,
        scores = scores,
        playerNames = playerNames,
    )
}

/** 完整牌局快照 — new capability beyond the web version */
class SnapshotRepository(private val db: WinTileDatabase) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun saveSnapshot(state: GameState) = withContext(Dispatchers.IO) {
        val serialized = json.encodeToString(GameState.serializer(), state)
        db.snapshotDao().upsert(
            GameSnapshotEntity(
                dealerIndex = state.dealerIndex,
                laoCount = state.laoCount,
                turnCount = state.turnCount,
                savedAt = System.currentTimeMillis(),
                stateJson = serialized,
            )
        )
    }

    suspend fun loadSnapshot(): GameState? = withContext(Dispatchers.IO) {
        val entity = db.snapshotDao().get() ?: return@withContext null
        runCatching { json.decodeFromString(GameState.serializer(), entity.stateJson) }.getOrNull()
    }

    suspend fun clearSnapshot() = withContext(Dispatchers.IO) { db.snapshotDao().clear() }
}
