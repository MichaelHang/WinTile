// ============================================================
// 游戏管理器 - 直接使用引擎函数
// ============================================================

import type { GameState, GameSettings, Tile, TileType } from '../../src/engine/types';
import {
  createInitialState,
  startRound,
  advanceDealer,
  executeDraw,
  executeDiscard,
  executeChi,
  executePong,
  executeMingKong,
  executeAnKong,
  executeJiaGang,
  executeHu,
  executePlayerPass,
  executePassAll,
  checkWallExhaustion,
} from '../../src/engine/state';
import { checkWin, canCaiPiao } from '../../src/engine/win';
import { getAvailableReactions } from '../../src/engine/rules';
import { getJiaGangOptions } from '../../src/engine/hand';

interface GameRoom {
  code: string;
  players: Map<string, { id: string; name: string; seatIndex: number; ws: any }>;
  state: GameState;
  hostId: string;
}

export class GameManager {
  private rooms = new Map<string, GameRoom>();

  // 创建游戏房间
  createGameRoom(
    roomCode: string,
    players: { id: string; name: string; seatIndex: number; ws: any }[],
    settings: GameSettings
  ): GameState {
    // 用引擎创建初始状态（引擎默认只把 seat 0 设成 human）
    let state = createInitialState(settings);
    state = startRound(state, Date.now());

    // 覆盖 isHuman + 名字：有真实玩家连接的座位才是人类
    const occupiedSeats = new Set(players.map(p => p.seatIndex));
    for (let i = 0; i < 4; i++) {
      const isHuman = occupiedSeats.has(i);
      state.players[i].isHuman = isHuman;
      const connected = players.find(p => p.seatIndex === i);
      if (connected) {
        state.players[i].name = connected.name;
      }
    }

    // 保存房间
    this.rooms.set(roomCode, {
      code: roomCode,
      players: new Map(players.map(p => [p.id, p])),
      state,
      hostId: players[0].id,
    });

    return state;
  }

  // 获取房间
  getRoom(roomCode: string): GameRoom | undefined {
    return this.rooms.get(roomCode);
  }

  // 获取玩家可见的游戏状态
  getPlayerGameState(roomCode: string, playerId: string): any {
    const room = this.rooms.get(roomCode);
    if (!room) return null;

    const { state } = room;
    const playerIndex = state.players.findIndex(p => {
      // 通过 seatIndex 匹配
      const roomPlayer = Array.from(room.players.values()).find(rp => rp.id === playerId);
      return roomPlayer && p.index === roomPlayer.seatIndex;
    });

    if (playerIndex === -1) return null;

    // 计算是否需要出牌
    const currentPlayer = state.players[state.currentPlayerIndex];
    let waitingForDiscard = false;
    if (currentPlayer && currentPlayer.index === playerIndex) {
      const meldTileCount = currentPlayer.melds.reduce((sum: number, m: any) => sum + (m.tiles?.length || 0), 0);
      const totalTiles = currentPlayer.hand.length + meldTileCount;
      waitingForDiscard = totalTiles >= 14;
    }

    // 构建玩家可见的状态
    // Map engine phases to client-understood phases
    const clientPhase = state.phase === 'round_over' ? 'draw' :
                        state.phase === 'declaring_win' ? 'finished' :
                        state.phase;
    return {
      phase: clientPhase,
      currentPlayerIndex: state.currentPlayerIndex,
      wallCount: state.wall.length,
      fortuneTile: state.fortuneTile,
      dealerIndex: state.dealerIndex,
      laoCount: state.laoCount,
      lastDiscard: state.lastDiscard,
      lastDrawnTile: state.lastDrawnTile || null,
      turnCount: state.turnCount,
      drewFromWall: state.drewFromWall,
      drewFromKong: state.drewFromKong,
      waitingForDiscard,
      // Expose pending reactions so clients can show action buttons
      pendingReactions: state.pendingReactions.filter((r) => r.playerIndex === playerIndex),
      // 加杠 options — available during own discard phase
      jiaGangOptions: waitingForDiscard
        ? getJiaGangOptions(currentPlayer.hand, currentPlayer.melds)
        : [],
      players: state.players.map((p, i) => ({
        id: p.index.toString(),
        name: p.name,
        seatIndex: p.index,
        isHuman: p.isHuman,
        isDealer: p.isDealer,
        score: p.score,
        handCount: p.hand.length,
        // 游戏结束显示所有牌，自己的牌显示真实牌，其他人不显示
        hand: (state.phase === 'round_over' || state.phase === 'declaring_win' || i === playerIndex)
          ? p.hand
          : [],
        melds: p.melds,
        discards: p.discards,
      })),
      myIndex: playerIndex,
      winCounts: state.winCounts,
      lastWinResult: state.lastWinResult,
      lastWinnerIndex: state.lastWinnerIndex,
      lastPayouts: state.lastPayouts,
      settings: state.settings,
    };
  }

  // 摸牌
  drawTile(roomCode: string, playerId: string): { success: boolean; tile?: Tile } {
    const room = this.rooms.get(roomCode);
    if (!room) return { success: false };

    try {
      room.state = executeDraw(room.state);
      const lastDrawn = room.state.lastDrawnTile;
      return { success: true, tile: lastDrawn || undefined };
    } catch {
      return { success: false };
    }
  }

