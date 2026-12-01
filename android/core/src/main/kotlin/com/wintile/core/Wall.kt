package com.wintile.core

// ============================================================
// Hangzhou Mahjong (杭州麻将) - Wall Operations
// Port of src/engine/wall.ts
// ============================================================

data class WallBuild(val wall: List<Tile>, val deadWall: List<Tile>)

data class WallDraw(val tile: Tile, val remainingWall: List<Tile>)

data class DeadWallDraw(val tile: Tile, val remainingDeadWall: List<Tile>)

data class DealResult(val hands: List<List<Tile>>, val remainingWall: List<Tile>)

/** Build a complete wall with separate dead wall for kong replacements */
fun buildWall(seed: Int? = null): WallBuild {
    resetTileIdCounter()
    val allTiles = createTileSet()
    val shuffled = shuffleArray(allTiles, seed)

    // Last DEAD_WALL_SIZE tiles are the dead wall (kong replacements)
    val deadWall = shuffled.takeLast(DEAD_WALL_SIZE)
    val wall = shuffled.dropLast(DEAD_WALL_SIZE)

    return WallBuild(wall = wall, deadWall = deadWall)
}

/** Draw one tile from the live wall */
fun drawTile(wall: List<Tile>): WallDraw? {
    if (wall.isEmpty()) return null
    return WallDraw(tile = wall[0], remainingWall = wall.drop(1))
}

/** Draw a replacement tile from dead wall (after kong) */
fun drawReplacement(deadWall: List<Tile>): DeadWallDraw? {
    if (deadWall.isEmpty()) return null
    return DeadWallDraw(tile = deadWall[0], remainingDeadWall = deadWall.drop(1))
}

/** Deal initial tiles: 13 per player + 1 extra for dealer */
fun dealTiles(wall: List<Tile>, dealerIndex: Int): DealResult {
    val hands: MutableList<MutableList<Tile>> = MutableList(4) { mutableListOf() }

    // Deal 4 tiles at a time, 3 rounds = 12 tiles per player
    var tileIndex = 0
    for (round in 0 until 3) {
        for (player in 0 until 4) {
            repeat(4) {
                hands[player].add(wall[tileIndex++])
            }
        }
    }

    // Deal 1 more tile to each player (13th tile)
    for (player in 0 until 4) {
        hands[player].add(wall[tileIndex++])
    }

    // Dealer gets the 14th tile
    hands[dealerIndex].add(wall[tileIndex++])

    val remainingWall = wall.drop(tileIndex)

    return DealResult(hands = hands, remainingWall = remainingWall)
}

/** How many tiles remain in the wall */
fun tilesRemaining(wall: List<Tile>): Int = wall.size
