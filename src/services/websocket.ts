// ============================================================
// WebSocket 客户端服务
// ============================================================

import { config } from '../config';

type MessageHandler = (type: string, payload: any) => void;

class WebSocketService {
  private ws: WebSocket | null = null;
  private handlers: Map<string, MessageHandler[]> = new Map();
  private reconnectAttempts = 0;
  private maxReconnectAttempts = 5;
  private reconnectTimeout: ReturnType<typeof setTimeout> | null = null;
  private playerId: string | null = null;
  private roomCode: string | null = null;

  // 连接服务器
  connect(url?: string): Promise<void> {
    return new Promise((resolve, reject) => {
      const wsUrl = url || config.WS_SERVER_URL;
      
      try {
        this.ws = new WebSocket(wsUrl);

        this.ws.onopen = () => {
          console.log('WebSocket 连接成功');
          this.reconnectAttempts = 0;
          this.emit('connected', {});
          resolve();
        };

        this.ws.onmessage = (event) => {
          try {
            const message = JSON.parse(event.data);
            this.handleMessage(message);
          } catch (err) {
            console.error('解析消息失败:', err);
          }
        };

        this.ws.onerror = (error) => {
          console.error('WebSocket 错误:', error);
          this.emit('error', { message: '连接失败' });
          reject(error);
        };

        this.ws.onclose = () => {
          console.log('WebSocket 连接关闭');
          this.emit('disconnected', {});
          this.tryReconnect();
        };
      } catch (err) {
        reject(err);
      }
    });
  }

  // 尝试重连
  private tryReconnect() {
    if (this.reconnectAttempts >= this.maxReconnectAttempts) {
      console.log('达到最大重连次数');
      return;
    }

    this.reconnectAttempts++;
    const delay = Math.min(1000 * Math.pow(2, this.reconnectAttempts), 30000);
    
    console.log(`${delay / 1000}秒后尝试第${this.reconnectAttempts}次重连`);
    
    this.reconnectTimeout = setTimeout(() => {
      this.connect().catch(() => {});
    }, delay);
  }

  // 断开连接
  disconnect() {
    if (this.reconnectTimeout) {
      clearTimeout(this.reconnectTimeout);
      this.reconnectTimeout = null;
    }
    
    if (this.ws) {
      this.ws.close();
      this.ws = null;
    }
    
    this.playerId = null;
    this.roomCode = null;
  }

  // 发送消息
  send(type: string, payload: any) {
    if (this.ws && this.ws.readyState === WebSocket.OPEN) {
      this.ws.send(JSON.stringify({ type, payload }));
    } else {
      console.error('WebSocket 未连接');
    }
  }

  // 处理接收到的消息
  private handleMessage(message: { type: string; payload: any }) {
    const { type, payload } = message;
    
    // 保存玩家ID和房间码
    if (type === 'room_info' && payload.playerId) {
      this.playerId = payload.playerId;
      this.roomCode = payload.code;
    }
    
    this.emit(type, payload);
  }

  // 注册消息处理器
  on(type: string, handler: MessageHandler) {
    if (!this.handlers.has(type)) {
      this.handlers.set(type, []);
    }
    this.handlers.get(type)!.push(handler);
  }

  // 移除消息处理器
  off(type: string, handler: MessageHandler) {
    const handlers = this.handlers.get(type);
    if (handlers) {
      const index = handlers.indexOf(handler);
      if (index > -1) {
        handlers.splice(index, 1);
      }
    }
  }

  // 触发事件
  private emit(type: string, payload: any) {
    const handlers = this.handlers.get(type);
    if (handlers) {
      handlers.forEach(handler => handler(type, payload));
    }
  }

  // 获取当前玩家ID
  getPlayerId(): string | null {
    return this.playerId;
  }

  // 获取当前房间码
  getRoomCode(): string | null {
    return this.roomCode;
  }

  // 是否已连接
  isConnected(): boolean {
    return this.ws?.readyState === WebSocket.OPEN;
  }

  // 房间操作
  createRoom(playerName: string) {
    this.send('create_room', { playerName });
  }

  joinRoom(roomCode: string, playerName: string) {
    this.send('join_room', { roomCode, playerName });
  }

  leaveRoom() {
    this.send('leave_room', {});
    this.playerId = null;
    this.roomCode = null;
  }

  selectSeat(seatIndex: number) {
    this.send('select_seat', { seatIndex });
  }

  ready() {
    this.send('ready', {});
  }

  unready() {
    this.send('unready', {});
  }

  startGame() {
    this.send('start_game', {});
  }

  // 游戏操作
  sendGameAction(action: any) {
    this.send('game_action', action);
  }
}

// 单例模式
export const wsService = new WebSocketService();
