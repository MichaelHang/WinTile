// ============================================================
// 多人游戏状态管理 - 处理服务器端游戏状态
// ============================================================

import { create } from 'zustand';
import { wsService } from '../services/websocket';
import type { Tile } from '../engine/types';

interface PlayerState {
  id: string;
  name: string;
  seatIndex: number;
  isHuman: boolean;
  isDealer: boolean;
  score: number;
  handCount: number;
  hand: Tile[];
  melds: any[];
  discards: Tile[];
}

interface ReactionRequest {
  tile: Tile;
  fromSeat: number;
  possibleActions: string[];
  chiOptions?: any[][];
}

interface MultiplayerGameState {
  phase: string;
  currentPlayerIndex: number;
  wallCount: number;
  fortuneTile: Tile | null;
  dealerIndex: number;
  laoCount: number;
  lastDiscard: { tile: Tile; playerIndex: number } | null;
  turnCount: number;
  drewFromWall: boolean;
  players: PlayerState[];
  myIndex: number;
}

interface MultiplayerGameStore {
  gameState: MultiplayerGameState | null;
  isConnected: boolean;
  isMyTurn: boolean;
  selectedTileId: string | null;
  lastDrawnTile: any | null;
  pendingDiscardId: string | null; // 待出牌，保持弹出直到服务器确认
  reactionRequest: ReactionRequest | null;

  initGame: () => void;
  cleanup: () => void;
  discardTile: (tileId: string) => void;
  selectTile: (tileId: string | null) => void;
  sendReaction: (action: string, data?: any) => void;
  clearReaction: () => void;
}

export const useMultiplayerGameStore = create<MultiplayerGameStore>((set, get) => ({
  gameState: null,
  isConnected: false,
  isMyTurn: false,
  selectedTileId: null,
  lastDrawnTile: null,
  pendingDiscardId: null,
  reactionRequest: null,

  initGame: () => {
    console.log('Initializing multiplayer game listeners');

    wsService.on('game_state', (_type, payload) => {
      console.log('Received game_state - currentPlayerIndex:', payload.currentPlayerIndex, 'myIndex:', payload.myIndex);

      const prevPlayerIndex = get().gameState?.currentPlayerIndex;

      // Use the server's lastDrawnTile — it accurately tracks draws (including
      // kong replacement draws) unlike a simple hand-count heuristic.
      let lastDrawnTile = payload.lastDrawnTile || null;

      // Clear drawn tile when turn changes to a different player
      if (prevPlayerIndex !== payload.currentPlayerIndex) {
        lastDrawnTile = null;
      }

      set({
        gameState: payload,
        isMyTurn: payload.currentPlayerIndex === payload.myIndex,
        lastDrawnTile,
        pendingDiscardId: null, // 服务器已确认，清除待出牌
      });
    });

    wsService.on('reaction_request', (_type, payload) => {
      console.log('Received reaction_request:', payload);
      set({ reactionRequest: payload });
    });

    wsService.on('reaction_result', (_type, payload) => {
      console.log('Received reaction_result:', payload);
      set({ reactionRequest: null });
    });

    wsService.on('game_over', (_type, payload) => {
      console.log('Game over:', payload);
      // No alert — the client shows WinScreen when phase changes to 'finished'
    });

    setTimeout(() => {
      console.log('Requesting game state from server');
      wsService.send('request_game_state', {});
    }, 500);
  },

  cleanup: () => {
    wsService.off('game_state', () => {});
    wsService.off('reaction_request', () => {});
    wsService.off('reaction_result', () => {});
    wsService.off('game_over', () => {});
    set({ gameState: null, isMyTurn: false, reactionRequest: null, lastDrawnTile: null, pendingDiscardId: null });
  },

  discardTile: (tileId: string) => {
    const { isMyTurn } = get();
    if (!isMyTurn) return;

    wsService.sendGameAction({
      action: 'discard',
      data: { tileId },
    });

    // 不清除 selectedTileId，改用 pendingDiscardId 保持牌弹出
    set({ pendingDiscardId: tileId, selectedTileId: null, isMyTurn: false });
  },

  selectTile: (tileId: string | null) => {
    set({ selectedTileId: tileId });
  },

  sendReaction: (action: string, data?: any) => {
    wsService.send('reaction', { action, data });
    set({ reactionRequest: null });
  },

  clearReaction: () => {
    set({ reactionRequest: null });
  },
}));
