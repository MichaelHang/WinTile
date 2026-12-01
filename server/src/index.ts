import { WebSocketServer, WebSocket } from 'ws';
import { gameManager } from './gameManager';
import { getAvailableReactions } from '../../src/engine/rules';
import { executePlayerPass } from '../../src/engine/state';
import { computeAIAction, decideReaction } from '../../src/engine/ai';
import type { GameSettings, Tile } from '../../src/engine/types';

// ============================================================
// 类型定义
// ============================================================

interface Player {
  id: string;
  ws: WebSocket;
  name: string;
  seatIndex: number;
  isReady: boolean;
  isHost: boolean;
}

interface Room {
  code: string;
  players: Map<string, Player>;
  hostId: string;
  createdAt: number;
  gameStarted: boolean;
  readyForNext?: Set<string>;
  settings: GameSettings;
}

type MessageType =
  | 'create_room' | 'join_room' | 'leave_room' | 'select_seat'
  | 'ready' | 'unready' | 'start_game' | 'game_action'
  | 'room_info' | 'player_joined' | 'player_left' | 'player_ready'
  | 'game_started' | 'game_state' | 'your_turn'
  | 'reaction_request' | 'reaction' | 'game_over' | 'error' | 'request_game_state';

interface Message {
  type: MessageType;
  payload: any;
}

// ============================================================
// 服务器状态
// ============================================================

const rooms = new Map<string, Room>();
const playerToRoom = new Map<string, string>();

// ============================================================
// 工具函数
// ============================================================

function generateRoomCode(): string {
  const chars = '0123456789';
  let code = '';
  for (let i = 0; i < 4; i++) code += chars.charAt(Math.floor(Math.random() * chars.length));
  if (rooms.has(code)) return generateRoomCode();
  return code;
}

function generatePlayerId(): string {
  return Math.random().toString(36).substring(2, 15);
}

function sendTo(ws: WebSocket, type: MessageType, payload: any) {
  if (ws && ws.readyState === WebSocket.OPEN) ws.send(JSON.stringify({ type, payload }));
}

function broadcastToRoom(room: Room, type: MessageType, payload: any, excludeId?: string) {
  room.players.forEach((player) => {
    if (player.id !== excludeId) sendTo(player.ws, type, payload);
  });
}

function getRoomInfo(room: Room) {
  return {
    code: room.code,
    players: Array.from(room.players.values()).map(p => ({
      id: p.id, name: p.name, seatIndex: p.seatIndex, isReady: p.isReady, isHost: p.isHost,
    })),
    gameState: room.gameStarted ? 'playing' : 'waiting',
    hostId: room.hostId,
  };
}

function findPlayerByWs(ws: WebSocket): { playerId: string; room: Room } | null {
  for (const [playerId, roomCode] of playerToRoom.entries()) {
    const room = rooms.get(roomCode);
    if (room && room.players.has(playerId)) {
      const player = room.players.get(playerId);
      if (player && player.ws === ws) return { playerId, room };
    }
  }
  return null;
}

function sendGameStateToPlayers(room: Room) {
  room.players.forEach((player, playerId) => {
    const state = gameManager.getPlayerGameState(room.code, playerId);
    if (state) sendTo(player.ws, 'game_state', state);
  });
}

// Dedup processAITurns timers — only one pending at a time
let _aiTimer: ReturnType<typeof setTimeout> | null = null;
function scheduleAI(room: Room, delay: number) {
  if (_aiTimer) clearTimeout(_aiTimer);
  _aiTimer = setTimeout(() => { _aiTimer = null; processAITurns(room); }, delay);
}

