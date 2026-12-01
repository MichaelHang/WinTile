package com.wintile.app.game

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wintile.app.data.AppSettings
import com.wintile.app.data.RepositoriesModule
import com.wintile.app.data.SaveRepository
import com.wintile.app.data.SnapshotRepository
import com.wintile.app.data.SettingsRepository
import com.wintile.app.data.StatsRepository
import com.wintile.core.AIAction
import com.wintile.core.GamePhase
import com.wintile.core.GameEvent
import com.wintile.core.GameEventKind
import com.wintile.core.GameState
import com.wintile.core.JiaGangOption
import com.wintile.core.Tile
import com.wintile.core.AnimationSpeed
import com.wintile.core.WinContext
import com.wintile.core.checkWin
import com.wintile.core.canCaiPiao
import com.wintile.core.createInitialState
import com.wintile.core.createTile
import com.wintile.core.codeToTileType
import com.wintile.core.executeAnKong
import com.wintile.core.executeCaiPiao
import com.wintile.core.executeChi
import com.wintile.core.executeDiscard
import com.wintile.core.executeDraw
import com.wintile.core.executeHu
import com.wintile.core.executeJiaGang
import com.wintile.core.executeMingKong
import com.wintile.core.executePassAll
import com.wintile.core.executePong
import com.wintile.core.executePlayerPass
import com.wintile.core.advanceDealer
import com.wintile.core.getAnKongOptions
import com.wintile.core.getJiaGangOptions
import com.wintile.core.getNextPlayerIndex
import com.wintile.core.isFortuneTile
import com.wintile.core.startRound
import com.wintile.core.TOTAL_TILE_TYPES
import com.wintile.core.tileTypeToCode
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

// AI think time (ms) — randomized to mimic human deliberation, not robotic fixed delay
private const val AI_THINK_MIN = 800L
private const val AI_THINK_MAX = 1700L
private const val AUTO_ADVANCE_DELAY = 500L // beat before next turn when all passed
private const val HUMAN_REACTION_TIMEOUT = 30000L // Human must act within 30s, otherwise auto-pass

/** Human-like randomized think delay (port of useGameLoop.ts aiThinkDelay). */
fun aiThinkDelay(): Long = AI_THINK_MIN + Random.nextLong(AI_THINK_MAX - AI_THINK_MIN)

// Animation durations (ms) by speed — port of useAnimations.ts DURATION_MAP
private val ANIM_DURATION_MAP = mapOf(
    "draw" to listOf(500L, 400L, 280L),
    "discard" to listOf(400L, 300L, 220L),
    "reaction" to listOf(300L, 200L, 150L),
    "hu" to listOf(800L, 600L, 450L),
)

/** Animation event shown while a tile/indicator animates (port of GameScreen animatingTile). */
data class AnimEvent(
    val tileId: String?,
    val kind: GameEventKind,
    val playerIndex: Int,
    val durationMs: Long,
)

/** Derived UI state for the human player (port of usePlayerActions.ts). */
data class DerivedUi(
    val isMyDiscard: Boolean,
    val isMyReaction: Boolean,
    val isTenpai: Boolean,
    val canSelfHu: Boolean,
    val canCaiPiao: Boolean,
    val anKongOptions: List<Tile>,
    val jiaGangOptions: List<JiaGangOption>,
)

class GameViewModel(application: Application) : AndroidViewModel(application) {

    private val repos = RepositoriesModule.create(application)
    private val settingsRepo: SettingsRepository = repos.settings
    private val saveRepo: SaveRepository = repos.save
    private val statsRepo: StatsRepository = repos.stats
    private val snapshotRepo: SnapshotRepository = repos.snapshot
    val audio: AudioEngine = AudioEngine()

    // ── Core state (port of gameStore) ──────────────────────
    private val _gameState = MutableStateFlow(createInitialState(AppSettings.DEFAULT.toGameSettings()))
    val gameState: StateFlow<GameState> = _gameState.asStateFlow()

    private val _selectedTileId = MutableStateFlow<String?>(null)
    val selectedTileId: StateFlow<String?> = _selectedTileId.asStateFlow()

    private val _isAutoPlay = MutableStateFlow(false)
    val isAutoPlay: StateFlow<Boolean> = _isAutoPlay.asStateFlow()

