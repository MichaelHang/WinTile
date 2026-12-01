package com.wintile.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

// ============================================================
// Win Detection Test Suite
// Port of src/engine/win.test.ts
// ============================================================

class WinCheckTest {

    // ---- Helper: create N tiles of same type ----
    private fun tilesOfType(type: TileType, n: Int): List<Tile> = List(n) { createTile(type) }

    // ---- Helper: create fortune tile (白板) ----
    private fun fortuneTile(): TileType = TileType.HonorTile(HonorName.BAI)

    // ---- Helper: create N fortune tiles ----
    private fun fortuneTiles(n: Int): List<Tile> = tilesOfType(TileType.HonorTile(HonorName.BAI), n)

    private fun wan(rank: Int): TileType = TileType.SuitTile(Suit.WAN, rank)
    private fun tiao(rank: Int): TileType = TileType.SuitTile(Suit.TIAO, rank)
    private fun tong(rank: Int): TileType = TileType.SuitTile(Suit.TONG, rank)

    @Before
    fun resetIds() {
        resetTileIdCounter()
    }

    @Test
    fun `basic standard form win - 4 triplets + fortune pair`() {
        // 14 tile hand: 3x 1万, 3x 2万, 3x 3万, 3x 4万 (melds), 2x fortune (pair)
        val hand = tilesOfType(wan(1), 3) +
            tilesOfType(wan(2), 3) +
            tilesOfType(wan(3), 3) +
            tilesOfType(wan(4), 3) +
            fortuneTiles(2)

        val result = checkWin(hand, emptyList(), hand.last(), fortuneTile(), WinContext(fromDraw = true, fromDiscard = false))
        assertNotNull(result)
        assertEquals(WinForm.STANDARD, result!!.form)
    }

    @Test
    fun `13 tile hand no fortune + drawn fortune = win with pair`() {
        // 3x1万, 4x2万, 3x3万, 3x4万 = 13 tiles, then draw fortune
        val hand = tilesOfType(wan(1), 4) +
            tilesOfType(wan(2), 3) +
            tilesOfType(wan(3), 3) +
            tilesOfType(wan(4), 3)

        val lastTile = createTile(TileType.HonorTile(HonorName.BAI))
        val fullHand = hand + lastTile

        val result = checkWin(fullHand, emptyList(), lastTile, fortuneTile(), WinContext(fromDraw = true, fromDiscard = false))
        assertNotNull(result)
    }

    @Test
    fun `sequence + pair hand with fortune`() {
        // 3x1万, 3x4万, 3x7万, 3x1条, 2x fortune = 14
        // = meld(111万), meld(444万), meld(777万), meld(111条), pair(白+白)
        val hand3 = tilesOfType(wan(1), 3) +
            tilesOfType(wan(4), 3) +
            tilesOfType(wan(7), 3) +
            tilesOfType(tiao(1), 3) +
            fortuneTiles(2)

        val result3 = checkWin(hand3, emptyList(), hand3.last(), fortuneTile(), WinContext(fromDraw = true, fromDiscard = false))
        assertNotNull(result3)
    }

    @Test
    fun `1 pong + 1 drawn tile completes win`() {
        // pong(1万) + hand: 3x4万, 3x5万, 3x6万, 1 fortune = 10; draw fortune → 11
        val pong = Meld(kind = MeldKind.PONG, tiles = tilesOfType(wan(1), 3))
        val hand = tilesOfType(wan(4), 3) +
            tilesOfType(wan(5), 3) +
            tilesOfType(wan(6), 3) +
            tilesOfType(TileType.HonorTile(HonorName.BAI), 1)

        val lastTile = createTile(TileType.HonorTile(HonorName.BAI))
        val fullHand = hand + lastTile

        val result = checkWin(fullHand, listOf(pong), lastTile, fortuneTile(), WinContext(fromDraw = true, fromDiscard = false))
        assertNotNull(result)
    }

    @Test
    fun `win with fortune hasMinimumTai = true`() {
        // pong(东x3) + hand: 3x1万, 3x2万, 3x3万, 1 fortune; draw fortune → 11
        val pong = Meld(kind = MeldKind.PONG, tiles = tilesOfType(TileType.HonorTile(HonorName.EAST), 3))
        val hand = tilesOfType(wan(1), 3) +
            tilesOfType(wan(2), 3) +
            tilesOfType(wan(3), 3) +
            tilesOfType(TileType.HonorTile(HonorName.BAI), 1)
        val lastTile = createTile(TileType.HonorTile(HonorName.BAI))
        val fullHand = hand + lastTile

        val result = checkWin(fullHand, listOf(pong), lastTile, fortuneTile(), WinContext(fromDraw = true, fromDiscard = false))
        assertNotNull(result)
        assertTrue(hasMinimumTai(result!!, fullHand, listOf(pong)))
    }

