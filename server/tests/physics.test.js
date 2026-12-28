import test from 'node:test';
import assert from 'node:assert/strict';
import os from 'node:os';
import path from 'node:path';
import {
  createPlayerPhysicsState,
  enqueueValidatedInput,
  stepPlayerPhysics,
} from '../src/handPhysics.js';
import { WorldColliders } from '../src/worldColliders.js';
import { PlayerPersistenceStore } from '../src/persistence.js';
import { GameRoom } from '../src/rooms.js';
import { SERVER_CONFIG } from '../src/config.js';
import { distance } from '../src/math.js';

function createTempStore() {
  return new PlayerPersistenceStore(path.join(os.tmpdir(), `gilla-test-${Date.now()}-${Math.random()}`));
}

test('Empurrão físico da mão no chão impulsiona o tronco para cima', () => {
  const world = new WorldColliders();
  const player = createPlayerPhysicsState('p1', {
    displayName: 'TestGilla',
    controlMode: 'MOBILE_DUAL',
  });
  // Posiciona próximo ao solo da clareira (y ≈ 0)
  player.pos = { x: 0, y: 0.72, z: 0 };
  player.vel = { x: 0, y: 0, z: 0 };
  player.prevLeftHandWorld = { x: -0.35, y: 0.35, z: -0.25 };
  player.prevRightHandWorld = { x: 0.35, y: 0.35, z: -0.25 };

  // Mão empurra rapidamente para baixo atravessando o plano do solo
  enqueueValidatedInput(
    player,
    {
      seq: 1,
      headYaw: 0,
      headPitch: 0,
      leftHandLocal: { x: -0.02, y: -1.18, z: -0.25 },
      rightHandLocal: { x: 0.02, y: -0.3, z: -0.25 },
      grabLeft: false,
      grabRight: false,
      flashlightOn: false,
    },
    1000
  );

  const step = stepPlayerPhysics(player, world, 1 / 60);
  assert.ok(step.leftPush > 0, 'Deve gerar impulso real de contato na mão esquerda');
  assert.ok(player.vel.y > 0.5, `Velocidade vertical deveria subir após empurrar o chão (obteve ${player.vel.y})`);
  assert.ok(player.pos.y > 0.72, 'Tronco deve subir após o impulso da mão');
});

test('Anti-cheat limita alcance infinito do braço (long-arm hack)', () => {
  const player = createPlayerPhysicsState('cheater', {
    displayName: 'Hack',
    controlMode: 'VR_OPENXR',
  });

  enqueueValidatedInput(
    player,
    {
      seq: 1,
      headYaw: 0,
      headPitch: 0,
      leftHandLocal: { x: 0, y: -50, z: -50 },
      rightHandLocal: { x: 0, y: 0, z: 0 },
      grabLeft: false,
      grabRight: false,
      flashlightOn: false,
    },
    1000
  );

  const queued = player.queuedInputs[0];
  const dist = distance({ x: 0, y: 0, z: 0 }, queued.leftHandLocal);
  assert.ok(
    dist <= SERVER_CONFIG.physics.maxArmReach + 0.001,
    `Alcance deveria ser limitado a ${SERVER_CONFIG.physics.maxArmReach}, mas veio ${dist}`
  );
  assert.ok(player.violationScore > 0, 'Violação deve ser contabilizada pelo servidor');
});

test('Mobile e VR usam a mesma simulação física de mãos na mesma sala cross-play', () => {
  const store = createTempStore();
  const room = new GameRoom('CROSS-TEST', store);

  const fakeWs = { readyState: 1, send: () => {} };
  room.addPlayer('vr_user', fakeWs, { displayName: 'VRPlayer', controlMode: 'VR_OPENXR' });
  room.addPlayer('mob_user', fakeWs, { displayName: 'MobilePlayer', controlMode: 'MOBILE_DUAL' });

  const input = {
    seq: 1,
    headYaw: 0,
    headPitch: 0,
    leftHandLocal: { x: -0.2, y: -0.95, z: -0.35 },
    rightHandLocal: { x: 0.2, y: -0.95, z: -0.35 },
    grabLeft: false,
    grabRight: false,
    flashlightOn: false,
  };

  // Coloca ambos na mesma altura inicial
  room.players.get('vr_user').pos = { x: -2, y: 0.85, z: 0 };
  room.players.get('mob_user').pos = { x: 2, y: 0.85, z: 0 };

  room.handleHandInput('vr_user', input, 1000);
  room.handleHandInput('mob_user', input, 1000);
  room.tick(1 / 60, 1016);

  const snap = room.buildSnapshot(1016);
  assert.equal(snap.players.length, 2);
  const vr = snap.players.find((p) => p.id === 'vr_user');
  const mob = snap.players.find((p) => p.id === 'mob_user');

  assert.equal(vr.m, 'VR_OPENXR');
  assert.equal(mob.m, 'MOBILE_DUAL');
  assert.ok(Math.abs(vr.v[1] - mob.v[1]) < 0.05, 'VR e Mobile devem produzir a mesma resposta física');
});

test('Construção de parede defensiva consome moedas e cria colisor físico real', () => {
  const store = createTempStore();
  const room = new GameRoom('BUILD-TEST', store);
  const fakeWs = { readyState: 1, send: () => {} };

  room.addPlayer('builder', fakeWs, {
    displayName: 'Construtor',
    controlMode: 'MOBILE_DUAL',
  });
  // Compra o martelo
  const buy = store.purchaseItem('builder', 'tools', 'build_hammer');
  assert.equal(buy.ok, true);
  room.updateLoadout('builder', { equippedTool: 'build_hammer' });

  const coinsBefore = store.getOrCreateProfile('builder').coins;
  const built = room.handleBuildWall('builder', { x: 0, y: 1.8, z: -2.4 }, 5000);
  assert.equal(built.ok, true);
  assert.equal(
    built.coins,
    coinsBefore - SERVER_CONFIG.economy.wallCostCoins,
    'Deve descontar o custo exato da parede'
  );
  assert.equal(room.world.dynamicWalls.size, 1);

  const hits = room.world.collectSphereContacts({ x: 0, y: 1.8, z: -2.4 }, 0.3);
  assert.ok(
    hits.some((h) => h.surfaceType === 'reinforced'),
    'A parede defensiva deve virar colisor físico real escalável'
  );
});

test('Bastão de atordoamento paralisa monstros no cone frontal', () => {
  const store = createTempStore();
  const room = new GameRoom('STUN-TEST', store);
  const fakeWs = { readyState: 1, send: () => {} };
  room.addPlayer('hunter', fakeWs, { displayName: 'Hunter', controlMode: 'MOBILE_CONV' });

  const player = room.players.get('hunter');
  const monster = room.monsters[0];
  player.pos = { x: monster.pos.x, y: monster.pos.y, z: monster.pos.z + 3.0 };
  player.headYaw = 0; // Olhando para -Z, direto no monstro

  const res = room.handleStunPulse('hunter', 10000);
  assert.equal(res.ok, true);
  assert.ok(res.stunnedIds.includes(monster.id));
  assert.equal(monster.state, 'STUNNED');
});
