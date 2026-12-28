/**
 * Configuração autoritativa do servidor Gilla Primo.
 * Os mesmos valores físicos devem ser espelhados no cliente Android/VR
 * para predição do lado do cliente (client-side prediction) e reconciliação exata.
 */
export const SERVER_CONFIG = Object.freeze({
  port: Number(process.env.PORT || 8080),
  host: process.env.HOST || '0.0.0.0',

  // Loops de simulação e rede
  tickRateHz: 60, // Física fixa em 60 Hz (dt ≈ 16.66ms)
  snapshotRateHz: 20, // Broadcast de snapshots em 20 Hz (50ms)
  maxFrameDtSec: 0.05, // Clampa spikes de CPU
  interpolationDelayMs: 100, // Delay padrão recomendado aos clientes
  lagCompensationMaxMs: 250, // Histórico mantido no servidor para rewind

  // Salas e limites
  maxPlayersPerRoom: 16,
  maxRooms: 64,
  maxInputsPerSecond: 90, // Proteção contra flood / speed-hack de pacotes
  heartbeatTimeoutMs: 15000,
  maxWallCountPerRoom: 64,

  // Mundo aberto (em metros)
  worldHalfSize: 180,
  killPlaneY: -25,
  spawnPoint: { x: 0, y: 2.2, z: 0 },

  // Física de locomoção baseada exclusivamente nas mãos (estilo Gorilla Tag)
  physics: {
    gravity: -19.62,
    bodyRadius: 0.42,
    bodyHeight: 1.05,
    shoulderOffsetX: 0.34,
    shoulderOffsetY: 0.22,
    handRadius: 0.14,
    maxArmReach: 1.38, // Alcance máximo físico do braço (anti-long-arm hack)
    maxHandSpeed: 28.0, // Velocidade máxima aceita para mão (m/s)
    maxBodySpeed: 24.0, // Velocidade máxima total do tronco (m/s)
    maxImpulsePerTick: 16.5, // Impulso máximo por contato em um único tick
    groundFriction: 0.88,
    wallFriction: 0.82,
    airDrag: 0.992,
    pushMultiplier: 1.18, // Multiplicador de impulso ao empurrar superfícies
    climbGripStrength: 0.94,
    landingSquashThreshold: -7.5,
    bodyRestitution: 0.06,
    handRestitution: 0.18,
    antiTeleportMaxDeltaMeters: 3.5, // Diferença máxima permitida para validação
    stunJumpCooldownMs: 250,
  },

  // Sobrevivência e economia
  economy: {
    startingCoins: 120,
    wallCostCoins: 15,
    wallCooldownMs: 1200,
    wallMaxDistance: 6.5,
    wallSize: { x: 2.8, y: 2.2, z: 0.45 },
    coinPickupRadius: 2.2,
    coinRespawnMs: 35000,
    stunRange: 5.5,
    stunCosineThreshold: 0.45, // Cone frontal de ~63 graus
    stunDurationMs: 4500,
    stunCooldownMs: 4000,
    monsterAttackDamage: 20,
    monsterAttackCooldownMs: 1600,
    monsterRespawnHpDelayMs: 6000,
  },

  // Catálogos permitidos (validação anti-spoofing)
  allowedSkins: new Set([
    'plastic_glossy', // Padrão: macaquinho de plástico brilhante
    'gilla_original', // Acabamento fosco estilizado
    'plush_fabric', // Pelúcia com costuras e fibras
    'robot_metal', // Robô metálico com olhos luminosos
  ]),
  allowedHats: new Set([
    'none',
    'cap_amber',
    'crown_gold',
    'vr_visor',
    'neon_glasses',
    'explorer_hat',
  ]),
  allowedTools: new Set([
    'none',
    'flashlight', // Lanterna
    'stun_baton', // Equipamento de atordoamento
    'build_hammer', // Martelo de construção
  ]),
  allowedModes: new Set([
    'MOBILE_DUAL',
    'MOBILE_CONV',
    'VR_OPENXR',
  ]),

  // Custos de loja persistidos no servidor
  shopCatalog: {
    skins: {
      plastic_glossy: 0,
      gilla_original: 150,
      plush_fabric: 250,
      robot_metal: 400,
    },
    hats: {
      none: 0,
      cap_amber: 60,
      explorer_hat: 90,
      neon_glasses: 140,
      vr_visor: 200,
      crown_gold: 350,
    },
    tools: {
      none: 0,
      flashlight: 0,
      stun_baton: 120,
      build_hammer: 100,
    },
  },
});
