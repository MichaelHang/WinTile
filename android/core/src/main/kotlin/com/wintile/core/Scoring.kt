package com.wintile.core

// ============================================================
// Hangzhou Mahjong (杭州麻将) - Scoring & Settlement
// Port of src/engine/scoring.ts
// ============================================================

// Calculate the pattern multiplier from the winning hand composition
fun calculatePatternMultiplier(winResult: WinResult): Int {
    var multiplier = 1

    // Start with the base form
    if (winResult.form == WinForm.SEVEN_PAIRS) {
        multiplier = 2 // 七对 base ×2
    }

    // 财飘: ×4 for 1 piao, ×8 for 2 piao, ×16 for 3 piao
    // 财飘 inherently includes 爆头, so the multiplier is 2^(piaoCount+1)
    if (winResult.isCaiPiao) {
        multiplier *= 1 shl (winResult.piaoCount + 1)
    } else if (winResult.isBaoTou) {
        // 爆头 standalone (no 财飘): ×2
        multiplier *= 2
    }

    // 杠开: each gang doubles
    if (winResult.isGangKai) {
        multiplier *= 1 shl winResult.gangCount
    }

    // 杠爆: the combination is handled by the multiplication above
    // (gangKai × baoTou = 杠爆)

    // 七对 variations
    if (winResult.form == WinForm.SEVEN_PAIRS) {
        // 清七对 (pure, no fortune): ×2 on top of 七对 base
        if (winResult.isPure) {
            multiplier *= 2 // 清七对 = 4 total (2×2)
        }

        // 豪华七对 (luxury): each 4-of-a-kind doubles the multiplier
        if (winResult.isLuxury) {
            multiplier *= 1 shl winResult.luxuryCount
        }

        // 七客 = 七对 + 爆头: ×2
        if (winResult.isBaoTou) {
            multiplier *= 2
        }
    }

    // 清一色系列 (applies to both standard and seven pairs)
    if (winResult.isZiYiSe) {
        multiplier *= 2 // 字一色: ×2 (in addition to other multipliers)
    } else if (winResult.isQingYiSe) {
        multiplier *= 2 // 清一色: ×2
    } else if (winResult.isHunYiSe) {
        // 混一色: no additional multiplier (already counted in base)
    }

    return multiplier
}

// Calculate the lao multiplier for payment between two specific players
fun calculateLaoMultiplier(laoCount: Int, isWinnerDealer: Boolean, isLoserDealer: Boolean): Int =
    getLaoMultiplier(laoCount, isWinnerDealer, isLoserDealer)

// Calculate the full payout for a win
fun calculatePayouts(
    winnerIndex: Int,
    discarderIndex: Int?,
    players: List<PlayerState>,
    winResult: WinResult,
    laoCount: Int,
    baseScore: Int,
    exposureCounts: Map<String, Int>,
): List<PayoutEntry> {
    val payouts = mutableListOf<PayoutEntry>()
    val patternMultiplier = calculatePatternMultiplier(winResult)
    val isWinnerDealer = players[winnerIndex].isDealer

    // Guard against NaN: ensure baseScore is a valid number (Int cannot be NaN; kept for parity)
    val safeBaseScore = if (baseScore > 0) baseScore else 1

    if (winResult.fromWall) {
        // Self-draw win: all 3 other players pay
        for (i in 0 until 4) {
            if (i == winnerIndex) continue

            val isLoserDealer = players[i].isDealer
            val laoMult = calculateLaoMultiplier(laoCount, isWinnerDealer, isLoserDealer)
            val amount = safeBaseScore * patternMultiplier * laoMult

            payouts.add(
                PayoutEntry(
                    fromPlayer = i,
                    toPlayer = winnerIndex,
                    amount = amount,
                    reason = "自摸 ×$patternMultiplier (老庄×$laoMult)",
                )
            )
        }
    } else {
        // Discard win: only the discarder pays
        if (discarderIndex == null) return payouts

        val isLoserDealer = players.getOrNull(discarderIndex)?.isDealer ?: false
        val laoMult = calculateLaoMultiplier(laoCount, isWinnerDealer, isLoserDealer)
        val amount = safeBaseScore * patternMultiplier * laoMult

        payouts.add(
            PayoutEntry(
                fromPlayer = discarderIndex,
                toPlayer = winnerIndex,
                amount = amount,
                reason = "放铳 ×$patternMultiplier (老庄×$laoMult)",
            )
        )
    }

    // Apply 三摊承包 (three-exposure responsibility)
    applyExposureResponsibility(payouts, exposureCounts, winnerIndex)

    return payouts
}

