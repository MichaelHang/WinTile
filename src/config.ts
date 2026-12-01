// ============================================================
// 游戏配置 - 功能开关
// ============================================================

export const config = {
  // 多人模式开关
  MULTIPLAYER_ENABLED: import.meta.env.VITE_MULTIPLAYER_ENABLED === 'true' || false,
  
  // WebSocket 服务器地址
  WS_SERVER_URL: import.meta.env.VITE_WS_SERVER_URL || 'ws://localhost:3001',
  
  // 房间设置
  ROOM: {
    MAX_PLAYERS: 4,
    MIN_PLAYERS_TO_START: 2,
    ROOM_CODE_LENGTH: 4,
  },
} as const;

export type Config = typeof config;
