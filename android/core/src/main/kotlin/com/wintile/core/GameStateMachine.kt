package com.wintile.core

import kotlin.random.Random

// ============================================================
// Hangzhou Mahjong (杭州麻将) - Game State Machine
// Pure state transition functions: (state, action) => newState
// Port of src/engine/state.ts
// ============================================================

// Helper: random dealer for new game
private fun randomDealerIndex(): Int = Random.nextInt(4)

// Create initial game state
fun createInitialState(settings: GameSettings, dealerIndex: Int? = null): GameState {
    val finalDealerIndex = dealerIndex ?: randomDealerIndex()
    return GameState(
        wall = emptyList(),
        deadWall = emptyList(),
        players = listOf(
            createPlayer(0, settings.playerNames.human, finalDealerIndex == 0, true, settings.initialScore),
            createPlayer(1, settings.playerNames.ai1, finalDealerIndex == 1, false, settings.initialScore),
            createPlayer(2, settings.playerNames.ai2, finalDealerIndex == 2, false, settings.initialScore),
            createPlayer(3, settings.playerNames.ai3, finalDealerIndex == 3, false, settings.initialScore),
        ),
        currentPlayerIndex = finalDealerIndex,
        phase = GamePhase.IDLE,
        fortuneTile = null,
        dealerIndex = finalDealerIndex,
        laoCount = 1,
        lastDiscard = null,
        pendingReactions = emptyList(),
        responders = emptyList(),
        turnCount = 0,
        eventLog = emptyList(),
        settings = settings,
        exposureCounts = emptyMap(),
        currentRoundDiscards = emptyList(),
        passedReactions = emptyMap(),
        piaoTracker = PiaoTracker(active = false, playerIndex = -1, count = 0),
        lastWinResult = null,
        lastWinnerIndex = null,
        lastWinFromDiscard = false,
        lastDiscarderIndex = null,
        winCounts = listOf(0, 0, 0, 0),
        drewFromWall = false,
        drewFromKong = false,
    )
}

private fun createPlayer(index: Int, name: String, isDealer: Boolean, isHuman: Boolean, initialScore: Int): PlayerState =
    PlayerState(
        index = index,
        hand = emptyList(),
        melds = emptyList(),
        discards = emptyList(),
        isDealer = isDealer,
        isHuman = isHuman,
        score = initialScore,
        name = name,
    )

// Start a new round
fun startRound(state: GameState, seed: Int? = null): GameState {
    val built = buildWall(seed)
    val dealt = dealTiles(built.wall, state.dealerIndex)

    val players = state.players.mapIndexed { i, p ->
        p.copy(hand = sortHand(dealt.hands[i]), melds = emptyList(), discards = emptyList())
    }

    // Fortune tile is 白板 (White Dragon)
    val fortuneTile = TileType.HonorTile(HonorName.BAI)

    val event = GameEvent(
        kind = GameEventKind.ROUND_START,
        playerIndex = state.dealerIndex,
        timestamp = System.currentTimeMillis(),
        description = "第${state.laoCount}老庄 - 庄家: ${players[state.dealerIndex].name}",
    )

    return state.copy(
        wall = dealt.remainingWall,
        deadWall = built.deadWall,
        players = players,
        fortuneTile = fortuneTile,
        currentPlayerIndex = state.dealerIndex,
        phase = GamePhase.PLAYER_TURN,
        lastDiscard = null,
        pendingReactions = emptyList(),
        responders = emptyList(),
        turnCount = 0,
        eventLog = state.eventLog + event,
        currentRoundDiscards = emptyList(),
        passedReactions = emptyMap(),
        exposureCounts = emptyMap(),
        piaoTracker = PiaoTracker(active = false, playerIndex = -1, count = 0),
        lastWinResult = null,
        lastWinnerIndex = null,
        lastWinFromDiscard = false,
        lastDiscarderIndex = null,
        drewFromWall = false,
    )
}

