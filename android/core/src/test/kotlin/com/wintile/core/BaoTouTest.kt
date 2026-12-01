package com.wintile.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

// ============================================================
// 爆头 fortune tile tests
// Port of src/engine/baotou-3.test.ts + baotou-debug.test.ts
// ============================================================

class BaoTouTest {

    private fun ft(): TileType = TileType.HonorTile(HonorName.BAI)

    private fun t(type: TileType, n: Int): List<Tile> = List(n) { createTile(type) }

    private fun wan(rank: Int) = TileType.SuitTile(Suit.WAN, rank)

    @Before
    fun resetIds() {
        resetTileIdCounter()
    }

    // ==== baotou-3.test.ts ====

    @Test
    fun `isBaoTouState with 3 fortune tiles should be true`() {
        // 14 tile hand: 4 melds + 2 fortune (爆头状态摸牌前)
        val hand = t(wan(1), 3) + t(wan(2), 3) + t(wan(3), 3) + t(wan(4), 3) + t(ft(), 2)
        val isBao = isBaoTouState(hand, emptyList(), ft())
        assertTrue(isBao)
    }

    @Test
    fun `3 fortune tiles self-draw should be 爆头`() {
        // 13 tile hand: 4 groups + 2 fortune (爆头 state); draw 3rd fortune → 14
        val hand = t(wan(1), 3) + t(wan(2), 3) + t(wan(3), 3) + t(wan(4), 3) + t(ft(), 2)
        val lastTile = createTile(ft())
        val fullHand = hand + lastTile

        val result = checkWin(fullHand, emptyList(), lastTile, ft(), WinContext(fromDraw = true, fromDiscard = false))
        assertNotNull(result)
        assertTrue(result!!.isBaoTou)
    }

    @Test
    fun `3 fortune tiles non-fortune self-draw should be 爆头`() {
        // Same 13 tile 爆头 hand, draw non-fortune 5万
        val hand = t(wan(1), 3) + t(wan(2), 3) + t(wan(3), 3) + t(wan(4), 3) + t(ft(), 2)
        val lastTile = createTile(wan(5))
        val fullHand = hand + lastTile

        val result = checkWin(fullHand, emptyList(), lastTile, ft(), WinContext(fromDraw = true, fromDiscard = false))
        assertNotNull(result)
        // Should be 爆头 because before drawing we had 4 groups + 2 fortune = 爆头 state
        assertTrue(result!!.isBaoTou)
    }

    @Test
    fun `3 fortune tiles discard win should NOT be 爆头`() {
        // 13 tile hand: 4 groups + 1 fortune, discard of 2nd fortune makes it 4 groups + 2 fortune
        val hand = t(wan(1), 3) + t(wan(2), 3) + t(wan(3), 3) + t(wan(4), 3) + t(ft(), 1)
        val discardTile = createTile(ft())
        val fullHand = hand + discardTile

        val result = checkWin(fullHand, emptyList(), discardTile, ft(), WinContext(fromDraw = false, fromDiscard = true))
        assertNotNull(result)
        assertEquals(false, result!!.isBaoTou)
    }

    // ==== baotou-debug.test.ts ====

    @Test
    fun `4 triplets + 2 pair candidates + 3 fortune self-draw`() {
        // 13 tile hand before draw: 111 222 333 44 万 + 白白; 摸白
        val hand13 = t(wan(1), 3) + t(wan(2), 3) + t(wan(3), 3) + t(wan(4), 2) + t(ft(), 2)
        val drawn = createTile(ft())
        val full = hand13 + drawn
        val result = checkWin(full, emptyList(), drawn, ft(), WinContext(fromDraw = true, fromDiscard = false))
        assertNotNull(result)
        assertTrue(result!!.isBaoTou)
    }

    @Test
    fun `3 triplets + 1 sequence + 3 fortune self-draw fortune`() {
        // 13 tile: 111 222 333 456 万 + 白白; 摸白
        val hand13 = t(wan(1), 3) + t(wan(2), 3) + t(wan(3), 3) +
            listOf(createTile(wan(4)), createTile(wan(5)), createTile(wan(6))) + t(ft(), 2)
        val drawn = createTile(ft())
        val full = hand13 + drawn
        val result = checkWin(full, emptyList(), drawn, ft(), WinContext(fromDraw = true, fromDiscard = false))
        assertNotNull(result)
        assertTrue(result!!.isBaoTou)
    }

    @Test
    fun `3 triplets + 1 sequence + 3 fortune self-draw non-fortune`() {
        // 13 tile: 111 222 333 456 万 + 白白 (2财神); 摸7万
        val hand13 = t(wan(1), 3) + t(wan(2), 3) + t(wan(3), 3) +
            listOf(createTile(wan(4)), createTile(wan(5)), createTile(wan(6))) + t(ft(), 2)
        val drawn = createTile(wan(7))
        val full = hand13 + drawn
        val result = checkWin(full, emptyList(), drawn, ft(), WinContext(fromDraw = true, fromDiscard = false))
        assertNotNull(result)
        assertTrue(result!!.isBaoTou)
    }

    @Test
    fun `needs fortune for melds + 3 fortune self-draw`() {
        // 13 tile: 111 222 34 万 + 白白白 (3财神); 摸5万
        // Original test only logs the result (no assertion) — keep the same behavior.
        val hand13 = t(wan(1), 3) + t(wan(2), 3) +
            listOf(createTile(wan(3)), createTile(wan(4))) + t(ft(), 3)
        val drawn = createTile(wan(5))
        val full = hand13 + drawn
        val result = checkWin(full, emptyList(), drawn, ft(), WinContext(fromDraw = true, fromDiscard = false))
        println("需要财做面子+3财自摸: " + result?.let { "isBaoTou=${it.isBaoTou}, form=${it.form}" })
    }

    @Test
    fun `fortune as pair + 3 fortune self-draw`() {
        // 13 tile: 111 222 333 444 万 + 白 (1财); 爆头状态: 4组+1财做对子; 摸白 → 4组+2财
        val hand13 = t(wan(1), 3) + t(wan(2), 3) + t(wan(3), 3) + t(wan(4), 3) + t(ft(), 1)
        val drawn = createTile(ft())
        val full = hand13 + drawn
        val result = checkWin(full, emptyList(), drawn, ft(), WinContext(fromDraw = true, fromDiscard = false))
        assertNotNull(result)
        println("财做对子+摸财: " + result!!.isBaoTou)
    }
}