// Reaction auto-pass timer (30s) — prevents a permanent stuck state when a
// player never reacts (AFK, or the client missed the reaction prompt).
const REACTION_TIMEOUT_MS = 30000;
let _reactionTimer: ReturnType<typeof setTimeout> | null = null;
function clearReactionTimer() {
  if (_reactionTimer) { clearTimeout(_reactionTimer); _reactionTimer = null; }
}
function armReactionTimer(room: Room) {
  clearReactionTimer();
  _reactionTimer = setTimeout(() => {
    _reactionTimer = null;
    const gr = gameManager.getRoom(room.code);
    if (!gr) return;
    const st = gr.state;
    // Only auto-pass if we're STILL waiting on reactions
    if (st.phase === 'awaiting_reactions' && (st.pendingReactions?.length ?? 0) > 0) {
      console.log('Reaction timeout (30s) — auto-passing all pending reactions');
      gameManager.executePassAll(room.code);
      sendGameStateToPlayers(room);
      broadcastToRoom(room, 'reaction_result', { autoPassed: true });
      scheduleAI(room, 500);
    }
  }, REACTION_TIMEOUT_MS);
}

// AI 回合处理
function processAITurns(room: Room) {
  const gameRoom = gameManager.getRoom(room.code);
  if (!gameRoom) return;

  const state = gameRoom.state;
  if (state.phase === 'declaring_win' || state.phase === 'round_over') return;

  // ── REPLACEMENT DRAW (after kong) ──────────────────────
  if (state.phase === 'replacement_draw') {
    // Transition to awaiting_discard — caller (kong handler) already drew
    gameRoom.state = { ...state, phase: 'awaiting_discard', drewFromWall: true };
    sendGameStateToPlayers(room);
    scheduleAI(room, 500);
    return;
  }

  // ── AWAITING REACTIONS ────────────────────────────────
  if (state.phase === 'awaiting_reactions') {
    const pendingReactions = state.pendingReactions || [];
    console.log('Processing reactions, count:', pendingReactions.length);

    // No reactions → advance to next turn
    if (pendingReactions.length === 0) {
      clearReactionTimer();
      gameManager.executePassAll(room.code);
      sendGameStateToPlayers(room);
      scheduleAI(room, 500);
      return;
    }

    // Arm the 30s safety timer — if nobody resolves the reactions we auto-pass
    // so the game can never get permanently stuck.
    armReactionTimer(room);

    // Check which human players have pending reactions
    const humanReactions = pendingReactions.filter(
      (r: any) => state.players[r.playerIndex]?.isHuman
    );

    if (humanReactions.length > 0) {
      // Send reaction_request to each human who can react, then WAIT for their
      // response (timer stays armed). When they respond we re-enter this branch.
      for (const hr of humanReactions) {
        const humanPlayer = Array.from(room.players.values()).find(
          (p) => p.seatIndex === hr.playerIndex
        );
        if (humanPlayer) {
          const lastDiscard = state.lastDiscard;
          const reqPayload: { tile: any; fromSeat: any; possibleActions: string[]; chiOptions: any } = {
            tile: lastDiscard?.tile || null,
            fromSeat: lastDiscard?.playerIndex,
            possibleActions: [],
            chiOptions: hr.chiOptions || null,
          };

          const actions: string[] = [];
          const playerReactions = pendingReactions.filter(
            (r: any) => r.playerIndex === hr.playerIndex
          );
          for (const r of playerReactions) {
            if (r.kind === 'hu') actions.push('hu');
            if (r.kind === 'pong') actions.push('pong');
            if (r.kind === 'kong') actions.push('kong');
            if (r.kind === 'chi') actions.push('chi');
          }
          actions.push('pass');
          reqPayload.possibleActions = actions;

          sendTo(humanPlayer.ws, 'reaction_request', reqPayload);
          console.log(`Sent reaction_request to ${humanPlayer.name}:`, actions);
        }
      }
      return;
    }

    // All remaining reactions are from AI → use engine AI to decide
    const gameRoom = gameManager.getRoom(room.code)!;
    const difficulty = room.settings.aiDifficulty || 'medium';
    const aiSeats = [...new Set(pendingReactions.map((r: any) => r.playerIndex))];

    // Priority: hu > kong > pong > chi > pass
    const priority: Record<string, number> = { hu: 0, kong: 1, pong: 2, chi: 3, pass: 4 };
    let bestAction: { seatIdx: number; action: any } | null = null;

    for (const seatIdx of aiSeats) {
      if (state.players[seatIdx]?.isHuman) continue;
      const action = decideReaction(state, seatIdx, difficulty);
      console.log(`AI seat ${seatIdx} decides: ${action.kind}`);
      if (action.kind !== 'pass' && (!bestAction || (priority[action.kind] ?? 9) < (priority[bestAction.action.kind] ?? 9))) {
        bestAction = { seatIdx, action };
      }
    }

    if (bestAction) {
      // Execute the highest-priority AI reaction — always use index-based
      // since empty AI seats don't have a room player ID.
      const sa = bestAction;
      if (sa.action.kind === 'hu') {
        gameManager.executeHuByIndex(room.code, sa.seatIdx);
      } else if (sa.action.kind === 'kong') {
        gameManager.executeMingKongByIndex(room.code, sa.seatIdx);
      } else if (sa.action.kind === 'pong') {
        gameManager.executePongByIndex(room.code, sa.seatIdx);
      } else if (sa.action.kind === 'chi' && sa.action.chiOptionIndex !== undefined) {
        gameManager.executeChiByIndex(room.code, sa.seatIdx, sa.action.chiOptionIndex);
      }
      // NOTE: if the engine silently no-ops (e.g. out-of-range chi index) the
      // phase won't advance — the safety net below catches that.
    } else {
      // No AI wants to react — pass all remaining AI
      for (const seatIdx of aiSeats) {
        if (state.players[seatIdx]?.isHuman) continue;
        const playerAtSeat = Array.from(room.players.values()).find(p => p.seatIndex === seatIdx);
        if (playerAtSeat) {
          gameManager.executePass(room.code, playerAtSeat.id);
        } else {
          gameRoom.state = executePlayerPass(gameRoom.state, seatIdx);
        }
      }
    }
    sendGameStateToPlayers(room);

    // After reaction processing, check if we can advance.
    const updatedRoom = gameManager.getRoom(room.code);
    if (updatedRoom) {
      if (updatedRoom.state.phase !== 'awaiting_reactions') {
        // Reactions resolved normally — cancel the safety timer and continue.
        clearReactionTimer();
        scheduleAI(room, 500);
      } else {
        // Phase did NOT advance: every AI reaction was a no-op (threw, or an
        // invalid index). Force-pass everything so the game can't deadlock.
        console.log('AI reactions did not advance phase — forcing passAll to avoid deadlock');
        gameManager.executePassAll(room.code);
        clearReactionTimer();
        sendGameStateToPlayers(room);
        scheduleAI(room, 500);
      }
    }
    return;
  }

  // ── PLAYER TURN / AWAITING DISCARD ─────────────────────
  const currentPlayer = state.players[state.currentPlayerIndex];
  if (!currentPlayer) return;

  // 人类玩家 → auto-draw then wait for discard
  if (currentPlayer.isHuman) {
    // Dealer starts with 14 tiles and phase=player_turn — engine's executeDraw
    // is a no-op that just transitions to awaiting_discard so the discard works.
    if (state.phase === 'player_turn') {
      gameManager.drawTile(room.code, currentPlayer.index.toString());
    }
    sendGameStateToPlayers(room);
    return;
  }

  console.log('AI turn:', currentPlayer.name, 'phase:', state.phase, 'hand:', currentPlayer.hand.length);

  // AI needs to draw
  if (state.phase === 'player_turn') {
    console.log('AI drawing...');
    const result = gameManager.drawTile(room.code, currentPlayer.index.toString());
    if (result.success) {
      sendGameStateToPlayers(room);
      scheduleAI(room, 800);
    }
    return;
  }

  // AI needs to discard — use the same engine AI as single-player
  if (state.phase === 'awaiting_discard' && currentPlayer.hand.length > 0) {
    const difficulty = room.settings.aiDifficulty || 'medium';
    const aiIdx = state.currentPlayerIndex;
    const action = computeAIAction(state, aiIdx, difficulty);
    console.log('AI action:', action.kind);

    if (action.kind === 'hu') {
      gameManager.executeHuByIndex(room.code, aiIdx);
    } else if (action.kind === 'caiPiao') {
      gameManager.discardTile(room.code, aiIdx.toString(), action.tileId);
    } else if (action.kind === 'discard') {
      gameManager.discardTile(room.code, aiIdx.toString(), action.tileId);
    } else {
      gameManager.discardTile(room.code, aiIdx.toString(), currentPlayer.hand[currentPlayer.hand.length - 1].id);
    }

    sendGameStateToPlayers(room);
    gameManager.checkWallExhaustion(room.code);
    scheduleAI(room, 500);
  }
}

