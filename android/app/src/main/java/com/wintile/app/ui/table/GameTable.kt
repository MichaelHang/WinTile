package com.wintile.app.ui.table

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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wintile.app.game.DerivedUi
import com.wintile.app.ui.theme.DisplaySerif
import com.wintile.app.ui.theme.WtColors
import com.wintile.app.ui.theme.feltBrush
import com.wintile.app.ui.theme.uiScale
import com.wintile.app.ui.tiles.TileSize
import com.wintile.app.ui.tiles.TileSizes
import com.wintile.app.ui.tiles.TileView
import com.wintile.core.GameState
import com.wintile.core.KongType
import com.wintile.core.Meld
import com.wintile.core.MeldKind
import com.wintile.core.PlayerState
import com.wintile.core.ReactionKind
import com.wintile.core.Tile
import com.wintile.core.isFortuneTile

// ============================================================
// GameTable — the four-player mahjong table
// Port of GameTable/PlayerArea/PlayerHand/DiscardPool/MeldDisplay/
// CenterInfo/ActionPanel.
//
// Landscape layout (fixed seats): bottom = players[0] (human),
// right = players[1], top = players[2], left = players[3].
// Bands: top 20% / middle 46% / bottom 34%.
// ALL tiles are portrait (长 > 宽) — side players' tiles are upright
// mini tiles stacked vertically, never rotated wide.
// ============================================================

/** Compact mini tile for side/top player HANDS (portrait). */
@Composable
private fun miniTile(): TileSize {
    val s = uiScale()
    return TileSize(26.dp * s, 36.dp * s, 8.sp * s, 6.sp * s, 3.dp * s)
}

@Composable
fun GameTable(
    state: GameState,
    derived: DerivedUi,
    selectedTileId: String?,
    reactionCountdownSeconds: Long,
    isAutoPlay: Boolean,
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
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(feltBrush)
    ) {
        Column(Modifier.fillMaxSize()) {
            // ── Top AI band (28%) ──
            Box(Modifier.fillMaxWidth().weight(0.28f)) {
                TopPlayerArea(state.players[2])
            }

            // ── Middle band: left AI | center | right AI ──
            Row(Modifier.fillMaxWidth().weight(0.40f)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(0.20f)) {
                    SidePlayerArea(state.players[3], isLeft = true)
                }
                Box(Modifier.fillMaxHeight().weight(1f)) {
                    CenterInfo(state, derived, reactionCountdownSeconds)
                }
                Box(Modifier.fillMaxHeight().fillMaxWidth(0.20f)) {
                    SidePlayerArea(state.players[1], isLeft = false)
                }
            }

            // ── Bottom human band (32%) ──
            Box(Modifier.fillMaxWidth().weight(0.32f)) {
                BottomPlayerArea(
                    human = state.players[0],
                    state = state,
                    derived = derived,
                    selectedTileId = selectedTileId,
                    isAutoPlay = isAutoPlay,
                    onTileClick = onTileClick,
                    onToggleAutoPlay = onToggleAutoPlay,
                )
            }
        }

        // ── Action panel overlay: centered above the hand ──
        if (derived.isMyReaction) {
            ActionPanel(
                state = state,
                onChi = onChi,
                onPong = onPong,
                onKong = onKong,
                onHu = onHu,
                onPass = onPass,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 148.dp * uiScale()),
            )
        }

        // Self-action buttons (自摸胡/暗杠/加杠/财飘) during own discard
        if (derived.isMyDiscard &&
            (derived.canSelfHu || derived.canCaiPiao || derived.anKongOptions.isNotEmpty() || derived.jiaGangOptions.isNotEmpty())
        ) {
            SelfActionButtons(
                state = state,
                derived = derived,
                onSelfHu = onSelfHu,
                onCaiPiao = onCaiPiao,
                onAnKong = onAnKong,
                onJiaGang = onJiaGang,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 148.dp * uiScale()),
            )
        }
    }
}

// ── Center info: fortune tile, wall count, reaction countdown ──

