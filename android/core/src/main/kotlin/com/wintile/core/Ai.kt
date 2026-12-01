package com.wintile.core

import kotlin.random.Random

// ============================================================
// Hangzhou Mahjong (杭州麻将) - AI Strategy Engine
// Port of src/engine/ai.ts
// ============================================================

// === Shanten Cache ===
// Cache shanten calculations to avoid redundant computations
private val shantenCache = LinkedHashMap<String, Int>()

private fun getShantenCacheKey(counts: IntArray, fortuneCount: Int, meldCount: Int): String =
    "${counts.joinToString(",")}_${fortuneCount}_$meldCount"

private fun calculateShantenCached(
    hand: List<Tile>,
    meldCount: Int,
    fortuneType: TileType?,
): ShantenResult {
    val counts = handToCounts(hand)
    var fortuneCount = 0

    if (fortuneType != null) {
        val fortuneCode = tileTypeToCode(fortuneType)
        fortuneCount = counts[fortuneCode]
        counts[fortuneCode] = 0
    }

    val cacheKey = getShantenCacheKey(counts, fortuneCount, meldCount)
    val cached = shantenCache[cacheKey]
    if (cached != null) {
        return ShantenResult(
            shanten = cached,
            form = if (cached <= calcSevenPairsShanten(counts, fortuneCount)) WinForm.STANDARD else WinForm.SEVEN_PAIRS,
        )
    }

    val result = calculateShanten(hand, meldCount, fortuneType)
    shantenCache[cacheKey] = result.shanten

    // Limit cache size — evict oldest 10% in one batch instead of
    // deleting one entry per insertion (which is near-0 LRU and wasteful).
    if (shantenCache.size > 10000) {
        val evictCount = Math.ceil(shantenCache.size * 0.1).toInt()
        val iter = shantenCache.keys.iterator()
        repeat(evictCount) {
            if (iter.hasNext()) {
                iter.next()
                iter.remove()
            }
        }
    }

    return result
}

// Clear cache when needed
fun clearShantenCache() {
    shantenCache.clear()
}

// 清除所有缓存
fun clearAllCaches() {
    shantenCache.clear()
}

// === 读牌功能：分析牌河推测对手手牌 ===

// 分析牌河中已打出的牌
private fun analyzeDiscardCounts(currentRoundDiscards: List<RoundDiscard>): IntArray {
    val counts = IntArray(TOTAL_TILE_TYPES)
    for (d in currentRoundDiscards) {
        counts[tileTypeToCode(d.tile)]++
    }
    return counts
}

// 判断一张牌是否安全（打出后不容易被别人胡）
private fun getTileSafetyScore(tile: Tile, currentRoundDiscards: List<RoundDiscard>): Int {
    val code = tileTypeToCode(tile.type)
    val discardCounts = analyzeDiscardCounts(currentRoundDiscards)

    var safety = 0

    // 已经被打出3张的牌非常安全（不可能有人需要）
    if (discardCounts[code] >= 3) safety += 10
    // 已经被打出2张的牌较安全
    else if (discardCounts[code] >= 2) safety += 5
    // 已经被打出1张的牌相对安全
    else if (discardCounts[code] >= 1) safety += 2

    // 字牌通常更安全（边张效应）
    if (tile.type is TileType.HonorTile) {
        safety += 3
    }

    // 边张牌（1、9）相对安全
    val suitTile = tile.type as? TileType.SuitTile
    if (suitTile != null && (suitTile.rank == 1 || suitTile.rank == 9)) {
        safety += 1
    }

    return safety
}

// === 听牌选择：计算每种打法的进张数 ===

// 计算打出某张牌后的听牌进张数
private fun countTenpaiWaitingTiles(
    hand: List<Tile>,
    discardTileId: String,
    melds: List<Meld>,
    fortuneType: TileType?,
): Int {
    val handWithout = hand.filter { it.id != discardTileId }
    if (handWithout.isEmpty()) return 0

    val meldCount = melds.size
    val shanten = calculateShantenCached(handWithout, meldCount, fortuneType).shanten
    if (shanten != 0) return 0 // 不是听牌状态

    var waitingCount = 0
    val counts = handToCounts(handWithout)

    // 检查每种可能的牌是否能胡
    for (code in 0 until TOTAL_TILE_TYPES) {
        if (fortuneType != null && code == tileTypeToCode(fortuneType)) continue
        if (counts[code] >= 4) continue

        val newTile = createTile(codeToTileType(code))
        val newHand = handWithout + newTile

        val winResult = checkWin(
            newHand, melds, newTile, fortuneType,
            WinContext(fromDraw = true, fromDiscard = false),
        )

        if (winResult != null) {
            waitingCount += 4 - counts[code]
        }
    }

    return waitingCount
}