// Execute a draw (current player draws from wall)
// If the player already has 14 tiles (e.g., dealer's first turn), skip draw
fun executeDraw(state: GameState): GameState {
    if (state.phase != GamePhase.PLAYER_TURN) return state

    val playerIndex = state.currentPlayerIndex
    val player = state.players[playerIndex]

    // 庄家第一轮不摸牌（起手 14 张）
    if (state.turnCount == 0 && player.hand.size >= 14) {
        return state.copy(phase = GamePhase.AWAITING_DISCARD)
    }

    val result = drawTile(state.wall)
    if (result == null) {
        // Wall exhausted
        return state.copy(
            phase = GamePhase.ROUND_OVER,
            eventLog = state.eventLog + GameEvent(
                kind = GameEventKind.ROUND_END,
                playerIndex = -1,
                timestamp = System.currentTimeMillis(),
                description = "流局 - 牌墙已空",
            ),
        )
    }

    val players = state.players.toMutableList()
    players[playerIndex] = players[playerIndex].copy(
        hand = sortHand(players[playerIndex].hand + result.tile),
    )

    val event = GameEvent(
        kind = GameEventKind.DRAW,
        playerIndex = playerIndex,
        tile = result.tile,
        timestamp = System.currentTimeMillis(),
        description = "${players[playerIndex].name} 摸牌",
    )

    val newState = state.copy(
        wall = result.remainingWall,
        players = players,
        phase = GamePhase.AWAITING_DISCARD,
        eventLog = state.eventLog + event,
        turnCount = state.turnCount + 1,
        drewFromWall = true,
        drewFromKong = false, // Regular draw, not kong replacement
        lastDrawnTile = result.tile, // Store the drawn tile for display
    )

    // Check wall exhaustion after draw
    if (newState.wall.size + newState.deadWall.size <= WALL_EXHAUST_THRESHOLD) {
        return newState.copy(
            phase = GamePhase.ROUND_OVER,
            eventLog = newState.eventLog + GameEvent(
                kind = GameEventKind.ROUND_END,
                playerIndex = -1,
                timestamp = System.currentTimeMillis(),
                description = "流局 - 牌墙不足",
            ),
        )
    }

    return newState
}

// Execute a discard (current player discards chosen tile)
fun executeDiscard(state: GameState, tileId: String): GameState {
    if (state.phase != GamePhase.AWAITING_DISCARD) return state

    val playerIndex = state.currentPlayerIndex
    val player = state.players[playerIndex]
    val tileIndex = player.hand.indexOfFirst { it.id == tileId }
    if (tileIndex == -1) return state

    val discarded = player.hand[tileIndex]
    val newHand = sortHand(player.hand.filterIndexed { idx, _ -> idx != tileIndex })

    val players = state.players.toMutableList()
    players[playerIndex] = players[playerIndex].copy(
        hand = newHand,
        discards = players[playerIndex].discards + discarded,
    )

    // Auto-detect 财飘: if the player discards a fortune tile and the resulting hand is
    // in 爆头 state (would win on any tile), treat it as 财飘 automatically — no separate
    // declaration button required. This matches the rule "2 财神, discard 1 → 财飘".
    var piaoTracker = state.piaoTracker
    var discardDescription = "${players[playerIndex].name} 打出 ${getTileName(discarded)}"
    if (
        state.fortuneTile != null &&
        isFortuneTile(discarded.type) &&
        // canCaiPiao expects the hand BEFORE this discard (it discards one fortune internally
        // and requires ≥2 fortune tiles), so pass the original 14-tile hand.
        canCaiPiao(player.hand, players[playerIndex].melds, state.fortuneTile)
    ) {
        piaoTracker = PiaoTracker(
            active = true,
            playerIndex = playerIndex,
            count = if (state.piaoTracker.active && state.piaoTracker.playerIndex == playerIndex)
                state.piaoTracker.count + 1 else 1,
        )
        discardDescription = "${players[playerIndex].name} 财飘 - 打出财神"
    }

    val event = GameEvent(
        kind = GameEventKind.DISCARD,
        playerIndex = playerIndex,
        tile = discarded,
        timestamp = System.currentTimeMillis(),
        description = discardDescription,
    )

    // Compute available reactions for other players
    val lastDiscard = LastDiscard(tile = discarded, playerIndex = playerIndex)
    val reactions = getAvailableReactions(
        state.copy(players = players, lastDiscard = lastDiscard),
        lastDiscard,
    )

    return state.copy(
        players = players,
        lastDiscard = lastDiscard,
        lastDrawnTile = null, // Drawn tile is no longer "just drawn" — clears the right-side indicator
        pendingReactions = reactions,
        responders = emptyList(),
        phase = GamePhase.AWAITING_REACTIONS,
        eventLog = state.eventLog + event,
        currentRoundDiscards = state.currentRoundDiscards + RoundDiscard(tile = discarded.type, playerIndex = playerIndex),
        piaoTracker = piaoTracker,
    )
}

