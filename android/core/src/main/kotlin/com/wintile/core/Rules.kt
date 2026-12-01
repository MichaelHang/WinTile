package com.wintile.core

// ============================================================
// Hangzhou Mahjong (杭州麻将) - Rules & Move Validation
// Port of src/engine/rules.ts
// ============================================================

// Get all available reactions for each non-current player after a discard
fun getAvailableReactions(state: GameState, lastDiscard: LastDiscard): List<Reaction> {
    val reactions = mutableListOf<Reaction>()
    val discardPlayer = lastDiscard.playerIndex
    val discardTileCode = tileTypeToCode(lastDiscard.tile.type)

    for (i in 0 until 4) {
        if (i == discardPlayer) continue

        val player = state.players[i]
        val hand = player.hand
        val melds = player.melds
        val discard = lastDiscard.tile

        // Check if player has passed on this tile type (漏胡/漏碰)
        val hasPassed = state.passedReactions[i]?.contains(discardTileCode) == true

        // Check Hu (highest priority)
        val winResult = checkWin(
            hand + discard,
            melds,
            discard,
            state.fortuneTile,
            WinContext(fromDraw = false, fromDiscard = true, discardPlayer = discardPlayer),
        )

        if (winResult != null) {
            // Check if discard win is allowed based on lao count
            // And check 漏胡: if player passed on this tile type, cannot hu
            if (
                canWinOnDiscard(state, i, discardPlayer) &&
                !hasPassed &&
                hasMinimumTai(winResult, hand + discard, melds)
            ) {
                reactions.add(Reaction(kind = ReactionKind.HU, playerIndex = i))
            }
        }

        // Check Kong (ming kong from discard) — only if there's a replacement tile available
        if (canMingKong(hand, discard) && state.deadWall.isNotEmpty()) {
            reactions.add(
                Reaction(kind = ReactionKind.KONG, playerIndex = i, kongType = KongType.MINGKONG)
            )
        }

        // Check Pong (漏碰: if player passed on this tile type, cannot pong)
        if (canPong(hand, discard) && !hasPassed) {
            reactions.add(Reaction(kind = ReactionKind.PONG, playerIndex = i))
        }

        // Check Chi (only from the player to the left, and only for human players)
        // In Hangzhou, chi can only be from the player whose turn precedes yours
        if (isNextPlayer(discardPlayer, i)) {
            val chiOptions = getChiOptions(hand, discard)
            if (chiOptions.isNotEmpty()) {
                reactions.add(
                    Reaction(
                        kind = ReactionKind.CHI,
                        playerIndex = i,
                        chiOptions = chiOptions.map { ChiOption(tiles = it) },
                    )
                )
            }
        }
    }

    return reactions
}

// Resolve reaction priority: Hu > Pong/Kong > Chi
// Returns the highest-priority reaction, or null if none
fun resolveReactionPriority(reactions: List<Reaction>): Reaction? {
    if (reactions.isEmpty()) return null

    // Priority 1: Hu
    val huReactions = reactions.filter { it.kind == ReactionKind.HU }
    if (huReactions.isNotEmpty()) {
        // If multiple can hu, the first in turn order from discard player wins
        return huReactions[0]
    }

    // Priority 2: Pong / Kong (these share priority, first claimant wins)
    val pongKongReactions = reactions.filter { it.kind == ReactionKind.PONG || it.kind == ReactionKind.KONG }
    if (pongKongReactions.isNotEmpty()) {
        return pongKongReactions[0]
    }

    // Priority 3: Chi
    val chiReactions = reactions.filter { it.kind == ReactionKind.CHI }
    if (chiReactions.isNotEmpty()) {
        return chiReactions[0]
    }

    return null
}

// Check if a player can win on a discard (based on lao rules)
private fun canWinOnDiscard(state: GameState, winnerIndex: Int, discardPlayerIndex: Int): Boolean {
    val laoCount = state.laoCount

    // At 3+ lao: dealer can win off anyone, non-dealers can win off dealer
    if (laoCount >= 3) {
        val winnerIsDealer = state.players[winnerIndex].isDealer
        val discarderIsDealer = state.players[discardPlayerIndex].isDealer

        // Non-dealers cannot win off other non-dealers
        if (!winnerIsDealer && !discarderIsDealer) return false

        return true
    }

    // At 1-2 lao: only self-draw wins are allowed (杭州麻将规则)
    return false
}

// Check if chi claim is valid (must be from the player to the left)
fun isValidChiClaim(discardPlayerIndex: Int, claimantIndex: Int): Boolean =
    isNextPlayer(discardPlayerIndex, claimantIndex)

// Check if player i is next after player j (in counter-clockwise order)
private fun isNextPlayer(from: Int, to: Int): Boolean {
    // In our layout: bottom(0)→right(1)→top(2)→left(3)→bottom(0)
    return (from + 1) % 4 == to
}

// Get the next player index (counter-clockwise)
fun getNextPlayerIndex(current: Int): Int = (current + 1) % 4

// Check if a self-draw kong (暗杠) action is valid
@Suppress("UNUSED_PARAMETER")
fun canConcealedKong(hand: List<Tile>, meldCount: Int, wallRemaining: Int): Boolean {
    // Must have 4 identical tiles in hand
    // Must have enough tiles remaining (4 melds total max)
    if (meldCount >= 4) return false

    val anKongOptions = getAnKongOptions(hand)
    return anKongOptions.isNotEmpty()
}

// Check if jia gang (加杠) is valid
fun canJiaGang(hand: List<Tile>, melds: List<Meld>): Boolean {
    val options = getJiaGangOptions(hand, melds)
    return options.isNotEmpty()
}

// Check for 漏胡 (missed hu): if player passed on a hu-able tile,
// they cannot hu on the same tile again in the same round
fun isLouHu(tile: Tile, playerIndex: Int, passedReactions: Map<Int, Set<Int>>): Boolean {
    val tileCode = tileTypeToCode(tile.type)
    return passedReactions[playerIndex]?.contains(tileCode) == true
}

// Check for 漏碰 (missed pong): same logic as 漏胡 but for pong
fun isLouPong(tile: Tile, playerIndex: Int, passedReactions: Map<Int, Set<Int>>): Boolean =
    isLouHu(tile, playerIndex, passedReactions)

// Check if wall is exhausted (流局)
fun isWallExhausted(wallRemaining: Int, threshold: Int = WALL_EXHAUST_THRESHOLD): Boolean =
    wallRemaining <= threshold

// Check for 十风 (10 consecutive wind/honor discards)
fun isTenWinds(discards: List<Tile>): Boolean {
    if (discards.size < 10) return false
    return discards.takeLast(10).all { it.type is TileType.HonorTile }
}

// Update exposure counts for 三摊承包 tracking
fun updateExposureCounts(
    exposureCounts: Map<String, Int>,
    fromPlayer: Int,
    toPlayer: Int,
): Map<String, Int> {
    val key = "$fromPlayer->$toPlayer"
    val updated = exposureCounts.toMutableMap()
    updated[key] = (updated[key] ?: 0) + 1
    return updated
}
