package com.wintile.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wintile.app.data.AppSettings
import com.wintile.app.ui.table.GameTable
import com.wintile.app.ui.theme.WtColors
import com.wintile.app.ui.theme.displayTitleStyle
import com.wintile.app.ui.theme.uiScale
import com.wintile.core.GamePhase
import com.wintile.core.GameState

// ============================================================
// GameScreen — header + game table + status bar (+ settings modal)
// Port of GameScreen.tsx with compact landscape header/status.
// ============================================================

@Composable
fun GameScreen(
    state: GameState,
    derived: com.wintile.app.game.DerivedUi,
    selectedTileId: String?,
    isAutoPlay: Boolean,
    reactionCountdownSeconds: Long,
    onTileClick: (String) -> Unit,
    onSelfHu: () -> Unit,
    onCaiPiao: () -> Unit,
    onAnKong: (String) -> Unit,
    onJiaGang: (String) -> Unit,
    onChi: (Int) -> Unit,
    onPong: () -> Unit,
    onKong: () -> Unit,
    onHu: () -> Unit,
    onPass: () -> Unit,
    onToggleAutoPlay: () -> Unit,
    onNewGame: () -> Unit,
    onShowSettings: () -> Unit,
) {
    val scale = uiScale()
    var showResetConfirm by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(WtColors.ScreenBg)) {
        // ── Header (compact) ──
        Row(
            Modifier
                .fillMaxWidth()
                .height(30.dp * scale)
                .background(WtColors.NavyBg)
                .padding(horizontal = 12.dp * scale),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "杭州麻将",
                style = displayTitleStyle.copy(fontSize = (15 * scale).sp),
            )
            Spacer(Modifier.width(10.dp * scale))
            Text(
                "第${state.laoCount}老庄 · 庄家: ${state.players[state.dealerIndex].name}",
                color = WtColors.TextDim,
                fontSize = (12 * scale).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .size(30.dp * scale)
                    .background(WtColors.DarkCard, RoundedCornerShape(6.dp * scale))
                    .border(1.dp, WtColors.Gold.copy(alpha = 0.5f), RoundedCornerShape(6.dp * scale))
                    .clickable { onShowSettings() },
                contentAlignment = Alignment.Center,
            ) {
                Text("⚙", color = WtColors.Gold, fontSize = (16 * scale).sp)
            }
            Spacer(Modifier.width(8.dp * scale))
            Box(
                Modifier
                    .background(WtColors.DarkCard, RoundedCornerShape(6.dp * scale))
                    .border(1.dp, WtColors.Gold.copy(alpha = 0.5f), RoundedCornerShape(6.dp * scale))
                    .clickable { showResetConfirm = true }
                    .padding(horizontal = 14.dp * scale, vertical = 7.dp * scale),
            ) {
                Text("重开", color = WtColors.GoldLight, fontSize = (14 * scale).sp, fontWeight = FontWeight.Medium)
            }
        }

        // ── Table ──
        Box(Modifier.fillMaxWidth().weight(1f)) {
            GameTable(
                state = state,
                derived = derived,
                selectedTileId = selectedTileId,
                reactionCountdownSeconds = reactionCountdownSeconds,
                isAutoPlay = isAutoPlay,
                onTileClick = onTileClick,
                onSelfHu = onSelfHu,
                onCaiPiao = onCaiPiao,
                onAnKong = onAnKong,
                onJiaGang = onJiaGang,
                onChi = onChi,
                onPong = onPong,
                onKong = onKong,
                onHu = onHu,
                onPass = onPass,
                onToggleAutoPlay = onToggleAutoPlay,
            )
        }

        // ── Status bar ──
        Row(
            Modifier
                .fillMaxWidth()
                .height(22.dp * scale)
                .background(WtColors.NavyBg)
                .padding(horizontal = 12.dp * scale),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val lastEvent = state.eventLog.lastOrNull()
            Text(
                lastEvent?.description ?: "",
                color = WtColors.TextDim,
                fontSize = (11 * scale).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            val hint = when {
                derived.isMyReaction -> "请选择：吃 / 碰 / 杠 / 胡 / 过"
                derived.isMyDiscard && derived.canSelfHu -> "可以自摸胡！"
                derived.isMyDiscard -> "点击一张牌选中，再点一次打出"
                else -> "等待其他玩家…"
            }
            Text(hint, color = WtColors.Gold.copy(alpha = 0.8f), fontSize = (11 * scale).sp)
        }
    }

    // Reset confirm dialog (web: window.confirm)
    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("重新开始") },
            text = { Text("确定要重新开始吗？这将重置所有积分。") },
            confirmButton = {
                TextButton(onClick = {
                    showResetConfirm = false
                    onNewGame()
                }) { Text("确定", color = WtColors.Gold) }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("取消") }
            },
            containerColor = WtColors.DarkCard,
            textContentColor = WtColors.TextMain,
        )
    }
}
