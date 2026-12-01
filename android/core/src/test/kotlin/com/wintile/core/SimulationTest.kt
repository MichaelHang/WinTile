package com.wintile.core

import org.junit.Assert.assertTrue
import org.junit.Test

// ============================================================
// Monte Carlo Game Simulation Test (Fixed)
// Simulates full games, properly driving ALL phase state machines.
// Port of src/engine/simulation.test.ts
// ============================================================

class SimulationTest {

    private data class SimResult(
        val winnerIndex: Int?,
        val winnerFromDraw: Boolean,
        val totalTurns: Int,
        val aiHuCount: Int,
        val humanHuCount: Int,
        val draws: Int,
    )

    // ---- Simulate one full round, properly driving ALL phases ----
    private fun simulateRound(seed: Int): SimResult {
        val settings = GameSettings(
            humanPlayerIndex = 0,
            baseScore = 10,
            initialScore = 1000,
            aiDifficulty = AIDifficulty.MEDIUM,
            animationSpeed = AnimationSpeed.NORMAL,
            soundEnabled = false,
            playerNames = PlayerNames(
                human = "测试玩家",
                ai1 = "AI东",
                ai2 = "AI南",
                ai3 = "AI西",
            ),
        )

        var state = createInitialState(settings)
        state = startRound(state, seed)

        var turnCount = 0
        val maxTurns = 500

        while (turnCount < maxTurns) {
            turnCount++

            // ---- Phase: player_turn → execute draw ----
            if (state.phase == GamePhase.PLAYER_TURN) {
                state = executeDraw(state)

                if (state.phase == GamePhase.ROUND_OVER) {
                    return SimResult(null, false, turnCount, 0, 0, 1)
                }

                val player = state.players[state.currentPlayerIndex]

                // Check wall exhaustion after draw
                val wallCheck = checkWallExhaustion(state)
                if (wallCheck.phase == GamePhase.ROUND_OVER) {
                    return SimResult(null, false, turnCount, 0, 0, 1)
                }
                state = wallCheck

                // ---- AI action ----
                if (!player.isHuman) {
                    val action = computeAIAction(state, state.currentPlayerIndex, state.settings.aiDifficulty)

                    if (action is AIAction.Hu) {
                        state = executeHu(state, state.currentPlayerIndex)
                        return SimResult(state.currentPlayerIndex, true, turnCount, 1, 0, 0)
                    } else if (action is AIAction.Kong && action.kongType == KongType.ANKONG) {
                        state = executeAnKong(state, action.tileId ?: "")
                    } else if (action is AIAction.Discard) {
                        state = executeDiscard(state, action.tileId)
                    } else {
                        // Fallback
                        state = executeDiscard(state, player.hand[player.hand.size - 1].id)
                    }
                } else {
                    // Human player → auto-discard last tile
                    val tile = player.hand[player.hand.size - 1]
                    state = executeDiscard(state, tile.id)
                }
                continue
            }

            // ---- Phase: awaiting_discard (replacement_draw or after chi/pong) ----
            if (state.phase == GamePhase.AWAITING_DISCARD) {
                val player = state.players[state.currentPlayerIndex]
                if (!player.isHuman && player.hand.isNotEmpty()) {
                    val action = computeAIAction(state, state.currentPlayerIndex, state.settings.aiDifficulty)
                    if (action is AIAction.Hu) {
                        state = executeHu(state, state.currentPlayerIndex)
                        return SimResult(state.currentPlayerIndex, true, turnCount, 1, 0, 0)
                    } else if (action is AIAction.Kong && action.kongType == KongType.ANKONG) {
                        state = executeAnKong(state, action.tileId ?: "")
                    } else if (action is AIAction.Discard || action is AIAction.CaiPiao) {
                        val tileId = when (action) {
                            is AIAction.Discard -> action.tileId
                            is AIAction.CaiPiao -> action.tileId
                            else -> ""
                        }
                        state = executeDiscard(state, tileId)
                    } else {
                        state = executeDiscard(state, player.hand[player.hand.size - 1].id)
                    }
                } else {
                    // Human player → auto-discard last tile
                    val tile = player.hand[player.hand.size - 1]
                    state = executeDiscard(state, tile.id)
                }
                continue
            }

            // ---- Phase: awaiting_reactions ----
            if (state.phase == GamePhase.AWAITING_REACTIONS) {
                val humanCanReact = state.pendingReactions.any { it.playerIndex == 0 }
                val aiCanReact = state.pendingReactions.any { it.playerIndex != 0 }

                if (humanCanReact) {
                    state = executePlayerPass(state, 0)
                    if (state.phase != GamePhase.AWAITING_REACTIONS) continue
                }

                if (aiCanReact) {
                    val aiReactions = state.pendingReactions.filter { it.playerIndex != 0 }
                    var bestAction: Pair<Int, AIAction>? = null

                    fun priorityOf(action: AIAction): Int = when (action) {
                        is AIAction.Hu -> 0
                        is AIAction.Kong -> 1
                        is AIAction.Pong -> 2
                        is AIAction.Chi -> 3
                        else -> 9
                    }

                    for (rx in aiReactions) {
                        val action = decideReaction(state, rx.playerIndex, state.settings.aiDifficulty)
                        if (action !is AIAction.Pass) {
                            if (bestAction == null || priorityOf(action) < priorityOf(bestAction.second)) {
                                bestAction = Pair(rx.playerIndex, action)
                            }
                        }
                    }

                    if (bestAction != null) {
                        val (pIdx, action) = bestAction
                        when (action) {
                            is AIAction.Hu -> {
                                state = executeHu(state, pIdx)
                                return SimResult(pIdx, false, turnCount, 1, 0, 0)
                            }
                            is AIAction.Kong -> state = executeMingKong(state, pIdx)
                            is AIAction.Pong -> state = executePong(state, pIdx)
                            is AIAction.Chi -> state = executeChi(state, pIdx, action.chiOptionIndex)
                            else -> {}
                        }
                    } else {
                        state = executePassAll(state)
                    }
                } else {
                    state = executePassAll(state)
                }
                continue
            }

            // ---- Phase: replacement_draw (after kong) ----
            if (state.phase == GamePhase.REPLACEMENT_DRAW) {
                // Transition to awaiting_discard with drewFromWall = true
                state = state.copy(phase = GamePhase.AWAITING_DISCARD, drewFromWall = true)
                continue
            }

            // ---- Phase: declaring_win ----
            if (state.phase == GamePhase.DECLARING_WIN) {
                val winnerIdx = state.lastWinnerIndex
                if (winnerIdx == null) {
                    return SimResult(null, false, turnCount, 0, 0, 1)
                }
                val fromDraw = state.lastWinFromDiscard == false
                val isHuman = state.players[winnerIdx].isHuman
                return SimResult(
                    winnerIndex = winnerIdx,
                    winnerFromDraw = fromDraw,
                    totalTurns = turnCount,
                    aiHuCount = if (isHuman) 0 else 1,
                    humanHuCount = if (isHuman) 1 else 0,
                    draws = 0,
                )
            }

            // ---- Unknown phase ----
            break
        }

        return SimResult(null, false, turnCount, 0, 0, 1)
    }

