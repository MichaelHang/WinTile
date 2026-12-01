package com.wintile.core

// ============================================================
// Hangzhou Mahjong (杭州麻将) - Constants
// Port of src/engine/constants.ts
// ============================================================

// === Tile Sets ===

val SUITS: List<Suit> = listOf(Suit.WAN, Suit.TIAO, Suit.TONG)
val RANKS: List<Int> = listOf(1, 2, 3, 4, 5, 6, 7, 8, 9)

val HONORS: List<HonorName> = listOf(
    HonorName.EAST,
    HonorName.SOUTH,
    HonorName.WEST,
    HonorName.NORTH,
    HonorName.ZHONG,
    HonorName.FA,
    HonorName.BAI,
)

// Total tiles: 3 suits × 9 ranks × 4 copies + 7 honors × 4 copies = 108 + 28 = 136
const val TOTAL_TILES = 136
const val TILES_PER_PLAYER = 13
const val DEAD_WALL_SIZE = 14 // 7 stacks reserved for kong replacements
const val WALL_EXHAUST_THRESHOLD = 20 // ≤20 tiles left → draw (流局)

// === Tile Display Names (Chinese) ===

val SUIT_NAMES: Map<Suit, String> = mapOf(
    Suit.WAN to "万",
    Suit.TIAO to "条",
    Suit.TONG to "筒",
)

val RANK_NAMES: Map<Int, String> = mapOf(
    1 to "一", 2 to "二", 3 to "三", 4 to "四", 5 to "五",
    6 to "六", 7 to "七", 8 to "八", 9 to "九",
)

val HONOR_NAMES: Map<HonorName, String> = mapOf(
    HonorName.EAST to "东",
    HonorName.SOUTH to "南",
    HonorName.WEST to "西",
    HonorName.NORTH to "北",
    HonorName.ZHONG to "中",
    HonorName.FA to "发",
    HonorName.BAI to "白",
)

// === Fortune Tile (财神) ===
// 白板 (White Dragon) is the permanent fortune tile
val FORTUNE_TILE: TileType = TileType.HonorTile(HonorName.BAI)

// === Tile Encoding ===
// Encode 34 tile types into numbers 0-33 for fast array-based operations
// 0-8: wan 1-9
// 9-17: tiao 1-9
// 18-26: tong 1-9
// 27-30: east, south, west, north
// 31-33: zhong, fa, bai

val TILE_ENCODING: Map<String, Int> = buildMap {
    SUITS.forEachIndexed { si, suit ->
        RANKS.forEach { rank ->
            put("${suit.name.lowercase()}$rank", si * 9 + rank - 1)
        }
    }
    HONORS.forEachIndexed { hi, honor ->
        put(honor.name.lowercase(), 27 + hi)
    }
}

const val TOTAL_TILE_TYPES = 34

// Lao multiplier by consecutive dealer wins
fun getLaoMultiplier(laoCount: Int, isWinnerDealer: Boolean, isLoserDealer: Boolean): Int {
    // Between dealer and non-dealer: apply lao multiplier
    if (isWinnerDealer != isLoserDealer) {
        if (laoCount >= 3) return 8
        if (laoCount == 2) return 4
        return 2 // 1 lao
    }
    // Between non-dealers: always 1
    return 1
}

// === AI Timing ===
const val AI_THINK_DELAY_MS = 600L
const val AI_DISCARD_DELAY_MS = 500L
const val HUMAN_REACTION_TIMEOUT_MS = 15000L
