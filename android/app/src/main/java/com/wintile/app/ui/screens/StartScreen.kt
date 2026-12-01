package com.wintile.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wintile.app.data.AppSettings
import com.wintile.app.ui.theme.WtColors
import com.wintile.app.ui.theme.displayTitleStyle
import com.wintile.app.ui.theme.goldButtonBrush
import com.wintile.app.ui.theme.navyScreenBrush
import com.wintile.app.ui.theme.uiScale
import com.wintile.app.ui.tiles.TileSizes
import com.wintile.app.ui.tiles.TileView
import com.wintile.core.AIDifficulty
import com.wintile.core.AnimationSpeed
import com.wintile.core.TileType
import com.wintile.core.HonorName
import com.wintile.core.Suit

// ============================================================
// StartScreen — landscape two-column layout
// Left: title + decorative tile row. Right: menu + expandable settings.
// (Re-arranged from the web's vertical stack to fit 360dp-high phones.)
// ============================================================

@Composable
fun StartScreen(
    settings: AppSettings,
    hasSavedGame: Boolean,
    onStart: () -> Unit,
    onContinue: () -> Unit,
    onShowStats: () -> Unit,
    onShowSettings: () -> Unit,
    playClick: () -> Unit,
) {
    val scale = uiScale()
    var showStartConfirm by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(navyScreenBrush)) {
        // faint grid overlay (web: 40px grid) — simplified hairline
        Box(Modifier.fillMaxSize().background(Color(0x0AFFFFFF)))

        Row(
            Modifier.fillMaxSize().padding(horizontal = 32.dp * scale, vertical = 16.dp * scale),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // ── Left column: title + decorative tiles ──
            Column(
                Modifier.weight(1.2f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "杭州麻将",
                    style = displayTitleStyle.copy(
                        fontSize = (44 * scale).sp,
                        letterSpacing = (10 * scale).sp,
                    ),
                )
                Spacer(Modifier.height(10.dp * scale))
                Text(
                    "WinTile · 杭州麻将规则",
                    color = WtColors.TextDim,
                    fontSize = (13 * scale).sp,
                )
                Spacer(Modifier.height(18.dp * scale))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp * scale)) {
                    listOf(
                        TileType.SuitTile(Suit.WAN, 1),
                        TileType.SuitTile(Suit.TONG, 9),
                        TileType.HonorTile(HonorName.ZHONG),
                        TileType.HonorTile(HonorName.BAI),
                        TileType.SuitTile(Suit.TIAO, 5),
                    ).forEach { type ->
                        TileView(tileType = type, size = TileSizes.large(scale), fortune = type == TileType.HonorTile(HonorName.BAI))
                    }
                }
            }

            Spacer(Modifier.width(24.dp * scale))

            // ── Right column: menu (left-aligned, big touch targets) ──
            Column(
                Modifier.weight(1f).fillMaxHeight(),
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.Center,
            ) {
                BigButton("开始游戏", goldButtonBrush, WtColors.NavyBg, modifier = Modifier.width(260.dp * scale)) {
                    playClick()
                    // 有进行中的存档时，先确认再清进度（防止误触白搞）
                    if (hasSavedGame) showStartConfirm = true else onStart()
                }
                if (hasSavedGame) {
                    Spacer(Modifier.height(12.dp * scale))
                    BigButton("继续游戏", goldButtonBrush, WtColors.NavyBg, modifier = Modifier.width(260.dp * scale)) {
                        playClick(); onContinue()
                    }
                }
                Spacer(Modifier.height(12.dp * scale))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp * scale)) {
                    SmallButton("战绩") { playClick(); onShowStats() }
                    SmallButton("游戏设置") { playClick(); onShowSettings() }
                }
            }
        }
    }

    // Confirm before wiping an existing game's progress
    if (showStartConfirm) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showStartConfirm = false },
            title = { Text("开始新游戏") },
            text = { Text("当前有未完成的牌局，开始新游戏会清空之前的进度和积分，确定吗？") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    showStartConfirm = false
                    onStart()
                }) { Text("确定清空", color = WtColors.RedChina) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = {
                    showStartConfirm = false
                    onContinue()
                }) {
                    Text("继续之前的牌局", color = WtColors.Gold)
                }
            },
            containerColor = WtColors.DarkCard,
        )
    }
}

