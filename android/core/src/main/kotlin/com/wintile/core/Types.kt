package com.wintile.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// ============================================================
// Hangzhou Mahjong (杭州麻将) - Core Type Definitions
// Port of src/engine/types.ts
// ============================================================

// === Tile System ===

@Serializable
enum class Suit {
    @SerialName("wan") WAN,
    @SerialName("tiao") TIAO,
    @SerialName("tong") TONG,
}

@Serializable
enum class HonorName {
    @SerialName("east") EAST,
    @SerialName("south") SOUTH,
    @SerialName("west") WEST,
    @SerialName("north") NORTH,
    @SerialName("zhong") ZHONG,
    @SerialName("fa") FA,
    @SerialName("bai") BAI,
}

@Serializable
sealed interface TileType {
    @Serializable
    @SerialName("suit")
    data class SuitTile(val suit: Suit, val rank: Int) : TileType

    @Serializable
    @SerialName("honor")
    data class HonorTile(val honor: HonorName) : TileType
}

@Serializable
data class Tile(
    val id: String,
    val type: TileType,
)

// === Meld System ===

@Serializable
enum class MeldKind { CHI, PONG, MINGKONG, ANKONG, JIAGANG }

@Serializable
data class Meld(
    val kind: MeldKind,
    val tiles: List<Tile>,
    val discardFrom: Int? = null, // Player index who discarded the claimed tile
)

// === Player State ===

@Serializable
data class PlayerState(
    val index: Int, // 0-3, where 0 = human (bottom)
    val hand: List<Tile>,
    val melds: List<Meld>,
    val discards: List<Tile>, // River/discard history
    val isDealer: Boolean,
    val isHuman: Boolean,
    val score: Int, // Cumulative score across rounds
    val name: String,
)

// === Reaction System ===

@Serializable
enum class ReactionKind { CHI, PONG, KONG, HU, PASS }

@Serializable
enum class KongType { MINGKONG, ANKONG, JIAGANG }

@Serializable
data class ChiOption(
    val tiles: List<Tile>, // The 2 tiles from hand that complete the chi
)

@Serializable
data class Reaction(
    val kind: ReactionKind,
    val playerIndex: Int,
    val chiOptions: List<ChiOption> = emptyList(),
    val kongType: KongType? = null,
    val kongTile: Tile? = null,
)

// === Win Detection ===

@Serializable
enum class WinForm { STANDARD, SEVEN_PAIRS }

@Serializable
data class WinResult(
    val winner: Int,
    val form: WinForm,
    val fromWall: Boolean, // Self-draw (true) vs discard win (false)
    val isBaoTou: Boolean, // 爆头: 1 fortune + 4 melds, any drawn tile completes pair
    val isCaiPiao: Boolean, // 财飘: won after discarding fortune tile(s) in previous turn
    val piaoCount: Int, // How many fortune tiles floated
    val isGangKai: Boolean, // 杠开: won from kong replacement draw
    val gangCount: Int, // Number of kongs before winning
    val isGangBao: Boolean, // 杠爆: kong + 爆头
    val hasFortune: Boolean, // Hand contains fortune tile
    val isPure: Boolean, // No fortune tile used in winning hand
    val isLuxury: Boolean, // 豪华: 4-of-a-kind used as 2 pairs in 七对
    val luxuryCount: Int, // How many luxury sets in 七对
    val isQingYiSe: Boolean, // 清一色: all tiles from same suit
    val isHunYiSe: Boolean, // 混一色: one suit + honors
    val isZiYiSe: Boolean, // 字一色: all honors
    val melds: List<Meld>, // Decomposed winning hand (4 melds)
    val pair: Pair<Tile, Tile>, // The winning pair
)

// === Game Phase ===

@Serializable
enum class GamePhase {
    IDLE,
    DEALING,
    PLAYER_TURN,
    AWAITING_DISCARD,
    AWAITING_REACTIONS,
    PROCESSING_REACTION,
    REPLACEMENT_DRAW,
    DECLARING_WIN,
    ROUND_OVER,
    GAME_OVER,
}

// === Game Event ===

@Serializable
enum class GameEventKind {
    DEAL, DRAW, DISCARD, CHI, PONG, KONG, HU, PASS, ROUND_START, ROUND_END,
}

