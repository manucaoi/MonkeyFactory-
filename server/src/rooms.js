import { randomUUID } from 'node:crypto';
import { SERVER_CONFIG } from './config.js';
import {
  createPlayerPhysicsState,
  enqueueValidatedInput,
  serializePlayerForSnapshot,
  stepPlayerPhysics,
} from './handPhysics.js';
import { distance, dot, normalize, sub } from './math.js';
import { createRoomMonsters, serializeMonsters, stepMonsters } from './monsters.js';
import { WorldColliders } from './worldColliders.js';

/**
 * Sala cross-play autoritativa.
 * Mantém loop físico fixo em 60 Hz, ring buffer para lag compensation
 * e broadcast de snapshots em 20 Hz para interpolação suave em Mobile e VR.
 */
export class GameRoom {
  constructor(code, store) {
    this.code = code;
    this.store = store;
    this.world = new WorldColliders();
    this.monsters = createRoomMonsters();
    this.players = new Map(); // playerId -> PlayerPhysicsState
    this.sockets = new Map(); // playerId -> WebSocket
    this.serverTick = 0;
    this.lastBroadcastTick = 0;
    this.snapshotHistory = []; // Ring buffer para rewind / lag compensation
    this.pendingEvents = [];
    this.createdAtMs = Date.now();
  }

  get playerCount() {
    return this.players.size;
  }

  addPlayer(playerId, ws, profile) {
    if (this.players.size >= SERVER_CONFIG.maxPlayersPerRoom) {
      return { ok: false, error: 'ROOM_FULL' };
    }
    const persisted = this.store.getOrCreateProfile(playerId, profile.displayName);
    const state = createPlayerPhysicsState(playerId, {
      displayName: profile.displayName || persisted.displayName,
      controlMode: profile.controlMode,
      skin: persisted.ownedSkins.includes(profile.skin) ? profile.skin : persisted.equippedSkin,
      hat: persisted.ownedHats.includes(profile.hat) ? profile.hat : persisted.equippedHat,
      equippedTool: persisted.ownedTools.includes(profile.equippedTool)
        ? profile.equippedTool
        : persisted.equippedTool,
    });

    this.players.set(playerId, state);
    this.sockets.set(playerId, ws);

    this.pendingEvents.push({
      type: 'PLAYER_JOIN',
      playerId,
      name: state.displayName,
      mode: state.controlMode,
    });

    return { ok: true, state, profile: persisted };
  }

  removePlayer(playerId) {
    const removed = this.players.delete(playerId);
    this.sockets.delete(playerId);
    if (removed) {
      this.pendingEvents.push({ type: 'PLAYER_LEAVE', playerId });
    }
  }

  handleHandInput(playerId, input, nowMs) {
    const player = this.players.get(playerId);
    if (!player) return { accepted: false, reason: 'PLAYER_NOT_FOUND' };
    return enqueueValidatedInput(player, input, nowMs);
  }

  /**
   * Valida e executa construção de parede defensiva com o martelo.
   * Adiciona colisor físico REAL no mundo do servidor imediatamente.
   */
  handleBuildWall(playerId, targetPos, nowMs) {
    const player = this.players.get(playerId);
    if (!player) return { ok: false, error: 'PLAYER_NOT_FOUND' };
    const profile = this.store.getOrCreateProfile(playerId);

    if (!profile.ownedTools.includes('build_hammer') && player.equippedTool !== 'build_hammer') {
      return { ok: false, error: 'HAMMER_REQUIRED' };
    }
    if (nowMs - player.lastWallBuildMs < SERVER_CONFIG.economy.wallCooldownMs) {
      return { ok: false, error: 'COOLDOWN' };
    }
    if (this.world.dynamicWalls.size >= SERVER_CONFIG.maxWallCountPerRoom) {
      return { ok: false, error: 'MAX_WALLS_REACHED' };
    }
    if (distance(player.pos, targetPos) > SERVER_CONFIG.economy.wallMaxDistance) {
      return { ok: false, error: 'OUT_OF_RANGE' };
    }

    const spend = this.store.spendCoins(playerId, SERVER_CONFIG.economy.wallCostCoins);
    if (!spend.ok) return spend;

    const wallSize = SERVER_CONFIG.economy.wallSize;
    const wall = {
      id: `wall_${randomUUID().slice(0, 8)}`,
      ownerId: playerId,
      x: targetPos.x,
      y: Math.max(targetPos.y, player.pos.y - 0.3),
      z: targetPos.z,
      hx: wallSize.x / 2,
      hy: wallSize.y / 2,
      hz: wallSize.z / 2,
      hp: 100,
      createdAtMs: nowMs,
    };

    this.world.addDefensiveWall(wall);
    player.lastWallBuildMs = nowMs;
    profile.wallsBuiltTotal += 1;

    this.pendingEvents.push({
      type: 'WALL_BUILT',
      wall: {
        id: wall.id,
        ownerId: playerId,
        p: [wall.x, wall.y, wall.z],
        s: [wallSize.x, wallSize.y, wallSize.z],
        hp: wall.hp,
      },
    });

    return { ok: true, wallId: wall.id, coins: spend.profile.coins };
  }

