package com.wintile.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

// ============================================================
// computeAIAction Integration Tests
// Port of src/engine/ai.test.ts
// ============================================================

class AiTest {

    // ---- Helper: build tile by code ----
    private fun tileOfCode(code: Int): Tile = createTile(codeToTileType(code))

    private fun tilesOf(suit: Suit, rank: Int, n: Int): List<Tile> = List(n) { createTile(TileType.SuitTile(suit, rank)) }

    private fun fortuneTiles(n: Int): List<Tile> = List(n) { createTile(TileType.HonorTile(HonorName.BAI)) }

    private fun wan(rank: Int) = TileType.SuitTile(Suit.WAN, rank)
    private fun tiao(rank: Int) = TileType.SuitTile(Suit.TIAO, rank)
    private fun tong(rank: Int) = TileType.SuitTile(Suit.TONG, rank)

    // ---- Helper: build a minimal GameState for AI test ----
    private fun buildGameState(
        hand: List<Tile>,
        melds: List<Meld>,
        playerIndex: Int,
        drewFromWall: Boolean = true,
    ): GameState {
        val allPlayers = mutableListOf(
            PlayerState(0, emptyList(), emptyList(), emptyList(), isDealer = false, isHuman = true, score = 1000, name = "你"),
            PlayerState(1, emptyList(), emptyList(), emptyList(), isDealer = false, isHuman = false, score = 1000, name = "AI东"),
            PlayerState(2, emptyList(), emptyList(), emptyList(), isDealer = false, isHuman = false, score = 1000, name = "AI南"),
            PlayerState(3, emptyList(), emptyList(), emptyList(), isDealer = false, isHuman = false, score = 1000, name = "AI西"),
        )
        allPlayers[playerIndex] = PlayerState(
            index = playerIndex, hand = hand, melds = melds, discards = emptyList(),
            isDealer = false, isHuman = false, score = 1000, name = "AI测试$playerIndex",
        )

        val settings = GameSettings(
            aiDifficulty = AIDifficulty.MEDIUM,
            animationSpeed = AnimationSpeed.NORMAL,
            baseScore = 10,
            initialScore = 1000,
            soundEnabled = false,
            playerNames = PlayerNames(human = "你", ai1 = "AI东", ai2 = "AI南", ai3 = "AI西"),
        )

        return GameState(
            wall = emptyList(),
            deadWall = emptyList(),
            players = allPlayers,
            currentPlayerIndex = playerIndex,
            phase = GamePhase.AWAITING_DISCARD,
            fortuneTile = TileType.HonorTile(HonorName.BAI),
            dealerIndex = 0,
            laoCount = 1,
            turnCount = 1,
            settings = settings,
            drewFromWall = drewFromWall,
        )
    }

    @Before
    fun resetIds() {
        resetTileIdCounter()
    }

    @Test
    fun `AI with 4 triplets + 2 fortune draws fortune should hu`() {
        val hand = tilesOf(Suit.WAN, 1, 3) + tilesOf(Suit.WAN, 2, 3) +
            tilesOf(Suit.WAN, 3, 3) + tilesOf(Suit.WAN, 4, 3) + fortuneTiles(2)
        val state = buildGameState(hand, emptyList(), 1)
        val action = computeAIAction(state, 1, AIDifficulty.MEDIUM)
        assertTrue("expected hu, got $action", action is AIAction.Hu)
    }

    @Test
    fun `AI with 4 triplets + 1 fortune draws non-fortune should hu`() {
        // code 6 = 7万
        val hand = tilesOf(Suit.WAN, 1, 3) + tilesOf(Suit.WAN, 2, 3) +
            tilesOf(Suit.WAN, 3, 3) + tilesOf(Suit.WAN, 4, 3) +
            fortuneTiles(1) + listOf(tileOfCode(6))
        val state = buildGameState(hand, emptyList(), 1)
        val action = computeAIAction(state, 1, AIDifficulty.MEDIUM)
        assertTrue("expected hu, got $action", action is AIAction.Hu)
    }