// ============================================================
// 游戏初始化
// ============================================================

function initializeGame(room: Room) {
  console.log('initializeGame called for room:', room.code);
  room.gameStarted = true;
  room.readyForNext = new Set();

  const players = Array.from(room.players.values()).map(p => ({
    id: p.id, name: p.name, seatIndex: p.seatIndex, ws: p.ws,
  }));

  const settings: GameSettings = {
    humanPlayerIndex: 0,
    aiDifficulty: room.settings.aiDifficulty,
    animationSpeed: room.settings.animationSpeed,
    baseScore: room.settings.baseScore,
    initialScore: room.settings.initialScore,
    soundEnabled: room.settings.soundEnabled,
    playerNames: room.settings.playerNames,
  };

  gameManager.createGameRoom(room.code, players, settings);

  broadcastToRoom(room, 'game_started', {
    players: players.map(p => ({
      id: p.id, name: p.name, seatIndex: p.seatIndex, isHuman: true,
    })),
  });

  setTimeout(() => {
    sendGameStateToPlayers(room);
    processAITurns(room);
  }, 1000);
}

// ============================================================
// 消息处理
// ============================================================

function handleMessage(ws: WebSocket, message: Message) {
  const { type, payload } = message;

  switch (type) {
    case 'create_room': handleCreateRoom(ws, payload); break;
    case 'join_room': handleJoinRoom(ws, payload); break;
    case 'leave_room': handleLeaveRoom(ws); break;
    case 'select_seat': handleSelectSeat(ws, payload); break;
    case 'ready': handleReady(ws, true); break;
    case 'unready': handleReady(ws, false); break;
    case 'start_game': handleStartGame(ws); break;
    case 'game_action': handleGameAction(ws, payload); break;
    case 'request_game_state': handleRequestGameState(ws); break;
    case 'reaction': handleGameAction(ws, payload); break; // client sends reaction actions here
    default: sendTo(ws, 'error', { message: '未知消息类型' });
  }
}

