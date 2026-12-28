import {
  intersectSphereAABB,
  intersectSphereCylinder,
  normalize,
} from './math.js';

/**
 * Mapa gigante multi-bioma deterministicamente compartilhado entre servidor e clientes:
 *  - Floresta Central (clareira + árvores gigantes escaláveis)
 *  - Montanhas e Falésias Norte
 *  - Rio, Lago e Cachoeira Leste
 *  - Cavernas Cristalinas Oeste
 *  - Vilarejo Abandonado Sul
 *  - Instalação Misteriosa Sudoeste
 *  - Área Secreta Flutuante (acima da floresta)
 */
export function sampleTerrainHeight(x, z) {
  // Base suave de ondas orgânicas
  const rolling =
    Math.sin(x * 0.045) * Math.cos(z * 0.042) * 2.4 +
    Math.sin(x * 0.095 + 1.3) * Math.sin(z * 0.088 - 0.5) * 1.1;

  // Clareira plana ao redor do spawn (0, 0)
  const centerDist = Math.sqrt(x * x + z * z);
  const spawnFlatten = Math.min(1, Math.max(0, (centerDist - 8) / 14));
  let h = rolling * spawnFlatten;

  // Cadeia de montanhas ao Norte (z < -35)
  if (z < -28) {
    const northFactor = Math.min(1, (-z - 28) / 55);
    h += northFactor * northFactor * 18.0 + Math.sin(x * 0.12) * northFactor * 4.2;
  }

  // Bacia do lago / rio ao Leste (x entre 20 e 70)
  const lakeDist = Math.hypot(x - 42, z - 8);
  if (lakeDist < 22) {
    const depth = (1 - lakeDist / 22);
    h -= depth * depth * 3.8;
  }

  // Platô da cachoeira (x > 58)
  if (x > 52) {
    const cliff = Math.min(1, (x - 52) / 18);
    h += cliff * 14.5;
  }

  // Colina da instalação misteriosa (Sudoeste)
  const labDist = Math.hypot(x + 48, z - 38);
  if (labDist < 24) {
    const plateau = Math.min(1, Math.max(0, (24 - labDist) / 10));
    h = h * (1 - plateau) + 4.8 * plateau;
  }

  return h;
}

export function sampleTerrainNormal(x, z) {
  const eps = 0.35;
  const hL = sampleTerrainHeight(x - eps, z);
  const hR = sampleTerrainHeight(x + eps, z);
  const hD = sampleTerrainHeight(x, z - eps);
  const hU = sampleTerrainHeight(x, z + eps);
  return normalize({ x: hL - hR, y: 2 * eps, z: hD - hU });
}

export function getBiomeAt(x, z, y) {
  if (y > 16) return 'SECRET_FLOATING_RUINS';
  if (x < -30 && z < 10) return 'CRYSTAL_CAVES';
  if (x < -24 && z >= 10) return 'MYSTERY_FACILITY';
  if (z > 28) return 'ABANDONED_VILLAGE';
  if (x > 26 && Math.hypot(x - 42, z - 8) < 22) return 'LAKE_RIVER';
  if (x > 50) return 'WATERFALL_CLIFFS';
  if (z < -30) return 'MOUNTAINS';
  return 'EMERALD_FOREST';
}

export class WorldColliders {
  constructor() {
    this.boxes = [];
    this.cylinders = [];
    this.dynamicWalls = new Map(); // id -> wallBox
    this.coins = [];
    this._buildStaticWorld();
    this._buildCoinNodes();
  }