// 选择最佳听牌（进张最多的打法）
private fun findBestTenpaiDiscard(
    hand: List<Tile>,
    melds: List<Meld>,
    fortuneType: TileType?,
): Pair<String, Int>? {
    val nonFortuneTiles = hand.filter { !isFortuneTile(it.type) }
    if (nonFortuneTiles.isEmpty()) return null

    var bestTile = nonFortuneTiles[0]
    var bestWaiting = 0

    for (tile in nonFortuneTiles) {
        val waiting = countTenpaiWaitingTiles(hand, tile.id, melds, fortuneType)
        if (waiting > bestWaiting) {
            bestWaiting = waiting
            bestTile = tile
        }
    }

    return if (bestWaiting > 0) Pair(bestTile.id, bestWaiting) else null
}

// === Tile Efficiency Analysis ===

// === Shanten Calculator ===

data class ShantenResult(
    val shanten: Int, // -1 = complete, 0 = tenpai, 1 = iishanten, etc.
    val form: WinForm,
)

// Calculate shanten number for both forms, return the better one
fun calculateShanten(hand: List<Tile>, meldCount: Int, fortuneType: TileType?): ShantenResult {
    val counts = handToCounts(hand)
    var fortuneCount = 0

    if (fortuneType != null) {
        val fortuneCode = tileTypeToCode(fortuneType)
        fortuneCount = counts[fortuneCode]
        counts[fortuneCode] = 0 // Remove fortune tiles from counts for standard analysis
    }

    val remainingMelds = 4 - meldCount

    // Standard form shanten
    val standardShanten = calcStandardShanten(counts, fortuneCount, remainingMelds)

    // Seven pairs shanten (only if no melds)
    val sevenShanten = if (meldCount == 0) calcSevenPairsShanten(counts, fortuneCount) else 99

    val bestShanten = minOf(standardShanten, sevenShanten)

    return ShantenResult(
        shanten = bestShanten,
        form = if (sevenShanten <= standardShanten) WinForm.SEVEN_PAIRS else WinForm.STANDARD,
    )
}

// Standard form shanten calculation
private fun calcStandardShanten(counts: IntArray, fortuneCount: Int, targetMelds: Int): Int {
    var bestShanten = 8 // Worst case

    // Try each possible pair
    for (pairCode in 0 until TOTAL_TILE_TYPES) {
        if (counts[pairCode] >= 2) {
            val tempCounts = counts.copyOf()
            tempCounts[pairCode] -= 2
            val (melds, partials) = countMeldsAndPartials(tempCounts)

            val needMelds = maxOf(0, targetMelds - melds)
            val canFormWithFortune = minOf(needMelds, (partials * 2 + fortuneCount * 3) / 3)
            val actualMelds = melds + canFormWithFortune
            val missingMelds = maxOf(0, targetMelds - actualMelds)

            val shantenSimp = missingMelds * 2 - minOf(1, (partials + fortuneCount - canFormWithFortune * 2) / 2)
            bestShanten = minOf(bestShanten, maxOf(0, shantenSimp))
        }

        // Use 1 tile + 1 fortune as pair
        if (counts[pairCode] >= 1 && fortuneCount >= 1) {
            val tempCounts = counts.copyOf()
            tempCounts[pairCode] -= 1
            val (melds, partials) = countMeldsAndPartials(tempCounts)
            val fRemaining = fortuneCount - 1

            val needMelds = maxOf(0, targetMelds - melds)
            val canFormWithFortune = minOf(needMelds, (partials * 2 + fRemaining * 3) / 3)
            val actualMelds = melds + canFormWithFortune
            val missingMelds = maxOf(0, targetMelds - actualMelds)

            val shantenSimp = missingMelds * 2 - minOf(1, (partials + fRemaining - canFormWithFortune * 2) / 2)
            bestShanten = minOf(bestShanten, maxOf(0, shantenSimp))
        }
    }

    // Also try using 2 fortunes as pair
    if (fortuneCount >= 2) {
        val (melds, partials) = countMeldsAndPartials(counts)
        val fRemaining = fortuneCount - 2

        val needMelds = maxOf(0, targetMelds - melds)
        val canFormWithFortune = minOf(needMelds, (partials * 2 + fRemaining * 3) / 3)
        val actualMelds = melds + canFormWithFortune
        val missingMelds = maxOf(0, targetMelds - actualMelds)

        val shantenSimp = missingMelds * 2
        bestShanten = minOf(bestShanten, maxOf(0, shantenSimp))
    }

    return bestShanten
}