// ── Shared helper: apply a chi / pong / mingkong claim ──────────
private fun applyClaimedDiscard(
    state: GameState,
    playerIndex: Int,
    handTilesToRemove: List<Tile>,
    meld: Meld,
    eventDescription: String,
): GameState {
    val discarderIndex = state.lastDiscard!!.playerIndex
    val discard = state.lastDiscard!!.tile

    // Remove claimed tiles from hand
    val player = state.players[playerIndex]
    val removeIds = handTilesToRemove.map { it.id }.toSet()
    val newHand = sortHand(player.hand.filter { it.id !in removeIds })

    // Remove claimed tile from discarder's discards
    val discarder = state.players[discarderIndex]
    val discardIdx = discarder.discards.indexOfFirst { it.id == discard.id }
    val newDiscards = if (discardIdx >= 0) {
        discarder.discards.filterIndexed { idx, _ -> idx != discardIdx }
    } else {
        discarder.discards
    }

    // Build players array
    val players = state.players.toMutableList()
    players[playerIndex] = players[playerIndex].copy(
        hand = newHand,
        melds = players[playerIndex].melds + meld,
    )
    players[discarderIndex] = players[discarderIndex].copy(
        discards = newDiscards,
    )

    // Update exposure counts for 三摊承包 tracking
    val exposureCounts = state.exposureCounts.toMutableMap()
    val key = "$discarderIndex->$playerIndex"
    exposureCounts[key] = (exposureCounts[key] ?: 0) + 1

    val event = GameEvent(
        kind = when (meld.kind) {
            MeldKind.MINGKONG -> GameEventKind.KONG
            MeldKind.CHI -> GameEventKind.CHI
            MeldKind.PONG -> GameEventKind.PONG
            else -> GameEventKind.KONG
        },
        playerIndex = playerIndex,
        tile = discard,
        timestamp = System.currentTimeMillis(),
        description = eventDescription,
    )

    return state.copy(
        players = players,
        currentPlayerIndex = playerIndex,
        phase = GamePhase.AWAITING_DISCARD,
        lastDiscard = null,
        pendingReactions = emptyList(),
        responders = emptyList(),
        eventLog = state.eventLog + event,
        exposureCounts = exposureCounts,
        drewFromWall = false,
        drewFromKong = false,
    )
}

// Execute chi reaction
fun executeChi(state: GameState, playerIndex: Int, chiOptionIndex: Int): GameState {
    if (state.lastDiscard == null) return state

    val reaction = state.pendingReactions.find {
        it.kind == ReactionKind.CHI && it.playerIndex == playerIndex
    } ?: return state
    if (chiOptionIndex >= reaction.chiOptions.size) return state

    val chiTiles = reaction.chiOptions[chiOptionIndex].tiles
    val meld = Meld(
        kind = MeldKind.CHI,
        tiles = listOf(state.lastDiscard!!.tile) + chiTiles,
        discardFrom = state.lastDiscard!!.playerIndex,
    )

    return applyClaimedDiscard(state, playerIndex, chiTiles, meld, "${state.players[playerIndex].name} 吃")
}

// Execute pong reaction
fun executePong(state: GameState, playerIndex: Int): GameState {
    if (state.lastDiscard == null) return state

    val discard = state.lastDiscard!!.tile
    val player = state.players[playerIndex]

    val matchingTiles = getTilesOfType(player.hand, discard.type, 2)
    if (matchingTiles.size < 2) return state

    val meld = Meld(
        kind = MeldKind.PONG,
        tiles = listOf(discard) + matchingTiles,
        discardFrom = state.lastDiscard!!.playerIndex,
    )

    return applyClaimedDiscard(state, playerIndex, matchingTiles, meld, "${state.players[playerIndex].name} 碰")
}

// Execute kong (明杠 from discard)
fun executeMingKong(state: GameState, playerIndex: Int): GameState {
    if (state.lastDiscard == null) return state

    val discard = state.lastDiscard!!.tile
    val player = state.players[playerIndex]

    val matchingTiles = getTilesOfType(player.hand, discard.type, 3)
    if (matchingTiles.size < 3) return state

    val meld = Meld(
        kind = MeldKind.MINGKONG,
        tiles = listOf(discard) + matchingTiles,
        discardFrom = state.lastDiscard!!.playerIndex,
    )

    // Apply the common claim logic first
    val claimed = applyClaimedDiscard(state, playerIndex, matchingTiles, meld, "${state.players[playerIndex].name} 明杠")

    // Draw replacement from dead wall — on top of the claimed state
    val replResult = drawReplacement(claimed.deadWall) ?: return state

    val newPlayers = claimed.players.toMutableList()
    newPlayers[playerIndex] = newPlayers[playerIndex].copy(
        hand = sortHand(newPlayers[playerIndex].hand + replResult.tile),
    )

    return claimed.copy(
        players = newPlayers,
        deadWall = replResult.remainingDeadWall,
        phase = GamePhase.REPLACEMENT_DRAW,
        lastDrawnTile = replResult.tile,
        drewFromKong = true,
    )
}