    private val _hasSavedGame = MutableStateFlow(false)
    val hasSavedGame: StateFlow<Boolean> = _hasSavedGame.asStateFlow()

    private val _reactionCountdown = MutableStateFlow(0L)
    val reactionCountdown: StateFlow<Long> = _reactionCountdown.asStateFlow()

    private val _animEvent = MutableStateFlow<AnimEvent?>(null)
    val animEvent: StateFlow<AnimEvent?> = _animEvent.asStateFlow()

    // ── Settings ─────────────────────────────────────────────
    val settings: StateFlow<AppSettings> = settingsRepo.observe()
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings.DEFAULT)

    // ── Derived UI flags (background-computed) ───────────────
    val derived: StateFlow<DerivedUi> = gameState
        .map { gs -> computeDerived(gs) }
        .flowOn(Dispatchers.Default) // isTenpai runs ~33 checkWin calls — keep off main
        .stateIn(viewModelScope, SharingStarted.Eagerly, DerivedUi(false, false, false, false, false, emptyList(), emptyList()))

    init {
        viewModelScope.launch {
            _hasSavedGame.value = saveRepo.load().lastSaved > 0
        }
        // Sync audio mute with settings
        viewModelScope.launch {
            settings.collect { audio.setSoundEnabled(it.soundEnabled) }
        }
        // Drive the game state machine
        startGameLoop()
        // Sound effects watcher
        startSoundWatcher()
        // Animation watcher
        startAnimWatcher()
    }

    // ── Game loop (port of useGameLoop.ts) ───────────────────

    private fun startGameLoop() {
        viewModelScope.launch {
            gameState
                .map { gs -> LoopKey(gs.phase, gs.currentPlayerIndex, gs.pendingReactions.size, isAutoPlay.value) }
                .distinctUntilChanged()
                .collectLatest { runLoopStep() }
        }
    }

    private data class LoopKey(
        val phase: GamePhase,
        val currentPlayerIndex: Int,
        val pendingReactions: Int,
        val isAutoPlay: Boolean,
    )

    private suspend fun runLoopStep() {
        val gs = gameState.value

        when (gs.phase) {
            // ---- REPLACEMENT DRAW: kong already drew tile, transition to discard ----
            GamePhase.REPLACEMENT_DRAW -> {
                _gameState.value = gs.copy(phase = GamePhase.AWAITING_DISCARD, drewFromWall = true)
            }

            // ---- PLAYER TURN: draw ----
            GamePhase.PLAYER_TURN -> {
                val next = executeDraw(gs)
                _gameState.value = next
                if (next.phase == GamePhase.ROUND_OVER) return
                // AI discard scheduling happens when the phase changes to AWAITING_DISCARD
            }

            // ---- AWAITING DISCARD: schedule AI discard if it's AI's turn ----
            GamePhase.AWAITING_DISCARD -> {
                val cur = gameState.value
                val isHuman = cur.players[cur.currentPlayerIndex].isHuman

                if (isHuman && isAutoPlay.value && cur.drewFromWall) {
                    // Auto-play: check self-hu → otherwise auto-discard the drawn tile.
                    delay(aiThinkDelay())
                    doAutoPlayDiscard()
                } else if (!isHuman && cur.players[cur.currentPlayerIndex].hand.isNotEmpty()) {
                    delay(aiThinkDelay())
                    doAIDiscard()
                }
            }

            // ---- AWAITING REACTIONS ----
            GamePhase.AWAITING_REACTIONS -> {
                val cur = gameState.value
                val hasHumanReaction = cur.pendingReactions.any { it.playerIndex == 0 }
                val hasAIReaction = cur.pendingReactions.any { it.playerIndex != 0 }

                when {
                    hasHumanReaction && isAutoPlay.value -> {
                        delay(AUTO_ADVANCE_DELAY)
                        doAutoPlayReaction()
                    }
                    hasHumanReaction -> {
                        // Human must act within 30s, otherwise auto-pass (countdown shown in UI)
                        humanReactionCountdown()
                    }
                    hasAIReaction -> {
                        delay(aiThinkDelay())
                        processAIReactions()
                    }
                    else -> {
                        delay(AUTO_ADVANCE_DELAY)
                        advanceAfterReactions()
                    }
                }
            }

            else -> {}
        }
    }

    /** 30-second countdown with per-second UI ticks, then auto-pass. */
    private suspend fun humanReactionCountdown() {
        var remaining = HUMAN_REACTION_TIMEOUT / 1000
        while (remaining > 0) {
            _reactionCountdown.value = remaining
            delay(1000)
            val cur = gameState.value
            if (cur.phase != GamePhase.AWAITING_REACTIONS ||
                cur.pendingReactions.none { it.playerIndex == 0 }
            ) {
                _reactionCountdown.value = 0
                return
            }
            remaining--
        }
        _reactionCountdown.value = 0
        val cur = gameState.value
        if (cur.phase == GamePhase.AWAITING_REACTIONS && cur.pendingReactions.any { it.playerIndex == 0 }) {
            _gameState.value = executePlayerPass(cur, 0)
        }
    }

    // ── Auto-play: human's turn, auto-check self-hu or discard drawn tile ──
    private fun doAutoPlayDiscard() {
        val cur = gameState.value
        if (cur.phase != GamePhase.AWAITING_DISCARD || cur.currentPlayerIndex != 0) return
        if (!isAutoPlay.value) return

        val human = cur.players[0]

        // Check self-draw win
        if (cur.drewFromWall && cur.fortuneTile != null) {
            val lastTile = cur.lastDrawnTile ?: human.hand.lastOrNull()
            if (lastTile != null) {
                val result = checkWin(
                    human.hand, human.melds, lastTile, cur.fortuneTile,
                    WinContext(fromDraw = true, fromDiscard = false, drewFromKong = cur.drewFromKong),
                )
                if (result != null) {
                    commit(executeHu(cur, 0))
                    return
                }
            }
        }

        // Not a win → auto-discard the drawn tile
        val drawnTile = cur.lastDrawnTile ?: human.hand.lastOrNull()
        if (drawnTile != null) {
            discardTile(drawnTile.id)
        }
    }

    // ── Auto-play: human reaction, auto-hu if possible, otherwise auto-pass ──
    private fun doAutoPlayReaction() {
        val cur = gameState.value
        if (cur.phase != GamePhase.AWAITING_REACTIONS) return
        if (!isAutoPlay.value) return

        val humanReactions = cur.pendingReactions.filter { it.playerIndex == 0 }
        val canHu = humanReactions.any { it.kind == com.wintile.core.ReactionKind.HU }

        if (canHu) {
            commit(executeHu(cur, 0))
        } else {
            // Auto-pass all human reactions
            var newState = cur
            for (rx in humanReactions) {
                newState = executePlayerPass(newState, 0)
            }
            commit(newState)
        }
    }

    // ── AI discard (player_turn or replacement_draw → awaiting_discard) ──
    private fun doAIDiscard() {
        val cur = gameState.value
        val p = cur.players[cur.currentPlayerIndex]
        if (cur.phase != GamePhase.AWAITING_DISCARD || p.isHuman || p.hand.isEmpty()) return

        val action = com.wintile.core.computeAIAction(cur, cur.currentPlayerIndex, cur.settings.aiDifficulty)

        when (action) {
            is AIAction.Hu -> commit(executeHu(cur, cur.currentPlayerIndex))
            is AIAction.CaiPiao -> commit(executeCaiPiao(cur, action.tileId))
            is AIAction.Discard -> discardTile(action.tileId)
            is AIAction.Kong -> if (action.kongType == com.wintile.core.KongType.ANKONG) {
                commit(executeAnKong(cur, action.tileId ?: ""))
            }
            else -> {
                // Fallback: discard last tile
                commit(executeDiscard(cur, p.hand[p.hand.size - 1].id))
            }
        }
    }

    // ── AI reaction processing ───────────────────────────────
    private fun processAIReactions() {
        val cur = gameState.value
        if (cur.phase != GamePhase.AWAITING_REACTIONS) return

        val aiReactions = cur.pendingReactions.filter { it.playerIndex != 0 }

        val decisions = mutableListOf<Pair<Int, AIAction>>()
        for (rx in aiReactions) {
            val action = com.wintile.core.decideReaction(cur, rx.playerIndex, cur.settings.aiDifficulty)
            if (action !is AIAction.Pass) {
                decisions.add(Pair(rx.playerIndex, action))
            }
        }

        if (decisions.isEmpty()) {
            advanceAfterReactions()
            return
        }

        // Priority: hu > kong > pong > chi
        fun priorityOf(action: AIAction): Int = when (action) {
            is AIAction.Hu -> 0
            is AIAction.Kong -> 1
            is AIAction.Pong -> 2
            is AIAction.Chi -> 3
            else -> 9
        }

        decisions.sortBy { priorityOf(it.second) }

        val (playerIndex, action) = decisions[0]
        executeAIReaction(cur, playerIndex, action)
    }

    // ── Execute a single AI reaction ─────────────────────────
    private fun executeAIReaction(state: GameState, playerIndex: Int, action: AIAction) {
        var newState: GameState = when (action) {
            is AIAction.Hu -> executeHu(state, playerIndex)
            is AIAction.Kong -> executeMingKong(state, playerIndex)
            is AIAction.Pong -> executePong(state, playerIndex)
            is AIAction.Chi -> executeChi(state, playerIndex, action.chiOptionIndex)
            else -> state
        }
        // Guard: if the operation was a no-op (e.g. kong failed because dead-wall
        // was exhausted), pass this player to avoid an infinite retry / deadlock.
        if (newState === state) {
            newState = executePlayerPass(state, playerIndex)
        }
        commit(newState)
    }

    // ── Advance past reactions (all passed) ──────────────────
    private fun advanceAfterReactions() {
        val cur = gameState.value
        if (cur.phase != GamePhase.AWAITING_REACTIONS) return
        commit(executePassAll(cur))
    }

    // ── Sound effects watcher (port of useSoundEffects.ts) ───
    private var soundCursor = -1

    private fun startSoundWatcher() {
        viewModelScope.launch {
            gameState.collectLatest { gs ->
                val idx = gs.eventLog.size - 1
                if (idx <= soundCursor) {
                    // Game restarted → event log shrank; reset the cursor.
                    if (gs.eventLog.size < soundCursor) soundCursor = -1
                    return@collectLatest
                }
                soundCursor = idx
                if (!settings.value.soundEnabled) return@collectLatest
                val ev = gs.eventLog.getOrNull(idx) ?: return@collectLatest

                // For hu events, play win-type specific sound
                if (ev.kind == GameEventKind.HU && gs.lastWinResult != null) {
                    audio.playForWinType(gs.lastWinResult!!)
                } else {
                    audio.playForEvent(ev.kind.name.lowercase())
                }
            }
        }
    }

    // ── Animation watcher (port of GameScreen animatingTile) ─
    private var animCursor = -1

    private fun startAnimWatcher() {
        viewModelScope.launch {
            gameState.collectLatest { gs ->
                val idx = gs.eventLog.size - 1
                if (idx <= animCursor) {
                    if (gs.eventLog.size < animCursor) animCursor = -1
                    return@collectLatest
                }
                animCursor = idx
                val ev = gs.eventLog.getOrNull(idx) ?: return@collectLatest
                val speed = settings.value.animationSpeed
                val speedIdx = when (speed) {
                    AnimationSpeed.SLOW -> 0
                    AnimationSpeed.NORMAL -> 1
                    AnimationSpeed.FAST -> 2
                }
                val key = when (ev.kind) {
                    GameEventKind.DRAW -> "draw"
                    GameEventKind.DISCARD -> "discard"
                    GameEventKind.HU -> "hu"
                    else -> "reaction"
                }
                val duration = ANIM_DURATION_MAP[key]?.getOrNull(speedIdx) ?: 400L
                _animEvent.value = AnimEvent(tileId = ev.tile?.id, kind = ev.kind, playerIndex = ev.playerIndex, durationMs = duration)
                delay(duration)
                _animEvent.value = null
            }
        }
    }

    // ── State mutation + persistence ─────────────────────────

    private fun commit(next: GameState) {
        _gameState.value = next
        _selectedTileId.value = null
        // 完整牌局快照（安卓增强）：每个动作落定后写盘
        viewModelScope.launch { snapshotRepo.saveSnapshot(next) }
    }

    private fun setGameState(next: GameState) {
        _gameState.value = next
    }

    // ── Game lifecycle actions (port of gameStore) ───────────

    private fun saveGameState(state: GameState) {
        viewModelScope.launch {
            saveRepo.saveScoresAndWins(
                scores = state.players.map { it.score },
                winCounts = state.winCounts,
                dealerIndex = state.dealerIndex,
                laoCount = state.laoCount,
            )
        }
    }

    /** Seed equivalent of the web's Date.now() — arbitrary fresh int. */
    private fun freshSeed(): Int = Random.nextInt()

    private fun dealFirstRound(state: GameState): GameState {
        var s = startRound(state, freshSeed())
        if (s.players[s.currentPlayerIndex].isHuman) {
            s = executeDraw(s)
        }
        return s
    }

    fun newGame(settingsOverride: AppSettings? = null) {
        val appSettings = settingsOverride ?: settings.value
        val gameSettings = appSettings.toGameSettings()
        val initial = createInitialState(gameSettings)
        val state = dealFirstRound(initial)
        setGameState(state)
        _selectedTileId.value = null
        _isAutoPlay.value = false
        _hasSavedGame.value = true
        saveGameState(state)
        viewModelScope.launch { snapshotRepo.saveSnapshot(state) }
    }

    /** Continue from saved game. Snapshot (中断续打) takes priority over the score save. */
    fun continueGame() {
        viewModelScope.launch {
            val saved = saveRepo.load()
            if (saved.lastSaved == 0L) return@launch

            // Android enhancement: resume the interrupted round from the snapshot
            val snap = snapshotRepo.loadSnapshot()
            if (snap != null && snap.wall.isNotEmpty() && snap.phase != GamePhase.IDLE) {
                setGameState(snap)
                _selectedTileId.value = null
                _isAutoPlay.value = false
                return@launch
            }

            // Web parity: restore scores/win counts and restart the round
            val appSettings = settings.value
            val gameSettings = appSettings.toGameSettings()
            val initial = createInitialState(gameSettings)

            val players = initial.players.mapIndexed { i, p ->
                p.copy(score = saved.playerScores[i])
            }

            val baseState = initial.copy(
                players = players,
                winCounts = saved.winCounts,
                dealerIndex = saved.dealerIndex,
                laoCount = saved.laoCount,
            )

            val state = dealFirstRound(baseState)
            setGameState(state)
            _selectedTileId.value = null
            _isAutoPlay.value = false
            viewModelScope.launch { snapshotRepo.saveSnapshot(state) }
        }
    }

    /** Reset with confirmation (preserves win counts) */
    fun resetGame() {
        val cur = gameState.value
        val settings = cur.settings
        val initial = createInitialState(settings)
        // Preserve win counts
        val withWins = initial.copy(winCounts = cur.winCounts)
        val state = dealFirstRound(withWins)
        setGameState(state)
        _selectedTileId.value = null
        _isAutoPlay.value = false
        saveGameState(state)
        viewModelScope.launch { snapshotRepo.saveSnapshot(state) }
    }

    /** Clear saved game */
    fun clearSave() {
        viewModelScope.launch {
            saveRepo.clear()
            snapshotRepo.clearSnapshot()
            _hasSavedGame.value = false
        }
    }

    fun nextRound() {
        val cur = gameState.value

        // Check if any player has negative score
        val playerScore = cur.players[0].score
        val aiScores = cur.players.drop(1).map { it.score }
        val hasNegativeAI = aiScores.any { it < 0 }
        val hasNegativePlayer = playerScore < 0

        // If player has negative score, reset everything
        if (hasNegativePlayer) {
            val settings = cur.settings
            val initial = createInitialState(settings)
            val state = dealFirstRound(initial)
            setGameState(state)
            _selectedTileId.value = null
            _isAutoPlay.value = false
            saveGameState(state)
            viewModelScope.launch { snapshotRepo.saveSnapshot(state) }
            return
        }

        // If any AI has negative score, keep player score but reset AI scores
        if (hasNegativeAI) {
            val settings = cur.settings
            val initial = createInitialState(settings)

            // Preserve player's score and win count
            val players = initial.players.mapIndexed { i, p ->
                p.copy(
                    score = if (i == 0) playerScore else settings.initialScore,
                    isDealer = i == initial.dealerIndex,
                )
            }

            val baseState = initial.copy(
                players = players,
                winCounts = cur.winCounts, // Preserve win counts
            )

            val state = dealFirstRound(baseState)
            setGameState(state)
            _selectedTileId.value = null
            _isAutoPlay.value = false
            saveGameState(state)
            viewModelScope.launch { snapshotRepo.saveSnapshot(state) }
            return
        }

        // Normal case: continue to next round
        val baseState = advanceDealer(cur, cur.lastWinnerIndex)

        val state = dealFirstRound(baseState)
        setGameState(state)
        _selectedTileId.value = null
        _isAutoPlay.value = false
        saveGameState(state)
        viewModelScope.launch { snapshotRepo.saveSnapshot(state) }
    }

    // Sync player names from settings to current game state
    fun syncPlayerNames() {
        val gs = gameState.value
        val names = settings.value.playerNames

        val players = gs.players.mapIndexed { i, p ->
            p.copy(
                name = when (i) {
                    0 -> names.human
                    1 -> names.ai1
                    2 -> names.ai2
                    else -> names.ai3
                }
            )
        }

        setGameState(gs.copy(players = players))
    }

    // ── Player actions ───────────────────────────────────────

    fun drawTile() {
        setGameState(executeDraw(gameState.value))
    }

    fun discardTile(tileId: String) {
        commit(executeDiscard(gameState.value, tileId))
    }

    fun claimChi(optionIndex: Int) {
        val state = executeChi(gameState.value, 0, optionIndex)
        commit(state)
        _isAutoPlay.value = false
    }

    fun claimPong() {
        commit(executePong(gameState.value, 0))
    }

    fun claimKong() {
        val gs = gameState.value
        val kongReaction = gs.pendingReactions.find {
            it.kind == com.wintile.core.ReactionKind.KONG && it.playerIndex == 0
        }
        if (kongReaction?.kongType == com.wintile.core.KongType.MINGKONG) {
            val next = executeMingKong(gs, 0)
            commit(if (next === gs) executePlayerPass(gs, 0) else next)
        }
    }

    fun claimAnKong(tileId: String) {
        commit(executeAnKong(gameState.value, tileId))
    }

    fun claimJiaGang(tileId: String) {
        commit(executeJiaGang(gameState.value, tileId))
    }

    fun claimHu() {
        val state = executeHu(gameState.value, 0)
        setGameState(state)
        saveGameState(state)
        viewModelScope.launch { snapshotRepo.saveSnapshot(state) }

        // Record game statistics
        val winResult = state.lastWinResult
        val winnerIndex = state.lastWinnerIndex
        if (winResult != null && winnerIndex != null) {
            viewModelScope.launch {
                statsRepo.recordGame(
                    winnerIndex = winnerIndex,
                    winResult = winResult,
                    players = state.players,
                    isSelfDraw = winResult.fromWall,
                )
            }
        }
    }

    fun claimCaiPiao(tileId: String) {
        commit(executeCaiPiao(gameState.value, tileId))
    }

    fun passReaction() {
        setGameState(executePlayerPass(gameState.value, 0))
    }

    fun setSelectedTile(tileId: String?) {
        _selectedTileId.value = tileId
    }

    fun toggleAutoPlay() {
        _isAutoPlay.value = !_isAutoPlay.value
    }

    // ── Derived human-player helpers (port of usePlayerActions) ──

    private fun computeDerived(gs: GameState): DerivedUi {
        val isMyDiscardPhase = gs.phase == GamePhase.AWAITING_DISCARD && gs.currentPlayerIndex == 0
        val isMyReaction = gs.phase == GamePhase.AWAITING_REACTIONS &&
            gs.pendingReactions.any { it.playerIndex == 0 }

        val human = gs.players[0]

        // Can human self-draw hu?
        val canSelfHu = if (isMyDiscardPhase && gs.fortuneTile != null && gs.drewFromWall) {
            val lastTile = gs.lastDrawnTile ?: human.hand.lastOrNull()
            lastTile != null && checkWin(
                human.hand, human.melds, lastTile, gs.fortuneTile,
                WinContext(fromDraw = true, fromDiscard = false, drewFromKong = gs.drewFromKong),
            ) != null
        } else false

        // Can human do 财飘?
        val canCaiPiaoFlag = isMyDiscardPhase && gs.fortuneTile != null &&
            canCaiPiao(human.hand, human.melds, gs.fortuneTile)

        // Is human in tenpai? (uses full checkWin over every tile type)
        val isTenpai = if (gs.fortuneTile != null && human.hand.isNotEmpty()) {
            val handToCheck = if (isMyDiscardPhase && gs.lastDrawnTile != null) {
                human.hand.filter { it.id != gs.lastDrawnTile?.id }
            } else human.hand
            if (handToCheck.isEmpty()) {
                false
            } else {
                val fortuneCode = tileTypeToCode(gs.fortuneTile!!)
                (0 until TOTAL_TILE_TYPES).any { code ->
                    if (code == fortuneCode) return@any false
                    val testTile = createTile(codeToTileType(code))
                    checkWin(
                        handToCheck + testTile, human.melds, testTile, gs.fortuneTile,
                        WinContext(fromDraw = true, fromDiscard = false),
                    ) != null
                }
            }
        } else false

        val anKongOptions = if (isMyDiscardPhase) getAnKongOptions(human.hand) else emptyList()
        val jiaGangOptions = if (isMyDiscardPhase) getJiaGangOptions(human.hand, human.melds) else emptyList()

        return DerivedUi(
            isMyDiscard = isMyDiscardPhase,
            isMyReaction = isMyReaction,
            isTenpai = isTenpai,
            canSelfHu = canSelfHu,
            canCaiPiao = canCaiPiaoFlag,
            anKongOptions = anKongOptions,
            jiaGangOptions = jiaGangOptions,
        )
    }

    // Tap-tap interaction: select, then tap again to discard
    fun handleTileClick(tileId: String) {
        val d = derived.value
        if (!d.isMyDiscard) return

        if (selectedTileId.value == tileId) {
            // Click on a selected tile - discard it
            discardTile(tileId)
            _selectedTileId.value = null
        } else {
            // Select the tile
            _selectedTileId.value = tileId
        }
    }

    fun handleSelfHu() = claimHu()

    fun handleCaiPiao() {
        val human = gameState.value.players[0]
        val fortuneTile = human.hand.find { isFortuneTile(it.type) }
        if (fortuneTile != null) {
            claimCaiPiao(fortuneTile.id)
        }
    }

    fun handleAnKong(tileId: String) = claimAnKong(tileId)

    fun handleJiaGang(tileId: String) = claimJiaGang(tileId)

    /** Called from Activity onStop — flush the snapshot to disk. */
    fun persistSnapshotNow() {
        viewModelScope.launch { snapshotRepo.saveSnapshot(gameState.value) }
    }

    // ── Settings & stats passthroughs for UI ─────────────────

    fun updateSettings(newSettings: AppSettings) {
        viewModelScope.launch {
            settingsRepo.update { newSettings }
        }
        // Keep in-game state names in sync
        if (gameState.value.phase != GamePhase.IDLE) {
            syncPlayerNames()
        }
    }

    fun playClickSound() {
        viewModelScope.launch {
            if (settings.value.soundEnabled) audio.playClick()
        }
    }

    suspend fun loadOverallStats() = statsRepo.getOverallStats()

    suspend fun loadLeaderboard() = statsRepo.getLeaderboard()

    fun clearAllStats() {
        viewModelScope.launch { statsRepo.clearAllStats() }
    }

    override fun onCleared() {
        audio.release()
        super.onCleared()
    }
}

/** AppSettings → engine GameSettings (port of gameStore.toGameSettings). */
fun AppSettings.toGameSettings(): com.wintile.core.GameSettings = com.wintile.core.GameSettings(
    humanPlayerIndex = 0,
    aiDifficulty = aiDifficulty,
    animationSpeed = animationSpeed,
    baseScore = baseScore,
    initialScore = initialScore,
    soundEnabled = soundEnabled,
    playerNames = playerNames,
)
