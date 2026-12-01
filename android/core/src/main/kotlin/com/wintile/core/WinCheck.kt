package com.wintile.core

// ============================================================
// Hangzhou Mahjong (杭州麻将) - Win Detection
// Port of src/engine/win.ts
// ============================================================

/** Options for [checkWin], mirrors the TS `options` object. */
data class WinContext(
    val fromDraw: Boolean,
    val fromDiscard: Boolean,
    val discardPlayer: Int? = null,
    val drewFromKong: Boolean? = null,
)

data class ColorPatterns(
    val isQingYiSe: Boolean,
    val isHunYiSe: Boolean,
    val isZiYiSe: Boolean,
)

// Main win check entry point
fun checkWin(
    hand: List<Tile>,
    melds: List<Meld>,
    lastTile: Tile,
    fortuneTileType: TileType?,
    options: WinContext,
): WinResult? {
    val totalTilesInHand = hand.size
    val existingMeldCount = melds.size

    val remainingMeldsNeeded = 4 - existingMeldCount

    if (totalTilesInHand < 2) return null

    // Count fortune tiles in the full hand
    val fortuneCount = hand.count { it.type is TileType.HonorTile && (it.type as TileType.HonorTile).honor == HonorName.BAI }

    // If fortune tile type is null (before round start), use 白板
    val fortuneType = fortuneTileType ?: TileType.HonorTile(HonorName.BAI)

    // Try standard form: check if hand + melds = 4 melds + 1 pair
    val standardResult = checkStandardForm(
        hand, melds, remainingMeldsNeeded, fortuneType, options, lastTile,
    )
    if (standardResult != null) return standardResult

    // Try seven pairs form (only if no existing melds)
    if (existingMeldCount == 0 && hand.size == 14) {
        val sevenPairsResult = checkSevenPairsForm(hand, fortuneCount, fortuneType, options)
        if (sevenPairsResult != null) return sevenPairsResult
    }

    return null
}

// Helper: if the player was already in 爆头 state BEFORE drawing the last tile,
// then the win is a 爆头 regardless of other conditions.
private fun checkIfWasBaoTouState(
    isBaoTou: Boolean,
    fromDraw: Boolean,
    hand: List<Tile>,
    lastTile: Tile,
    existingMelds: List<Meld>,
    fortuneType: TileType,
): Boolean {
    if (isBaoTou || !fromDraw) return isBaoTou
    val prevHand = hand.filter { it.id != lastTile.id }
    return isBaoTouState(prevHand, existingMelds, fortuneType)
}

// Count kongs in existing melds and determine gangKai
private fun countKongs(melds: List<Meld>): Int {
    val kongKinds = setOf(MeldKind.ANKONG, MeldKind.MINGKONG, MeldKind.JIAGANG)
    return melds.count { it.kind in kongKinds }
}