function handleCreateRoom(ws: WebSocket, payload: { playerName: string }) {
  const playerId = generatePlayerId();
  const roomCode = generateRoomCode();

  const player: Player = {
    id: playerId, ws, name: payload.playerName || '玩家',
    seatIndex: 0, isReady: false, isHost: true,
  };

  const room: Room = {
    code: roomCode, players: new Map([[playerId, player]]), hostId: playerId,
    createdAt: Date.now(), gameStarted: false, settings: { ...useDefaultSettings(), playerNames: { human: payload.playerName || '玩家', ai1: 'AI 东', ai2: 'AI 南', ai3: 'AI 西' } },
  };

  rooms.set(roomCode, room);
  playerToRoom.set(playerId, roomCode);
  sendTo(ws, 'room_info', { ...getRoomInfo(room), playerId });
}

function handleJoinRoom(ws: WebSocket, payload: { roomCode: string; playerName: string }) {
  const { roomCode, playerName } = payload;
  const room = rooms.get(roomCode);

  if (!room) { sendTo(ws, 'error', { message: '房间不存在' }); return; }
  if (room.players.size >= 4) { sendTo(ws, 'error', { message: '房间已满' }); return; }
  if (room.gameStarted) { sendTo(ws, 'error', { message: '游戏已开始' }); return; }

  const playerId = generatePlayerId();
  const occupiedSeats = new Set(Array.from(room.players.values()).map(p => p.seatIndex));
  let seatIndex = 0;
  for (let i = 0; i < 4; i++) { if (!occupiedSeats.has(i)) { seatIndex = i; break; } }

  const player: Player = {
    id: playerId, ws, name: playerName || '玩家', seatIndex, isReady: false, isHost: false,
  };

  room.players.set(playerId, player);
  playerToRoom.set(playerId, roomCode);

  broadcastToRoom(room, 'player_joined', {
    player: { id: player.id, name: player.name, seatIndex: player.seatIndex, isReady: player.isReady, isHost: player.isHost },
  }, playerId);

  sendTo(ws, 'room_info', { ...getRoomInfo(room), playerId });

  if (room.players.size === 4) {
    setTimeout(() => initializeGame(room), 1000);
  }
}

