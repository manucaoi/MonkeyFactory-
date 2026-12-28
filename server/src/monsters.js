import { SERVER_CONFIG } from './config.js';
import { add, distance, normalize, packV3, round3, scale, sub, v3 } from './math.js';
import { sampleTerrainHeight } from './worldColliders.js';

/**
 * IA autoritativa de monstros (Sentinelas Sombrios / Guardião da Instalação).
 * Ciclo de estados: PATROL -> CHASE -> ATTACK -> STUNNED -> RETURN
 */
export function createRoomMonsters() {
  const spawns = [
    { id: 'sentinela_floresta', name: 'Sentinela da Mata', x: 18, z: -22, patrolRadius: 12, speed: 5.4, detectRange: 18 },
    { id: 'sombra_vilarejo', name: 'Sombra do Vilarejo', x: -6, z: 46, patrolRadius: 14, speed: 5.9, detectRange: 20 },
    { id: 'guardiao_lab', name: 'Guardião da Instalação', x: -46, z: 26, patrolRadius: 15, speed: 6.4, detectRange: 22 },
  ];

  return spawns.map((s) => {
    const y = sampleTerrainHeight(s.x, s.z) + 1.25;
    return {
      ...s,
      home: v3(s.x, y, s.z),
      pos: v3(s.x, y, s.z),
      yaw: 0,
      state: 'PATROL',
      targetPlayerId: null,
      patrolAngle: Math.random() * Math.PI * 2,
      stunnedUntilMs: 0,
      lastAttackMs: 0,
    };
  });
}

export function stepMonsters(monsters, players, world, dt, nowMs) {
  const events = [];
  const activePlayers = Array.from(players.values());

  for (const m of monsters) {
    if (nowMs < m.stunnedUntilMs) {
      m.state = 'STUNNED';
      continue;
    }

    // Procura o jogador mais próximo dentro do alcance de detecção
    let closest = null;
    let closestDist = Infinity;
    for (const p of activePlayers) {
      if (p.hp <= 0) continue;
      const d = distance(m.pos, p.pos);
      if (d < m.detectRange && d < closestDist) {
        closest = p;
        closestDist = d;
      }
    }

    if (closest) {
      m.state = closestDist < 2.25 ? 'ATTACK' : 'CHASE';
      m.targetPlayerId = closest.id;

      const dir = normalize(sub(closest.pos, m.pos));
      m.yaw = Math.atan2(dir.x, dir.z);

      if (m.state === 'CHASE') {
        const nextPos = add(m.pos, scale({ x: dir.x, y: 0, z: dir.z }, m.speed * dt));
        // Impede atravessar paredes defensivas construídas pelos jogadores
        const wallHits = world.collectSphereContacts(nextPos, 0.75).filter((c) => c.surfaceType === 'reinforced');
        if (wallHits.length === 0) {
          m.pos.x = nextPos.x;
          m.pos.z = nextPos.z;
        } else {
          // Golpeia a parede defensiva para proteger jogadores atrás dela
          const targetWall = Array.from(world.dynamicWalls.values()).find(
            (w) => distance(w, nextPos) < 3.4
          );
          if (targetWall && nowMs - m.lastAttackMs >= SERVER_CONFIG.economy.monsterAttackCooldownMs) {
            targetWall.hp -= 20;
            m.lastAttackMs = nowMs;
            if (targetWall.hp <= 0) {
              world.removeDefensiveWall(targetWall.id);
              events.push({ type: 'WALL_DESTROYED', wallId: targetWall.id });
            }
          }
        }
      } else if (nowMs - m.lastAttackMs >= SERVER_CONFIG.economy.monsterAttackCooldownMs) {
        m.lastAttackMs = nowMs;
        closest.hp = Math.max(0, closest.hp - SERVER_CONFIG.economy.monsterAttackDamage);
        // Knockback físico real no jogador!
        closest.vel = add(closest.vel, scale({ x: dir.x, y: 0.55, z: dir.z }, 11.5));
        events.push({
          type: 'MONSTER_HIT',
          monsterId: m.id,
          playerId: closest.id,
          hp: closest.hp,
        });
        if (closest.hp <= 0) {
          closest.pos = { ...SERVER_CONFIG.spawnPoint };
          closest.vel = v3(0, 0, 0);
          closest.hp = closest.maxHp;
          events.push({ type: 'PLAYER_RESPAWN', playerId: closest.id });
        }
      }
    } else {
      m.targetPlayerId = null;
      const distHome = distance(m.pos, m.home);
      if (distHome > m.patrolRadius + 4) {
        m.state = 'RETURN';
        const dir = normalize(sub(m.home, m.pos));
        m.yaw = Math.atan2(dir.x, dir.z);
        m.pos.x += dir.x * m.speed * 0.65 * dt;
        m.pos.z += dir.z * m.speed * 0.65 * dt;
      } else {
        m.state = 'PATROL';
        m.patrolAngle += dt * 0.45;
        const tx = m.home.x + Math.cos(m.patrolAngle) * m.patrolRadius * 0.7;
        const tz = m.home.z + Math.sin(m.patrolAngle) * m.patrolRadius * 0.7;
        const dir = normalize({ x: tx - m.pos.x, y: 0, z: tz - m.pos.z });
        m.yaw = Math.atan2(dir.x, dir.z);
        m.pos.x += dir.x * m.speed * 0.4 * dt;
        m.pos.z += dir.z * m.speed * 0.4 * dt;
      }
    }

    m.pos.y = sampleTerrainHeight(m.pos.x, m.pos.z) + 1.25;
  }

  return events;
}

export function serializeMonsters(monsters) {
  return monsters.map((m) => ({
    id: m.id,
    n: m.name,
    p: packV3(m.pos),
    yw: round3(m.yaw),
    st: m.state,
    tg: m.targetPlayerId,
  }));
}