// Check standard form: 4 melds + 1 pair
private fun checkStandardForm(
    hand: List<Tile>,
    existingMelds: List<Meld>,
    remainingMeldsNeeded: Int,
    fortuneType: TileType,
    options: WinContext,
    lastTile: Tile,
): WinResult? {
    val counts = handToCounts(hand)

    // Count kongs for gangKai determination
    // 杠开 only applies if the current draw was from a kong replacement
    val gangCount = countKongs(existingMelds)
    val isGangKai = options.fromDraw && options.drewFromKong == true

    // Remove fortune tiles from counts (they're handled separately)
    val fortuneCode = tileTypeToCode(fortuneType)
    val actualFortuneCount = counts[fortuneCode]
    counts[fortuneCode] = 0

    // Try each possible pair
    for (pairCode in 0 until TOTAL_TILE_TYPES) {
        // Skip the fortune tile type itself (it was removed)
        if (pairCode == fortuneCode) continue

        // Try with 2 of the same tile as pair
        if (counts[pairCode] >= 2) {
            counts[pairCode] -= 2
            val decomposition = tryDecomposeStandard(counts, actualFortuneCount, remainingMeldsNeeded)
            counts[pairCode] += 2

            if (decomposition) {
                // With 2+ fortune tiles, also check if using 1 fortune as pair wildcard gives 爆头
                var isBaoTou = false
                if (actualFortuneCount >= 2) {
                    // Try: pair = 1 tile (pairCode) + 1 fortune, remaining fortunes for melds
                    counts[pairCode] -= 1
                    val baoTouDecomposition = tryDecomposeStandard(counts, actualFortuneCount - 1, remainingMeldsNeeded)
                    counts[pairCode] += 1

                    if (baoTouDecomposition) {
                        // Check if the extra fortune was actually needed (i.e., used as wildcard in a meld)
                        val testCounts = counts.copyOf()
                        val withoutExtraFortune = tryDecomposeStandard(testCounts, actualFortuneCount - 2, remainingMeldsNeeded)
                        if (!withoutExtraFortune) {
                            // Extra fortune was essential → it's used as wildcard in a meld → 爆头
                            isBaoTou = true
                        }
                    }

                    // Also check: non-fortune tiles form exactly 4 groups → 爆头 (self-draw only)
                    // This covers the case where you have 4 groups + 2 fortune tiles,
                    // meaning before drawing you had 4 groups + 1 fortune (爆头 state)
                    if (!isBaoTou && options.fromDraw) {
                        val noFortuneCounts = counts.copyOf()
                        val noFortuneDecomposition = tryDecomposeStandard(noFortuneCounts, 0, remainingMeldsNeeded)
                        if (noFortuneDecomposition) {
                            isBaoTou = true
                        }
                    }
                    // Most general check for 2+ fortunes: was the player in 爆头 state BEFORE drawing?
                    // If so, any draw is 爆头.
                    isBaoTou = checkIfWasBaoTouState(isBaoTou, options.fromDraw, hand, lastTile, existingMelds, fortuneType)
                }

                // 1 fortune case: was the player in 爆头 state BEFORE drawing?
                // (This path was previously missed — only 2+ fortunes had the check above.)
                if (actualFortuneCount == 1) {
                    isBaoTou = checkIfWasBaoTouState(isBaoTou, options.fromDraw, hand, lastTile, existingMelds, fortuneType)
                }

                val colorPatterns = detectColorPatterns(hand, existingMelds, fortuneType)
                return buildWinResult(
                    existingMelds = existingMelds,
                    form = WinForm.STANDARD,
                    options = options,
                    fortuneType = fortuneType,
                    isBaoTou = isBaoTou,
                    isCaiPiao = false,
                    piaoCount = 0,
                    isGangKai = isGangKai,
                    gangCount = gangCount,
                    hasFortune = actualFortuneCount > 0,
                    isPure = false,
                    isLuxury = false,
                    luxuryCount = 0,
                    isQingYiSe = colorPatterns.isQingYiSe,
                    isHunYiSe = colorPatterns.isHunYiSe,
                    isZiYiSe = colorPatterns.isZiYiSe,
                )
            }
        }

        // Try with 1 tile + 1 fortune as pair
        if (counts[pairCode] >= 1 && actualFortuneCount >= 1) {
            counts[pairCode] -= 1
            val decomposition = tryDecomposeStandard(counts, actualFortuneCount - 1, remainingMeldsNeeded)
            counts[pairCode] += 1

            if (decomposition) {
                // 爆头: exactly 1 fortune tile forms the pair with a regular tile,
                // and all other tiles form 4 melds.
                var isBaoTou = actualFortuneCount == 1
                // Also check if was in 爆头 state before drawing (for 2+ fortune tiles)
                isBaoTou = checkIfWasBaoTouState(isBaoTou, options.fromDraw, hand, lastTile, existingMelds, fortuneType)
                val colorPatterns = detectColorPatterns(hand, existingMelds, fortuneType)
                return buildWinResult(
                    existingMelds = existingMelds,
                    form = WinForm.STANDARD,
                    options = options,
                    fortuneType = fortuneType,
                    isBaoTou = isBaoTou,
                    isCaiPiao = false,
                    piaoCount = 0,
                    isGangKai = isGangKai,
                    gangCount = gangCount,
                    hasFortune = actualFortuneCount > 0,
                    isPure = false,
                    isLuxury = false,
                    luxuryCount = 0,
                    isQingYiSe = colorPatterns.isQingYiSe,
                    isHunYiSe = colorPatterns.isHunYiSe,
                    isZiYiSe = colorPatterns.isZiYiSe,
                )
            }
        }

        // Try with 2 fortunes as pair
        if (actualFortuneCount >= 2) {
            val decomposition = tryDecomposeStandard(counts, actualFortuneCount - 2, remainingMeldsNeeded)
            if (decomposition) {
                // 爆头 check: was the player in 爆头 state BEFORE drawing?
                var isBaoTou = false
                if (options.fromDraw) {
                    // Method 1: non-fortune tiles form exactly 4 groups
                    val noFortuneCounts = counts.copyOf()
                    val noFortuneDecomposition = tryDecomposeStandard(noFortuneCounts, 0, remainingMeldsNeeded)
                    if (noFortuneDecomposition) {
                        isBaoTou = true
                    }
                    // Method 2: was in 爆头 state before drawing
                    isBaoTou = checkIfWasBaoTouState(isBaoTou, options.fromDraw, hand, lastTile, existingMelds, fortuneType)
                }
                // NOTE: faithful to the original — this branch does NOT detect color patterns
                // (isPure/isLuxury/isQingYiSe/… all default to false in the TS source).
                return buildWinResult(
                    existingMelds = existingMelds,
                    form = WinForm.STANDARD,
                    options = options,
                    fortuneType = fortuneType,
                    isBaoTou = isBaoTou,
                    isCaiPiao = false,
                    piaoCount = 0,
                    isGangKai = isGangKai,
                    gangCount = gangCount,
                    hasFortune = actualFortuneCount > 0,
                )
            }
        }
    }

    return null
}

