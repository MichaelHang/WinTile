package com.wintile.core

// ============================================================
// Hangzhou Mahjong (杭州麻将) - Hand Analysis
// Port of src/engine/hand.ts
// ============================================================

/** Convert a hand of tiles to a 34-element count array */
fun handToCounts(hand: List<Tile>): IntArray {
    val counts = IntArray(TOTAL_TILE_TYPES)
    for (tile in hand) {
        counts[tileTypeToCode(tile.type)]++
    }
    return counts
}

/** Count fortune tiles (白板) in a given set of tiles */
fun countFortuneTiles(tiles: List<Tile>): Int =
    tiles.count { isFortuneTile(it.type) }

/** Get all valid chi (吃) combinations from a discard tile.
 *  Returns lists of 2 tiles from hand that complete a sequence with the discard. */
fun getChiOptions(hand: List<Tile>, discard: Tile): List<List<Tile>> {
    val discardType = discard.type as? TileType.SuitTile ?: return emptyList()

    val suit = discardType.suit
    val rank = discardType.rank
    val options = mutableListOf<List<Tile>>()

    // Check all possible chi patterns centered on the discard
    val patterns = listOf(
        rank - 2 to rank - 1, // discard is the 3rd tile of sequence
        rank - 1 to rank + 1, // discard is the middle tile
        rank + 1 to rank + 2, // discard is the 1st tile
    )

    for ((r1, r2) in patterns) {
        if (r1 < 1 || r2 < 1 || r1 > 9 || r2 > 9) continue

        val need1 = TileType.SuitTile(suit, r1)
        val need2 = TileType.SuitTile(suit, r2)

        val tile1 = findTileOfType(hand, need1)
        val tile2 = findTileOfType(hand, need2)

        if (tile1 != null && tile2 != null && tile1.id != tile2.id) {
            options.add(listOf(tile1, tile2))
        }
    }

    return options
}

/** Check if a hand can pong (碰) a discard */
fun canPong(hand: List<Tile>, discard: Tile): Boolean {
    val discardCode = tileTypeToCode(discard.type)
    val counts = handToCounts(hand)
    return counts[discardCode] >= 2
}

/** Check if a hand can ming kong (明杠) a discard */
fun canMingKong(hand: List<Tile>, discard: Tile): Boolean {
    val discardCode = tileTypeToCode(discard.type)
    val counts = handToCounts(hand)
    return counts[discardCode] >= 3
}

/** Get concealed kong (暗杠) options from a hand */
fun getAnKongOptions(hand: List<Tile>): List<Tile> {
    val counts = handToCounts(hand)
    val options = mutableListOf<Tile>()

    for (code in 0 until TOTAL_TILE_TYPES) {
        if (counts[code] >= 4) {
            // Find one tile of this type (any of the 4 copies)
            val tile = hand.find { tileTypeToCode(it.type) == code }
            if (tile != null) {
                options.add(tile)
            }
        }
    }

    return options
}

/** Get jia gang (加杠) options: adding a tile to an existing exposed pong */
data class JiaGangOption(val tile: Tile, val meldIndex: Int)

fun getJiaGangOptions(hand: List<Tile>, melds: List<Meld>): List<JiaGangOption> {
    val options = mutableListOf<JiaGangOption>()

    for ((i, meld) in melds.withIndex()) {
        if (meld.kind != MeldKind.PONG) continue

        val meldCode = tileTypeToCode(meld.tiles[0].type)
        val tileInHand = hand.find { tileTypeToCode(it.type) == meldCode }

        if (tileInHand != null) {
            options.add(JiaGangOption(tile = tileInHand, meldIndex = i))
        }
    }

    return options
}

/** Find the first tile in hand matching a given type */
private fun findTileOfType(hand: List<Tile>, type: TileType): Tile? =
    hand.find { isSameType(it.type, type) }

/** Get all tiles from hand that match a specific type (for pong/kong claims) */
fun getTilesOfType(hand: List<Tile>, type: TileType, count: Int): List<Tile> =
    hand.filter { isSameType(it.type, type) }.take(count)

/** Check if a tile type is a terminal (1 or 9) or honor - used for AI discard strategy */
fun isTerminalOrHonor(type: TileType): Boolean = when (type) {
    is TileType.HonorTile -> true
    is TileType.SuitTile -> type.rank == 1 || type.rank == 9
}

/** Check if a tile type is an honor */
fun isHonor(type: TileType): Boolean = type is TileType.HonorTile

/** Get the next tile in sequence (for suit tiles) */
fun getNextTile(type: TileType): TileType? {
    val suitTile = type as? TileType.SuitTile ?: return null
    if (suitTile.rank >= 9) return null
    return TileType.SuitTile(suitTile.suit, suitTile.rank + 1)
}

/** Get the previous tile in sequence (for suit tiles) */
fun getPrevTile(type: TileType): TileType? {
    val suitTile = type as? TileType.SuitTile ?: return null
    if (suitTile.rank <= 1) return null
    return TileType.SuitTile(suitTile.suit, suitTile.rank - 1)
}

/** Get tile codes that could form a pair (for tenpai analysis) */
fun getPairCandidates(counts: IntArray): List<Int> {
    val candidates = mutableListOf<Int>()
    for (code in 0 until TOTAL_TILE_TYPES) {
        if (counts[code] >= 1) {
            candidates.add(code)
        }
    }
    return candidates
}