    @Test(timeout = 120000)
    fun `AI should win in some of 50 simulated games`() {
        val n = 50
        var aiWins = 0
        var humanWins = 0
        var draws = 0
        var aiSelfDraws = 0
        var aiDiscardWins = 0

        val results = mutableListOf<String>()

        for (i in 0 until n) {
            val seed = i * 7 + 13
            val r = simulateRound(seed)

            if (r.winnerIndex == null) {
                draws++
                results.add("Seed=$seed: draw (${r.totalTurns} turns)")
            } else if (r.winnerIndex == 0) {
                humanWins++
                results.add("Seed=$seed: human (${r.totalTurns} turns)")
            } else {
                aiWins++
                if (r.winnerFromDraw) aiSelfDraws++ else aiDiscardWins++
                results.add("Seed=$seed: AI(${r.winnerIndex}) (${r.totalTurns} turns)")
            }
        }

        println("\n===== Monte Carlo Results ($n games) =====")
        println("AI wins: $aiWins (${String.format("%.1f", aiWins.toDouble() / n * 100)}%)")
        println("  - Self-draw: $aiSelfDraws")
        println("  - Discard win: $aiDiscardWins")
        println("Human wins: $humanWins (${String.format("%.1f", humanWins.toDouble() / n * 100)}%)")
        println("Draws: $draws (${String.format("%.1f", draws.toDouble() / n * 100)}%)")
        println("===============================\n")
        for (r in results) println("  $r")

        assertTrue("AI never won any of $n simulated games", aiWins > 0)
    }
}