// Recursive decomposition of remaining tiles into melds
private fun tryDecomposeStandard(counts: IntArray, fortuneCount: Int, meldsNeeded: Int): Boolean {
    // Base case: all melds formed
    if (meldsNeeded == 0) {
        // Check if all non-fortune tiles are used
        return counts.all { it == 0 }
    }

    // Find first non-zero position
    var startPos = -1
    for (i in 0 until TOTAL_TILE_TYPES) {
        if (counts[i] > 0) {
            startPos = i
            break
        }
    }

    if (startPos == -1) {
        // No more tiles but still need melds → use fortunes only
        // 3 fortunes can form a triplet
        if (fortuneCount >= 3) {
            return tryDecomposeStandard(counts, fortuneCount - 3, meldsNeeded - 1)
        }
        return false
    }

    val i = startPos

    // === TRY SEQUENCE FIRST (only for suit tiles) ===
    // Sequences are tried first because greedy triplet extraction can miss valid decompositions
    if (canStartSequence(i)) {
        // Sequence without fortune
        if (counts[i] >= 1 && counts[i + 1] >= 1 && counts[i + 2] >= 1) {
            counts[i]--
            counts[i + 1]--
            counts[i + 2]--
            if (tryDecomposeStandard(counts, fortuneCount, meldsNeeded - 1)) {
                counts[i]++
                counts[i + 1]++
                counts[i + 2]++
                return true
            }
            counts[i]++
            counts[i + 1]++
            counts[i + 2]++
        }

        // Sequence with 1 fortune: fortune fills one of the 3 positions
        val seqCount = (if (counts[i] > 0) 1 else 0) + (if (counts[i + 1] > 0) 1 else 0) + (if (counts[i + 2] > 0) 1 else 0)
        if (seqCount >= 2 && fortuneCount >= 1) {
            // Try all 3 possibilities for which position the fortune fills
            for (pos in 0 until 3) {
                val idx = i + pos
                if (counts[idx] == 0) {
                    // Fortune fills this position, the other 2 must be real
                    val other1 = i + (pos + 1) % 3
                    val other2 = i + (pos + 2) % 3
                    if (counts[other1] >= 1 && counts[other2] >= 1) {
                        counts[other1]--
                        counts[other2]--
                        if (tryDecomposeStandard(counts, fortuneCount - 1, meldsNeeded - 1)) {
                            counts[other1]++
                            counts[other2]++
                            return true
                        }
                        counts[other1]++
                        counts[other2]++
                    }
                }
            }
        }

        // Sequence with 2 fortunes: 1 real + 2 fortunes
        if (seqCount >= 1 && fortuneCount >= 2) {
            // The one real tile can be at any of the 3 positions
            for (pos in 0 until 3) {
                val idx = i + pos
                if (counts[idx] >= 1) {
                    counts[idx]--
                    if (tryDecomposeStandard(counts, fortuneCount - 2, meldsNeeded - 1)) {
                        counts[idx]++
                        return true
                    }
                    counts[idx]++
                    break // Only need to try once since positions are symmetric with fortunes
                }
            }
        }
    } else if (i < 27 && fortuneCount > 0) {
        // === LATE-SUIT SEQUENCES WITH FORTUNE GAP-FILL ===
        // Position i is near the end of a suit (pos 7 or 8) and canStartSequence(i) is false.
        // A valid sequence may still start 1-2 positions earlier with fortune(s) filling gaps.
        val posInSuit = i % 9

        // Shift start back by 1 (i → i-1). Only possible when posInSuit ≤ 7.
        if (posInSuit <= 7) {
            val s = i - 1
            var present = 0
            val needFortuneAt = mutableListOf<Int>()
            if (counts[s] > 0) present++ else needFortuneAt.add(s)
            if (counts[i] > 0) present++ else needFortuneAt.add(i)
            if (counts[i + 1] > 0) present++ else needFortuneAt.add(i + 1)
            val needF = needFortuneAt.size
            if (present >= 1 && fortuneCount >= needF) {
                // Consume real tiles
                if (counts[s] > 0) counts[s]--
                if (counts[i] > 0) counts[i]--
                if (counts[i + 1] > 0) counts[i + 1]--
                if (tryDecomposeStandard(counts, fortuneCount - needF, meldsNeeded - 1)) {
                    if (counts[s] >= 0) counts[s]++ // restore (harmless no-op when was 0)
                    if (counts[i] >= 0) counts[i]++
                    if (counts[i + 1] >= 0) counts[i + 1]++
                    return true
                }
                if (counts[s] >= 0) counts[s]++
                if (counts[i] >= 0) counts[i]++
                if (counts[i + 1] >= 0) counts[i + 1]++
            }
        }

        // Shift start back by 2 (i → i-2). Only possible when posInSuit ≤ 8.
        if (posInSuit <= 8) {
            val s = i - 2
            var present = 0
            val needFortuneAt = mutableListOf<Int>()
            if (counts[s] > 0) present++ else needFortuneAt.add(s)
            if (counts[s + 1] > 0) present++ else needFortuneAt.add(s + 1)
            if (counts[i] > 0) present++ else needFortuneAt.add(i)
            val needF = needFortuneAt.size
            if (present >= 1 && fortuneCount >= needF) {
                if (counts[s] > 0) counts[s]--
                if (counts[s + 1] > 0) counts[s + 1]--
                if (counts[i] > 0) counts[i]--
                if (tryDecomposeStandard(counts, fortuneCount - needF, meldsNeeded - 1)) {
                    if (counts[s] >= 0) counts[s]++
                    if (counts[s + 1] >= 0) counts[s + 1]++
                    if (counts[i] >= 0) counts[i]++
                    return true
                }
                if (counts[s] >= 0) counts[s]++
                if (counts[s + 1] >= 0) counts[s + 1]++
                if (counts[i] >= 0) counts[i]++
            }
        }
    }

    // === TRY TRIPLET (without fortune) ===
    if (counts[i] >= 3) {
        counts[i] -= 3
        if (tryDecomposeStandard(counts, fortuneCount, meldsNeeded - 1)) {
            counts[i] += 3
            return true
        }
        counts[i] += 3
    }

    // === TRY TRIPLET WITH 1 FORTUNE (2 real + 1 fortune) ===
    if (counts[i] >= 2 && fortuneCount >= 1) {
        counts[i] -= 2
        if (tryDecomposeStandard(counts, fortuneCount - 1, meldsNeeded - 1)) {
            counts[i] += 2
            return true
        }
        counts[i] += 2
    }

    // === TRY TRIPLET WITH 2 FORTUNES (1 real + 2 fortunes) ===
    if (counts[i] >= 1 && fortuneCount >= 2) {
        counts[i] -= 1
        if (tryDecomposeStandard(counts, fortuneCount - 2, meldsNeeded - 1)) {
            counts[i] += 1
            return true
        }
        counts[i] += 1
    }

    return false
}