function handleLeaveRoom(ws: WebSocket) {
  const result = findPlayerByWs(ws);
  if (!result) return;
  const { playerId, room } = result;
  const player = room.players.get(playerId);
  if (!player) return;

  room.players.delete(playerId);
  playerToRoom.delete(playerId);

  if (room.players.size === 0) { rooms.delete(room.code); gameManager.deleteRoom(room.code); return; }

  if (player.isHost) {
    const newHost = room.players.values().next().value;
    if (newHost) { newHost.isHost = true; room.hostId = newHost.id; }
  }

  broadcastToRoom(room, 'player_left', { playerId, playerName: player.name });
  broadcastToRoom(room, 'room_info', getRoomInfo(room));
}

function handleSelectSeat(ws: WebSocket, payload: { seatIndex: number }) {
  const { seatIndex } = payload;
  if (seatIndex < 0 || seatIndex > 3) { sendTo(ws, 'error', { message: '无效的座位号' }); return; }

  const result = findPlayerByWs(ws);
  if (!result) return;
  const { playerId, room } = result;
  const player = room.players.get(playerId);
  if (!player) return;

  const isOccupied = Array.from(room.players.values()).some(p => p.id !== playerId && p.seatIndex === seatIndex);
  if (isOccupied) { sendTo(ws, 'error', { message: '座位已被占用' }); return; }

  player.seatIndex = seatIndex;
  broadcastToRoom(room, 'room_info', getRoomInfo(room));
}

function handleReady(ws: WebSocket, isReady: boolean) {
  const result = findPlayerByWs(ws);
  if (!result) return;
  const { playerId, room } = result;
  const player = room.players.get(playerId);
  if (!player) return;

  player.isReady = isReady;
  broadcastToRoom(room, 'player_ready', { playerId, isReady });
  broadcastToRoom(room, 'room_info', getRoomInfo(room));
}

function handleStartGame(ws: WebSocket) {
  const result = findPlayerByWs(ws);
  if (!result) return;
  const { playerId, room } = result;
  const player = room.players.get(playerId);
  if (!player || !player.isHost) { sendTo(ws, 'error', { message: '只有房主可以开始游戏' }); return; }
  if (room.players.size < 2) { sendTo(ws, 'error', { message: '至少需要2人才能开始' }); return; }

  const allReady = Array.from(room.players.values()).every(p => p.isReady);
  if (!allReady) { sendTo(ws, 'error', { message: '还有玩家未准备' }); return; }

  initializeGame(room);
}