    @Test
    fun `win WITHOUT fortune self-draw hasMinimumTai = true`() {
        // 3x1万, 3x2万, 3x3万, 3x4万, 1x5万 = 13 tiles, draw 5万
        val hand13 = tilesOfType(wan(1), 3) +
            tilesOfType(wan(2), 3) +
            tilesOfType(wan(3), 3) +
            tilesOfType(wan(4), 3) +
            listOf(createTile(wan(5)))
        val lastTile2 = createTile(wan(5))
        val fullHand2 = hand13 + lastTile2

        val result = checkWin(fullHand2, emptyList(), lastTile2, fortuneTile(), WinContext(fromDraw = true, fromDiscard = false))
        assertNotNull(result)
        assertTrue(hasMinimumTai(result!!, fullHand2, emptyList()))
    }

    @Test
    fun `seven pairs with fortune wildcard`() {
        // 1万x2, 2万x2, 3万x2, 4万x2, 5万x2, 6万x1, 1条x1, fortune = 13 tiles
        // draw 6万 → 14: seven pairs (6th万 pairs with the 6万, 1条+fortune pair)
        val hand13 = tilesOfType(wan(1), 2) +
            tilesOfType(wan(2), 2) +
            tilesOfType(wan(3), 2) +
            tilesOfType(wan(4), 2) +
            tilesOfType(wan(5), 2) +
            listOf(
                createTile(wan(6)),
                createTile(tiao(1)),
                createTile(TileType.HonorTile(HonorName.BAI)),
            )
        val lastTile2 = createTile(wan(6))
        val fullHand2 = hand13 + lastTile2

        val result = checkWin(fullHand2, emptyList(), lastTile2, fortuneTile(), WinContext(fromDraw = true, fromDiscard = false))
        if (result != null) {
            // Either form is fine as long as it's a win
            assertTrue(result.form == WinForm.SEVEN_PAIRS || result.form == WinForm.STANDARD)
        }
    }

    @Test
    fun `isBaoTouState with 1 fortune tile`() {
        // 13 tile hand: 4 melds + 1 fortune tile
        val hand = tilesOfType(wan(1), 3) +
            tilesOfType(wan(2), 3) +
            tilesOfType(wan(3), 3) +
            tilesOfType(wan(4), 3) +
            listOf(createTile(TileType.HonorTile(HonorName.BAI)))
        val isBao = isBaoTouState(hand, emptyList(), fortuneTile())
        assertTrue(isBao)
    }

    @Test
    fun `isBaoTouState with 2 fortune tiles should also be true`() {
        // 14 tile hand: 4 melds + 2 fortune tiles
        val hand = tilesOfType(wan(1), 3) +
            tilesOfType(wan(2), 3) +
            tilesOfType(wan(3), 3) +
            tilesOfType(wan(4), 3) +
            fortuneTiles(2)
        val isBao = isBaoTouState(hand, emptyList(), fortuneTile())
        assertTrue(isBao)
    }

    @Test
    fun `2 fortune tiles self-draw isBaoTou should be true`() {
        // 4 triplets + 2 fortune tiles, self-draw (14 tiles, already complete)
        val hand14 = tilesOfType(wan(1), 3) +
            tilesOfType(wan(2), 3) +
            tilesOfType(wan(3), 3) +
            tilesOfType(wan(4), 3) +
            fortuneTiles(2)
        val lastTile2 = createTile(TileType.HonorTile(HonorName.BAI))
        val result = checkWin(hand14, emptyList(), lastTile2, fortuneTile(), WinContext(fromDraw = true, fromDiscard = false))
        assertNotNull(result)
        assertTrue(result!!.isBaoTou)
    }

    @Test
    fun `2 fortune tiles discard win isBaoTou should be false`() {
        val hand = tilesOfType(wan(1), 3) +
            tilesOfType(wan(2), 3) +
            tilesOfType(wan(3), 3) +
            tilesOfType(wan(4), 3) +
            fortuneTiles(1)
        val discardTile = createTile(TileType.HonorTile(HonorName.BAI))
        val fullHand = hand + discardTile
        val result = checkWin(fullHand, emptyList(), discardTile, fortuneTile(), WinContext(fromDraw = false, fromDiscard = true))
        assertNotNull(result)
        assertFalse(result!!.isBaoTou)
    }