// Apply 三摊承包 rules in-place:
// If player A has given 3 melds to player B:
// - If B wins by self-draw: A pays for all 3 losing players
// - If A wins by self-draw: B pays double
private fun applyExposureResponsibility(
    payouts: MutableList<PayoutEntry>,
    exposureCounts: Map<String, Int>,
    winnerIndex: Int,
) {
    for ((key, count) in exposureCounts) {
        if (count < 3) continue

        val parts = key.split("->")
        val fromPlayer = parts[0].toInt()
        val toPlayer = parts[1].toInt()

        if (winnerIndex == toPlayer) {
            // B (winner) took 3 melds from A → A pays all
            val othersPayment = payouts
                .filter {
                    it.fromPlayer != winnerIndex &&
                        it.fromPlayer != fromPlayer &&
                        it.toPlayer == winnerIndex
                }
                .sumOf { it.amount }

            if (othersPayment > 0) {
                // Remove the other players' payments and add them to A
                for (i in payouts.indices.reversed()) {
                    val p = payouts[i]
                    if (p.fromPlayer != winnerIndex &&
                        p.fromPlayer != fromPlayer &&
                        p.toPlayer == winnerIndex
                    ) {
                        payouts.removeAt(i)
                    }
                }
                payouts.add(
                    PayoutEntry(
                        fromPlayer = fromPlayer,
                        toPlayer = winnerIndex,
                        amount = othersPayment,
                        reason = "三摊承包: 承担全部",
                    )
                )
            }
        } else if (winnerIndex == fromPlayer) {
            // A (winner) gave 3 melds to B → B pays double
            val bPayout = payouts.find { it.fromPlayer == toPlayer && it.toPlayer == winnerIndex }
            if (bPayout != null) {
                payouts.add(
                    PayoutEntry(
                        fromPlayer = toPlayer,
                        toPlayer = winnerIndex,
                        amount = bPayout.amount,
                        reason = "三摊承包: 反包双倍",
                    )
                )
            }
        }
    }
}

// Get human-readable name for a winning pattern
fun getPatternName(winResult: WinResult): String {
    val parts = mutableListOf<String>()

    if (winResult.form == WinForm.SEVEN_PAIRS) {
        if (winResult.isLuxury) {
            val luxuryPrefix = when {
                winResult.luxuryCount >= 3 -> "三豪华"
                winResult.luxuryCount >= 2 -> "双豪华"
                else -> "豪华"
            }
            parts.add("${luxuryPrefix}七对")
        } else if (winResult.isPure) {
            parts.add("清七对")
        } else {
            parts.add("七对")
        }
    }

    if (winResult.isCaiPiao) {
        val piaoPrefix = when {
            winResult.piaoCount >= 3 -> "三财飘"
            winResult.piaoCount >= 2 -> "双财飘"
            else -> "财飘"
        }
        parts.add(piaoPrefix)
    }

    if (winResult.isGangKai) {
        val gangPrefix = when {
            winResult.gangCount >= 3 -> "三杠开"
            winResult.gangCount >= 2 -> "双杠开"
            else -> "杠开"
        }
        parts.add(gangPrefix)
    }

    if (winResult.isGangBao) {
        val gbPrefix = when {
            winResult.gangCount >= 3 -> "三杠爆"
            winResult.gangCount >= 2 -> "双杠爆"
            else -> "杠爆"
        }
        // Replace gangKai + baoTou with combined name
        parts.add(gbPrefix)
    } else if (winResult.isBaoTou && !winResult.isCaiPiao) {
        parts.add("爆头")
    }

    if (winResult.form == WinForm.SEVEN_PAIRS && winResult.isBaoTou) {
        parts.add("七客")
    }

    // Add color pattern names
    if (winResult.isZiYiSe) {
        parts.add(0, "字一色")
    } else if (winResult.isQingYiSe) {
        parts.add(0, "清一色")
    } else if (winResult.isHunYiSe) {
        parts.add(0, "混一色")
    }

    if (parts.isEmpty()) {
        return if (winResult.fromWall) "平胡(自摸)" else "平胡"
    }

    return parts.joinToString("·")
}