// Execute concealed kong (暗杠)
fun executeAnKong(state: GameState, tileId: String): GameState {
    val playerIndex = state.currentPlayerIndex
    val player = state.players[playerIndex]

    // Find the tile the player selected in their hand
    val selected = player.hand.find { it.id == tileId } ?: return state

    // Verify there are at least 4 identical tiles of that type
    val targetCode = tileTypeToCode(selected.type)
    val targetTiles = player.hand.filter { tileTypeToCode(it.type) == targetCode }
    if (targetTiles.size < 4) return state

    val meld = Meld(kind = MeldKind.ANKONG, tiles = targetTiles.take(4))

    val kongIds = targetTiles.take(4).map { it.id }.toSet()
    val newHand = player.hand.filter { it.id !in kongIds }

    // Draw replacement
    val replResult = drawReplacement(state.deadWall) ?: return state

    val players = state.players.toMutableList()
    players[playerIndex] = players[playerIndex].copy(
        hand = sortHand(newHand + replResult.tile),
        melds = players[playerIndex].melds + meld,
    )

    val event = GameEvent(
        kind = GameEventKind.KONG,
        playerIndex = playerIndex,
        timestamp = System.currentTimeMillis(),
        description = "${players[playerIndex].name} 暗杠",
    )

    return state.copy(
        players = players,
        deadWall = replResult.remainingDeadWall,
        phase = GamePhase.REPLACEMENT_DRAW,
        eventLog = state.eventLog + event,
        lastDrawnTile = replResult.tile, // Track replacement tile for win detection
        drewFromKong = true, // Mark as kong replacement draw
    )
}

// Execute jia gang (加杠 - add to existing pong)
fun executeJiaGang(state: GameState, tileId: String): GameState {
    val playerIndex = state.currentPlayerIndex
    val player = state.players[playerIndex]

    // Find the specific tile the player selected
    player.hand.find { it.id == tileId } ?: return state

    val jiaGangOptions = getJiaGangOptions(player.hand, player.melds)
    // Match the selected tile to a valid jia-gang option
    val option = jiaGangOptions.find { it.tile.id == tileId } ?: return state

    val meld = player.melds[option.meldIndex]
    val tile = option.tile

    // Update meld from pong to jiagang
    val newMelds = player.melds.toMutableList()
    newMelds[option.meldIndex] = meld.copy(
        kind = MeldKind.JIAGANG,
        tiles = meld.tiles + tile,
    )

    val newHand = player.hand.filter { it.id != tile.id }

    // Draw replacement
    val replResult = drawReplacement(state.deadWall) ?: return state

    val players = state.players.toMutableList()
    players[playerIndex] = players[playerIndex].copy(
        hand = sortHand(newHand + replResult.tile),
        melds = newMelds,
    )

    val event = GameEvent(
        kind = GameEventKind.KONG,
        playerIndex = playerIndex,
        tile = tile,
        timestamp = System.currentTimeMillis(),
        description = "${players[playerIndex].name} 加杠",
    )

    return state.copy(
        players = players,
        deadWall = replResult.remainingDeadWall,
        phase = GamePhase.REPLACEMENT_DRAW,
        eventLog = state.eventLog + event,
        lastDrawnTile = replResult.tile, // Track replacement tile for win detection
        drewFromKong = true, // Mark as kong replacement draw
    )
}

