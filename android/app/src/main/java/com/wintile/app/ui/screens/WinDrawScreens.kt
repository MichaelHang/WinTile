package com.wintile.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wintile.app.ui.theme.WtColors
import com.wintile.app.ui.theme.displayTitleStyle
import com.wintile.app.ui.theme.navyScreenBrush
import com.wintile.app.ui.theme.uiScale
import com.wintile.app.ui.tiles.TileSizes
import com.wintile.app.ui.tiles.TileView
import com.wintile.core.GameState
import com.wintile.core.MeldKind
import com.wintile.core.getPatternName
import com.wintile.core.calculatePatternMultiplier

// ============================================================
// WinScreen + DrawScreen (结算界面)
// Port of WinScreen.tsx / DrawScreen.tsx, made scrollable so the
// tall content fits the short landscape viewport.
// ============================================================

@Composable
fun WinScreen(
    state: GameState,
    onNextRound: () -> Unit,
    onNewGame: () -> Unit,
) {
    val scale = uiScale()
    val win = state.lastWinResult
    val winnerIndex = state.lastWinnerIndex

    Box(Modifier.fillMaxSize().background(navyScreenBrush)) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 40.dp * scale, vertical = 12.dp * scale)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("胡", style = displayTitleStyle.copy(fontSize = (40 * scale).sp, color = WtColors.RedChina))
            Spacer(Modifier.height(4.dp * scale))

            val patternName = win?.let { getPatternName(it) } ?: ""
            val winSuffix = when {
                win == null -> ""
                patternName.contains("自摸") -> ""
                win.fromWall -> " (自摸)"
                else -> " (放铳)"
            }
            Text(
                "${state.players[winnerIndex ?: 0].name} · $patternName$winSuffix",
                color = WtColors.GoldLight,
                fontSize = (18 * scale).sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(10.dp * scale))

            // Scoring card: payouts
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(WtColors.DarkCard, RoundedCornerShape(10.dp * scale))
                    .border(1.dp, WtColors.Gold.copy(alpha = 0.4f), RoundedCornerShape(10.dp * scale))
                    .padding(12.dp * scale)
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp * scale),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row {
                        Text("牌型倍数 ×${win?.let { calculatePatternMultiplier(it) } ?: 1}", color = WtColors.TextMain, fontSize = (13 * scale).sp)
                        Spacer(Modifier.weight(1f))
                        Text("老庄 ${state.laoCount}", color = WtColors.TextDim, fontSize = (13 * scale).sp)
                    }
                    state.lastPayouts.forEach { p ->
                        Row {
                            Text(
                                "${state.players[p.fromPlayer].name} → ${state.players[p.toPlayer].name}",
                                color = WtColors.TextMain, fontSize = (13 * scale).sp,
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                "${if (p.amount > 0) "+" else ""}${p.amount}",
                                color = if (p.toPlayer == 0) WtColors.Gold else Color(0xFFE06C6C),
                                fontSize = (13 * scale).sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    // Winner hand display — all tiles in ONE row:
                    // [hand tiles] + [winning tile (gold highlighted)] + [melds]
                    val winner = state.players[winnerIndex ?: 0]
                    val huTile = state.eventLog.lastOrNull { it.kind == com.wintile.core.GameEventKind.HU }?.tile
                    val winTiles = winner.hand +
                        if (state.lastWinFromDiscard == true && huTile != null) listOf(huTile) else emptyList()
                    Spacer(Modifier.height(6.dp * scale))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy((-(8 * scale)).dp),
                    ) {
                        winTiles.forEach { tile ->
                            val isWinTile = tile.id == huTile?.id && state.lastWinFromDiscard == true
                            TileView(
                                tileType = tile.type,
                                size = TileSizes.small(scale),
                                fortune = com.wintile.core.isFortuneTile(tile.type),
                                modifier = if (isWinTile) {
                                    Modifier.border(2.dp, WtColors.Gold, RoundedCornerShape(4.dp * scale))
                                } else Modifier,
                            )
                        }
                        winner.melds.forEach { meld ->
                            Spacer(Modifier.width(10.dp * scale))
                            meld.tiles.forEachIndexed { i, tile ->
                                val faceDown = meld.kind == MeldKind.ANKONG && i == 1
                                TileView(tileType = if (faceDown) null else tile.type, faceDown = faceDown, size = TileSizes.small(scale))
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp * scale))

            Row(horizontalArrangement = Arrangement.spacedBy(16.dp * scale)) {
                BigButton("下一轮", com.wintile.app.ui.theme.goldButtonBrush, WtColors.NavyBg) { onNextRound() }
                SmallButton("重新开始") { onNewGame() }
            }
            Spacer(Modifier.height(10.dp * scale))
        }
    }
}

@Composable
fun DrawScreen(
    state: GameState,
    onNextRound: () -> Unit,
    onNewGame: () -> Unit,
) {
    val scale = uiScale()

    Box(Modifier.fillMaxSize().background(navyScreenBrush)) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 40.dp * scale, vertical = 12.dp * scale)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("🌫", fontSize = (36 * scale).sp)
            Text("流局", style = displayTitleStyle.copy(fontSize = (32 * scale).sp))
            Spacer(Modifier.height(8.dp * scale))

            Box(
                Modifier
                    .fillMaxWidth()
                    .background(WtColors.DarkCard, RoundedCornerShape(10.dp * scale))
                    .border(1.dp, WtColors.Gold.copy(alpha = 0.4f), RoundedCornerShape(10.dp * scale))
                    .padding(12.dp * scale)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp * scale)) {
                    Row {
                        Text("牌墙剩余", color = WtColors.TextDim, fontSize = (13 * scale).sp)
                        Spacer(Modifier.weight(1f))
                        Text("${state.wall.size} 张", color = WtColors.TextMain, fontSize = (13 * scale).sp)
                    }
                    state.players.forEach { p ->
                        Row {
                            Text("${p.name}${if (p.isDealer) " (庄)" else ""}", color = WtColors.TextMain, fontSize = (13 * scale).sp)
                            Spacer(Modifier.weight(1f))
                            Text("${p.score}", color = if (p.index == 0) WtColors.Gold else WtColors.TextDim, fontSize = (13 * scale).sp)
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp * scale))

            Row(horizontalArrangement = Arrangement.spacedBy(16.dp * scale)) {
                BigButton("下一轮", com.wintile.app.ui.theme.goldButtonBrush, WtColors.NavyBg) { onNextRound() }
                SmallButton("重新开始") { onNewGame() }
            }
        }
    }
}
