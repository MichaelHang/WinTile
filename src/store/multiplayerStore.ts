// ============================================================
// 多人游戏状态管理
// ============================================================

import { create } from 'zustand';
import { wsService } from '../services/websocket';

// 类型定义
export interface MultiplayerPlayer {
  id: string;
  name: string;
  seatIndex: number;
  isReady: boolean;
  isHost: boolean;
}

export interface RoomInfo {
  code: string;
  players: MultiplayerPlayer[];
  gameState: 'waiting' | 'playing' | 'finished';
  hostId: string;
}

interface MultiplayerState {
  // 连接状态
  isConnected: boolean;
  isConnecting: boolean;
  
  // 房间信息
  roomInfo: RoomInfo | null;
  playerId: string | null;
  
  // 游戏状态
  isGameStarted: boolean;
  gamePlayers: { id: string; name: string; seatIndex: number; isHuman: boolean }[];
  
  // 错误信息
  error: string | null;
  
  // 操作
  connect: () => Promise<void>;
  disconnect: () => void;
  createRoom: (playerName: string) => void;
  joinRoom: (roomCode: string, playerName: string) => void;
  leaveRoom: () => void;
  selectSeat: (seatIndex: number) => void;
  toggleReady: () => void;
  startGame: () => void;
  clearError: () => void;
}

export const useMultiplayerStore = create<MultiplayerState>((set, get) => ({
  // 初始状态
  isConnected: false,
  isConnecting: false,
  roomInfo: null,
  playerId: null,
  isGameStarted: false,
  gamePlayers: [],
  error: null,

  // 连接服务器
  connect: async () => {
    if (get().isConnected || get().isConnecting) return;
    
    set({ isConnecting: true, error: null });
    
    try {
      // 注册消息处理器
      wsService.on('room_info', (_type, payload) => {
        set({
          roomInfo: {
            code: payload.code,
            players: payload.players,
            gameState: payload.gameState,
            hostId: payload.hostId,
          },
          playerId: payload.playerId || get().playerId,
        });
      });

      wsService.on('player_joined', (_type, payload) => {
        const { roomInfo } = get();
        if (roomInfo) {
          set({
            roomInfo: {
              ...roomInfo,
              players: [...roomInfo.players, payload.player],
            },
          });
        }
      });

      wsService.on('player_left', (_type, payload) => {
        const { roomInfo } = get();
        if (roomInfo) {
          set({
            roomInfo: {
              ...roomInfo,
              players: roomInfo.players.filter(p => p.id !== payload.playerId),
            },
          });
        }
      });

      wsService.on('player_ready', (_type, payload) => {
        const { roomInfo } = get();
        if (roomInfo) {
          set({
            roomInfo: {
              ...roomInfo,
              players: roomInfo.players.map(p =>
                p.id === payload.playerId ? { ...p, isReady: payload.isReady } : p
              ),
            },
          });
        }
      });

      wsService.on('game_started', (_type, payload) => {
        set({
          isGameStarted: true,
          gamePlayers: payload.players,
        });
      });

      wsService.on('error', (_type, payload) => {
        set({ error: payload.message });
      });

      wsService.on('connected', () => {
        set({ isConnected: true, isConnecting: false });
      });

      wsService.on('disconnected', () => {
        set({ isConnected: false, isConnecting: false });
      });

      await wsService.connect();
    } catch (err) {
      set({ 
        isConnecting: false, 
        error: '连接服务器失败',
        isConnected: false,
      });
    }
  },

  // 断开连接
  disconnect: () => {
    wsService.disconnect();
    set({
      isConnected: false,
      isConnecting: false,
      roomInfo: null,
      playerId: null,
      isGameStarted: false,
      gamePlayers: [],
    });
  },

  // 创建房间
  createRoom: (playerName: string) => {
    wsService.createRoom(playerName);
  },

  // 加入房间
  joinRoom: (roomCode: string, playerName: string) => {
    wsService.joinRoom(roomCode, playerName);
  },

  // 离开房间
  leaveRoom: () => {
    wsService.leaveRoom();
    set({
      roomInfo: null,
      playerId: null,
      isGameStarted: false,
      gamePlayers: [],
    });
  },

  // 选择座位
  selectSeat: (seatIndex: number) => {
    wsService.selectSeat(seatIndex);
  },

  // 准备/取消准备
  toggleReady: () => {
    const { roomInfo, playerId } = get();
    if (!roomInfo || !playerId) return;

    const player = roomInfo.players.find(p => p.id === playerId);
    if (player?.isReady) {
      wsService.unready();
    } else {
      wsService.ready();
    }
  },

  // 开始游戏
  startGame: () => {
    wsService.startGame();
  },

  // 清除错误
  clearError: () => {
    set({ error: null });
  },
}));