@Composable
private fun CenterInfo(state: GameState, derived: DerivedUi, countdownSeconds: Long) {
    val scale = uiScale()
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            "财神",
            color = WtColors.GoldLight,
            fontSize = (12 * scale).sp,
            fontFamily = DisplaySerif,
        )
        Spacer(Modifier.height(2.dp * scale))
        TileView(
            tileType = state.fortuneTile,
            faceDown = state.fortuneTile == null,
            fortune = true,
            size = TileSize(36.dp * scale, 46.dp * scale, 11.sp * scale, 7.sp * scale, 4.dp * scale),
            modifier = Modifier.border(1.dp, WtColors.Gold.copy(alpha = 0.7f), RoundedCornerShape(4.dp * scale)),
        )
        Spacer(Modifier.height(3.dp * scale))
        Text(
            "剩余 ${state.wall.size}",
            color = WtColors.TextMain,
            fontSize = (12 * scale).sp,
        )

        if (derived.isMyReaction && countdownSeconds > 0) {
            Spacer(Modifier.height(2.dp * scale))
            val color = when {
                countdownSeconds <= 5 -> WtColors.RedChina
                countdownSeconds <= 10 -> WtColors.Gold
                else -> WtColors.TextDim
            }
            Text(
                "${countdownSeconds}s",
                color = color,
                fontSize = (14 * scale).sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

// ── Discard pools ──
// Bottom/top: up to TWO rows of 10 — when the first row fills, the next
// 10 tiles form a second row toward the table center (north: below the
// first row; south: above it). The front row draws ON TOP and keeps ~45%
// visible, so old tiles are never dropped.
// Sides: multi-column handled inside SidePlayerArea.

/** River tiles: 34×46 — sized so TWO FLUSH rows/columns fit everywhere. */
@Composable
private fun riverTile(): TileSize {
    val s = uiScale()
    return TileSize(34.dp * s, 46.dp * s, 10.sp * s, 7.sp * s, 4.dp * s)
}

@Composable
private fun DiscardPoolRow(
    discards: List<Tile>,
    secondRowBelow: Boolean = true,
) {
    val scale = uiScale()
    val tile = riverTile()
    val all = discards.takeLast(20)
    val back = all.take(10)
    val front = all.drop(10)

    // Two FLUSH rows (1dp gap, no overlap): the back row holds the oldest
    // 10; the front row (newer) grows toward the table center — below for
    // the north player, above for the south (human) player.
    Column(
        verticalArrangement = Arrangement.spacedBy(1.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val backRow: @Composable () -> Unit = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy((-(7 * scale)).dp),
            ) {
                back.forEach { tile_ ->
                    TileView(tileType = tile_.type, size = tile)
                }
            }
        }
        val frontRow: @Composable () -> Unit = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy((-(7 * scale)).dp),
            ) {
                front.forEach { tile_ ->
                    TileView(tileType = tile_.type, size = tile)
                }
            }
        }
        if (secondRowBelow) {
            backRow()
            if (front.isNotEmpty()) frontRow()
        } else {
            if (front.isNotEmpty()) frontRow()
            backRow()
        }
    }
}

// ── Meld display (bottom / top, horizontal rows of portrait tiles) ──

@Composable
private fun MeldRow(melds: List<Meld>, tile: TileSize = TileSizes.small()) {
    val scale = uiScale()
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp * scale),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        melds.forEach { meld ->
            Row(horizontalArrangement = Arrangement.spacedBy((-(8 * scale)).dp)) {
                meld.tiles.forEachIndexed { i, tile_ ->
                    val faceDown = meld.kind == MeldKind.ANKONG && i == 1
                    TileView(tileType = if (faceDown) null else tile_.type, faceDown = faceDown, size = tile)
                }
            }
        }
    }
}

// ── Top AI area: label + compact hand row, then discard row ──

@Composable
private fun TopPlayerArea(player: PlayerState) {
    val scale = uiScale()
    val t = miniTile()
    Column(
        Modifier.fillMaxSize().padding(horizontal = 8.dp * scale, vertical = 2.dp * scale),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top, // hug the top edge
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${player.name}·${player.score}${if (player.isDealer) " (庄)" else ""}",
                color = WtColors.TextMain,
                fontSize = (11 * scale).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(6.dp * scale))
            // Face-down compact hand (portrait mini tiles)
            Row(horizontalArrangement = Arrangement.spacedBy((-(9 * scale)).dp)) {
                player.hand.take(13).forEach { _ ->
                    TileView(tileType = null, faceDown = true, size = t)
                }
            }
            if (player.melds.isNotEmpty()) {
                Spacer(Modifier.width(6.dp * scale))
                MeldRow(player.melds.take(2), tile = topMeldTile())
            }
        }
        Spacer(Modifier.height(3.dp * scale))
        DiscardPoolRow(player.discards, secondRowBelow = true) // second row grows toward center
    }
}