// Execute 财飘 (voluntarily discard fortune tile for multiplier)
fun executeCaiPiao(state: GameState, tileId: String): GameState {
    if (state.phase != GamePhase.AWAITING_DISCARD) return state

    val playerIndex = state.currentPlayerIndex
    val player = state.players[playerIndex]

    // Find the tile to discard
    val tileIndex = player.hand.indexOfFirst { it.id == tileId }
    if (tileIndex == -1) return state

    val tile = player.hand[tileIndex]

    // Verify it's a fortune tile
    if (state.fortuneTile == null || !isFortuneTile(tile.type)) return state

    // Discard the fortune tile
    val newHand = player.hand.filterIndexed { idx, _ -> idx != tileIndex }

    val players = state.players.toMutableList()
    players[playerIndex] = players[playerIndex].copy(
        hand = newHand,
        discards = players[playerIndex].discards + tile,
    )

    // Update piao tracker
    val piaoTracker = PiaoTracker(
        active = true,
        playerIndex = playerIndex,
        count = if (state.piaoTracker.active && state.piaoTracker.playerIndex == playerIndex)
            state.piaoTracker.count + 1 else 1,
    )

    val event = GameEvent(
        kind = GameEventKind.DISCARD,
        playerIndex = playerIndex,
        tile = tile,
        timestamp = System.currentTimeMillis(),
        description = "${players[playerIndex].name} 财飘 - 打出财神",
    )

    return state.copy(
        players = players,
        phase = GamePhase.AWAITING_REACTIONS,
        lastDiscard = LastDiscard(tile = tile, playerIndex = playerIndex),
        pendingReactions = emptyList(),
        responders = emptyList(),
        eventLog = state.eventLog + event,
        currentRoundDiscards = state.currentRoundDiscards + RoundDiscard(tile = tile.type, playerIndex = playerIndex),
        piaoTracker = piaoTracker,
    )
}

// Execute hu (declare win)
fun executeHu(state: GameState, playerIndex: Int): GameState {
    val player = state.players[playerIndex]

    // Determine the winning tile and how it was obtained
    val lastTile: Tile
    var fromDraw = false

    if (state.lastDiscard != null && state.phase == GamePhase.AWAITING_REACTIONS) {
        // Win from discard
        lastTile = state.lastDiscard!!.tile
        fromDraw = false
    } else if (state.drewFromWall) {
        // Win from self-draw (must have drawn from wall)
        lastTile = state.lastDrawnTile ?: player.hand.last()
        fromDraw = true
    } else {
        // Cannot self-hu if didn't draw from wall (e.g., after chi/pong)
        return state
    }

    var winResult = checkWin(
        if (fromDraw) player.hand else player.hand + lastTile,
        player.melds,
        lastTile,
        state.fortuneTile,
        WinContext(fromDraw = fromDraw, fromDiscard = !fromDraw, drewFromKong = state.drewFromKong),
    ) ?: return state

    // Check for 财飘: if player discarded fortune tile(s) and now wins
    if (state.piaoTracker.active && state.piaoTracker.playerIndex == playerIndex) {
        winResult = winResult.copy(
            isCaiPiao = true,
            piaoCount = state.piaoTracker.count,
        )
    }

    // Check minimum tai requirement
    if (!hasMinimumTai(winResult, player.hand, player.melds)) return state

    // Calculate payouts and update scores
    val discarderIndex = if (fromDraw) null else state.lastDiscard?.playerIndex
    val payouts = calculatePayouts(
        winnerIndex = playerIndex,
        discarderIndex = discarderIndex,
        players = state.players,
        winResult = winResult,
        laoCount = state.laoCount,
        baseScore = state.settings.baseScore,
        exposureCounts = state.exposureCounts,
    )

    // Apply payouts to player scores
    val newPlayers = state.players.map { it.copy() }.toMutableList()
    for (payout in payouts) {
        newPlayers[payout.fromPlayer] = newPlayers[payout.fromPlayer].copy(score = newPlayers[payout.fromPlayer].score - payout.amount)
        newPlayers[payout.toPlayer] = newPlayers[payout.toPlayer].copy(score = newPlayers[payout.toPlayer].score + payout.amount)
    }

    // When winning from a discard, remove the claimed tile from the discarder's
    // discards (matching the behavior of executeChi / executePong / executeMingKong).
    if (!fromDraw && discarderIndex != null) {
        val discarder = newPlayers[discarderIndex]
        val discardIdx = discarder.discards.indexOfFirst { it.id == lastTile.id }
        if (discardIdx >= 0) {
            newPlayers[discarderIndex] = discarder.copy(
                discards = discarder.discards.filterIndexed { idx, _ -> idx != discardIdx },
            )
        }
    }

    val event = GameEvent(
        kind = GameEventKind.HU,
        playerIndex = playerIndex,
        tile = lastTile,
        timestamp = System.currentTimeMillis(),
        description = "${player.name} 胡了! ${if (fromDraw) "(自摸)" else "(放铳)"}",
    )

    // Increment win count for the winner
    val winCounts = state.winCounts.toMutableList()
    winCounts[playerIndex] = winCounts[playerIndex] + 1

    return state.copy(
        players = newPlayers,
        phase = GamePhase.DECLARING_WIN,
        eventLog = state.eventLog + event,
        lastWinResult = winResult,
        lastWinnerIndex = playerIndex,
        lastWinFromDiscard = !fromDraw,
        lastDiscarderIndex = discarderIndex,
        lastPayouts = payouts,
        winCounts = winCounts,
    )
}

