import http from 'node:http';
import { randomUUID } from 'node:crypto';
import { WebSocketServer } from 'ws';
import { SERVER_CONFIG } from './config.js';
import { isFiniteV3 } from './math.js';
import { PlayerPersistenceStore } from './persistence.js';
import {
  parseClientMessage,
  sanitizeDisplayName,
  sanitizeHat,
  sanitizeMode,
  sanitizeRoomCode,
  sanitizeSkin,
  sanitizeTool,
  validateHandInputPacket,
} from './protocol.js';
import { RoomManager } from './rooms.js';

const store = new PlayerPersistenceStore();
const roomManager = new RoomManager(store);

// Servidor HTTP para health check, listagem de salas e manifesto do mundo
const httpServer = http.createServer((req, res) => {
  res.setHeader('Content-Type', 'application/json; charset=utf-8');
  res.setHeader('Access-Control-Allow-Origin', '*');

  const url = req.url || '/';
  if (url === '/health') {
    res.writeHead(200);
    res.end(
      JSON.stringify({
        status: 'ok',
        service: 'gilla-primo-authoritative-server',
        tickRateHz: SERVER_CONFIG.tickRateHz,
        snapshotRateHz: SERVER_CONFIG.snapshotRateHz,
        rooms: roomManager.rooms.size,
      })
    );
    return;
  }

  if (url === '/rooms') {
    res.writeHead(200);
    res.end(JSON.stringify({ rooms: roomManager.listRooms() }));
    return;
  }

  if (url === '/api/physics-config') {
    res.writeHead(200);
    res.end(
      JSON.stringify({
        physics: SERVER_CONFIG.physics,
        interpolationDelayMs: SERVER_CONFIG.interpolationDelayMs,
        tickRateHz: SERVER_CONFIG.tickRateHz,
        snapshotRateHz: SERVER_CONFIG.snapshotRateHz,
        shopCatalog: SERVER_CONFIG.shopCatalog,
      })
    );
    return;
  }

  res.writeHead(404);
  res.end(JSON.stringify({ error: 'NOT_FOUND' }));
});

const wss = new WebSocketServer({ server: httpServer, path: '/ws' });

