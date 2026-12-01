// ============================================================
// 反应管理器 - 处理吃碰杠胡
// ============================================================

import type { Tile } from '../../src/engine/types';

interface Player {
  id: string;
  name: string;
  seatIndex: number;
  isHuman: boolean;
  hand: Tile[];
  melds: any[];
  discards: Tile[];
  score: number;
  isDealer: boolean;
}

interface Reaction {
  playerId: string;
  playerSeat: number;
  type: 'chi' | 'pong' | 'kong' | 'hu' | 'pass';
  options?: any;
}

interface PendingReaction {
  playerId: string;
  playerSeat: number;
  possibleActions: string[];
}

export class ReactionManager {
  // 检测出牌后其他玩家可以做的反应
  detectReactions(
    discardedTile: Tile,
    discardPlayerSeat: number,
    players: Player[],
    fortuneTileType: any
  ): PendingReaction[] {
    const pendingReactions: PendingReaction[] = [];
    const nextSeat = (discardPlayerSeat + 1) % 4;

    for (const player of players) {
      if (player.seatIndex === discardPlayerSeat) continue; // 不能对自己出的牌反应

      const possibleActions: string[] = [];

      // 检测胡（所有玩家都可以胡）
      if (this.canHu(player.hand, discardedTile, player.melds, fortuneTileType)) {
        possibleActions.push('hu');
      }

      // 检测碰（所有玩家都可以碰）
      if (this.canPong(player.hand, discardedTile)) {
        possibleActions.push('pong');
      }

      // 检测杠（所有玩家都可以明杠）
      if (this.canKong(player.hand, discardedTile)) {
        possibleActions.push('kong');
      }

      // 检测吃（只有下家可以吃）
      if (player.seatIndex === nextSeat) {
        const chiOptions = this.getChiOptions(player.hand, discardedTile);
        if (chiOptions.length > 0) {
          possibleActions.push('chi');
        }
      }

      if (possibleActions.length > 0) {
        possibleActions.push('pass'); // 总是可以过
        pendingReactions.push({
          playerId: player.id,
          playerSeat: player.seatIndex,
          possibleActions,
        });
      }
    }

    return pendingReactions;
  }

  // 检测是否可以胡
  canHu(hand: Tile[], discardTile: Tile, melds: any[], fortuneTileType: any): boolean {
    // 简化版本：检查加上这张牌后是否能胡
    const testHand = [...hand, discardTile];
    return this.checkWin(testHand, melds, fortuneTileType);
  }

  // 检测是否可以碰
  canPong(hand: Tile[], discardTile: Tile): boolean {
    const count = hand.filter(t => this.isSameTileType(t, discardTile)).length;
    return count >= 2;
  }

  // 检测是否可以杠
  canKong(hand: Tile[], discardTile: Tile): boolean {
    const count = hand.filter(t => this.isSameTileType(t, discardTile)).length;
    return count >= 3;
  }

  // 获取吃牌选项
  getChiOptions(hand: Tile[], discardTile: Tile): Tile[][] {
    const options: Tile[][] = [];
    const tileType = discardTile.type;

    // 只有数牌可以吃
    if (!('suit' in tileType)) return [];

    const suit = tileType.suit;
    const rank = tileType.rank;

    // 检查三种吃法：左吃、中吃、右吃
    // 左吃：需要 rank-2, rank-1
    if (rank >= 3) {
      const t1 = hand.find(t => 'suit' in t.type && t.type.suit === suit && t.type.rank === rank - 2);
      const t2 = hand.find(t => 'suit' in t.type && t.type.suit === suit && t.type.rank === rank - 1);
      if (t1 && t2) {
        options.push([t1, t2]);
      }
    }

    // 中吃：需要 rank-1, rank+1
    if (rank >= 2 && rank <= 8) {
      const t1 = hand.find(t => 'suit' in t.type && t.type.suit === suit && t.type.rank === rank - 1);
      const t2 = hand.find(t => 'suit' in t.type && t.type.suit === suit && t.type.rank === rank + 1);
      if (t1 && t2) {
        options.push([t1, t2]);
      }
    }

    // 右吃：需要 rank+1, rank+2
    if (rank <= 7) {
      const t1 = hand.find(t => 'suit' in t.type && t.type.suit === suit && t.type.rank === rank + 1);
      const t2 = hand.find(t => 'suit' in t.type && t.type.suit === suit && t.type.rank === rank + 2);
      if (t1 && t2) {
        options.push([t1, t2]);
      }
    }

    return options;
  }

  // 简化的胡牌检测
  checkWin(hand: Tile[], melds: any[], fortuneTileType: any): boolean {
    // 简化版本：检查是否能组成4个面子+1个雀头
    // 这里只是简单检测，实际应该用更复杂的算法
    if (hand.length % 3 !== 2) return false;
    
    // 统计每种牌的数量
    const counts = new Map<string, number>();
    for (const tile of hand) {
      const key = this.getTileKey(tile);
      counts.set(key, (counts.get(key) || 0) + 1);
    }

    // 尝试找雀头
    for (const [key, count] of counts) {
      if (count >= 2) {
        const remaining = new Map(counts);
        remaining.set(key, count - 2);
        if (remaining.get(key) === 0) remaining.delete(key);
        
        // 检查剩余是否能组成面子
        if (this.canFormMelds(remaining, melds.length)) {
          return true;
        }
      }
    }

    return false;
  }

  // 检查是否能组成面子
  private canFormMelds(counts: Map<string, number>, existingMelds: number): boolean {
    if (counts.size === 0) return true;
    
    // 找到第一张牌
    const firstKey = counts.keys().next().value;
    if (!firstKey) return true;
    
    const count = counts.get(firstKey) || 0;
    
    // 尝试刻子
    if (count >= 3) {
      const remaining = new Map(counts);
      remaining.set(firstKey, count - 3);
      if (remaining.get(firstKey) === 0) remaining.delete(firstKey);
      if (this.canFormMelds(remaining, existingMelds)) return true;
    }
    
    // 尝试顺子（只有数牌）
    const parts = firstKey.split('-');
    if (parts.length === 2) {
      const suit = parts[0];
      const rank = parseInt(parts[1]);
      const key2 = `${suit}-${rank + 1}`;
      const key3 = `${suit}-${rank + 2}`;
      
      if (counts.has(key2) && counts.has(key3)) {
        const remaining = new Map(counts);
        remaining.set(firstKey, count - 1);
        if (remaining.get(firstKey) === 0) remaining.delete(firstKey);
        remaining.set(key2, (remaining.get(key2) || 0) - 1);
        if (remaining.get(key2) === 0) remaining.delete(key2);
        remaining.set(key3, (remaining.get(key3) || 0) - 1);
        if (remaining.get(key3) === 0) remaining.delete(key3);
        if (this.canFormMelds(remaining, existingMelds)) return true;
      }
    }
    
    return false;
  }

  // 获取牌的唯一标识
  private getTileKey(tile: Tile): string {
    const type = tile.type;
    if ('honor' in type) {
      return type.honor;
    }
    return `${type.suit}-${type.rank}`;
  }

  // 判断两张牌是否同类型
  private isSameTileType(tile1: Tile, tile2: Tile): boolean {
    return this.getTileKey(tile1) === this.getTileKey(tile2);
  }
}

export const reactionManager = new ReactionManager();