  /**
   * Valida disparo do Bastão de Atordoamento usando alcance e cone frontal no servidor.
   */
  handleStunPulse(playerId, nowMs) {
    const player = this.players.get(playerId);
    if (!player) return { ok: false, error: 'PLAYER_NOT_FOUND' };
    const profile = this.store.getOrCreateProfile(playerId);

    if (nowMs - player.lastStunMs < SERVER_CONFIG.economy.stunCooldownMs) {
      return { ok: false, error: 'COOLDOWN' };
    }
    player.lastStunMs = nowMs;

    const forward = {
      x: -Math.sin(player.headYaw),
      y: 0,
      z: -Math.cos(player.headYaw),
    };

    const stunnedIds = [];
    for (const m of this.monsters) {
      const dist = distance(player.pos, m.pos);
      if (dist > SERVER_CONFIG.economy.stunRange) continue;
      const toMonster = normalize(sub(m.pos, player.pos));
      const alignment = dot(forward, { x: toMonster.x, y: 0, z: toMonster.z });
      if (alignment >= SERVER_CONFIG.economy.stunCosineThreshold || dist < 2.2) {
        m.stunnedUntilMs = nowMs + SERVER_CONFIG.economy.stunDurationMs;
        m.state = 'STUNNED';
        stunnedIds.push(m.id);
        profile.monstersStunnedTotal += 1;
      }
    }

    this.pendingEvents.push({
      type: 'STUN_PULSE',
      playerId,
      stunnedIds,
    });
    return { ok: true, stunnedIds };
  }

  updateLoadout(playerId, { skin, hat, equippedTool }) {
    const player = this.players.get(playerId);
    if (!player) return null;
    const profile = this.store.getOrCreateProfile(playerId);

    if (skin && profile.ownedSkins.includes(skin)) {
      player.skin = skin;
      profile.equippedSkin = skin;
    }
    if (hat && profile.ownedHats.includes(hat)) {
      player.hat = hat;
      profile.equippedHat = hat;
    }
    if (equippedTool && profile.ownedTools.includes(equippedTool)) {
      player.equippedTool = equippedTool;
      profile.equippedTool = equippedTool;
    }
    return {
      skin: player.skin,
      hat: player.hat,
      equippedTool: player.equippedTool,
    };
  }

