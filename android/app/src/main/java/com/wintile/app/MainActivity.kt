package com.wintile.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.lifecycleScope
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.wintile.app.game.GameViewModel
import com.wintile.app.ui.screens.DrawScreen
import com.wintile.app.ui.screens.GameScreen
import com.wintile.app.ui.screens.SettingsScreen
import com.wintile.app.ui.screens.StartScreen
import com.wintile.app.ui.screens.StatsScreen
import com.wintile.app.ui.screens.WinScreen
import com.wintile.app.ui.theme.WtColors
import com.wintile.app.ui.theme.WinTileTheme
import com.wintile.core.GamePhase

class MainActivity : ComponentActivity() {

    private val viewModel: GameViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Immersive fullscreen: hide system bars, swipe to reveal
        val windowInsetsController = WindowCompat.getInsetsController(window, window.decorView)
        windowInsetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        windowInsetsController.hide(WindowInsetsCompat.Type.systemBars())
        // Landscape cutout support
        window.attributes.layoutInDisplayCutoutMode =
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        // Keep screen awake during play (turn-based game, no idle timeout)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            WinTileTheme {
                AppRoot(viewModel, onExit = { finish() })
            }
        }
    }

    override fun onPause() {
        super.onPause()
        // Flush the full-game snapshot when leaving the app (中断续打)
        viewModel.persistSnapshotNow()
        viewModel.audio.release()
    }

    override fun onResume() {
        super.onResume()
        // Re-enter immersive mode after returning
        val windowInsetsController = WindowCompat.getInsetsController(window, window.decorView)
        windowInsetsController.hide(WindowInsetsCompat.Type.systemBars())
    }
}

@Composable
private fun AppRoot(viewModel: GameViewModel, onExit: () -> Unit) {
    val gameState by viewModel.gameState.collectAsState()
    val derived by viewModel.derived.collectAsState()
    val selectedTileId by viewModel.selectedTileId.collectAsState()
    val isAutoPlay by viewModel.isAutoPlay.collectAsState()
    val hasSavedGame by viewModel.hasSavedGame.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val countdown by viewModel.reactionCountdown.collectAsState()

    var showStats by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showExitConfirm by remember { mutableStateOf(false) }

    // Back button: close overlays first, then confirm exit
    BackHandler(enabled = true) {
        when {
            showSettings -> showSettings = false
            showStats -> showStats = false
            else -> showExitConfirm = true
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF0A1628)), contentAlignment = Alignment.Center) {
        when {
            showSettings -> {
                SettingsScreen(
                    settings = settings,
                    onUpdate = { viewModel.updateSettings(it) },
                    onBack = { showSettings = false },
                )
            }

            showStats -> {
                StatsScreen(
                    loadOverall = { viewModel.loadOverallStats() },
                    loadLeaderboard = { viewModel.loadLeaderboard() },
                    onBack = { showStats = false },
                    onClearStats = { viewModel.clearAllStats() },
                )
            }

            gameState.phase == GamePhase.IDLE -> {
                StartScreen(
                    settings = settings,
                    hasSavedGame = hasSavedGame,
                    onStart = { viewModel.newGame(settings) },
                    onContinue = { viewModel.continueGame() },
                    onShowStats = { showStats = true },
                    onShowSettings = { showSettings = true },
                    playClick = { viewModel.playClickSound() },
                )
            }

            gameState.phase == GamePhase.DECLARING_WIN -> {
                WinScreen(
                    state = gameState,
                    onNextRound = { viewModel.nextRound() },
                    onNewGame = { viewModel.resetGame() },
                )
            }

            gameState.phase == GamePhase.ROUND_OVER -> {
                DrawScreen(
                    state = gameState,
                    onNextRound = { viewModel.nextRound() },
                    onNewGame = { viewModel.resetGame() },
                )
            }

            else -> {
                GameScreen(
                    state = gameState,
                    derived = derived,
                    selectedTileId = selectedTileId,
                    isAutoPlay = isAutoPlay,
                    reactionCountdownSeconds = countdown,
                    onTileClick = { viewModel.handleTileClick(it) },
                    onSelfHu = { viewModel.handleSelfHu() },
                    onCaiPiao = { viewModel.handleCaiPiao() },
                    onAnKong = { viewModel.handleAnKong(it) },
                    onJiaGang = { viewModel.handleJiaGang(it) },
                    onChi = { viewModel.claimChi(it) },
                    onPong = { viewModel.claimPong() },
                    onKong = { viewModel.claimKong() },
                    onHu = { viewModel.claimHu() },
                    onPass = { viewModel.passReaction() },
                    onToggleAutoPlay = { viewModel.toggleAutoPlay() },
                    onNewGame = { viewModel.resetGame() },
                    onShowSettings = { showSettings = true },
                )
            }
        }

        if (showExitConfirm) {
            AlertDialog(
                onDismissRequest = { showExitConfirm = false },
                title = { Text("退出游戏") },
                text = { Text("牌局进度已自动保存，确定要退出吗？") },
                confirmButton = {
                    TextButton(onClick = {
                        showExitConfirm = false
                        viewModel.persistSnapshotNow()
                        onExit()
                    }) { Text("确定", color = WtColors.Gold) }
                },
                dismissButton = {
                    TextButton(onClick = { showExitConfirm = false }) { Text("取消") }
                },
                containerColor = WtColors.DarkCard,
            )
        }
    }
}
