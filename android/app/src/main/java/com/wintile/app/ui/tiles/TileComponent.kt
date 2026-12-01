package com.wintile.app.ui.tiles

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wintile.app.ui.theme.LocalUiScale
import com.wintile.app.ui.theme.WtColors
import com.wintile.core.TileType
import com.wintile.core.tileDisplayName

// ============================================================
// TileComponent — a single mahjong tile
// Port of TileComponent.tsx: SIZES small/normal/large, ivory gradient
// face, gold ring when selected, face-down navy back, ±90° rotation
// for side players.
// ============================================================

data class TileSize(
    val w: Dp,
    val h: Dp,
    val fontSize: TextUnit,
    val smallFontSize: TextUnit,
    val corner: Dp,
)

object TileSizes {
    @Composable
    fun small(scale: Float = LocalUiScale.current) =
        TileSize(42.dp * scale, 60.dp * scale, 16.sp * scale, 9.sp * scale, 4.dp * scale)

    @Composable
    fun normal(scale: Float = LocalUiScale.current) =
        TileSize(60.dp * scale, 80.dp * scale, 22.sp * scale, 12.sp * scale, 5.dp * scale)

    @Composable
    fun large(scale: Float = LocalUiScale.current) =
        TileSize(50.dp * scale, 70.dp * scale, 19.sp * scale, 11.sp * scale, 5.dp * scale)
}

@Composable
fun TileView(
    tileType: TileType?,
    size: TileSize,
    modifier: Modifier = Modifier,
    faceDown: Boolean = false,
    selected: Boolean = false,
    fortune: Boolean = false,
    rotation: Float = 0f,
    onClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(size.corner)
    val borderWidth = if (selected) 2.dp else 1.dp
    val borderColor = when {
        selected -> WtColors.Gold
        faceDown -> Color(0xFF3A4A63)
        else -> WtColors.IvoryDark
    }

    val faceBrush: Brush = when {
        faceDown -> Brush.verticalGradient(listOf(Color(0xFF2A3550), Color(0xFF1B2338)))
        fortune -> Brush.verticalGradient(listOf(Color(0xFFF9F2D8), Color(0xFFEBDFB8))) // gold-tinted 财神
        else -> Brush.verticalGradient(listOf(Color(0xFFFBF7EF), WtColors.Ivory))
    }

    // Selection lift — graphicsLayer first so it wraps all visuals
    val lift = modifier.graphicsLayer {
        translationY = if (selected) -3.dp.toPx() else 0f
    }

    if (rotation != 0f) {
        // Side players: the tile LIES sideways. The outer box is laid out at the
        // swapped (landscape) size — so the tile body is horizontal — and only the
        // portrait face content inside is rotated ±90° to fill it. This way the
        // tile's bottom edge faces the player's seat.
        Box(
            modifier = lift
                .size(size.h, size.w)
                .background(faceBrush, shape)
                .border(borderWidth, borderColor, shape)
                .clickable(enabled = onClick != null) { onClick?.invoke() },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .graphicsLayer { rotationZ = rotation }
                    .size(size.w, size.h),
                contentAlignment = Alignment.Center,
            ) {
                // Inner engraved border
                Box(
                    Modifier
                        .matchParentSize()
                        .padding(2.dp)
                        .border(
                            0.5.dp,
                            if (faceDown) Color(0xFF3E4E68) else WtColors.IvoryDark.copy(alpha = 0.8f),
                            shape,
                        ),
                )
                TileFaceContent(tileType, size, faceDown)
            }
        }
    } else {
        Box(
            modifier = lift
                .size(size.w, size.h)
                .background(faceBrush, shape)
                .border(borderWidth, borderColor, shape)
                .clickable(enabled = onClick != null) { onClick?.invoke() },
            contentAlignment = Alignment.Center,
        ) {
            // Inner engraved border
            Box(
                Modifier
                    .matchParentSize()
                    .padding(2.dp)
                    .border(
                        0.5.dp,
                        if (faceDown) Color(0xFF3E4E68) else WtColors.IvoryDark.copy(alpha = 0.8f),
                        shape,
                    ),
            )
            TileFaceContent(tileType, size, faceDown)
        }
    }
}

@Composable
private fun TileFaceContent(tileType: TileType?, size: TileSize, faceDown: Boolean) {
    when {
        faceDown -> {
            Text(
                text = "麻",
                color = Color(0xFF5A6A85),
                fontSize = size.smallFontSize,
                fontWeight = FontWeight.Bold,
            )
        }
        tileType != null -> {
            val painter = tilePainter(tileType)
            if (painter != null) {
                Image(
                    painter = painter,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = size.w * 0.05f, vertical = size.h * 0.02f),
                    contentScale = ContentScale.Fit,
                )
            } else {
                Text(
                    text = tileDisplayName(tileType),
                    color = Color(0xFF2B2B2B),
                    fontSize = size.fontSize,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
