package com.wintile.core

// ============================================================
// Hangzhou Mahjong (杭州麻将) - Tile Operations
// Port of src/engine/tile.ts
// ============================================================

private object TileIds {
    var next = 0
}

private fun generateTileId(): String = "tile_${TileIds.next++}"

/** Reset tile ID counter (for testing / building a fresh wall) */
fun resetTileIdCounter() {
    TileIds.next = 0
}

/** Create a single tile */
fun createTile(type: TileType): Tile = Tile(id = generateTileId(), type = type)

/** Create all 136 tiles (4 copies of each of the 34 types) */
fun createTileSet(): List<Tile> {
    val tiles = mutableListOf<Tile>()

    // 3 suits × 9 ranks = 27 types, ×4 copies = 108
    for (suit in SUITS) {
        for (rank in RANKS) {
            repeat(4) {
                tiles.add(createTile(TileType.SuitTile(suit, rank)))
            }
        }
    }

    // 7 honors × 4 copies = 28
    for (honor in HONORS) {
        repeat(4) {
            tiles.add(createTile(TileType.HonorTile(honor)))
        }
    }

    return tiles
}

/** Encode tile type to a number 0-33 for fast array-based hand analysis */
fun tileTypeToCode(type: TileType): Int = when (type) {
    is TileType.SuitTile -> type.suit.ordinal * 9 + type.rank - 1
    is TileType.HonorTile -> 27 + type.honor.ordinal
}

/** Decode a number 0-33 back to TileType */
fun codeToTileType(code: Int): TileType = if (code < 27) {
    TileType.SuitTile(SUITS[code / 9], code % 9 + 1)
} else {
    TileType.HonorTile(HONORS[code - 27])
}

/** Check if two tile types are the same */
fun isSameType(a: TileType, b: TileType): Boolean = tileTypeToCode(a) == tileTypeToCode(b)

/** Check if a tile is the fortune tile (白板) */
fun isFortuneTile(type: TileType): Boolean =
    type is TileType.HonorTile && type.honor == HonorName.BAI

/** Check if a tile is a suit tile */
fun isSuitTile(type: TileType): Boolean = type is TileType.SuitTile

/** Check if a tile is an honor tile */
fun isHonorTile(type: TileType): Boolean = type is TileType.HonorTile

/** Get human-readable Chinese name for a tile */
fun tileDisplayName(type: TileType): String = when (type) {
    is TileType.SuitTile -> "${RANK_NAMES[type.rank]}${SUIT_NAMES[type.suit]}"
    is TileType.HonorTile -> HONOR_NAMES[type.honor]!!
}

/** Sort key for ordering tiles in hand display */
fun tileSortKey(type: TileType): Int = tileTypeToCode(type)

/** Sort a hand of tiles by suit then rank */
fun sortHand(tiles: List<Tile>): List<Tile> = tiles.sortedBy { tileSortKey(it.type) }

/** Check if three suit tiles form a valid sequence (e.g., 1-2-3 of same suit) */
fun isSequence(a: TileType, b: TileType, c: TileType): Boolean {
    val sa = a as? TileType.SuitTile ?: return false
    val sb = b as? TileType.SuitTile ?: return false
    val sc = c as? TileType.SuitTile ?: return false
    if (sa.suit != sb.suit || sb.suit != sc.suit) return false

    val ranks = listOf(sa.rank, sb.rank, sc.rank).sorted()
    return ranks[0] + 1 == ranks[1] && ranks[1] + 1 == ranks[2]
}

/** Check if three tile types form a triplet (same type, 3 copies) */
fun isTriplet(a: TileType, b: TileType, c: TileType): Boolean =
    isSameType(a, b) && isSameType(b, c)

/** Validate that the tile set has exactly 136 tiles with correct counts */
fun validateTileSet(tiles: List<Tile>): Boolean {
    if (tiles.size != TOTAL_TILES) return false

    val counts = IntArray(TOTAL_TILE_TYPES)
    for (tile in tiles) {
        counts[tileTypeToCode(tile.type)]++
    }

    return counts.all { it == 4 }
}

/** Pick a tile from a hand by ID */
fun findTileInHand(hand: List<Tile>, tileId: String): Tile? =
    hand.find { it.id == tileId }

/** Remove specific tiles from a hand */
fun removeTilesFromHand(hand: List<Tile>, tilesToRemove: List<Tile>): List<Tile> {
    val removeIds = tilesToRemove.map { it.id }.toSet()
    return hand.filter { it.id !in removeIds }
}