    @Test
    fun `AI with 1 pong + 3 triplets + 1 fortune draws fortune should hu`() {
        val pong = Meld(kind = MeldKind.PONG, tiles = List(3) { createTile(TileType.HonorTile(HonorName.EAST)) })
        val hand = tilesOf(Suit.WAN, 1, 3) + tilesOf(Suit.WAN, 2, 3) +
            tilesOf(Suit.WAN, 3, 3) + fortuneTiles(2)
        val state = buildGameState(hand, listOf(pong), 1)
        val action = computeAIAction(state, 1, AIDifficulty.MEDIUM)
        assertTrue("expected hu, got $action", action is AIAction.Hu)
    }

    @Test
    fun `AI with 13-tile 爆头 hand draws any tile should hu`() {
        // 爆头: 3x1万, 3x2万, 3x3万, 3x4万, 1 fortune; draws 6万 (code 5)
        val hand = tilesOf(Suit.WAN, 1, 3) + tilesOf(Suit.WAN, 2, 3) +
            tilesOf(Suit.WAN, 3, 3) + tilesOf(Suit.WAN, 4, 3) +
            fortuneTiles(1) + listOf(tileOfCode(5))
        val state = buildGameState(hand, emptyList(), 1)
        val action = computeAIAction(state, 1, AIDifficulty.MEDIUM)
        assertTrue("expected hu, got $action", action is AIAction.Hu)
    }

    @Test
    fun `AI with realistic mixed hand draws completing tile should hu`() {
        // seq(234万) + seq(567万) + seq(123条) + triplet(111筒) + pair(1万+fortune) after draw
        val hand = listOf(createTile(wan(2)), createTile(wan(3)), createTile(wan(4))) +
            listOf(createTile(wan(5)), createTile(wan(6)), createTile(wan(7))) +
            listOf(createTile(tiao(1)), createTile(tiao(2)), createTile(tiao(3))) +
            tilesOf(Suit.TONG, 1, 3) +
            fortuneTiles(1)
        val drawnTile = createTile(wan(1))
        val fullHand = hand + drawnTile

        val state = buildGameState(fullHand, emptyList(), 1)
        val action = computeAIAction(state, 1, AIDifficulty.MEDIUM)
        assertTrue("expected hu, got $action", action is AIAction.Hu)
    }

    @Test
    fun `AI draws tile that does NOT complete a win should NOT hu`() {
        // 1万,2万,3万, 5万,6万,7万, 1条,3条,5条, 1筒,3筒,5筒, fortune, 8万 (code 7) = 14
        val hand = listOf(
            createTile(wan(1)), createTile(wan(2)), createTile(wan(3)),
            createTile(wan(5)), createTile(wan(6)), createTile(wan(7)),
            createTile(tiao(1)), createTile(tiao(3)), createTile(tiao(5)),
            createTile(tong(1)), createTile(tong(3)), createTile(tong(5)),
        ) + fortuneTiles(1) + listOf(tileOfCode(7))
        val state = buildGameState(hand, emptyList(), 1)
        val action = computeAIAction(state, 1, AIDifficulty.MEDIUM)
        assertFalse("expected not hu, got $action", action is AIAction.Hu)
    }

    @Test
    fun `AI hand 14 tiles but not ready to win should NOT hu`() {
        val hand = listOf(
            createTile(wan(1)), createTile(wan(3)), createTile(wan(5)), createTile(wan(7)),
            createTile(tiao(1)), createTile(tiao(3)), createTile(tiao(5)), createTile(tiao(7)),
            createTile(tong(1)), createTile(tong(3)), createTile(tong(5)), createTile(tong(7)),
            createTile(TileType.HonorTile(HonorName.EAST)),
        ) + fortuneTiles(1)
        val state = buildGameState(hand, emptyList(), 1, drewFromWall = true)
        val action = computeAIAction(state, 1, AIDifficulty.MEDIUM)
        assertFalse("expected not hu, got $action", action is AIAction.Hu)
    }

    @Test
    fun `AI with drewFromWall false should NOT check for self-draw win`() {
        val hand = tilesOf(Suit.WAN, 1, 3) + tilesOf(Suit.WAN, 2, 3) +
            tilesOf(Suit.WAN, 3, 3) + tilesOf(Suit.WAN, 4, 3) + fortuneTiles(2)
        val state = buildGameState(hand, emptyList(), 1, drewFromWall = false)
        val action = computeAIAction(state, 1, AIDifficulty.MEDIUM)
        assertFalse("expected not hu, got $action", action is AIAction.Hu)
    }
}