// Check if position i can be the start of a valid sequence
// Sequences can only be within the same suit (0-8: wan, 9-17: tiao, 18-26: tong)
private fun canStartSequence(i: Int): Boolean {
    // i must be a suit tile and i+2 must be in the same suit block
    if (i >= 27) return false // Honors can't form sequences
    return i % 9 <= 6 // Need i, i+1, i+2 all within same 9-tile suit block
}

// Check seven pairs form
private fun checkSevenPairsForm(
    hand: List<Tile>,
    fortuneCount: Int,
    fortuneType: TileType,
    options: WinContext,
): WinResult? {
    val counts = handToCounts(hand)
    val fortuneCode = tileTypeToCode(fortuneType)
    val actualFortuneCount = counts[fortuneCode]
    counts[fortuneCode] = 0

    var pairsFound = 0
    var remainingFortune = actualFortuneCount
    var luxuryCount = 0
    val hasFortuneInHand = actualFortuneCount > 0

    for (code in 0 until TOTAL_TILE_TYPES) {
        if (code == fortuneCode) continue

        if (counts[code] >= 4) {
            // 4 identical tiles = 2 pairs
            pairsFound += 2
            luxuryCount++
            counts[code] -= 4
        }

        if (counts[code] >= 2) {
            val pairs = counts[code] / 2
            pairsFound += pairs
            counts[code] -= pairs * 2
        }

        // Remaining single tile needs a fortune to pair with
        if (counts[code] >= 1) {
            if (remainingFortune > 0) {
                pairsFound++
                remainingFortune--
                counts[code]--
            }
        }
    }

    // Remaining fortunes pair with each other (2 fortunes = 1 pair)
    while (remainingFortune >= 2) {
        pairsFound++
        remainingFortune -= 2
    }

    if (pairsFound >= 7) {
        val isPure = actualFortuneCount == 0
        val colorPatterns = detectColorPatterns(hand, emptyList(), fortuneType)
        return buildWinResult(
            existingMelds = emptyList(),
            form = WinForm.SEVEN_PAIRS,
            options = options,
            fortuneType = fortuneType,
            isBaoTou = false,
            isCaiPiao = false,
            piaoCount = 0,
            isGangKai = false,
            gangCount = 0,
            hasFortune = hasFortuneInHand,
            isPure = isPure,
            isLuxury = luxuryCount > 0,
            luxuryCount = luxuryCount,
            isQingYiSe = colorPatterns.isQingYiSe,
            isHunYiSe = colorPatterns.isHunYiSe,
            isZiYiSe = colorPatterns.isZiYiSe,
        )
    }

    return null
}

