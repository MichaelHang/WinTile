package com.wintile.app.ui.theme

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ============================================================
// Theme — port of tailwind.config.js palette + index.css base
// Dark Chinese-casino mahjong theme: deep navy, green felt,
// gold accent everywhere, ivory tiles.
// ============================================================

object WtColors {
    val Felt = Color(0xFF1A6B3C)
    val FeltDark = Color(0xFF145530)
    val Ivory = Color(0xFFF5F0E8)
    val IvoryDark = Color(0xFFE8E0D0)
    val Gold = Color(0xFFC9A94E)
    val GoldLight = Color(0xFFE8D48B)
    val RedChina = Color(0xFFC41E3A)
    val Wood = Color(0xFF8B6914)
    val WoodDark = Color(0xFF5C4510)
    val DarkCard = Color(0xCC0A1628) // rgba(10,22,40,0.8)
    val NavyBg = Color(0xFF0A1628)
    val ScreenBg = Color(0xFF0D1B2A)
    val DeepNavy = Color(0xFF0A101F)
    val TextMain = Color(0xFFE0D5C1)
    val TextDim = Color(0xFF8B95A5)
    val BlueBtn = Color(0xFF2563EB)
    val GreenBtn = Color(0xFF16A34A)
    val AmberBtn = Color(0xFFB45309)
    val GrayBtn = Color(0xFF4B5563)
}

/** Gold gradient used on buttons/accents: linear-gradient(135deg,#c9a94e,#e8d48b) */
val goldButtonBrush = Brush.linearGradient(listOf(WtColors.Gold, WtColors.GoldLight))

/** Screen background: radial navy #1a2744 → #0f1a2e → #0a101f */
val navyScreenBrush = Brush.radialGradient(
    colors = listOf(Color(0xFF1A2744), Color(0xFF0F1A2E), WtColors.DeepNavy)
)

/** Table felt: radial #1e7e3e → #165a2e → #0f3d1e */
val feltBrush = Brush.radialGradient(
    colors = listOf(Color(0xFF1E7E3E), Color(0xFF165A2E), Color(0xFF0F3D1E))
)

val DisplaySerif = FontFamily.Serif

val displayTitleStyle = TextStyle(
    fontFamily = DisplaySerif,
    fontWeight = FontWeight.Bold,
    color = WtColors.Gold,
)

/**
 * UiScale — responsive density system. The web game was designed for a
 * desktop viewport (~900×420dp usable in landscape); every hard-coded
 * dimension is multiplied by this factor so the layout adapts to small
 * landscape phones (~640×360dp) without clipping.
 */
val LocalUiScale = staticCompositionLocalOf { 1f }

@Composable
fun uiScale(): Float = LocalUiScale.current

/** Scale a dp value by the UI scale factor. */
@Composable
fun sdp(dp: Dp): Dp = dp * uiScale()

/** Scale an sp value by the UI scale factor. */
@Composable
fun ssp(sp: TextUnit): TextUnit = sp * uiScale()

/**
 * Root wrapper: computes the scale from the real window size
 * (design canvas 900×420dp, clamped 0.62–1.15).
 */
@Composable
fun WinTileTheme(content: @Composable () -> Unit) {
    BoxWithConstraints {
        val w = maxWidth.value
        val h = maxHeight.value
        val scale = minOf(w / 900f, h / 420f).coerceIn(0.62f, 1.15f)
        CompositionLocalProvider(LocalUiScale provides scale) {
            content()
        }
    }
}