/** Top-player meld tiles (portrait, bigger than mini for readability). */
@Composable
private fun topMeldTile(): TileSize {
    val s = uiScale()
    return TileSize(30.dp * s, 42.dp * s, 10.sp * s, 7.sp * s, 4.dp * s)
}

// ── Side AI areas (left / right) ──
// Hand + melds are rotated ±90° (tiles lie sideways, stacked vertically,
// like the web layout). The discard pool sits on the table-center side:
// left player's pool on the right of the strip, right player's on the left.

@Composable
private fun SidePlayerArea(player: PlayerState, isLeft: Boolean) {
    val scale = uiScale()
    val t = miniTile()
    // Meld tiles: bigger than the mini hand backs for readability
    val mt = TileSize(30.dp * scale, 42.dp * scale, 10.sp * scale, 7.sp * scale, 4.dp * scale)
    val dt = riverTile() // same 34×46 as the north/south rivers
    val rotation = if (isLeft) 90f else -90f

    Column(
        Modifier.fillMaxSize().padding(3.dp * scale),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "${player.name}${if (player.isDealer) "(庄)" else ""} · ${player.score}",
            color = WtColors.TextMain,
            fontSize = (10 * scale).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(3.dp * scale))

        Row(
            Modifier.fillMaxWidth().weight(1f),
            verticalAlignment = Alignment.Top,
        ) {
            // Three sections: hand stack (outer edge) | melds | discards (center)
            val handSec: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
                Column(
                    Modifier.weight(0.7f).fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f)) {
                        val available = maxHeight.value
                        val n = player.hand.size.coerceAtMost(13)
                        val extent = t.w.value // rotated tile occupies t.w vertically
                        val step = if (n > 1) {
                            minOf(extent - 9 * scale, (available - extent) / (n - 1)).coerceAtLeast(2f)
                        } else extent
                        Box(Modifier.fillMaxSize()) {
                            repeat(n) { i ->
                                TileView(
                                    tileType = null,
                                    faceDown = true,
                                    size = t,
                                    rotation = rotation,
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .offset(y = (i * step).dp),
                                )
                            }
                        }
                    }
                    // Melds (rotated, 30×42) BELOW the hand stack — the hand
                    // box above flexes, melds take ~46dp each (55% visible)
                    player.melds.take(2).forEach { meld ->
                        Spacer(Modifier.height(3.dp * scale))
                        Column(
                            verticalArrangement = Arrangement.spacedBy((-(mt.w.value * 0.45f)).dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            meld.tiles.forEachIndexed { i, tile_ ->
                                val faceDown = meld.kind == MeldKind.ANKONG && i == 1
                                TileView(
                                    tileType = if (faceDown) null else tile_.type,
                                    faceDown = faceDown,
                                    size = mt,
                                    rotation = rotation,
                                )
                            }
                        }
                    }
                }
            }

            val discardSec: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
                Column(
                    Modifier.weight(1.1f).fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Discards: rotated tiles overlapped to fill the column height
                    // (each tile keeps ≥55% visible, ≤45% overlapped). When one
                    // column can't hold them all, later columns are stacked IN
                    // FRONT toward the table center, offset ~55% of the tile width
                    // so both rows stay visible.
                    androidx.compose.foundation.layout.BoxWithConstraints(
                        Modifier.fillMaxSize()
                    ) {
                        val available = maxHeight.value
                        val extent = dt.w.value // rotated tile vertical extent
                        // Capacity derived from the column height so tiles can
                        // NEVER overflow / get covered: each tile keeps ≥55%
                        // visible; at most 8 per column; extra wraps to the
                        // front column toward the table center.
                        val minStep = extent * 0.55f
                        val perColumn = (((available - extent) / minStep).toInt() + 1)
                            .coerceIn(1, 8)
                        val all = player.discards.takeLast(16)
                        val columns = all.chunked(perColumn)
                        val step = if (perColumn > 1) {
                            ((available - extent) / (perColumn - 1)).coerceIn(minStep, extent - 1f)
                        } else extent

                        Box(Modifier.fillMaxSize()) {
                            // Flush columns (1dp gap, NO overlap): oldest at the
                            // seat-facing edge, newer columns extend toward the
                            // table center — same growth direction as north/south
                            columns.forEachIndexed { idx, col ->
                                val offsetX = idx * (dt.h.value + 1f)
                                Column(
                                    Modifier
                                        .align(if (isLeft) Alignment.CenterStart else Alignment.CenterEnd)
                                        .offset(x = (if (isLeft) offsetX else -offsetX).dp),
                                    verticalArrangement = Arrangement.spacedBy((-(extent - step)).dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    col.forEach { tile_ ->
                                        TileView(tileType = tile_.type, size = dt, rotation = rotation)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (isLeft) {
                handSec()
                discardSec()
            } else {
                discardSec()
                handSec()
            }
        }
    }
}

// ── Bottom human area ──

@Composable
private fun BottomPlayerArea(
    human: PlayerState,
    state: GameState,
    derived: DerivedUi,
    selectedTileId: String?,
    isAutoPlay: Boolean,
    onTileClick: (String) -> Unit,
    onToggleAutoPlay: () -> Unit,
) {
    val scale = uiScale()
    val t = TileSizes.normal()

    Column(
        Modifier.fillMaxSize().padding(horizontal = 8.dp * scale, vertical = 2.dp * scale),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Discard pool (above hand) — flexes to fill the space so the hand
        // stays anchored at the bottom edge; second row grows upward (toward center)
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.BottomCenter) {
            DiscardPoolRow(human.discards, secondRowBelow = false)
        }

        // Hand row area: hand (centered) + melds to its left, drawn tile to its
        // right, auto-play toggle pinned at the end
        Box(Modifier.fillMaxWidth()) {
            Row(
                Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.Bottom,
            ) {
                if (human.melds.isNotEmpty()) {
                    MeldRow(human.melds)
                    Spacer(Modifier.width(10.dp * scale))
                }

                // Hand: absolutely positioned with overlap so 14 tiles fit any width.
                // The drawn tile is excluded here and rendered separately —
                // exclusion is keyed strictly on the tile id so it can never render twice.
                val drawn = state.lastDrawnTile
                val handTiles = if (derived.isMyDiscard && drawn != null) {
                    human.hand.filter { it.id != drawn.id }
                } else {
                    human.hand
                }
                val n = handTiles.size
                val maxHandWidth = 500.dp * scale
                val defaultStep = (t.w - 10.dp * scale).value
                val step = if (n > 1) {
                    minOf(defaultStep, (maxHandWidth.value - t.w.value) / (n - 1)).coerceAtLeast(1f)
                } else t.w.value
                Box(
                    Modifier
                        .height(t.h + 4.dp * scale) // 4dp headroom for the selection lift
                        .width((step * (n - 1).coerceAtLeast(0) + t.w.value).dp)
                ) {
                    handTiles.forEachIndexed { i, tile ->
                        TileView(
                            tileType = tile.type,
                            size = t,
                            selected = selectedTileId == tile.id,
                            fortune = isFortuneTile(tile.type),
                            onClick = if (derived.isMyDiscard) ({ onTileClick(tile.id) }) else null,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .offset(x = (i * step).dp),
                        )
                    }
                }

                // Drawn tile displayed separately on the right (web: DRAWN_TILE_GAP),
                // top-aligned inside the same-height container as the hand row
                if (derived.isMyDiscard && drawn != null) {
                    Spacer(Modifier.width(12.dp * scale))
                    Box(Modifier.height(t.h + 4.dp * scale)) {
                        TileView(
                            tileType = drawn.type,
                            size = t,
                            selected = selectedTileId == drawn.id,
                            fortune = isFortuneTile(drawn.type),
                            onClick = { onTileClick(drawn.id) },
                            modifier = Modifier.align(Alignment.TopStart),
                        )
                    }
                }
            }

            AutoPlayToggle(
                isAutoPlay = isAutoPlay,
                onToggle = onToggleAutoPlay,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

@Composable
private fun AutoPlayToggle(isAutoPlay: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val scale = uiScale()
    Box(
        modifier
            .background(
                if (isAutoPlay) WtColors.Gold else WtColors.DarkCard,
                RoundedCornerShape(6.dp * scale),
            )
            .border(1.dp, WtColors.Gold.copy(alpha = 0.6f), RoundedCornerShape(6.dp * scale))
            .clickable { onToggle() }
            .padding(horizontal = 10.dp * scale, vertical = 5.dp * scale)
    ) {
        Text(
            if (isAutoPlay) "托管中" else "托管",
            color = if (isAutoPlay) WtColors.NavyBg else WtColors.TextMain,
            fontSize = (12 * scale).sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

// ── Action panel: reaction buttons (胡/杠/碰/吃/过) ──

@Composable
private fun ActionPanel(
    state: GameState,
    onChi: (Int) -> Unit,
    onPong: () -> Unit,
    onKong: () -> Unit,
    onHu: () -> Unit,
    onPass: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scale = uiScale()
    val t = TileSizes.small()

    val humanReactions = state.pendingReactions.filter { it.playerIndex == 0 }
    val kongRx = humanReactions.find { it.kind == ReactionKind.KONG && it.kongType == KongType.MINGKONG }
    val pongRx = humanReactions.find { it.kind == ReactionKind.PONG }
    val chiRx = humanReactions.find { it.kind == ReactionKind.CHI }

    // Selected chi combination for preview + confirm (resets when reactions change)
    var selectedChi by remember(chiRx) { mutableStateOf(0) }

    Box(
        modifier
            .background(WtColors.DarkCard, RoundedCornerShape(10.dp * scale))
            .border(1.dp, WtColors.Gold.copy(alpha = 0.5f), RoundedCornerShape(10.dp * scale))
            .padding(8.dp * scale)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // Preview row: discarded tile + the SELECTED chi combination
            state.lastDiscard?.let { ld ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp * scale),
                ) {
                    TileView(tileType = ld.tile.type, size = t)
                    if (chiRx != null && chiRx.chiOptions.isNotEmpty()) {
                        Text("+", color = WtColors.TextDim, fontSize = (12 * scale).sp)
                        val shown = chiRx.chiOptions.getOrElse(selectedChi) { chiRx.chiOptions.first() }
                        shown.tiles.forEach { tile ->
                            TileView(tileType = tile.type, size = t)
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp * scale))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp * scale)) {
                if (humanReactions.any { it.kind == ReactionKind.HU }) ActionButton("胡", WtColors.RedChina, onHu)
                if (kongRx != null) ActionButton("杠", WtColors.AmberBtn, onKong)
                if (pongRx != null) ActionButton("碰", WtColors.BlueBtn, onPong)
                if (chiRx != null) {
                    if (chiRx.chiOptions.size > 1) {
                        // Multiple chi options: pills switch the preview, 确认 executes
                        chiRx.chiOptions.forEachIndexed { i, _ ->
                            ChiSelectorPill("吃${i + 1}", selectedChi == i) { selectedChi = i }
                        }
                        ActionButton("确认", WtColors.GreenBtn) { onChi(selectedChi) }
                    } else {
                        ActionButton("吃", WtColors.GreenBtn) { onChi(0) }
                    }
                }
                ActionButton("过", WtColors.GrayBtn, onPass)
            }
        }
    }
}

/** Small pill to pick which chi combination is previewed. */
@Composable
private fun ChiSelectorPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val scale = uiScale()
    Box(
        Modifier
            .background(
                if (selected) WtColors.GreenBtn else WtColors.GrayBtn,
                RoundedCornerShape(8.dp * scale),
            )
            .border(
                1.dp,
                if (selected) WtColors.GoldLight else WtColors.Gold.copy(alpha = 0.3f),
                RoundedCornerShape(8.dp * scale),
            )
            .clickable { onClick() }
            .padding(horizontal = 12.dp * scale, vertical = 8.dp * scale)
    ) {
        Text(
            label,
            color = if (selected) Color.White else WtColors.TextMain,
            fontSize = (14 * scale).sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        )
    }
}

@Composable
private fun ActionButton(label: String, color: Color, onClick: () -> Unit) {
    val scale = uiScale()
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
        modifier = Modifier.height((38 * scale).dp).widthIn(min = (64 * scale).dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp * scale, vertical = 4.dp * scale),
    ) {
        Text(label, fontSize = (16 * scale).sp, fontWeight = FontWeight.Bold)
    }
}

// ── Self action buttons during own discard (自摸胡/暗杠/加杠/财飘) ──

@Composable
private fun SelfActionButtons(
    state: GameState,
    derived: DerivedUi,
    onSelfHu: () -> Unit,
    onCaiPiao: () -> Unit,
    onAnKong: (String) -> Unit,
    onJiaGang: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scale = uiScale()

    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp * scale),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (derived.canSelfHu) ActionButton("自摸胡", WtColors.RedChina, onSelfHu)
        if (derived.canCaiPiao) ActionButton("财飘", WtColors.Gold, onCaiPiao)
        derived.anKongOptions.firstOrNull()?.let { tile ->
            ActionButton("暗杠", WtColors.AmberBtn) { onAnKong(tile.id) }
        }
        derived.jiaGangOptions.firstOrNull()?.let { opt ->
            ActionButton("加杠", WtColors.AmberBtn) { onJiaGang(opt.tile.id) }
        }
    }
}