/** Shared settings editor (SettingsScreen). showNames=false to render only game options. */
@Composable
fun SettingsEditor(
    settings: AppSettings,
    onUpdate: (AppSettings) -> Unit,
    compact: Boolean,
    modifier: Modifier = Modifier,
    showNames: Boolean = true,
) {
    val scale = uiScale()

    Box(
        modifier
            .background(WtColors.DarkCard, RoundedCornerShape(10.dp * scale))
            .border(1.dp, WtColors.Gold.copy(alpha = 0.4f), RoundedCornerShape(10.dp * scale))
            .padding(16.dp * scale)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp * scale)) {
            // AI difficulty
            SettingRow("AI 难度") {
                listOf(
                    "简单" to AIDifficulty.EASY,
                    "中等" to AIDifficulty.MEDIUM,
                    "困难" to AIDifficulty.HARD,
                ).forEach { (label, v) ->
                    PillOption(label, settings.aiDifficulty == v) {
                        onUpdate(settings.copy(aiDifficulty = v))
                    }
                }
            }

            // Animation speed
            SettingRow("动画速度") {
                listOf(
                    "慢" to AnimationSpeed.SLOW,
                    "正常" to AnimationSpeed.NORMAL,
                    "快" to AnimationSpeed.FAST,
                ).forEach { (label, v) ->
                    PillOption(label, settings.animationSpeed == v) {
                        onUpdate(settings.copy(animationSpeed = v))
                    }
                }
            }

            // Sound toggle
            SettingRow("音效") {
                PillOption(if (settings.soundEnabled) "开" else "关", true) {
                    onUpdate(settings.copy(soundEnabled = !settings.soundEnabled))
                }
            }

            // Base score stepper (1-20)
            SettingRow("底分 (${settings.baseScore})") {
                Stepper("-", enabled = settings.baseScore > 1) {
                    onUpdate(settings.copy(baseScore = settings.baseScore - 1))
                }
                Stepper("+", enabled = settings.baseScore < 20) {
                    onUpdate(settings.copy(baseScore = settings.baseScore + 1))
                }
            }

            // Initial score stepper
            SettingRow("初始分 (${settings.initialScore})") {
                Stepper("-", enabled = settings.initialScore > 100) {
                    onUpdate(settings.copy(initialScore = settings.initialScore - 100))
                }
                Stepper("+", enabled = settings.initialScore < 5000) {
                    onUpdate(settings.copy(initialScore = settings.initialScore + 100))
                }
            }

            if (showNames) {
                NamesEditor(settings = settings, onUpdate = onUpdate)
            }
        }
    }
}

/** Player nickname editor — shown as its own card on the right of SettingsScreen. */
@Composable
fun NamesEditor(settings: AppSettings, onUpdate: (AppSettings) -> Unit, modifier: Modifier = Modifier) {
    val scale = uiScale()
    val fs = 13

    Box(
        modifier
            .background(WtColors.DarkCard, RoundedCornerShape(10.dp * scale))
            .border(1.dp, WtColors.Gold.copy(alpha = 0.4f), RoundedCornerShape(10.dp * scale))
            .padding(16.dp * scale)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp * scale)) {
            Text("玩家昵称", color = WtColors.TextDim, fontSize = (fs * scale).sp)
            val names = settings.playerNames
            listOf(
                "你（南）" to names.human,
                "AI 东" to names.ai1,
                "AI 北" to names.ai2,
                "AI 西" to names.ai3,
            ).forEachIndexed { i, (label, value) ->
                NameField(label, value, (fs * scale).sp) { newName ->
                    onUpdate(settings.copy(playerNames = when (i) {
                        0 -> names.copy(human = newName.take(8))
                        1 -> names.copy(ai1 = newName.take(8))
                        2 -> names.copy(ai2 = newName.take(8))
                        else -> names.copy(ai3 = newName.take(8))
                    }))
                }
            }
        }
    }
}

@Composable
private fun SettingRow(label: String, content: @Composable () -> Unit) {
    val scale = uiScale()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            color = WtColors.TextMain,
            fontSize = (13 * scale).sp,
            modifier = Modifier.width(92.dp * scale),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp * scale),
            verticalAlignment = Alignment.CenterVertically,
        ) { content() }
    }
}

@Composable
private fun PillOption(label: String, active: Boolean, onClick: () -> Unit) {
    val scale = uiScale()
    Box(
        Modifier
            .background(
                if (active) WtColors.Gold else WtColors.GrayBtn,
                RoundedCornerShape(14.dp * scale),
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp * scale, vertical = 4.dp * scale)
    ) {
        Text(
            label,
            color = if (active) WtColors.NavyBg else WtColors.TextMain,
            fontSize = (12 * scale).sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

@Composable
private fun Stepper(label: String, enabled: Boolean, onClick: () -> Unit) {
    val scale = uiScale()
    Box(
        Modifier
            .size(24.dp * scale)
            .background(if (enabled) WtColors.GrayBtn else WtColors.GrayBtn.copy(alpha = 0.4f), RoundedCornerShape(4.dp * scale))
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = WtColors.TextMain, fontSize = (13 * scale).sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun NameField(label: String, value: String, fontSize: androidx.compose.ui.unit.TextUnit, onChange: (String) -> Unit) {
    val scale = uiScale()
    TextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = androidx.compose.ui.text.TextStyle(color = WtColors.TextMain, fontSize = fontSize),
        label = { Text(label, color = WtColors.TextDim, fontSize = fontSize * 0.9f) },
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = WtColors.Gold.copy(alpha = 0.6f),
            unfocusedIndicatorColor = WtColors.Gold.copy(alpha = 0.25f),
        ),
        // No fixed height — Material3 TextField needs its intrinsic ~56dp,
        // constraining it clips the content to a sliver
        modifier = Modifier.width(200.dp * scale),
    )
}

@Composable
fun BigButton(
    label: String,
    background: androidx.compose.ui.graphics.Brush,
    contentColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val scale = uiScale()
    Box(
        modifier
            .height(52.dp * scale)
            .background(background, RoundedCornerShape(12.dp * scale))
            .clickable { onClick() }
            .padding(horizontal = 28.dp * scale),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = contentColor, fontSize = (21 * scale).sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun SmallButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val scale = uiScale()
    Box(
        modifier
            .height(52.dp * scale)
            .background(WtColors.DarkCard, RoundedCornerShape(8.dp * scale))
            .border(1.dp, WtColors.Gold.copy(alpha = 0.5f), RoundedCornerShape(8.dp * scale))
            .clickable { onClick() }
            .padding(horizontal = 24.dp * scale),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = WtColors.GoldLight, fontSize = (15 * scale).sp, fontWeight = FontWeight.Medium)
    }
}