  _buildStaticWorld() {
    // Árvores gigantes escaláveis na Floresta
    const treeCoords = [
      [-10, -8, 1.05, 13],
      [11, -6, 1.15, 15],
      [-8, 12, 0.95, 11],
      [14, 14, 1.1, 14],
      [-22, 4, 1.2, 16],
      [2, -20, 1.3, 18],
      [-18, -22, 1.1, 14],
      [22, -18, 1.0, 13],
    ];
    for (let i = 0; i < treeCoords.length; i++) {
      const [x, z, r, height] = treeCoords[i];
      const base = sampleTerrainHeight(x, z);
      this.cylinders.push({
        id: `tree_${i}`,
        x,
        z,
        radius: r,
        yBase: base - 0.5,
        yTop: base + height,
        climbable: true,
        surfaceType: 'wood',
      });
      // Plataforma de copa escalável
      this.boxes.push({
        id: `canopy_${i}`,
        x,
        y: base + height + 0.45,
        z,
        hx: r * 3.1,
        hy: 0.45,
        hz: r * 3.1,
        climbable: true,
        surfaceType: 'foliage',
      });
    }

    // Paredes de escalada de treino próximas ao spawn (física Gorilla Tag)
    this.boxes.push(
      { id: 'climb_wall_1', x: -6, y: 3.2, z: -14, hx: 2.2, hy: 3.5, hz: 0.5, climbable: true, surfaceType: 'wood' },
      { id: 'climb_wall_2', x: -6, y: 3.2, z: -10.8, hx: 2.2, hy: 3.5, hz: 0.5, climbable: true, surfaceType: 'wood' },
      { id: 'bridge_1', x: 0, y: 6.2, z: -12.4, hx: 4.5, hy: 0.35, hz: 1.8, climbable: true, surfaceType: 'wood' },
      { id: 'rock_ramp_1', x: 9, y: 1.8, z: 3, hx: 2.8, hy: 1.8, hz: 2.8, climbable: true, surfaceType: 'stone' }
    );

    // Vilarejo Abandonado (Sul)
    const cabins = [
      [0, 38],
      [-12, 44],
      [14, 42],
      [2, 54],
    ];
    for (let i = 0; i < cabins.length; i++) {
      const [x, z] = cabins[i];
      const base = sampleTerrainHeight(x, z);
      this.boxes.push({
        id: `cabin_${i}`,
        x,
        y: base + 2.1,
        z,
        hx: 3.6,
        hy: 2.1,
        hz: 3.0,
        climbable: true,
        surfaceType: 'wood',
      });
    }

    // Instalação Misteriosa (Sudoeste)
    const labBase = sampleTerrainHeight(-48, 38);
    this.boxes.push(
      { id: 'lab_core', x: -48, y: labBase + 3.2, z: 38, hx: 6.5, hy: 3.2, hz: 5.5, climbable: true, surfaceType: 'metal' },
      { id: 'lab_tower', x: -42, y: labBase + 8.0, z: 34, hx: 2.0, hy: 8.0, hz: 2.0, climbable: true, surfaceType: 'metal' }
    );

    // Caverna / Arcos de rocha (Oeste)
    const caveBase = sampleTerrainHeight(-40, -14);
    this.boxes.push(
      { id: 'cave_pillar_l', x: -36, y: caveBase + 4.5, z: -18, hx: 2.4, hy: 4.5, hz: 2.4, climbable: true, surfaceType: 'stone' },
      { id: 'cave_pillar_r', x: -36, y: caveBase + 4.5, z: -10, hx: 2.4, hy: 4.5, hz: 2.4, climbable: true, surfaceType: 'stone' },
      { id: 'cave_roof', x: -42, y: caveBase + 9.2, z: -14, hx: 8.5, hy: 1.6, hz: 7.0, climbable: true, surfaceType: 'stone' }
    );

    // Área Secreta Flutuante (Ruínas Elevadas)
    this.boxes.push(
      { id: 'secret_island_1', x: 0, y: 20.5, z: -26, hx: 5.5, hy: 0.9, hz: 5.5, climbable: true, surfaceType: 'crystal' },
      { id: 'secret_island_2', x: 18, y: 23.0, z: -14, hx: 4.0, hy: 0.8, hz: 4.0, climbable: true, surfaceType: 'crystal' }
    );
  }