// Count complete melds and partial sets from a count array
// IMPORTANT: Try sequences BEFORE triplets to avoid greedy decomposition issues
private fun countMeldsAndPartials(counts: IntArray): Pair<Int, Int> {
    var melds = 0
    val temp = counts.copyOf()

    // First pass: extract sequences (only for suit tiles)
    for (i in 0 until 27) {
        val posInSuit = i % 9
        if (posInSuit > 6) continue

        while (temp[i] >= 1 && temp[i + 1] >= 1 && temp[i + 2] >= 1) {
            temp[i]--
            temp[i + 1]--
            temp[i + 2]--
            melds++
        }
    }

    // Second pass: extract complete triplets
    for (i in 0 until TOTAL_TILE_TYPES) {
        while (temp[i] >= 3) {
            temp[i] -= 3
            melds++
        }
    }

    // Count partial sets (pairs and near-sequences)
    var pairs = 0
    for (i in 0 until TOTAL_TILE_TYPES) {
        if (temp[i] >= 2) {
            pairs++
            temp[i] -= 2
        }
    }

    var nearSeq = 0
    for (i in 0 until 27) {
        val posInSuit = i % 9
        if (posInSuit > 6) continue

        val count = (if (temp[i] > 0) 1 else 0) + (if (temp[i + 1] > 0) 1 else 0) + (if (temp[i + 2] > 0) 1 else 0)
        if (count >= 2) {
            nearSeq++
            var removed = 0
            if (temp[i] > 0 && removed < 2) { temp[i]--; removed++ }
            if (temp[i + 1] > 0 && removed < 2) { temp[i + 1]--; removed++ }
            if (temp[i + 2] > 0 && removed < 2) { temp[i + 2]--; removed++ }
        }
    }

    return Pair(melds, pairs + nearSeq)
}

// Seven pairs shanten calculation
private fun calcSevenPairsShanten(counts: IntArray, fortuneCount: Int): Int {
    var pairsFound = 0
    var singles = 0
    val temp = counts.copyOf()

    for (i in 0 until TOTAL_TILE_TYPES) {
        if (temp[i] >= 2) {
            val p = temp[i] / 2
            pairsFound += p
            temp[i] -= p * 2
        }
        if (temp[i] >= 1) {
            singles++
        }
    }

    val fortunePairs = minOf(singles, fortuneCount)
    pairsFound += fortunePairs
    singles -= fortunePairs
    val remainingFortune = fortuneCount - fortunePairs
    pairsFound += remainingFortune / 2

    return maxOf(0, 7 - pairsFound)
}

// === Discard Selection ===