// Check if the hand is清一色 (Pure One Suit - all tiles from same suit)
fun isQingYiSe(hand: List<Tile>, melds: List<Meld>, fortuneType: TileType?): Boolean {
    // Get all tiles (hand + melds)
    val allTiles = buildList {
        addAll(hand)
        for (meld in melds) addAll(meld.tiles)
    }

    // Filter out fortune tiles
    val nonFortuneTiles = allTiles.filter {
        if (fortuneType != null) !isFortuneTile(it.type) else true
    }

    if (nonFortuneTiles.isEmpty()) return false

    // Check if all non-fortune tiles are suit tiles from the same suit
    var targetSuit: Suit? = null

    for (tile in nonFortuneTiles) {
        val suitTile = tile.type as? TileType.SuitTile ?: return false // Honor tile found

        if (targetSuit == null) {
            targetSuit = suitTile.suit
        } else if (suitTile.suit != targetSuit) {
            return false // Different suit found
        }
    }

    return true
}

// Check if the hand is混一色 (Half Flush - one suit + honors)
fun isHunYiSe(hand: List<Tile>, melds: List<Meld>, fortuneType: TileType?): Boolean {
    val allTiles = buildList {
        addAll(hand)
        for (meld in melds) addAll(meld.tiles)
    }

    val nonFortuneTiles = allTiles.filter {
        if (fortuneType != null) !isFortuneTile(it.type) else true
    }

    if (nonFortuneTiles.isEmpty()) return false

    var targetSuit: Suit? = null
    var hasHonor = false
    var hasSuit = false

    for (tile in nonFortuneTiles) {
        val suitTile = tile.type as? TileType.SuitTile
        if (suitTile != null) {
            hasSuit = true
            if (targetSuit == null) {
                targetSuit = suitTile.suit
            } else if (suitTile.suit != targetSuit) {
                return false // Different suit found
            }
        } else {
            hasHonor = true
        }
    }

    // Must have both suit tiles and honor tiles for混一色
    return hasSuit && hasHonor
}

