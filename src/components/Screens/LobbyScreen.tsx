import { useState, useEffect } from 'react';
import { useSettingsStore } from '../../store/settingsStore';
import { useMultiplayerStore } from '../../store/multiplayerStore';
import { playClick } from '../../audio/soundManager';

interface LobbyScreenProps {
  onBack: () => void;
  onStartGame: (players: { id: string; name: string; seatIndex: number; isHuman: boolean }[]) => void;
}

export function LobbyScreen({ onBack, onStartGame }: LobbyScreenProps) {
  const { settings } = useSettingsStore();
  const {
    isConnected,
    isConnecting,
    roomInfo,
    playerId,
    isGameStarted,
    gamePlayers,
    error,
    connect,
    disconnect,
    createRoom,
    joinRoom,
    leaveRoom,
    selectSeat,
    toggleReady,
    startGame,
    clearError,
  } = useMultiplayerStore();

  const [view, setView] = useState<'menu' | 'create' | 'join' | 'room'>('menu');
  const [inputCode, setInputCode] = useState('');
  const [playerName, setPlayerName] = useState(settings.playerNames.human);
  const [connectionAttempted, setConnectionAttempted] = useState(false);

  // 连接服务器 - 只在用户操作时连接，不在组件挂载时连接
  const ensureConnected = async () => {
    if (!isConnected && !isConnecting) {
      setConnectionAttempted(true);
      await connect();
    }
  };

  // 游戏开始时回调
  useEffect(() => {
    if (isGameStarted && gamePlayers.length > 0) {
      onStartGame(gamePlayers);
    }
  }, [isGameStarted, gamePlayers, onStartGame]);

  // 清除错误
  useEffect(() => {
    if (error) {
      const timer = setTimeout(clearError, 3000);
      return () => clearTimeout(timer);
    }
  }, [error, clearError]);

  // 进入房间后切换视图
  useEffect(() => {
    if (roomInfo) {
      setView('room');
    }
  }, [roomInfo]);

  // 创建房间 - 直接创建
  const handleCreateRoom = async () => {
    if (!playerName.trim()) return;
    playClick();
    await ensureConnected();
    // 延迟一下确保连接成功，然后直接创建
    setTimeout(() => {
      createRoom(playerName);
    }, 100);
  };

  // 加入房间
  const handleJoinRoom = async () => {
    if (!playerName.trim() || inputCode.length !== 4) return;
    playClick();
    await ensureConnected();
    setTimeout(() => {
      joinRoom(inputCode, playerName);
    }, 100);
  };

  // 选择座位
  const handleSelectSeat = (seatIndex: number) => {
    playClick();
    selectSeat(seatIndex);
  };

  // 准备/取消准备
  const handleToggleReady = () => {
    playClick();
    toggleReady();
  };

  // 开始游戏
  const handleStartGame = () => {
    playClick();
    startGame();
  };

  // 离开房间
  const handleLeaveRoom = () => {
    playClick();
    leaveRoom();
    setView('menu');
  };

  // 返回
  const handleBack = () => {
    playClick();
    disconnect();
    onBack();
  };

  // 获取当前玩家
  const currentPlayer = roomInfo?.players.find(p => p.id === playerId);
  const isHost = currentPlayer?.isHost || false;
  const isReady = currentPlayer?.isReady || false;
  const canStart = isHost && isReady && (roomInfo?.players.length || 0) >= 2;

  // 座位渲染
  const renderSeats = () => {
    const seats = [0, 1, 2, 3];
    const seatLabels = ['东', '南', '西', '北'];

    return (
      <div style={{
        display: 'grid',
        gridTemplateColumns: 'repeat(2, 1fr)',
        gap: '16px',
        maxWidth: '400px',
        margin: '0 auto',
      }}>
        {seats.map((seatIndex) => {
          const player = roomInfo?.players.find(p => p.seatIndex === seatIndex);
          const isCurrentPlayer = player?.id === playerId;

          return (
            <div
              key={seatIndex}
              onClick={() => !player && handleSelectSeat(seatIndex)}
              style={{
                padding: '20px',
                borderRadius: '12px',
                border: `2px solid ${player ? (isCurrentPlayer ? '#c9a94e' : 'rgba(201,169,78,0.3)') : 'rgba(255,255,255,0.1)'}`,
                background: player ? (isCurrentPlayer ? 'rgba(201,169,78,0.1)' : 'rgba(10,22,40,0.8)') : 'rgba(255,255,255,0.05)',
                cursor: player ? 'default' : 'pointer',
                textAlign: 'center',
                transition: 'all 0.2s',
              }}
            >
              <div style={{ fontSize: '14px', color: '#c9a94e', marginBottom: '8px' }}>
                {seatLabels[seatIndex]}位
              </div>
              {player ? (
                <>
                  <div style={{ fontSize: '16px', fontWeight: 'bold', color: '#fff' }}>
                    {player.name}
                    {player.isHost && ' 👑'}
                  </div>
                  <div style={{ 
                    fontSize: '12px', 
                    color: player.isReady ? '#4ade80' : '#f59e0b',
                    marginTop: '4px' 
                  }}>
                    {player.isReady ? '已准备' : '未准备'}
                  </div>
                </>
              ) : (
                <div style={{ fontSize: '14px', color: 'rgba(255,255,255,0.3)' }}>
                  点击坐下
                </div>
              )}
            </div>
          );
        })}
      </div>
    );
  };

  // 菜单视图
  if (view === 'menu') {
    return (
      <div className="h-screen w-screen flex flex-col items-center justify-center" style={{
        background: 'radial-gradient(ellipse at 50% 30%, #1a2744 0%, #0f1a2e 50%, #0a101f 100%)',
      }}>
        <div className="relative z-10 flex flex-col items-center gap-6">
          <h1 style={{
            fontSize: '36px',
            fontWeight: 'bold',
            color: '#c9a94e',
            fontFamily: "'Noto Serif SC', serif",
          }}>
            多人游戏
          </h1>

          {isConnecting && (
            <div style={{ color: '#f59e0b', fontSize: '14px' }}>
              连接中...
            </div>
          )}

          <div style={{ display: 'flex', flexDirection: 'column', gap: '16px', width: '280px' }}>
            <div>
              <label style={{ fontSize: '12px', color: '#c9a94e', marginBottom: '8px', display: 'block' }}>
                你的昵称
              </label>
              <input
                type="text"
                value={playerName}
                onChange={(e) => setPlayerName(e.target.value)}
                maxLength={8}
                style={{
                  width: '100%',
                  padding: '12px',
                  fontSize: '16px',
                  borderRadius: '8px',
                  border: '1px solid rgba(201,169,78,0.4)',
                  background: 'rgba(10,22,40,0.8)',
                  color: '#fff',
                  outline: 'none',
                  boxSizing: 'border-box',
                }}
              />
            </div>

            <button
              onClick={handleCreateRoom}
              disabled={!playerName.trim() || isConnecting}
              style={{
                padding: '16px',
                fontSize: '18px',
                fontWeight: 'bold',
                borderRadius: '10px',
                background: (playerName.trim() && !isConnecting)
                  ? 'linear-gradient(135deg, #c9a94e 0%, #e8d48b 50%, #c9a94e 100%)'
                  : 'rgba(255,255,255,0.1)',
                color: (playerName.trim() && !isConnecting) ? '#0a1628' : 'rgba(255,255,255,0.3)',
                border: 'none',
                cursor: (playerName.trim() && !isConnecting) ? 'pointer' : 'not-allowed',
              }}
            >
              {isConnecting ? '连接中...' : '创建房间'}
            </button>

            <button
              onClick={() => { playClick(); setView('join'); }}
              disabled={!playerName.trim()}
              style={{
                padding: '16px',
                fontSize: '18px',
                fontWeight: 'bold',
                borderRadius: '10px',
                background: playerName.trim()
                  ? 'rgba(201,169,78,0.2)'
                  : 'rgba(255,255,255,0.1)',
                color: playerName.trim() ? '#c9a94e' : 'rgba(255,255,255,0.3)',
                border: '1px solid rgba(201,169,78,0.4)',
                cursor: playerName.trim() ? 'pointer' : 'not-allowed',
              }}
            >
              加入房间
            </button>

            <button
              onClick={handleBack}
              style={{
                padding: '12px',
                fontSize: '14px',
                borderRadius: '8px',
                background: 'transparent',
                color: 'rgba(255,255,255,0.5)',
                border: '1px solid rgba(255,255,255,0.2)',
                cursor: 'pointer',
              }}
            >
              返回
            </button>
          </div>

          {connectionAttempted && !isConnected && !isConnecting && (
            <div style={{ color: '#ef4444', fontSize: '14px', marginTop: '8px' }}>
              无法连接服务器，请确认服务器已启动
            </div>
          )}

          {error && (
            <div style={{ color: '#ef4444', fontSize: '14px', marginTop: '8px' }}>{error}</div>
          )}
        </div>
      </div>
    );
  }

  // 加入房间视图
  if (view === 'join') {
    return (
      <div className="h-screen w-screen flex flex-col items-center justify-center" style={{
        background: 'radial-gradient(ellipse at 50% 30%, #1a2744 0%, #0f1a2e 50%, #0a101f 100%)',
      }}>
        <div className="relative z-10 flex flex-col items-center gap-6" style={{ width: '320px' }}>
          <h2 style={{ fontSize: '24px', color: '#c9a94e' }}>加入房间</h2>

          <div style={{ width: '100%' }}>
            <label style={{ fontSize: '12px', color: '#c9a94e', marginBottom: '8px', display: 'block' }}>
              房间码（4位数字）
            </label>
            <input
              type="text"
              value={inputCode}
              onChange={(e) => setInputCode(e.target.value.replace(/\D/g, '').slice(0, 4))}
              placeholder="输入房间码"
              maxLength={4}
              style={{
                width: '100%',
                padding: '12px',
                fontSize: '24px',
                letterSpacing: '8px',
                textAlign: 'center',
                borderRadius: '8px',
                border: '1px solid rgba(201,169,78,0.4)',
                background: 'rgba(10,22,40,0.8)',
                color: '#fff',
                outline: 'none',
                boxSizing: 'border-box',
              }}
            />
          </div>

          <button
            onClick={handleJoinRoom}
            disabled={!playerName.trim() || inputCode.length !== 4 || isConnecting}
            style={{
              width: '100%',
              padding: '14px',
              fontSize: '16px',
              fontWeight: 'bold',
              borderRadius: '8px',
              background: (playerName.trim() && inputCode.length === 4 && !isConnecting)
                ? 'linear-gradient(135deg, #c9a94e 0%, #e8d48b 50%, #c9a94e 100%)'
                : 'rgba(255,255,255,0.1)',
              color: (playerName.trim() && inputCode.length === 4 && !isConnecting) ? '#0a1628' : 'rgba(255,255,255,0.3)',
              border: 'none',
              cursor: (playerName.trim() && inputCode.length === 4 && !isConnecting) ? 'pointer' : 'not-allowed',
            }}
          >
            加入
          </button>

          <button
            onClick={() => { playClick(); setView('menu'); }}
            style={{
              padding: '8px 16px',
              fontSize: '14px',
              background: 'transparent',
              color: 'rgba(255,255,255,0.5)',
              border: 'none',
              cursor: 'pointer',
            }}
          >
            返回
          </button>

          {error && (
            <div style={{ color: '#ef4444', fontSize: '14px' }}>{error}</div>
          )}
        </div>
      </div>
    );
  }

  // 房间视图
  return (
    <div className="h-screen w-screen flex flex-col items-center justify-center" style={{
      background: 'radial-gradient(ellipse at 50% 30%, #1a2744 0%, #0f1a2e 50%, #0a101f 100%)',
    }}>
      <div className="relative z-10 flex flex-col items-center gap-6" style={{ width: '500px' }}>
        {/* 房间信息 */}
        <div style={{
          width: '100%',
          padding: '16px',
          borderRadius: '12px',
          background: 'rgba(10,22,40,0.8)',
          border: '1px solid rgba(201,169,78,0.3)',
          textAlign: 'center',
        }}>
          <div style={{ fontSize: '12px', color: 'rgba(255,255,255,0.5)', marginBottom: '4px' }}>
            房间码
          </div>
          <div style={{ 
            fontSize: '36px', 
            fontWeight: 'bold', 
            color: '#c9a94e',
            letterSpacing: '12px',
          }}>
            {roomInfo?.code || '----'}
          </div>
          <div style={{ fontSize: '12px', color: 'rgba(255,255,255,0.3)', marginTop: '8px' }}>
            分享此房间码给朋友加入
          </div>
        </div>

        {/* 座位 */}
        {renderSeats()}

        {/* 状态信息 */}
        <div style={{ fontSize: '14px', color: 'rgba(255,255,255,0.5)' }}>
          {roomInfo?.players.length || 0}/4 人
          {(roomInfo?.players.length || 0) >= 4 && ' - 人满自动开始'}
        </div>

        {/* 操作按钮 */}
        <div style={{ display: 'flex', gap: '16px' }}>
          {/* 准备按钮 - 所有玩家显示 */}
          <button
            onClick={handleToggleReady}
            style={{
              padding: '12px 32px',
              fontSize: '16px',
              fontWeight: 'bold',
              borderRadius: '8px',
              background: isReady 
                ? 'rgba(239,68,68,0.2)' 
                : 'linear-gradient(135deg, #c9a94e 0%, #e8d48b 50%, #c9a94e 100%)',
              color: isReady ? '#ef4444' : '#0a1628',
              border: isReady ? '1px solid #ef4444' : 'none',
              cursor: 'pointer',
            }}
          >
            {isReady ? '取消准备' : '准备'}
          </button>

          {/* 房主显示开始按钮 */}
          {isHost && (
            <button
              onClick={handleStartGame}
              disabled={!canStart}
              style={{
                padding: '12px 32px',
                fontSize: '16px',
                fontWeight: 'bold',
                borderRadius: '8px',
                background: canStart
                  ? 'linear-gradient(135deg, #c9a94e 0%, #e8d48b 50%, #c9a94e 100%)'
                  : 'rgba(255,255,255,0.1)',
                color: canStart ? '#0a1628' : 'rgba(255,255,255,0.3)',
                border: 'none',
                cursor: canStart ? 'pointer' : 'not-allowed',
              }}
            >
              开始游戏
            </button>
          )}

          <button
            onClick={handleLeaveRoom}
            style={{
              padding: '12px 24px',
              fontSize: '14px',
              borderRadius: '8px',
              background: 'transparent',
              color: 'rgba(255,255,255,0.5)',
              border: '1px solid rgba(255,255,255,0.2)',
              cursor: 'pointer',
            }}
          >
            离开
          </button>
        </div>

        {error && (
          <div style={{ color: '#ef4444', fontSize: '14px' }}>{error}</div>
        )}
      </div>
    </div>
  );
}