// Pick the best tile to discard
fun pickDiscard(
    hand: List<Tile>,
    fortuneType: TileType?,
    melds: List<Meld>,
    difficulty: AIDifficulty,
    discardHistory: List<RoundDiscard>? = null,
): String {
    if (hand.isEmpty()) return ""

    val meldCount = melds.size

    // Never discard fortune tiles if we have alternatives
    val nonFortuneTiles = hand.filter { !isFortuneTile(it.type) }
    if (nonFortuneTiles.isEmpty()) {
        return hand[hand.size - 1].id
    }

    // === EASY AI: Basic strategy with shanten awareness ===
    if (difficulty == AIDifficulty.EASY) {
        var bestTile = nonFortuneTiles[0]
        var bestScore = Double.POSITIVE_INFINITY

        val currentShanten = calculateShantenCached(hand, meldCount, fortuneType).shanten

        for (tile in nonFortuneTiles) {
            val handWithout = hand.filter { it.id != tile.id }
            val newShanten = calculateShantenCached(handWithout, meldCount, fortuneType).shanten

            // Base score: prefer discarding tiles that don't increase shanten
            var score = newShanten * 5.0

            if (newShanten <= currentShanten) {
                score -= 3.0
            }

            // Prefer discarding isolated tiles
            if (tile.type is TileType.HonorTile) {
                val sameCount = hand.count { isSameType(it.type, tile.type) }
                if (sameCount == 1) score -= 2.0
            }

            // Prefer discarding edge tiles (1, 9) that don't have neighbors
            val suitTile = tile.type as? TileType.SuitTile
            if (suitTile != null) {
                val rank = suitTile.rank
                if (rank == 1 || rank == 9) {
                    val hasNeighbor = hand.any {
                        isSameType(it.type, TileType.SuitTile(suitTile.suit, if (rank == 1) 2 else 8))
                    }
                    if (!hasNeighbor) score -= 1.0
                }
            }

            // Add randomness for variety
            score += Random.nextDouble() * 2

            if (score < bestScore) {
                bestScore = score
                bestTile = tile
            }
        }
        return bestTile.id
    }

    // === MEDIUM AI: Score tiles by shanten impact + tile efficiency ===
    if (difficulty == AIDifficulty.MEDIUM) {
        var bestTile = nonFortuneTiles[0]
        var bestScore = Double.POSITIVE_INFINITY // Lower = better to discard

        val currentShanten = calculateShantenCached(hand, meldCount, fortuneType).shanten

        for (tile in nonFortuneTiles) {
            val handWithout = hand.filter { it.id != tile.id }
            val newShanten = calculateShantenCached(handWithout, meldCount, fortuneType).shanten

            // Base score: shanten impact (higher shanten = worse)
            var score = newShanten * 10.0

            // Bonus for tiles that don't increase shanten
            if (newShanten <= currentShanten) {
                score -= 5.0
            }

            // Penalty for discarding useful tiles (middle tiles, connected tiles)
            val suitTile = tile.type as? TileType.SuitTile
            if (suitTile != null) {
                val rank = suitTile.rank
                // Middle tiles (3-7) are more valuable
                if (rank in 3..7) score += 2.0
                // Check if tile has neighbors in hand
                val hasLeft = hand.any { isSameType(it.type, TileType.SuitTile(suitTile.suit, maxOf(1, rank - 1))) }
                val hasRight = hand.any { isSameType(it.type, TileType.SuitTile(suitTile.suit, minOf(9, rank + 1))) }
                if (hasLeft && hasRight) score += 3.0 // Part of a sequence, keep it
                else if (hasLeft || hasRight) score += 1.0 // Has one neighbor
            }

            // Prefer discarding isolated honor tiles
            if (tile.type is TileType.HonorTile) {
                val sameCount = hand.count { isSameType(it.type, tile.type) }
                if (sameCount == 1) score -= 2.0 // Isolated, good to discard
            }

            // Add small randomness to avoid predictable play
            score += Random.nextDouble() * 0.5

            if (score < bestScore) {
                bestScore = score
                bestTile = tile
            }
        }
        return bestTile.id
    }

    // === HARD AI: Expert strategy with read tiles and tenpai selection ===
    run {
        var bestTile = nonFortuneTiles[0]
        var bestScore = Double.POSITIVE_INFINITY // Lower = better to discard

        val currentShanten = calculateShantenCached(hand, meldCount, fortuneType).shanten

        // If tenpai, use tenpai selection to find best waiting tiles
        if (currentShanten == 0) {
            val bestTenpai = findBestTenpaiDiscard(hand, melds, fortuneType)
            if (bestTenpai != null) {
                return bestTenpai.first
            }
        }

        for (tile in nonFortuneTiles) {
            val handWithout = hand.filter { it.id != tile.id }
            val newShanten = calculateShantenCached(handWithout, meldCount, fortuneType).shanten

            // Base score: shanten impact
            var score = newShanten * 10.0

            // Very strong bonus for tiles that improve shanten
            if (newShanten < currentShanten) {
                score -= 15.0 // Keep tiles that improve hand
            } else if (newShanten == currentShanten) {
                score -= 5.0 // Keep tiles that don't hurt
            }

            // Advanced tile value analysis
            val suitTile = tile.type as? TileType.SuitTile
            if (suitTile != null) {
                val rank = suitTile.rank
                val suit = suitTile.suit

                // Count tiles of same suit in hand
                val suitCount = hand.count { (it.type as? TileType.SuitTile)?.suit == suit }

                // Middle tiles (3-7) are more valuable
                if (rank in 3..7) score += 2.0

                // Check for adjacent tiles (potential sequences)
                val hasLeft = hand.any { isSameType(it.type, TileType.SuitTile(suit, maxOf(1, rank - 1))) }
                val hasRight = hand.any { isSameType(it.type, TileType.SuitTile(suit, minOf(9, rank + 1))) }
                val hasLeft2 = hand.any { isSameType(it.type, TileType.SuitTile(suit, maxOf(1, rank - 2))) }
                val hasRight2 = hand.any { isSameType(it.type, TileType.SuitTile(suit, minOf(9, rank + 2))) }

                // Part of a sequence (both neighbors) - keep very strongly
                if (hasLeft && hasRight) score += 5.0
                // Has one neighbor - keep strongly
                else if (hasLeft || hasRight) score += 3.0
                // Has gap connection (e.g., 1_3) - keep moderately
                else if (hasLeft2 || hasRight2) score += 1.5

                // Keep tiles in suits where we have many tiles (better chances for sequences)
                if (suitCount >= 5) score += 2.0
                else if (suitCount >= 4) score += 1.0
            }

            // Prefer discarding isolated honor tiles
            if (tile.type is TileType.HonorTile) {
                val sameCount = hand.count { isSameType(it.type, tile.type) }
                if (sameCount == 1) score -= 2.0 // Isolated, good to discard
                else if (sameCount == 2) score += 1.0 // Pair, keep if possible
            }

            // Read tiles: prefer discarding safe tiles when close to tenpai
            if (discardHistory != null && currentShanten <= 1) {
                val safety = getTileSafetyScore(tile, discardHistory)
                score -= safety * 0.5 // Bonus for safe tiles
            }

            // Prefer discarding tiles that are already discarded (safer)
            if (discardHistory != null) {
                val discarded = discardHistory.count { isSameType(it.tile, tile.type) }
                if (discarded >= 2) score -= 1.0 // Very safe to discard
            }

            // Minimal randomness for variety
            score += Random.nextDouble() * 0.1

            if (score < bestScore) {
                bestScore = score
                bestTile = tile
            }
        }
        return bestTile.id
    }
}

