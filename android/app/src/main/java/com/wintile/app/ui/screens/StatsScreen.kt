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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wintile.app.data.GameRecord
import com.wintile.app.data.OverallStats
import com.wintile.app.data.LeaderboardEntry
import com.wintile.app.ui.theme.WtColors
import com.wintile.app.ui.theme.navyScreenBrush
import com.wintile.app.ui.theme.uiScale
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ============================================================
// StatsScreen — 总览 / 战绩 / 排行榜  three tabs
// Port of StatsScreen.tsx; lists scroll to fit landscape height.
// ============================================================

@Composable
fun StatsScreen(
    loadOverall: suspend () -> OverallStats,
    loadLeaderboard: suspend () -> List<LeaderboardEntry>,
    onBack: () -> Unit,
    onClearStats: () -> Unit,
) {
    val scale = uiScale()
    var tab by remember { mutableIntStateOf(0) }
    var overall by remember { mutableStateOf<OverallStats?>(null) }
    var leaderboard by remember { mutableStateOf<List<LeaderboardEntry>>(emptyList()) }
    var showClearConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(tab) {
        overall = loadOverall()
        leaderboard = loadLeaderboard()
    }

    Column(Modifier.fillMaxSize().background(navyScreenBrush)) {
        // Header
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp * scale, vertical = 8.dp * scale),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .background(WtColors.DarkCard, RoundedCornerShape(8.dp * scale))
                    .clickable { onBack() }
                    .padding(horizontal = 16.dp * scale, vertical = 8.dp * scale)
            ) {
                Text("← 返回", color = WtColors.GoldLight, fontSize = (15 * scale).sp, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.weight(1f))
            Text(
                "战绩统计",
                color = WtColors.Gold,
                fontSize = (16 * scale).sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .background(WtColors.DarkCard, RoundedCornerShape(8.dp * scale))
                    .clickable { showClearConfirm = true }
                    .padding(horizontal = 16.dp * scale, vertical = 8.dp * scale)
            ) {
                Text("清空", color = WtColors.RedChina, fontSize = (15 * scale).sp, fontWeight = FontWeight.Medium)
            }
        }

        // Tabs
        Row(Modifier.fillMaxWidth()) {
            listOf("总览", "战绩", "排行榜").forEachIndexed { i, label ->
                Box(
                    Modifier
                        .weight(1f)
                        .clickable { tab = i }
                        .padding(vertical = 8.dp * scale),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            label,
                            color = if (tab == i) WtColors.Gold else WtColors.TextDim,
                            fontSize = (14 * scale).sp,
                            fontWeight = if (tab == i) FontWeight.Bold else FontWeight.Normal,
                        )
                        if (tab == i) {
                            Box(
                                Modifier
                                    .padding(top = 3.dp * scale)
                                    .width(40.dp * scale)
                                    .height(2.dp * scale)
                                    .background(WtColors.Gold)
                            )
                        }
                    }
                }
            }
        }

        // Content
        LazyColumn(
            Modifier.fillMaxSize().padding(horizontal = 16.dp * scale),
            verticalArrangement = Arrangement.spacedBy(10.dp * scale),
        ) {
            item {
                Spacer(Modifier.height(4.dp * scale))
            }
            when (tab) {
                0 -> overviewItems(overall)
                1 -> recordItems(overall?.recentGames ?: emptyList())
                2 -> leaderboardItems(leaderboard)
            }
            item {
                Spacer(Modifier.height(16.dp * scale))
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("清空统计") },
            text = { Text("确定要清空所有战绩和排行榜数据吗？") },
            confirmButton = {
                TextButton(onClick = {
                    showClearConfirm = false
                    onClearStats()
                    tab = 0
                }) { Text("确定", color = WtColors.RedChina) }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("取消") }
            },
            containerColor = WtColors.DarkCard,
        )
    }
}

private val dateFormat = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())

private fun androidx.compose.foundation.lazy.LazyListScope.overviewItems(overall: OverallStats?) {
    val scale = 1f // handled inside composables
    if (overall == null) return

    item {
        StatCard {
            Row {
                Text("总场次", color = WtColors.TextDim, fontSize = (13 * scale).sp)
                Spacer(Modifier.weight(1f))
                Text("${overall.totalGames}", color = WtColors.Gold, fontSize = (18 * scale).sp, fontWeight = FontWeight.Bold)
            }
        }
    }

    val entries = overall.playerStats.entries.sortedByDescending { it.value.wins }
    items(entries.size) { i ->
        val (name, stats) = entries[i]
        StatCard {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row {
                    Text(name, color = WtColors.TextMain, fontSize = (14 * scale).sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${stats.wins}胜 / ${stats.totalGames}场",
                        color = WtColors.Gold, fontSize = (13 * scale).sp,
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    StatMini("胜率", "${if (stats.totalGames > 0) stats.wins * 100 / stats.totalGames else 0}%")
                    StatMini("自摸", "${stats.selfDrawWins}")
                    StatMini("最高番", "${stats.maxFan}")
                    StatMini("平均番", "${if (stats.wins > 0) Math.round(stats.totalFan.toDouble() / stats.wins * 10) / 10.0 else 0.0}")
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.recordItems(records: List<GameRecord>) {
    val scale = 1f
    if (records.isEmpty()) {
        item { Text("暂无战绩", color = WtColors.TextDim, fontSize = (13 * scale).sp) }
        return
    }
    items(records.size) { i ->
        val r = records[i]
        StatCard {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row {
                    Text(
                        "${r.winnerName} ${r.fanType} ×${r.fanCount}",
                        color = WtColors.GoldLight, fontSize = (13 * scale).sp, fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        dateFormat.format(Date(r.timestamp)),
                        color = WtColors.TextDim, fontSize = (11 * scale).sp,
                    )
                }
                Text(
                    r.scores.mapIndexed { idx, s -> "${r.playerNames[idx]} $s" }.joinToString("  "),
                    color = WtColors.TextDim, fontSize = (11 * scale).sp,
                )
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.leaderboardItems(entries: List<LeaderboardEntry>) {
    val scale = 1f
    if (entries.isEmpty()) {
        item { Text("暂无排行数据", color = WtColors.TextDim, fontSize = (13 * scale).sp) }
        return
    }
    items(entries.size) { i ->
        val e = entries[i]
        StatCard {
            Row {
                Text("${i + 1}.", color = WtColors.Gold, fontSize = (14 * scale).sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(8.dp * scale))
                Text(e.playerName, color = WtColors.TextMain, fontSize = (14 * scale).sp)
                Spacer(Modifier.weight(1f))
                Text("${e.highScore}", color = WtColors.Gold, fontSize = (14 * scale).sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun StatCard(content: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(WtColors.DarkCard, RoundedCornerShape(10.dp))
            .border(1.dp, WtColors.Gold.copy(alpha = 0.3f), RoundedCornerShape(10.dp))
            .padding(12.dp)
    ) {
        content()
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.StatMini(label: String, value: String) {
    val scale = 1f
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = WtColors.TextMain, fontSize = (13 * scale).sp, fontWeight = FontWeight.Bold)
        Text(label, color = WtColors.TextDim, fontSize = (10 * scale).sp)
    }
}