wss.on('connection', (ws) => {
  let activePlayerId = null;
  let activeRoom = null;
  let lastPongMs = Date.now();

  ws.on('pong', () => {
    lastPongMs = Date.now();
  });

  ws.on('message', (buffer) => {
    const nowMs = Date.now();
    const parsed = parseClientMessage(buffer.toString('utf8'));
    if (!parsed.ok) {
      ws.send(JSON.stringify({ type: 'ERROR', error: parsed.error }));
      return;
    }

    const msg = parsed.msg;

    switch (msg.type) {
      case 'JOIN': {
        const playerId =
          typeof msg.playerId === 'string' && msg.playerId.length >= 3
            ? msg.playerId.slice(0, 64)
            : `g_${randomUUID().slice(0, 12)}`;
        const roomCode = sanitizeRoomCode(msg.roomCode);
        const room = roomManager.getOrCreateRoom(roomCode);
        if (!room) {
          ws.send(JSON.stringify({ type: 'ERROR', error: 'SERVER_ROOMS_FULL' }));
          return;
        }

        if (activeRoom && activePlayerId) {
          activeRoom.removePlayer(activePlayerId);
        }

        const result = room.addPlayer(playerId, ws, {
          displayName: sanitizeDisplayName(msg.displayName),
          controlMode: sanitizeMode(msg.controlMode),
          skin: sanitizeSkin(msg.skin),
          hat: sanitizeHat(msg.hat),
          equippedTool: sanitizeTool(msg.equippedTool),
        });

        if (!result.ok) {
          ws.send(JSON.stringify({ type: 'ERROR', error: result.error }));
          return;
        }

        activePlayerId = playerId;
        activeRoom = room;
        ws.send(
          JSON.stringify({
            type: 'WELCOME',
            playerId,
            roomCode: room.code,
            serverTimeMs: nowMs,
            tickRateHz: SERVER_CONFIG.tickRateHz,
            snapshotRateHz: SERVER_CONFIG.snapshotRateHz,
            interpolationDelayMs: SERVER_CONFIG.interpolationDelayMs,
            physics: SERVER_CONFIG.physics,
            worldManifest: room.world.getManifest(),
            profile: result.profile,
          })
        );
        break;
      }

      case 'HAND_INPUT': {
        if (!activeRoom || !activePlayerId) return;
        const input = validateHandInputPacket(msg);
        if (!input) {
          ws.send(JSON.stringify({ type: 'ERROR', error: 'INVALID_HAND_INPUT' }));
          return;
        }
        const status = activeRoom.handleHandInput(activePlayerId, input, nowMs);
        if (!status.accepted && status.reason === 'RATE_LIMIT') {
          ws.send(JSON.stringify({ type: 'WARN', code: 'RATE_LIMIT' }));
        }
        break;
      }

      case 'BUILD_WALL': {
        if (!activeRoom || !activePlayerId || !isFiniteV3(msg.position)) return;
        const res = activeRoom.handleBuildWall(activePlayerId, msg.position, nowMs);
        ws.send(JSON.stringify({ type: 'BUILD_WALL_RESULT', ...res }));
        break;
      }

      case 'STUN_PULSE': {
        if (!activeRoom || !activePlayerId) return;
        const res = activeRoom.handleStunPulse(activePlayerId, nowMs);
        ws.send(JSON.stringify({ type: 'STUN_PULSE_RESULT', ...res }));
        break;
      }

      case 'BUY_ITEM': {
        if (!activePlayerId) return;
        const res = store.purchaseItem(activePlayerId, msg.category, msg.itemId);
        ws.send(JSON.stringify({ type: 'BUY_RESULT', ...res }));
        break;
      }

      case 'EQUIP_LOADOUT': {
        if (!activeRoom || !activePlayerId) return;
        const equipped = activeRoom.updateLoadout(activePlayerId, {
          skin: msg.skin ? sanitizeSkin(msg.skin) : undefined,
          hat: msg.hat ? sanitizeHat(msg.hat) : undefined,
          equippedTool: msg.equippedTool ? sanitizeTool(msg.equippedTool) : undefined,
        });
        ws.send(JSON.stringify({ type: 'LOADOUT_UPDATED', equipped }));
        break;
      }

      case 'PING': {
        ws.send(
          JSON.stringify({
            type: 'PONG',
            clientTimeMs: msg.clientTimeMs || 0,
            serverTimeMs: nowMs,
          })
        );
        break;
      }

      default:
        ws.send(JSON.stringify({ type: 'ERROR', error: 'UNKNOWN_MESSAGE_TYPE' }));
    }
  });

  ws.on('close', () => {
    if (activeRoom && activePlayerId) {
      activeRoom.removePlayer(activePlayerId);
    }
  });

  const heartbeatTimer = setInterval(() => {
    if (Date.now() - lastPongMs > SERVER_CONFIG.heartbeatTimeoutMs) {
      ws.terminate();
      clearInterval(heartbeatTimer);
      return;
    }
    if (ws.readyState === 1) ws.ping();
  }, 5000);

  ws.on('close', () => clearInterval(heartbeatTimer));
});

// Loop autoritativo de passo fixo (60 Hz física, 20 Hz snapshots)
const FIXED_DT = 1 / SERVER_CONFIG.tickRateHz;
const BROADCAST_EVERY_TICKS = Math.max(
  1,
  Math.round(SERVER_CONFIG.tickRateHz / SERVER_CONFIG.snapshotRateHz)
);
let accumulator = 0;
let lastFrameMs = Date.now();
let ticksSinceBroadcast = 0;

const simLoop = setInterval(() => {
  const nowMs = Date.now();
  const frameDt = Math.min(SERVER_CONFIG.maxFrameDtSec, (nowMs - lastFrameMs) / 1000);
  lastFrameMs = nowMs;
  accumulator += frameDt;

  while (accumulator >= FIXED_DT) {
    accumulator -= FIXED_DT;
    ticksSinceBroadcast += 1;
    const shouldBroadcast = ticksSinceBroadcast >= BROADCAST_EVERY_TICKS;
    if (shouldBroadcast) ticksSinceBroadcast = 0;
    roomManager.tickAll(FIXED_DT, nowMs, shouldBroadcast);
  }
}, 8);

httpServer.listen(SERVER_CONFIG.port, SERVER_CONFIG.host, () => {
  console.log(
    `[Gilla Primo] Servidor autoritativo ativo em ws://${SERVER_CONFIG.host}:${SERVER_CONFIG.port}/ws (${SERVER_CONFIG.tickRateHz}Hz física / ${SERVER_CONFIG.snapshotRateHz}Hz snapshots)`
  );
});

process.on('SIGINT', () => {
  clearInterval(simLoop);
  wss.close();
  httpServer.close(() => process.exit(0));
});