// === Reaction Decisions ===

// Decide whether to chi, pong, kong, or hu when a discard is available
fun decideReaction(state: GameState, playerIndex: Int, difficulty: AIDifficulty): AIAction {
    val player = state.players[playerIndex]
    val lastDiscard = state.lastDiscard ?: return AIAction.Pass

    val hand = player.hand
    val melds = player.melds
    val discard = lastDiscard.tile
    val fortuneType = state.fortuneTile

    // Check hu - ALL difficulties should hu if possible
    // IMPORTANT: for discard wins, checkWin needs the full hand INCLUDING the winning tile
    val winHand = hand + discard
    val winShanten = calculateShanten(winHand, melds.size, fortuneType).shanten
    if (winShanten == -1) {
        val winResult = checkWin(
            winHand, melds, discard, fortuneType,
            WinContext(fromDraw = false, fromDiscard = true),
        )
        if (winResult != null && hasMinimumTai(winResult, winHand, melds)) {
            return AIAction.Hu
        }
    }

    val currentShanten = calculateShanten(hand, melds.size, fortuneType).shanten

    // === EASY AI: basic reactions with shanten awareness ===
    if (difficulty == AIDifficulty.EASY) {
        val easyCurrentShanten = calculateShantenCached(hand, melds.size, fortuneType).shanten

        // Kong: 70% chance if doesn't hurt
        if (canMingKong(hand, discard) && state.deadWall.isNotEmpty()) {
            val afterKongHand = hand.filter { !isSameType(it.type, discard.type) }.take(hand.size - 3)
            val afterKongShanten = calculateShantenCached(afterKongHand, melds.size + 1, fortuneType).shanten
            if (afterKongShanten <= easyCurrentShanten && Random.nextDouble() < 0.7) {
                return AIAction.Kong(kongType = KongType.MINGKONG)
            }
        }

        // Pong: 80% chance if doesn't hurt
        if (canPong(hand, discard)) {
            val matchingTiles = hand.filter { isSameType(it.type, discard.type) }
            val matchingIds = matchingTiles.take(2).map { it.id }.toSet()
            val afterPongHand = hand.filter { it.id !in matchingIds }
            val afterPongShanten = calculateShantenCached(afterPongHand, melds.size + 1, fortuneType).shanten
            if (afterPongShanten <= easyCurrentShanten && Random.nextDouble() < 0.8) {
                return AIAction.Pong
            }
        }

        // Chi: 60% chance if doesn't hurt
        val chiOptions = getChiOptions(hand, discard)
        if (chiOptions.isNotEmpty()) {
            val chiIds = chiOptions[0].map { it.id }.toSet()
            val afterChiHand = hand.filter { it.id !in chiIds }
            val afterChiShanten = calculateShantenCached(afterChiHand, melds.size + 1, fortuneType).shanten
            if (afterChiShanten <= easyCurrentShanten && Random.nextDouble() < 0.6) {
                return AIAction.Chi(chiOptionIndex = 0)
            }
        }

        return AIAction.Pass
    }

    // === MEDIUM AI: conservative reactions ===
    // === HARD AI: aggressive, almost always react ===

    // Kong (明杠) decision
    if (canMingKong(hand, discard)) {
        val afterKongHand = hand.filter { !isSameType(it.type, discard.type) }.take(hand.size - 3)
        val afterKongShanten = calculateShanten(afterKongHand, melds.size + 1, fortuneType).shanten
        if (afterKongShanten <= currentShanten) {
            if (difficulty == AIDifficulty.HARD) {
                // Hard AI: 90% chance to kong when beneficial
                if (Random.nextDouble() < 0.9) return AIAction.Kong(kongType = KongType.MINGKONG)
            } else {
                // Medium AI: very conservative (20% chance)
                if (Random.nextDouble() < 0.2) return AIAction.Kong(kongType = KongType.MINGKONG)
            }
        }
    }

    // Pong decision
    if (canPong(hand, discard)) {
        val matchingTiles = hand.filter { isSameType(it.type, discard.type) }
        val matchingIds = matchingTiles.take(2).map { it.id }.toSet()
        val afterPongHand = hand.filter { it.id !in matchingIds }
        val afterPongShanten = calculateShanten(afterPongHand, melds.size + 1, fortuneType).shanten

        if (difficulty == AIDifficulty.HARD) {
            // Hard AI: expert pong strategy
            // Always pong if it improves shanten
            if (afterPongShanten < currentShanten) {
                return AIAction.Pong
            }
            // Pong if tenpai and doesn't hurt
            if (currentShanten <= 0 && afterPongShanten <= currentShanten) {
                return AIAction.Pong
            }
            // Pong if shanten stays the same (free meld, very valuable)
            if (afterPongShanten == currentShanten) {
                return AIAction.Pong
            }
            // Always pong fortune tiles (wildcards are always useful)
            if (fortuneType != null && isSameType(discard.type, fortuneType)) {
                return AIAction.Pong
            }
            // Pong if we have few melds and it doesn't hurt much
            if (melds.size < 3 && afterPongShanten <= currentShanten + 1) {
                return AIAction.Pong
            }
        } else {
            // Medium AI: more aggressive pong strategy
            if (afterPongShanten < currentShanten) {
                return AIAction.Pong
            }
            if (currentShanten <= 0 && afterPongShanten <= currentShanten) {
                return AIAction.Pong
            }
            if (afterPongShanten == currentShanten && melds.size < 2) {
                return AIAction.Pong
            }
            if (fortuneType != null && isSameType(discard.type, fortuneType)) {
                return AIAction.Pong
            }
        }
    }

    // Chi decision
    val chiOptions = getChiOptions(hand, discard)
    if (chiOptions.isNotEmpty()) {
        var bestChiIndex = -1
        var bestChiShanten = Int.MAX_VALUE
        for ((i, opt) in chiOptions.withIndex()) {
            val optIds = opt.map { it.id }.toSet()
            val afterChiHand = hand.filter { it.id !in optIds }
            val afterChiShanten = calculateShanten(afterChiHand, melds.size + 1, fortuneType).shanten
            if (afterChiShanten < bestChiShanten) {
                bestChiShanten = afterChiShanten
                bestChiIndex = i
            }
        }

        if (difficulty == AIDifficulty.HARD) {
            // Hard AI: expert chi strategy
            val hasFortuneChi = chiOptions.any { opt ->
                opt.any { t -> fortuneType != null && isSameType(t.type, fortuneType) }
            }
            if (bestChiIndex >= 0 && bestChiShanten < currentShanten) {
                return AIAction.Chi(chiOptionIndex = bestChiIndex)
            }
            if (bestChiIndex >= 0 && currentShanten <= 0 && bestChiShanten <= currentShanten) {
                return AIAction.Chi(chiOptionIndex = bestChiIndex)
            }
            if (bestChiIndex >= 0 && bestChiShanten == currentShanten) {
                return AIAction.Chi(chiOptionIndex = bestChiIndex)
            }
            if (bestChiIndex >= 0 && hasFortuneChi) {
                return AIAction.Chi(chiOptionIndex = bestChiIndex)
            }
            if (bestChiIndex >= 0 && melds.size < 3 && bestChiShanten <= currentShanten + 1) {
                return AIAction.Chi(chiOptionIndex = bestChiIndex)
            }
        } else {
            // Medium AI: more aggressive chi strategy
            if (bestChiIndex >= 0 && bestChiShanten < currentShanten) {
                return AIAction.Chi(chiOptionIndex = bestChiIndex)
            }
            if (bestChiIndex >= 0 && currentShanten <= 0 && bestChiShanten <= currentShanten) {
                return AIAction.Chi(chiOptionIndex = bestChiIndex)
            }
            if (bestChiIndex >= 0 && bestChiShanten == currentShanten && melds.size < 2) {
                return AIAction.Chi(chiOptionIndex = bestChiIndex)
            }
            val hasFortuneChi = chiOptions.any { opt ->
                opt.any { t -> fortuneType != null && isSameType(t.type, fortuneType) }
            }
            if (bestChiIndex >= 0 && hasFortuneChi) {
                return AIAction.Chi(chiOptionIndex = bestChiIndex)
            }
        }
    }

    return AIAction.Pass
}