// Check if the hand is字一色 (All Honors)
fun isZiYiSe(hand: List<Tile>, melds: List<Meld>, fortuneType: TileType?): Boolean {
    val allTiles = buildList {
        addAll(hand)
        for (meld in melds) addAll(meld.tiles)
    }

    val nonFortuneTiles = allTiles.filter {
        if (fortuneType != null) !isFortuneTile(it.type) else true
    }

    if (nonFortuneTiles.isEmpty()) return false

    // Check if all non-fortune tiles are honor tiles
    return nonFortuneTiles.all { it.type !is TileType.SuitTile }
}

// Check if the hand is in 爆头 (Bao Tou) state
// Player has 4 complete melds + 1 fortune tile → any drawn tile wins
fun isBaoTouState(hand: List<Tile>, melds: List<Meld>, fortuneType: TileType?): Boolean {
    if (fortuneType == null) return false

    val existingMeldCount = melds.size
    val remainingMeldsNeeded = 4 - existingMeldCount
    if (remainingMeldsNeeded < 0) return false

    val counts = handToCounts(hand)
    val fortuneCode = tileTypeToCode(fortuneType)
    val fortuneCount = counts[fortuneCode]

    // Need at least 1 fortune tile in hand (for the pair)
    if (fortuneCount < 1) return false

    // Remove 1 fortune tile for the pair, keep the rest for meld wildcards
    counts[fortuneCode] = 0
    val remainingFortunes = fortuneCount - 1

    // Check that remaining hand can form 4 melds using available fortune tiles as wildcards
    return tryDecomposeStandard(counts, remainingFortunes, remainingMeldsNeeded)
}

