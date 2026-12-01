import { useEffect, useState } from 'react';
import { useMultiplayerGameStore } from '../../store/multiplayerGameStore';
import { GameTable } from '../Game/GameTable';
import { TileComponent } from '../Game/TileComponent';
import { WinScreen } from './WinScreen';
import { DrawScreen } from './DrawScreen';
import { useSettingsStore } from '../../store/settingsStore';
import { wsService } from '../../services/websocket';
import { checkWin } from '../../engine/win';

interface MultiplayerGameScreenProps {
  onBack: () => void;
}

function sortHand(hand: any[]) {
  return [...hand].sort((a, b) => {
    const aType = a.type;
    const bType = b.type;
    if ('honor' in aType && 'honor' in bType) return aType.honor.localeCompare(bType.honor);
    if ('honor' in aType) return 1;
    if ('honor' in bType) return -1;
    if ('suit' in aType && 'suit' in bType) {
      if (aType.suit !== bType.suit) return aType.suit.localeCompare(bType.suit);
      return aType.rank - bType.rank;
    }
    return 0;
  });
}

export function MultiplayerGameScreen({ onBack }: MultiplayerGameScreenProps) {
  const { settings } = useSettingsStore();
  const store = useMultiplayerGameStore();
  const { gameState, isMyTurn, selectedTileId, reactionRequest, lastDrawnTile, pendingDiscardId } = store;
  const [showChiOptions, setShowChiOptions] = useState(false);
  const [nextClicked, setNextClicked] = useState(false);

  useEffect(() => {
    store.initGame();
    return () => store.cleanup();
  }, []);

  // Reset nextClicked when a new round begins
  useEffect(() => {
    if (gameState && (gameState as any).phase !== 'finished' && (gameState as any).phase !== 'draw') {
      setNextClicked(false);
    }
  }, [(gameState as any)?.phase]);

  // 胡牌后显示 WinScreen
  if (gameState && (gameState as any).phase === 'finished') {
    const fakeState: any = {
      ...gameState,
      phase: 'declaring_win',
      lastWinnerIndex: (gameState as any).lastWinnerIndex ?? 0,
      lastWinResult: (gameState as any).lastWinResult ?? null,
      lastPayouts: (gameState as any).lastPayouts ?? [],
      players: gameState.players.map((p: any) => ({
        ...p,
        hand: p.hand || [],
        melds: p.melds || [],
        discards: p.discards || [],
      })),
      settings: {
        humanPlayerIndex: 0,
        aiDifficulty: settings.aiDifficulty,
        animationSpeed: settings.animationSpeed,
        baseScore: settings.baseScore,
        initialScore: settings.initialScore,
        soundEnabled: settings.soundEnabled,
        playerNames: settings.playerNames,
      },
      eventLog: [],
      winCounts: (gameState as any).winCounts || [0, 0, 0, 0],
    };
    const handleNext = () => {
      if (nextClicked) return;
      setNextClicked(true);
      wsService.send('game_action', { action: 'continue', data: {} });
    };
    return (
      <WinScreen
        gameState={fakeState}
        onNextRound={handleNext}
        onNewGame={onBack}
        isReady={nextClicked}
      />
    );
  }

  // 流局显示 DrawScreen
  if (gameState && (gameState as any).phase === 'draw') {
    const fakeState: any = {
      ...gameState,
      phase: 'round_over',
      players: gameState.players.map((p: any) => ({
        ...p,
        hand: p.hand || [],
        melds: p.melds || [],
        discards: p.discards || [],
      })),
      settings: {
        humanPlayerIndex: 0,
        aiDifficulty: settings.aiDifficulty,
        animationSpeed: settings.animationSpeed,
        baseScore: settings.baseScore,
        initialScore: settings.initialScore,
        soundEnabled: settings.soundEnabled,
        playerNames: settings.playerNames,
      },
      eventLog: [],
      winCounts: (gameState as any).winCounts || [0, 0, 0, 0],
    };
    const handleNext = () => {
      if (nextClicked) return;
      setNextClicked(true);
      wsService.send('game_action', { action: 'continue', data: {} });
    };
    return (
      <DrawScreen
        gameState={fakeState}
        onNextRound={handleNext}
        onNewGame={onBack}
        isReady={nextClicked}
      />
    );
  }

  if (!gameState) {
    return (
      <div className="h-screen w-screen flex items-center justify-center" style={{
        background: 'radial-gradient(ellipse at 50% 30%, #1a2744 0%, #0f1a2e 50%, #0a101f 100%)',
      }}>
        <div style={{ color: '#c9a94e', fontSize: '18px' }}>等待游戏开始...</div>
      </div>
    );
  }

  // 根据 myIndex 重新排列座位
  const myIdx = gameState.myIndex;
  const reorderedPlayers = [0, 1, 2, 3].map(offset => {
    const serverIdx = (myIdx + offset) % 4;
    const p = gameState.players[serverIdx];
    const isMe = offset === 0;
    const hand = isMe
      ? sortHand(p.hand || [])
      : Array.from({ length: p.handCount || 0 }, (_, i) => ({
          id: `hidden_${serverIdx}_${i}`,
          type: { honor: 'bai' } as any,
        }));
    return { ...p, hand, melds: p.melds || [], discards: p.discards || [] };
  });

  const convertedState: any = {
    ...gameState,
    phase: 'awaiting_discard',
    wall: Array.from({ length: gameState.wallCount || 0 }, (_, i) => ({ id: `wall_${i}`, type: { honor: 'bai' } })),
    deadWall: [],
    players: reorderedPlayers,
    currentPlayerIndex: (gameState.currentPlayerIndex - myIdx + 4) % 4,
    dealerIndex: (gameState.dealerIndex - myIdx + 4) % 4,
    settings: {
      humanPlayerIndex: 0,
      aiDifficulty: settings.aiDifficulty,
      animationSpeed: settings.animationSpeed,
      baseScore: settings.baseScore,
      initialScore: settings.initialScore,
      soundEnabled: settings.soundEnabled,
      playerNames: settings.playerNames,
    },
    pendingReactions: [],
    responders: [],
    eventLog: [],
    exposureCounts: {},
    currentRoundDiscards: [],
    passedReactions: {},
    piaoTracker: { active: false, playerIndex: -1, count: 0 },
    winCounts: [0, 0, 0, 0],
    drewFromWall: false,
    drewFromKong: false,
  };

  // 判断状态 — server auto-draws, so only discard is needed
  const canDiscard = isMyTurn && (gameState as any).waitingForDiscard;

  // 检测自摸胡 - 仅「刚摸牌(drewFromWall)」时才能自摸；吃/碰后必须打牌，不能自摸
  const canSelfHu = canDiscard && (gameState as any).drewFromWall && (() => {
    const myPlayer = gameState.players[gameState.myIndex];
    const fortuneTile = gameState.fortuneTile;
    if (!myPlayer || !fortuneTile) return false;
    const hand = myPlayer.hand || [];
    const melds = myPlayer.melds || [];
    // fortuneTile 可能是 Tile 或 TileType，统一取 type
    const fortuneType = 'type' in fortuneTile ? fortuneTile.type : fortuneTile;
    // 检查每张牌是否能胡（包括刚摸到的牌）
    for (const tile of hand) {
      const result = checkWin(hand, melds, tile, fortuneType as any, {
        fromDraw: true,
        fromDiscard: false,
      });
      if (result) return true;
    }
    return false;
  })();

  function handleTileClick(tileId: string) {
    if (canDiscard) {
      if (selectedTileId === tileId) {
        store.discardTile(tileId);
      } else {
        store.selectTile(tileId);
      }
    }
  }

  const dealerName = gameState?.players?.[gameState.dealerIndex]?.name || '';
  const laoCount = (gameState as any)?.laoCount || 1;

  return (
    <div className="h-screen w-screen flex flex-col">
      {/* Top status bar */}
      <div style={{
        background: '#0a1628', borderBottom: '1px solid rgba(201,169,78,0.15)',
        padding: '4px 12px', display: 'flex', alignItems: 'center', justifyContent: 'space-between',
        minHeight: '28px', flexShrink: 0,
      }}>
        <span style={{ fontSize: '13px', color: 'rgba(224,213,193,0.5)' }}>
          庄:{dealerName}  第{laoCount}老庄
        </span>
      </div>
      <div className="flex-1 min-h-0">
      <GameTable
        gameState={convertedState}
        selectedTileId={pendingDiscardId || selectedTileId}
        lastDrawnTile={lastDrawnTile}
        onTileClick={handleTileClick}
        onChi={() => {}}
        onPong={() => {}}
        onKong={() => {}}
        onHu={() => {}}
        onPass={() => {}}
        canSelfHu={false}
        onSelfHu={() => {}}
        anKongOptions={[]}
        jiaGangOptions={[]}
        onAnKong={() => {}}
        onJiaGang={() => {}}
        currentPlayerIndex={convertedState.currentPlayerIndex}
        drawDuration={300}
        discardDuration={300}
        reactionDuration={300}
      />

      {/* 出牌提示 */}
      {canDiscard && !canSelfHu && (
        <div style={{
          position: 'fixed', top: '50%', left: '50%', transform: 'translate(-50%, -50%)',
          pointerEvents: 'none',
        }}>
          <div style={{
            padding: '10px 20px', background: 'rgba(201,169,78,0.9)',
            color: '#0a1628', borderRadius: '8px', fontSize: '15px', fontWeight: 'bold',
          }}>请出牌</div>
        </div>
      )}

      {/* 加杠按钮 — shown during own discard phase when jia-gang is possible */}
      {canDiscard && (gameState as any).jiaGangOptions?.length > 0 && (
        <div style={{
          position: 'fixed', bottom: '160px', left: '50%', transform: 'translateX(-50%)',
          zIndex: 50, display: 'flex', gap: '12px',
        }}>
          {(gameState as any).jiaGangOptions.map((opt: any, i: number) => (
            <button key={i} onClick={() => {
              wsService.sendGameAction({ action: 'jiagang', data: { tileId: opt.tile.id } });
            }} style={{
              padding: '12px 24px',
              background: 'linear-gradient(135deg, #b45309, #d97706)',
              color: '#fff', border: 'none', borderRadius: '8px',
              fontSize: '18px', fontWeight: 'bold', cursor: 'pointer',
              boxShadow: '0 4px 12px rgba(180,83,9,0.5)',
            }}>加杠</button>
          ))}
        </div>
      )}

      {/* 自摸胡按钮 */}
      {canSelfHu && (
        <div style={{
          position: 'fixed', bottom: '120px', left: '50%', transform: 'translateX(-50%)',
          zIndex: 50, display: 'flex', gap: '12px',
        }}>
          <button onClick={() => store.sendReaction('hu')} style={{
            padding: '12px 32px',
            background: 'linear-gradient(135deg, #c41e3a, #e74c3c)',
            color: '#fff', border: 'none', borderRadius: '8px',
            fontSize: '18px', fontWeight: 'bold', cursor: 'pointer',
            boxShadow: '0 4px 12px rgba(196,30,58,0.5)',
          }}>自摸胡</button>
        </div>
      )}

      {/* 反应面板 */}
      {reactionRequest && (
        <div style={{
          position: 'fixed', bottom: '200px', left: '50%', transform: 'translateX(-50%)',
          zIndex: 50, display: 'flex', flexDirection: 'column', alignItems: 'center',
          gap: '12px', padding: '16px', background: 'rgba(10,22,40,0.95)',
          borderRadius: '12px', border: '1px solid rgba(201,169,78,0.5)',
        }}>
          <div style={{ color: '#c9a94e', fontSize: '14px', marginBottom: '4px' }}>有人打出了牌，请选择操作</div>
          <div style={{ display: 'flex', gap: '4px', marginBottom: '8px', padding: '8px',
            background: 'rgba(201,169,78,0.1)', borderRadius: '8px', alignItems: 'center', justifyContent: 'center',
          }}>
            <TileComponent tile={reactionRequest.tile} faceUp size="small" />
          </div>
          <div style={{ display: 'flex', gap: '12px' }}>
            {reactionRequest.possibleActions.includes('hu') && (
              <button onClick={() => store.sendReaction('hu')} style={{
                padding: '12px 24px', background: '#c41e3a', color: '#fff',
                border: 'none', borderRadius: '8px', fontSize: '18px', fontWeight: 'bold', cursor: 'pointer',
              }}>胡</button>
            )}
            {reactionRequest.possibleActions.includes('pong') && (
              <button onClick={() => store.sendReaction('pong')} style={{
                padding: '12px 24px', background: '#f59e0b', color: '#0a1628',
                border: 'none', borderRadius: '8px', fontSize: '18px', fontWeight: 'bold', cursor: 'pointer',
              }}>碰</button>
            )}
            {reactionRequest.possibleActions.includes('kong') && (
              <button onClick={() => store.sendReaction('kong')} style={{
                padding: '12px 24px', background: '#8b5cf6', color: '#fff',
                border: 'none', borderRadius: '8px', fontSize: '18px', fontWeight: 'bold', cursor: 'pointer',
              }}>杠</button>
            )}
            {reactionRequest.possibleActions.includes('chi') && (
              <button onClick={() => {
                if (reactionRequest.chiOptions && reactionRequest.chiOptions.length > 1) {
                  setShowChiOptions(true);
                } else {
                  store.sendReaction('chi', { optionIndex: 0 });
                }
              }} style={{
                padding: '12px 24px', background: '#10b981', color: '#0a1628',
                border: 'none', borderRadius: '8px', fontSize: '18px', fontWeight: 'bold', cursor: 'pointer',
              }}>吃</button>
            )}
            <button onClick={() => store.sendReaction('pass')} style={{
              padding: '12px 24px', background: 'rgba(255,255,255,0.1)',
              color: 'rgba(255,255,255,0.7)', border: '1px solid rgba(255,255,255,0.3)',
              borderRadius: '8px', fontSize: '18px', cursor: 'pointer',
            }}>过</button>
          </div>
        </div>
      )}

      {/* 吃牌选项面板 */}
      {showChiOptions && reactionRequest?.chiOptions && (
        <div style={{
          position: 'fixed', bottom: '280px', left: '50%', transform: 'translateX(-50%)',
          zIndex: 60, display: 'flex', flexDirection: 'column', alignItems: 'center',
          gap: '8px', padding: '16px', background: 'rgba(10,22,40,0.95)',
          borderRadius: '12px', border: '1px solid rgba(16,185,129,0.5)',
        }}>
          <div style={{ color: '#10b981', fontSize: '14px', marginBottom: '4px' }}>选择吃法</div>
          {reactionRequest.chiOptions.map((option: any, idx: number) => (
            <button key={idx} onClick={() => {
              store.sendReaction('chi', { optionIndex: idx });
              setShowChiOptions(false);
            }} style={{
              padding: '8px 20px', background: 'rgba(16,185,129,0.2)',
              color: '#10b981', border: '1px solid rgba(16,185,129,0.5)',
              borderRadius: '6px', fontSize: '14px', cursor: 'pointer',
            }}>
              {(option.tiles || option).map((t: any) => {
                const type = t.type || t;
                if ('suit' in type) return `${type.suit === 'wan' ? '万' : type.suit === 'tiao' ? '条' : '筒'}${type.rank}`;
                return type.honor || '?';
              }).join(' ')}
            </button>
          ))}
          <button onClick={() => setShowChiOptions(false)} style={{
            padding: '6px 16px', background: 'rgba(255,255,255,0.1)',
            color: 'rgba(255,255,255,0.5)', border: 'none',
            borderRadius: '4px', fontSize: '12px', cursor: 'pointer',
          }}>取消</button>
        </div>
      )}

      {/* 退出按钮 */}
      <button onClick={onBack} style={{
        position: 'fixed', top: '32px', left: '16px', padding: '8px 16px',
        background: 'rgba(0,0,0,0.5)', color: '#fff',
        border: '1px solid rgba(255,255,255,0.3)', borderRadius: '6px',
        cursor: 'pointer', fontSize: '14px', zIndex: 100,
      }}>退出游戏</button>
      </div>
    </div>
  );
}
