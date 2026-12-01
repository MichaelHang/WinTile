package com.wintile.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wintile.app.data.AppSettings
import com.wintile.app.ui.theme.WtColors
import com.wintile.app.ui.theme.displayTitleStyle
import com.wintile.app.ui.theme.navyScreenBrush
import com.wintile.app.ui.theme.uiScale

// ============================================================
// SettingsScreen — standalone full-screen settings.
// Reachable from the start screen AND from an in-progress game;
// 返回 goes back to wherever it was opened from.
// ============================================================

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onUpdate: (AppSettings) -> Unit,
    onBack: () -> Unit,
) {
    val scale = uiScale()

    Box(Modifier.fillMaxSize().background(navyScreenBrush)) {
        Column(Modifier.fillMaxSize()) {
            // Header with back button
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(44.dp * scale)
                    .background(WtColors.NavyBg)
                    .padding(horizontal = 12.dp * scale),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .background(WtColors.DarkCard, androidx.compose.foundation.shape.RoundedCornerShape(8.dp * scale))
                        .clickable { onBack() }
                        .padding(horizontal = 16.dp * scale, vertical = 8.dp * scale)
                ) {
                    Text("← 返回", color = WtColors.GoldLight, fontSize = (15 * scale).sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.weight(1f))
                Text(
                    "游戏设置",
                    style = displayTitleStyle.copy(fontSize = (18 * scale).sp),
                )
                Spacer(Modifier.weight(1f))
                Spacer(Modifier.width(72.dp * scale)) // balance the back button so title stays centered
            }

            // Content: two columns — game options left, nicknames right
            Row(
                Modifier.fillMaxSize().padding(horizontal = 24.dp * scale),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SettingsEditor(
                    settings = settings,
                    onUpdate = onUpdate,
                    compact = false,
                    showNames = false,
                    modifier = Modifier
                        .width(360.dp * scale)
                        .verticalScroll(rememberScrollState()),
                )
                Spacer(Modifier.width(20.dp * scale))
                NamesEditor(
                    settings = settings,
                    onUpdate = onUpdate,
                    modifier = Modifier.width(280.dp * scale),
                )
            }
        }
    }
}