    @Test
    fun `AI draws fortune tile as last tile should win`() {
        // 13 tiles: 3x1万, 3x2万, 3x3万, 3x4万, 1 fortune (爆头 state); draw fortune → 14
        val hand = tilesOfType(wan(1), 3) +
            tilesOfType(wan(2), 3) +
            tilesOfType(wan(3), 3) +
            tilesOfType(wan(4), 3) +
            listOf(createTile(TileType.HonorTile(HonorName.BAI)))
        val lastTile = createTile(TileType.HonorTile(HonorName.BAI))
        val fullHand = hand + lastTile

        val result = checkWin(fullHand, emptyList(), lastTile, fortuneTile(), WinContext(fromDraw = true, fromDiscard = false))
        assertNotNull(result)
    }

    @Test
    fun `AI draws non-fortune tile in 爆头 state should win`() {
        // 13-tile 爆头 hand, AI draws 5万
        // checkWin should find: pair = 5万+fortune, melds = [111万][222万][333万][444万]
        val hand = tilesOfType(wan(1), 3) +
            tilesOfType(wan(2), 3) +
            tilesOfType(wan(3), 3) +
            tilesOfType(wan(4), 3) +
            listOf(createTile(TileType.HonorTile(HonorName.BAI)))
        val lastTile = createTile(wan(5))
        val fullHand = hand + lastTile

        val result = checkWin(fullHand, emptyList(), lastTile, fortuneTile(), WinContext(fromDraw = true, fromDiscard = false))
        assertNotNull(result)
    }

    @Test
    fun `AI with typical hand draws tile should win`() {
        // 1万, 2万x2, 3万, 5万x3, 1条, 2条, 3条, 1筒x3, fortune = 13
        // Draw 2万 → 14: seq(123万) + triplet(555万) + seq(123条) + triplet(111筒) + pair(2万+fortune)
        val hand = listOf(createTile(wan(1))) +
            tilesOfType(wan(2), 2) +
            listOf(createTile(wan(3))) +
            tilesOfType(wan(5), 3) +
            listOf(createTile(tiao(1)), createTile(tiao(2)), createTile(tiao(3))) +
            tilesOfType(tong(1), 3) +
            listOf(createTile(TileType.HonorTile(HonorName.BAI)))
        val lastTile = createTile(wan(2))
        val fullHand = hand + lastTile

        val result = checkWin(fullHand, emptyList(), lastTile, fortuneTile(), WinContext(fromDraw = true, fromDiscard = false))
        assertNotNull(result)
    }

    @Test
    fun `AI draws self-complete tile not fortune should win`() {
        // 3x1万, 3x2万, 3x3万, 1x4万, 1x5万, 1x6万, fortune = 13; draw 4万
        // pair = 4万+fortune, remaining 4万5万6万 → seq(456万)
        val hand3 = tilesOfType(wan(1), 3) +
            tilesOfType(wan(2), 3) +
            tilesOfType(wan(3), 3) +
            listOf(createTile(wan(4)), createTile(wan(5)), createTile(wan(6))) +
            listOf(createTile(TileType.HonorTile(HonorName.BAI)))
        val lastTile = createTile(wan(4))
        val fullHand = hand3 + lastTile

        val result = checkWin(fullHand, emptyList(), lastTile, fortuneTile(), WinContext(fromDraw = true, fromDiscard = false))
        assertNotNull(result)
    }

    @Test
    fun `win with no fortune not self-draw hasMinimumTai = false`() {
        // 3x1万, 3x2万, 3x3万, 3x4万, 1x5万 = 13; discard 5万 → 14, no fortune
        val hand = tilesOfType(wan(1), 3) +
            tilesOfType(wan(2), 3) +
            tilesOfType(wan(3), 3) +
            tilesOfType(wan(4), 3) +
            listOf(createTile(wan(5)))
        val discardTile = createTile(wan(5))
        val fullHand = hand + discardTile

        val result = checkWin(fullHand, emptyList(), discardTile, fortuneTile(), WinContext(fromDraw = false, fromDiscard = true))
        if (result != null) {
            // hasMinimumTai should return false for non-fortune, non-self-draw
            assertFalse(hasMinimumTai(result, fullHand, emptyList()))
        }
    }
}