// All players passed on reactions - advance to next turn
fun executePassAll(state: GameState): GameState {
    if (state.phase != GamePhase.AWAITING_REACTIONS) return state

    val nextPlayer = getNextPlayerIndex(state.currentPlayerIndex)

    return state.copy(
        currentPlayerIndex = nextPlayer,
        phase = GamePhase.PLAYER_TURN,
        lastDiscard = null,
        pendingReactions = emptyList(),
        responders = emptyList(),
    )
}

// Execute pass for a specific player (removes their reactions from pending)
fun executePlayerPass(state: GameState, playerIndex: Int): GameState {
    // Remove this player's reactions from pending list
    val remainingReactions = state.pendingReactions.filter { it.playerIndex != playerIndex }

    val responders = state.responders + playerIndex

    // Track passed tile type for 漏胡/漏碰
    val passedReactions = state.passedReactions.toMutableMap()
    if (state.lastDiscard != null) {
        val tileCode = tileTypeToCode(state.lastDiscard!!.tile.type)
        val set = passedReactions.getOrPut(playerIndex) { mutableSetOf() }.toMutableSet()
        set.add(tileCode)
        passedReactions[playerIndex] = set
    }

    // If no more reactions pending, advance to next player's turn
    if (remainingReactions.isEmpty()) {
        return state.copy(
            currentPlayerIndex = getNextPlayerIndex(state.currentPlayerIndex),
            phase = GamePhase.PLAYER_TURN,
            lastDiscard = null,
            pendingReactions = emptyList(),
            responders = emptyList(),
            passedReactions = passedReactions,
        )
    }

    // Still have other players' reactions to process
    return state.copy(
        pendingReactions = remainingReactions,
        responders = responders,
        passedReactions = passedReactions,
    )
}

// Check and handle wall exhaustion
fun checkWallExhaustion(state: GameState): GameState {
    if (
        state.phase == GamePhase.PLAYER_TURN &&
        state.wall.size + state.deadWall.size <= WALL_EXHAUST_THRESHOLD
    ) {
        return state.copy(
            phase = GamePhase.ROUND_OVER,
            eventLog = state.eventLog + GameEvent(
                kind = GameEventKind.ROUND_END,
                playerIndex = -1,
                timestamp = System.currentTimeMillis(),
                description = "流局 - 牌墙不足",
            ),
        )
    }
    return state
}

// Advance dealer (or maintain for consecutive wins)
// Also syncs isDealer flags on all player objects so callers don't need to patch.
fun advanceDealer(state: GameState, winnerIndex: Int?): GameState {
    val dealerIndex: Int
    val laoCount: Int

    if (winnerIndex == null) {
        // Draw (流局) — dealer continues, lao increases (same as dealer self-draw win).
        dealerIndex = state.dealerIndex
        laoCount = minOf(state.laoCount + 1, 3)
    } else if (state.players[winnerIndex].isDealer) {
        // Dealer won - continues as dealer, lao increases
        dealerIndex = winnerIndex
        laoCount = minOf(state.laoCount + 1, 3)
    } else {
        // Non-dealer won - dealer rotates to winner
        dealerIndex = winnerIndex
        laoCount = 1
    }

    return state.copy(
        dealerIndex = dealerIndex,
        laoCount = laoCount,
        players = state.players.mapIndexed { i, p -> p.copy(isDealer = i == dealerIndex) },
    )
}

// Rotate player positions for display
fun rotatePositions(state: GameState): GameState = state

// Helper: get tile display name (digit + suit, e.g. "1万")
private fun getTileName(tile: Tile): String = when (val type = tile.type) {
    is TileType.HonorTile -> HONOR_NAMES[type.honor] ?: type.honor.name.lowercase()
    is TileType.SuitTile -> "${type.rank}${SUIT_NAMES[type.suit]}"
}