// Check if player has 财飘 opportunity (can voluntarily discard fortune for multiplier)
fun canCaiPiao(hand: List<Tile>, melds: List<Meld>, fortuneType: TileType?): Boolean {
    if (fortuneType == null) return false

    val counts = handToCounts(hand)
    val fortuneCode = tileTypeToCode(fortuneType)
    val fortuneCount = counts[fortuneCode]

    // Need at least 2 fortune tiles (discard 1, keep 1 for 爆头)
    if (fortuneCount < 2) return false

    // After discarding one fortune, check if remaining hand is in 爆头 state
    val newCounts = counts.copyOf()
    newCounts[fortuneCode] -= 1 // Discard one fortune

    // Check if remaining tiles + 1 fortune can form 爆头
    // This means: 4 melds from non-fortune tiles + 1 fortune remaining
    val remainingFortune = newCounts[fortuneCode]
    newCounts[fortuneCode] = 0

    // We need: 4 melds from remaining tiles, and exactly 1 fortune left
    return remainingFortune >= 1 && tryDecomposeStandard(newCounts, 0, 4 - melds.size)
}

// Helper to detect color patterns (清一色,混一色,字一色)
private fun detectColorPatterns(hand: List<Tile>, existingMelds: List<Meld>, fortuneType: TileType): ColorPatterns =
    ColorPatterns(
        isQingYiSe = isQingYiSe(hand, existingMelds, fortuneType),
        isHunYiSe = isHunYiSe(hand, existingMelds, fortuneType),
        isZiYiSe = isZiYiSe(hand, existingMelds, fortuneType),
    )

// Build a WinResult from detected patterns. Defaults mirror the TS optional args so
// the "2 fortunes as pair" branch keeps its original (unset) color flags.
private fun buildWinResult(
    existingMelds: List<Meld>,
    form: WinForm,
    options: WinContext,
    fortuneType: TileType,
    isBaoTou: Boolean,
    isCaiPiao: Boolean,
    piaoCount: Int,
    isGangKai: Boolean,
    gangCount: Int,
    hasFortune: Boolean,
    isPure: Boolean = false,
    isLuxury: Boolean = false,
    luxuryCount: Int = 0,
    isQingYiSe: Boolean = false,
    isHunYiSe: Boolean = false,
    isZiYiSe: Boolean = false,
): WinResult = WinResult(
    winner = -1, // Filled in by caller
    form = form,
    fromWall = options.fromDraw,
    isBaoTou = isBaoTou,
    isCaiPiao = isCaiPiao,
    piaoCount = piaoCount,
    isGangKai = isGangKai,
    gangCount = gangCount,
    isGangBao = isBaoTou && isGangKai,
    hasFortune = hasFortune,
    isPure = isPure,
    isLuxury = isLuxury,
    luxuryCount = luxuryCount,
    melds = existingMelds,
    pair = Pair(
        Tile(id = "", type = fortuneType),
        Tile(id = "", type = fortuneType),
    ), // Placeholder, filled by caller if needed
    isQingYiSe = isQingYiSe,
    isHunYiSe = isHunYiSe,
    isZiYiSe = isZiYiSe,
)

// Check minimum tai requirement (至少有1台才能胡)
fun hasMinimumTai(winResult: WinResult, hand: List<Tile>, melds: List<Meld>): Boolean {
    // In Hangzhou mahjong, any winning hand with a fortune tile has at least 1台
    if (winResult.hasFortune) return true
    // 爆头 gives at least 2台
    if (winResult.isBaoTou) return true
    // 七对 gives at least 2台
    if (winResult.form == WinForm.SEVEN_PAIRS) return true
    // 杠开 gives at least 2台
    if (winResult.isGangKai) return true
    // Standard form without fortune: in traditional rules, this can be 平胡 (1台) if self-drawn
    // For simplicity, we allow all self-draw wins
    if (winResult.fromWall) return true

    return false
}