  /**
   * Avança 1 tick físico autoritativo (60 Hz).
   */
  tick(dt, nowMs) {
    this.serverTick += 1;
    this.world.updateCoins(nowMs);

    // 1. Física das mãos + IK de todos os jogadores (Mobile e VR unificados)
    for (const player of this.players.values()) {
      stepPlayerPhysics(player, this.world, dt);

      // Coleta autoritativa de moedas escondidas pelo mapa
      for (const coin of this.world.coins) {
        if (!coin.available) continue;
        if (distance(player.pos, coin) <= SERVER_CONFIG.economy.coinPickupRadius) {
          coin.available = false;
          coin.respawnAtMs = nowMs + SERVER_CONFIG.economy.coinRespawnMs;
          const updated = this.store.addCoins(player.id, coin.value);
          this.pendingEvents.push({
            type: 'COIN_COLLECTED',
            coinId: coin.id,
            playerId: player.id,
            value: coin.value,
            totalCoins: updated.coins,
          });
        }
      }
    }

    // 2. IA dos monstros autoritativa
    const monsterEvents = stepMonsters(this.monsters, this.players, this.world, dt, nowMs);
    for (const ev of monsterEvents) {
      this.pendingEvents.push(ev);
    }

    // 3. Armazena histórico compacto para rewind / lag compensation
    const maxHistoryFrames = Math.ceil(
      (SERVER_CONFIG.lagCompensationMaxMs / 1000) * SERVER_CONFIG.tickRateHz
    );
    this.snapshotHistory.push({
      tick: this.serverTick,
      timeMs: nowMs,
      positions: Array.from(this.players.values()).map((p) => ({
        id: p.id,
        pos: { ...p.pos },
        vel: { ...p.vel },
      })),
    });
    if (this.snapshotHistory.length > maxHistoryFrames) {
      this.snapshotHistory.shift();
    }
  }

  buildSnapshot(nowMs) {
    const players = Array.from(this.players.values()).map(serializePlayerForSnapshot);
    const coins = this.world.coins
      .filter((c) => c.available)
      .map((c) => ({ id: c.id, p: [c.x, c.y, c.z], v: c.value }));
    const events = this.pendingEvents.splice(0, this.pendingEvents.length);

    return {
      type: 'SNAPSHOT',
      room: this.code,
      tick: this.serverTick,
      serverTimeMs: nowMs,
      interpDelayMs: SERVER_CONFIG.interpolationDelayMs,
      players,
      monsters: serializeMonsters(this.monsters),
      walls: this.world.getDynamicWallsSnapshot(),
      coins,
      events,
    };
  }

  broadcastSnapshot(nowMs) {
    if (this.sockets.size === 0) return;
    const payload = JSON.stringify(this.buildSnapshot(nowMs));
    for (const [playerId, ws] of this.sockets.entries()) {
      if (ws.readyState === 1 /* OPEN */) {
        ws.send(payload);
      } else {
        this.removePlayer(playerId);
      }
    }
    this.lastBroadcastTick = this.serverTick;
  }

  getSummary() {
    let vrCount = 0;
    let mobileCount = 0;
    for (const p of this.players.values()) {
      if (p.controlMode === 'VR_OPENXR') vrCount += 1;
      else mobileCount += 1;
    }
    return {
      code: this.code,
      players: this.players.size,
      maxPlayers: SERVER_CONFIG.maxPlayersPerRoom,
      vrPlayers: vrCount,
      mobilePlayers: mobileCount,
      wallsBuilt: this.world.dynamicWalls.size,
      tick: this.serverTick,
    };
  }
}

export class RoomManager {
  constructor(store) {
    this.store = store;
    this.rooms = new Map();
    // Sala padrão sempre disponível para cross-play imediato
    this.getOrCreateRoom('FLORESTA-01');
  }

  getOrCreateRoom(code) {
    if (!this.rooms.has(code)) {
      if (this.rooms.size >= SERVER_CONFIG.maxRooms) {
        return null;
      }
      this.rooms.set(code, new GameRoom(code, this.store));
    }
    return this.rooms.get(code);
  }

  listRooms() {
    return Array.from(this.rooms.values()).map((r) => r.getSummary());
  }

  tickAll(dt, nowMs, shouldBroadcast) {
    for (const [code, room] of this.rooms.entries()) {
      if (room.playerCount === 0 && code !== 'FLORESTA-01') {
        // Limpa salas privadas vazias
        if (nowMs - room.createdAtMs > 60000) {
          this.rooms.delete(code);
        }
        continue;
      }
      room.tick(dt, nowMs);
      if (shouldBroadcast) {
        room.broadcastSnapshot(nowMs);
      }
    }
  }
}