  // 出牌
  discardTile(roomCode: string, playerId: string, tileId: string): { success: boolean; tile?: Tile } {
    const room = this.rooms.get(roomCode);
    if (!room) return { success: false };

    try {
      const tile = room.state.players[room.state.currentPlayerIndex]?.hand.find(t => t.id === tileId);
      room.state = executeDiscard(room.state, tileId);
      return { success: true, tile };
    } catch {
      return { success: false };
    }
  }

  // 吃牌
  executeChi(roomCode: string, playerId: string, optionIndex: number): boolean {
    const room = this.rooms.get(roomCode);
    if (!room) return false;
    const playerIndex = this.getPlayerIndex(room, playerId);
    if (playerIndex === -1) return false;
    try { room.state = executeChi(room.state, playerIndex, optionIndex); return true; } catch { return false; }
  }

  // 碰牌
  executePong(roomCode: string, playerId: string): boolean {
    const room = this.rooms.get(roomCode);
    if (!room) return false;
    const playerIndex = this.getPlayerIndex(room, playerId);
    if (playerIndex === -1) return false;
    try { room.state = executePong(room.state, playerIndex); return true; } catch { return false; }
  }

  // 明杠
  executeMingKong(roomCode: string, playerId: string): boolean {
    const room = this.rooms.get(roomCode);
    if (!room) return false;
    const playerIndex = this.getPlayerIndex(room, playerId);
    if (playerIndex === -1) return false;
    try { room.state = executeMingKong(room.state, playerIndex); return true; } catch { return false; }
  }

  // 胡牌
  executeHu(roomCode: string, playerId: string): boolean {
    const room = this.rooms.get(roomCode);
    if (!room) return false;
    const playerIndex = this.getPlayerIndex(room, playerId);
    if (playerIndex === -1) return false;
    try { room.state = executeHu(room.state, playerIndex); return true; } catch { return false; }
  }

  // 过
  executePass(roomCode: string, playerId: string): boolean {
    const room = this.rooms.get(roomCode);
    if (!room) return false;
    const playerIndex = this.getPlayerIndex(room, playerId);
    if (playerIndex === -1) return false;
    try { room.state = executePlayerPass(room.state, playerIndex); return true; } catch { return false; }
  }

  // ── Index-based variants (for empty AI seats without a player ID) ──
  executePongByIndex(roomCode: string, playerIndex: number): boolean {
    const room = this.rooms.get(roomCode);
    if (!room) return false;
    try { room.state = executePong(room.state, playerIndex); return true; } catch { return false; }
  }
  executeMingKongByIndex(roomCode: string, playerIndex: number): boolean {
    const room = this.rooms.get(roomCode);
    if (!room) return false;
    try { room.state = executeMingKong(room.state, playerIndex); return true; } catch { return false; }
  }
  executeChiByIndex(roomCode: string, playerIndex: number, optionIndex: number): boolean {
    const room = this.rooms.get(roomCode);
    if (!room) return false;
    try { room.state = executeChi(room.state, playerIndex, optionIndex); return true; } catch { return false; }
  }
  executeHuByIndex(roomCode: string, playerIndex: number): boolean {
    const room = this.rooms.get(roomCode);
    if (!room) return false;
    try { room.state = executeHu(room.state, playerIndex); return true; } catch { return false; }
  }
  // 加杠
  executeJiaGang(roomCode: string, playerId: string, tileId: string): boolean {
    const room = this.rooms.get(roomCode);
    if (!room) return false;
    const playerIndex = this.getPlayerIndex(room, playerId);
    if (playerIndex === -1) return false;
    try { room.state = executeJiaGang(room.state, tileId); return true; } catch { return false; }
  }

  // 所有玩家弃权，推进到下一回合
  executePassAll(roomCode: string): boolean {
    const room = this.rooms.get(roomCode);
    if (!room) return false;
    try {
      room.state = executePassAll(room.state);
      return true;
    } catch {
      return false;
    }
  }

  // 检查是否流局
  checkWallExhaustion(roomCode: string): boolean {
    const room = this.rooms.get(roomCode);
    if (!room) return false;

    const prevPhase = room.state.phase;
    room.state = checkWallExhaustion(room.state);
    return room.state.phase !== prevPhase;
  }

  // 获取玩家在引擎中的索引
  private getPlayerIndex(room: GameRoom, playerId: string): number {
    const roomPlayer = room.players.get(playerId);
    if (!roomPlayer) return -1;
    return roomPlayer.seatIndex;
  }

  // 开始新一局（保留积分、胜场统计）
  startNextRound(roomCode: string): boolean {
    const room = this.rooms.get(roomCode);
    if (!room) return false;
    try {
      const cur = room.state;
      // Advance dealer based on last winner, then deal new hands
      const nextState = advanceDealer(cur, cur.lastWinnerIndex ?? null);
      room.state = startRound(nextState, Date.now());
      return true;
    } catch {
      return false;
    }
  }

  // 删除房间
  deleteRoom(roomCode: string) {
    this.rooms.delete(roomCode);
  }
}

export const gameManager = new GameManager();