  _buildCoinNodes() {
    const spots = [
      [0, -12.4, 7.6, 5],
      [-6, -12.4, 4.6, 5],
      [9, 3, 4.5, 5],
      [11, -6, 16.5, 10],
      [-10, -8, 14.5, 10],
      [42, 8, 0.2, 12], // Lago
      [0, 38, 4.9, 8], // Vilarejo
      [-48, 38, 12.2, 15], // Instalação
      [-40, -14, 11.8, 15], // Caverna
      [0, -26, 22.8, 30], // Área Secreta
      [18, -14, 25.2, 40], // Área Secreta topo
    ];
    for (let i = 0; i < spots.length; i++) {
      const [x, z, y, value] = spots[i];
      this.coins.push({
        id: `coin_${i}`,
        x,
        y,
        z,
        value,
        available: true,
        respawnAtMs: 0,
      });
    }
  }

  addDefensiveWall(wall) {
    this.dynamicWalls.set(wall.id, {
      id: wall.id,
      ownerId: wall.ownerId,
      x: wall.x,
      y: wall.y,
      z: wall.z,
      hx: wall.hx,
      hy: wall.hy,
      hz: wall.hz,
      hp: wall.hp ?? 100,
      maxHp: 100,
      climbable: true,
      surfaceType: 'reinforced',
      createdAtMs: wall.createdAtMs,
    });
  }

  removeDefensiveWall(id) {
    return this.dynamicWalls.delete(id);
  }

  getDynamicWallsSnapshot() {
    return Array.from(this.dynamicWalls.values()).map((w) => ({
      id: w.id,
      ownerId: w.ownerId,
      p: [w.x, w.y, w.z],
      s: [w.hx * 2, w.hy * 2, w.hz * 2],
      hp: w.hp,
    }));
  }

  updateCoins(nowMs) {
    for (const c of this.coins) {
      if (!c.available && nowMs >= c.respawnAtMs) {
        c.available = true;
      }
    }
  }

  /**
   * Coleta todos os contatos de uma esfera contra terreno, estáticos e paredes defensivas.
   */
  collectSphereContacts(center, radius) {
    const contacts = [];

    // 1. Terreno heightfield
    const terrainY = sampleTerrainHeight(center.x, center.z);
    if (center.y - radius < terrainY) {
      const normal = sampleTerrainNormal(center.x, center.z);
      contacts.push({
        normal,
        penetration: terrainY - (center.y - radius),
        point: { x: center.x, y: terrainY, z: center.z },
        climbable: true,
        surfaceType: 'terrain',
      });
    }

    // 2. Estruturas estáticas (AABBs)
    for (let i = 0; i < this.boxes.length; i++) {
      const hit = intersectSphereAABB(center, radius, this.boxes[i]);
      if (hit) contacts.push(hit);
    }

    // 3. Árvores e troncos (Cilindros escaláveis)
    for (let i = 0; i < this.cylinders.length; i++) {
      const hit = intersectSphereCylinder(center, radius, this.cylinders[i]);
      if (hit) contacts.push(hit);
    }

    // 4. Paredes defensivas construídas pelos jogadores
    for (const wall of this.dynamicWalls.values()) {
      const hit = intersectSphereAABB(center, radius, wall);
      if (hit) contacts.push(hit);
    }

    return contacts;
  }

  getManifest() {
    return {
      staticBoxesCount: this.boxes.length,
      staticCylindersCount: this.cylinders.length,
      coinsCount: this.coins.length,
      biomes: [
        'EMERALD_FOREST',
        'MOUNTAINS',
        'LAKE_RIVER',
        'WATERFALL_CLIFFS',
        'CRYSTAL_CAVES',
        'ABANDONED_VILLAGE',
        'MYSTERY_FACILITY',
        'SECRET_FLOATING_RUINS',
      ],
    };
  }
}