// === Main AI Entry Point ===

fun computeAIAction(state: GameState, playerIndex: Int, difficulty: AIDifficulty): AIAction {
    val player = state.players[playerIndex]

    if (state.phase == GamePhase.AWAITING_REACTIONS) {
        return decideReaction(state, playerIndex, difficulty)
    }

    if (state.phase == GamePhase.PLAYER_TURN || state.phase == GamePhase.AWAITING_DISCARD) {
        // Check for self-draw win (including 爆头) — only if drew from wall
        if (player.hand.size >= 2 && state.fortuneTile != null && state.drewFromWall) {
            val lastTile = state.lastDrawnTile ?: player.hand[player.hand.size - 1]
            val winResult = checkWin(
                player.hand, player.melds, lastTile, state.fortuneTile,
                WinContext(fromDraw = true, fromDiscard = false, drewFromKong = state.drewFromKong),
            )
            if (winResult != null && hasMinimumTai(winResult, player.hand, player.melds)) {
                return AIAction.Hu
            }
        }

        // Check for 财飘 opportunity (hard AI only)
        if (difficulty == AIDifficulty.HARD && state.fortuneTile != null &&
            canCaiPiao(player.hand, player.melds, state.fortuneTile)
        ) {
            // Find a fortune tile to discard
            val fortuneTile = player.hand.find { isFortuneTile(it.type) }
            if (fortuneTile != null) {
                return AIAction.CaiPiao(tileId = fortuneTile.id)
            }
        }

        // === Concealed Kong (暗杠) decisions ===
        val anKongOptions = getAnKongOptions(player.hand)
        if (anKongOptions.isNotEmpty() && state.phase == GamePhase.PLAYER_TURN) {
            val currentShanten = calculateShanten(player.hand, player.melds.size, state.fortuneTile).shanten

            if (difficulty == AIDifficulty.HARD) {
                // Hard AI: smart ankong strategy
                // Always ankong if very close to winning
                if (currentShanten <= 1) {
                    return AIAction.Kong(kongType = KongType.ANKONG, tileId = anKongOptions[0].id)
                }
                // Ankong with 60% chance if moderately close
                if (currentShanten <= 2 && Random.nextDouble() < 0.6) {
                    return AIAction.Kong(kongType = KongType.ANKONG, tileId = anKongOptions[0].id)
                }
            } else if (difficulty == AIDifficulty.MEDIUM) {
                // Medium AI: ankong with 30% chance only if very close (shanten <= 1)
                if (currentShanten <= 1 && Random.nextDouble() < 0.3) {
                    return AIAction.Kong(kongType = KongType.ANKONG, tileId = anKongOptions[0].id)
                }
            }
            // Easy AI: never ankong
        }

        // Pick a tile to discard
        val tileId = pickDiscard(
            player.hand,
            state.fortuneTile,
            player.melds,
            difficulty,
            state.currentRoundDiscards,
        )
        return AIAction.Discard(tileId = tileId)
    }

    return AIAction.Pass
}