function handleGameAction(ws: WebSocket, payload: { action: string; data?: any }) {
  const result = findPlayerByWs(ws);
  if (!result) return;
  const { playerId, room } = result;
  const { action, data } = payload;

  const gameRoom = gameManager.getRoom(room.code);
  if (!gameRoom) return;

  switch (action) {
    case 'draw': {
      const drawResult = gameManager.drawTile(room.code, playerId);
      if (drawResult.success) {
        sendGameStateToPlayers(room);
        // After human draws, the phase is 'awaiting_discard'.
        // If the current player is now AI, auto-process; otherwise wait for human discard.
        scheduleAI(room, 500);
      }
      break;
    }

    case 'discard': {
      const discResult = gameManager.discardTile(room.code, playerId, data.tileId);
      if (discResult.success) {
        gameManager.checkWallExhaustion(room.code);
        sendGameStateToPlayers(room);
        scheduleAI(room, 500);
      }
      break;
    }

    case 'chi': {
      const success = gameManager.executeChi(room.code, playerId, data.optionIndex ?? 0);
      if (success) {
        sendGameStateToPlayers(room);
        scheduleAI(room, 500);
      }
      break;
    }

    case 'pong': {
      const success = gameManager.executePong(room.code, playerId);
      if (success) {
        sendGameStateToPlayers(room);
        scheduleAI(room, 500);
      }
      break;
    }

    case 'kong': {
      const success = gameManager.executeMingKong(room.code, playerId);
      if (success) {
        sendGameStateToPlayers(room);
        scheduleAI(room, 500);
      }
      break;
    }

    case 'hu': {
      const success = gameManager.executeHu(room.code, playerId);
      if (success) {
        const updatedRoom = gameManager.getRoom(room.code);
        if (updatedRoom) {
          const winnerIdx = Array.from(room.players.values()).findIndex(p => p.id === playerId);
          const winnerName = room.players.get(playerId)?.name || '未知';
          
          broadcastToRoom(room, 'game_over', {
            winnerId: playerId,
            winnerName,
            winnerIndex: winnerIdx,
            winResult: updatedRoom.state.lastWinResult,
            payouts: updatedRoom.state.lastPayouts,
            winCounts: updatedRoom.state.winCounts,
          });
          sendGameStateToPlayers(room);
        }
      }
      break;
    }

    case 'pass': {
      const success = gameManager.executePass(room.code, playerId);
      if (success) {
        sendGameStateToPlayers(room);
        scheduleAI(room, 500);
      }
      break;
    }

    case 'jiagang': {
      const success = gameManager.executeJiaGang(room.code, playerId, data.tileId);
      if (success) {
        sendGameStateToPlayers(room);
        scheduleAI(room, 500);
      }
      break;
    }

    case 'continue': {
      // 继续下一局 — reuse existing state to preserve scores
      if (!room.readyForNext) room.readyForNext = new Set();
      room.readyForNext.add(playerId);

      const humanPlayers = Array.from(room.players.keys());
      const allReady = humanPlayers.every(id => room.readyForNext!.has(id));

      if (allReady) {
        room.readyForNext.clear();
        gameManager.startNextRound(room.code);
        sendGameStateToPlayers(room);
        scheduleAI(room, 500);
      }
      break;
    }
  }
}

function handleRequestGameState(ws: WebSocket) {
  const result = findPlayerByWs(ws);
  if (!result) return;
  const { playerId, room } = result;
  const state = gameManager.getPlayerGameState(room.code, playerId);
  if (state) sendTo(ws, 'game_state', state);
}

function useDefaultSettings(): GameSettings {
  return {
    humanPlayerIndex: 0,
    aiDifficulty: 'medium',
    animationSpeed: 'normal',
    baseScore: 10,
    initialScore: 1000,
    soundEnabled: false,
    playerNames: { human: '玩家', ai1: 'AI 东', ai2: 'AI 南', ai3: 'AI 西' },
  };
}

// ============================================================
// WebSocket 服务器
// ============================================================

const PORT = parseInt(process.env.PORT || '3001');
const wss = new WebSocketServer({ port: PORT });

console.log(`游戏服务器启动在端口 ${PORT}`);

wss.on('connection', (ws) => {
  console.log('新玩家连接');
  ws.on('message', (data) => {
    try {
      const message = JSON.parse(data.toString()) as Message;
      handleMessage(ws, message);
    } catch (err) {
      sendTo(ws, 'error', { message: '消息格式错误' });
    }
  });
  ws.on('close', () => {
    handleLeaveRoom(ws);
    console.log('玩家断开连接');
  });
});

setInterval(() => {
  const now = Date.now();
  for (const [code, room] of rooms.entries()) {
    if (room.players.size === 0 || now - room.createdAt > 3600000) {
      rooms.delete(code);
      gameManager.deleteRoom(code);
    }
  }
}, 60000);

console.log('等待玩家连接...');