@Serializable
data class GameEvent(
    val kind: GameEventKind,
    val playerIndex: Int,
    val tile: Tile? = null,
    val timestamp: Long,
    val description: String,
)

// === Settings ===

@Serializable
enum class AIDifficulty { EASY, MEDIUM, HARD }

@Serializable
enum class AnimationSpeed { SLOW, NORMAL, FAST }

@Serializable
data class PlayerNames(
    val human: String,
    val ai1: String,
    val ai2: String,
    val ai3: String,
)

@Serializable
data class GameSettings(
    val humanPlayerIndex: Int = 0, // Always 0
    val aiDifficulty: AIDifficulty,
    val animationSpeed: AnimationSpeed,
    val baseScore: Int, // Default 10, range 1-20
    val initialScore: Int, // Default 1000
    val soundEnabled: Boolean,
    val playerNames: PlayerNames,
)

// === Complete Game State ===

@Serializable
data class LastDiscard(
    val tile: Tile,
    val playerIndex: Int,
)

@Serializable
data class RoundDiscard(
    val tile: TileType,
    val playerIndex: Int,
)

@Serializable
data class PiaoTracker(
    val active: Boolean,
    val playerIndex: Int,
    val count: Int, // How many times fortune was floated consecutively
)

@Serializable
data class GameState(
    val wall: List<Tile>,
    val deadWall: List<Tile>,
    val players: List<PlayerState>, // Exactly 4 entries
    val currentPlayerIndex: Int,
    val phase: GamePhase,
    val fortuneTile: TileType? = null, // The 财神 tile type (白板). Null before round starts.
    val dealerIndex: Int = 0,
    val laoCount: Int = 1, // 1, 2, 3+ (consecutive dealer wins)
    val lastDiscard: LastDiscard? = null,
    val pendingReactions: List<Reaction> = emptyList(),
    val responders: List<Int> = emptyList(), // Player indices that have passed
    val turnCount: Int = 0,
    val eventLog: List<GameEvent> = emptyList(),
    val settings: GameSettings,
    // Track exposure counts for 三摊承包
    // Key: "fromPlayerIndex->toPlayerIndex", value: count
    val exposureCounts: Map<String, Int> = emptyMap(),
    // Track discards this round for 漏胡/漏碰
    val currentRoundDiscards: List<RoundDiscard> = emptyList(),
    // Track tile types each player passed on (for 漏胡/漏碰)
    // Key: playerIndex, Value: set of tile type codes they passed on
    val passedReactions: Map<Int, Set<Int>> = emptyMap(),
    // 财飘 tracking
    val piaoTracker: PiaoTracker = PiaoTracker(active = false, playerIndex = -1, count = 0),
    // Last win result for displaying on the win screen
    val lastWinResult: WinResult? = null,
    val lastWinnerIndex: Int? = null,
    val lastWinFromDiscard: Boolean? = null,
    val lastDiscarderIndex: Int? = null,
    // Last drawn tile (for display on the right side)
    val lastDrawnTile: Tile? = null,
    // Payout details for the win screen
    val lastPayouts: List<PayoutEntry> = emptyList(),
    // Win count statistics for each player
    val winCounts: List<Int> = listOf(0, 0, 0, 0),
    // Whether the current awaiting_discard phase came from a wall draw (can self-hu)
    // vs from chi/pong (cannot self-hu). Kong replacement draw counts as wall draw.
    val drewFromWall: Boolean = false,
    // Whether the current draw was from a kong replacement (for 杠开/杠爆 detection)
    val drewFromKong: Boolean = false,
)

// === Scoring ===

@Serializable
data class PayoutEntry(
    val fromPlayer: Int,
    val toPlayer: Int,
    val amount: Int,
    val reason: String,
)

// === AI Types ===

sealed interface AIAction {
    data class Discard(val tileId: String) : AIAction
    data class Chi(val chiOptionIndex: Int) : AIAction
    data object Pong : AIAction
    data class Kong(val kongType: KongType, val tileId: String? = null) : AIAction
    data object Hu : AIAction
    data object Pass : AIAction
    data class CaiPiao(val tileId: String) : AIAction
}
