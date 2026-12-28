import { SERVER_CONFIG } from './config.js';
import {
  add,
  clamp,
  clampMagnitude,
  dot,
  length,
  packV3,
  rotateY,
  round3,
  scale,
  solveTwoBoneIK,
  sub,
  v3,
} from './math.js';
import { getBiomeAt } from './worldColliders.js';

const P = SERVER_CONFIG.physics;

/**
 * Cria o estado físico autoritativo de um jogador.
 * VR OpenXR, Mobile Dual Hand Joysticks e Mobile Convencional compartilham
 * EXATAMENTE a mesma simulação física baseada exclusivamente nas mãos.
 */
export function createPlayerPhysicsState(id, profile) {
  const spawn = { ...SERVER_CONFIG.spawnPoint };
  return {
    id,
    displayName: profile.displayName || 'Gilla',
    controlMode: profile.controlMode || 'MOBILE_DUAL',
    skin: profile.skin || 'plastic_glossy',
    hat: profile.hat || 'none',
    equippedTool: profile.equippedTool || 'flashlight',
    flashlightOn: false,
    hp: 100,
    maxHp: 100,

    // Transformação física do tronco (sem pernas funcionais!)
    pos: { ...spawn },
    vel: v3(0, 0, 0),
    headYaw: 0,
    headPitch: 0,
    torsoPitch: 0,
    torsoRoll: 0,

    // Mãos em espaço local (relativas aos ombros) e mundo
    leftHandLocal: v3(-0.38, -0.35, -0.45),
    rightHandLocal: v3(0.38, -0.35, -0.45),
    leftHandWorld: add(spawn, v3(-0.38, -0.25, -0.45)),
    rightHandWorld: add(spawn, v3(0.38, -0.25, -0.45)),
    prevLeftHandWorld: add(spawn, v3(-0.38, -0.25, -0.45)),
    prevRightHandWorld: add(spawn, v3(0.38, -0.25, -0.45)),
    leftElbowWorld: add(spawn, v3(-0.5, -0.1, -0.1)),
    rightElbowWorld: add(spawn, v3(0.5, -0.1, -0.1)),

    // Contatos e escalada
    leftTouching: false,
    rightTouching: false,
    leftGrabbing: false,
    rightGrabbing: false,
    leftAnchor: null,
    rightAnchor: null,
    bodyGrounded: false,
    wasAirborne: false,
    landingSquash: 0,

    // Animação procedural sincronizada
    animState: 'IDLE',
    biome: 'EMERALD_FOREST',

    // Reconciliação e anti-cheat
    lastProcessedSeq: 0,
    lastInputTimestampMs: 0,
    lastWallBuildMs: 0,
    lastStunMs: 0,
    inputWindowStartMs: Date.now(),
    inputWindowCount: 0,
    violationScore: 0,
    correctionsSent: 0,
    queuedInputs: [],
    lastInput: {
      seq: 0,
      headYaw: 0,
      headPitch: 0,
      leftHandLocal: v3(-0.38, -0.35, -0.45),
      rightHandLocal: v3(0.38, -0.35, -0.45),
      grabLeft: false,
      grabRight: false,
      flashlightOn: false,
    },
  };
}

/**
 * Enfileira e valida um pacote de entrada vindo do cliente.
 * NUNCA aceita posição direta do corpo do cliente como verdade!
 * Apenas alvos de mão (locais ao tronco), rotação da cabeça e estado de garra.
 */
export function enqueueValidatedInput(player, input, nowMs) {
  // Rate limiting contra flood de pacotes
  if (nowMs - player.inputWindowStartMs >= 1000) {
    player.inputWindowStartMs = nowMs;
    player.inputWindowCount = 0;
  }
  player.inputWindowCount += 1;
  if (player.inputWindowCount > SERVER_CONFIG.maxInputsPerSecond) {
    player.violationScore += 1;
    return { accepted: false, reason: 'RATE_LIMIT' };
  }

  // Ignora pacotes fora de ordem
  if (input.seq <= player.lastProcessedSeq) {
    return { accepted: false, reason: 'STALE_SEQ' };
  }

  // Clampa alcance físico de cada braço (impede alcance infinito / long-arm hack)
  const leftTarget = clampMagnitude(input.leftHandLocal, P.maxArmReach);
  const rightTarget = clampMagnitude(input.rightHandLocal, P.maxArmReach);
  if (
    length(input.leftHandLocal) > P.maxArmReach * 1.45 ||
    length(input.rightHandLocal) > P.maxArmReach * 1.45
  ) {
    player.violationScore += 0.5;
  }

  const sanitized = {
    seq: input.seq,
    headYaw: clamp(input.headYaw, -Math.PI * 4, Math.PI * 4),
    headPitch: clamp(input.headPitch, -1.45, 1.45),
    leftHandLocal: leftTarget,
    rightHandLocal: rightTarget,
    grabLeft: Boolean(input.grabLeft),
    grabRight: Boolean(input.grabRight),
    flashlightOn: Boolean(input.flashlightOn),
  };

  player.queuedInputs.push(sanitized);
  // Evita crescimento ilimitado se o cliente mandar bursts
  if (player.queuedInputs.length > 6) {
    player.queuedInputs.splice(0, player.queuedInputs.length - 6);
  }
  player.lastInputTimestampMs = nowMs;
  return { accepted: true };
}

/**
 * Executa um passo fixo de simulação física para uma única mão.
 * Retorna o impulso gerado no tronco pela interação mão <-> superfície.
 */
function resolveHandContact(handName, desiredWorld, prevWorld, isGrabbing, anchor, dt, world) {
  let handDelta = sub(desiredWorld, prevWorld);
  const maxStep = P.maxHandSpeed * dt;
  const stepLen = length(handDelta);
  if (stepLen > maxStep) {
    handDelta = scale(handDelta, maxStep / stepLen);
  }
  let targetWorld = add(prevWorld, handDelta);

  const handVel = dt > 1e-5 ? scale(handDelta, 1 / dt) : v3(0, 0, 0);
  const contacts = world.collectSphereContacts(targetWorld, P.handRadius);

  if (contacts.length === 0) {
    return {
      handWorld: targetWorld,
      impulse: v3(0, 0, 0),
      touching: false,
      newAnchor: null,
      pushStrength: 0,
      climbing: false,
    };
  }

  // Usa o contato de maior penetração como normal dominante
  contacts.sort((a, b) => b.penetration - a.penetration);
  const hit = contacts[0];
  targetWorld = add(targetWorld, scale(hit.normal, hit.penetration));

  // Se o jogador estiver agarrando em superfície escalável (ex: árvore/parede/falésia)
  let newAnchor = null;
  let climbing = false;
  let impulse = v3(0, 0, 0);

  if (isGrabbing && hit.climbable) {
    newAnchor = anchor ? { ...anchor } : { ...hit.point };
    climbing = true;
    // Puxar o corpo em direção ao ponto de âncora usando o braço oposto ao deslocamento
    const pullDelta = sub(newAnchor, desiredWorld);
    impulse = clampMagnitude(scale(pullDelta, P.climbGripStrength / Math.max(dt, 0.016)), P.maxImpulsePerTick);
  } else {
    // Impulso estilo Gorilla Tag: empurrar a superfície move o tronco no sentido OPOSTO!
    const velIntoSurface = dot(handVel, hit.normal);
    if (velIntoSurface < -0.15) {
      // Componente perpendicular (salto/repulsão)
      const normalImpulseMag = -velIntoSurface * P.pushMultiplier;
      const normalImpulse = scale(hit.normal, normalImpulseMag);

      // Componente tangencial (atrito para corrida horizontal empurrando o chão/parede)
      const tangentVel = sub(handVel, scale(hit.normal, velIntoSurface));
      const frictionImpulse = scale(tangentVel, -P.wallFriction * 0.92);

      impulse = clampMagnitude(add(normalImpulse, frictionImpulse), P.maxImpulsePerTick);
    } else if (hit.penetration > 0.01) {
      // Empurro suave de apoio quando pressionando contra superfície
      impulse = clampMagnitude(scale(hit.normal, Math.min(2.8, hit.penetration * 18)), P.maxImpulsePerTick * 0.4);
    }
  }

  return {
    handWorld: targetWorld,
    impulse,
    touching: true,
    newAnchor,
    pushStrength: length(impulse),
    climbing,
  };
}

/**
 * Avança a física autoritativa de um jogador em 1 tick fixo (ex: 1/60s).
 */
export function stepPlayerPhysics(player, world, dt) {
  // Consome a próxima entrada validada da fila ou repete a última segura
  const input = player.queuedInputs.length > 0 ? player.queuedInputs.shift() : player.lastInput;
  player.lastInput = input;
  if (input.seq > player.lastProcessedSeq) {
    player.lastProcessedSeq = input.seq;
  }

  player.headYaw = input.headYaw;
  player.headPitch = input.headPitch;
  player.flashlightOn = input.flashlightOn;
  player.leftGrabbing = input.grabLeft;
  player.rightGrabbing = input.grabRight;

  // Posição mundial dos ombros baseada na rotação do tronco
  const leftShoulder = add(
    player.pos,
    rotateY(v3(-P.shoulderOffsetX, P.shoulderOffsetY, 0), player.headYaw)
  );
  const rightShoulder = add(
    player.pos,
    rotateY(v3(P.shoulderOffsetX, P.shoulderOffsetY, 0), player.headYaw)
  );

  const leftDesiredWorld = add(leftShoulder, rotateY(input.leftHandLocal, player.headYaw));
  const rightDesiredWorld = add(rightShoulder, rotateY(input.rightHandLocal, player.headYaw));

  // Resolve colisão e impulso REAL para cada mão
  const leftRes = resolveHandContact(
    'left',
    leftDesiredWorld,
    player.prevLeftHandWorld,
    player.leftGrabbing,
    player.leftAnchor,
    dt,
    world
  );
  const rightRes = resolveHandContact(
    'right',
    rightDesiredWorld,
    player.prevRightHandWorld,
    player.rightGrabbing,
    player.rightAnchor,
    dt,
    world
  );

  player.leftTouching = leftRes.touching;
  player.rightTouching = rightRes.touching;
  player.leftAnchor = leftRes.newAnchor;
  player.rightAnchor = rightRes.newAnchor;

  // Aplica impulsos gerados exclusivamente pelos contatos físicos das mãos
  const totalHandImpulse = clampMagnitude(add(leftRes.impulse, rightRes.impulse), P.maxImpulsePerTick * 1.35);
  player.vel = add(player.vel, scale(totalHandImpulse, 0.72));

  // Gravidade (aliviada apenas enquanto estiver firmemente agarrado a uma parede/árvore)
  const isClimbing = leftRes.climbing || rightRes.climbing;
  const gravityScale = isClimbing ? 0.14 : 1.0;
  player.vel.y += P.gravity * gravityScale * dt;

  // Arrasto aerodinâmico
  player.vel = scale(player.vel, isClimbing ? 0.78 : P.airDrag);
  player.vel = clampMagnitude(player.vel, P.maxBodySpeed);

  // Integra posição do tronco
  player.pos = add(player.pos, scale(player.vel, dt));

  // Resolve colisões do tronco (esfera) com terreno, árvores, cavernas e paredes defensivas
  const bodyContacts = world.collectSphereContacts(player.pos, P.bodyRadius);
  let grounded = false;
  for (const hit of bodyContacts) {
    player.pos = add(player.pos, scale(hit.normal, hit.penetration));
    const vn = dot(player.vel, hit.normal);
    if (vn < 0) {
      // Detecta aterrissagem para animação procedural de squash & stretch
      if (hit.normal.y > 0.6 && player.wasAirborne && vn < P.landingSquashThreshold) {
        player.landingSquash = clamp(Math.abs(vn) / 14, 0.15, 0.45);
      }
      const bounce = -(1 + P.bodyRestitution) * vn;
      player.vel = add(player.vel, scale(hit.normal, bounce));

      // Atrito passivo ao arrastar o tronco
      if (hit.normal.y > 0.55) {
        grounded = true;
        player.vel.x *= P.groundFriction;
        player.vel.z *= P.groundFriction;
      }
    }
  }

  // Limites do mapa aberto e respawn seguro se cair no vazio
  const maxXZ = SERVER_CONFIG.worldHalfSize;
  if (Math.abs(player.pos.x) > maxXZ) {
    player.pos.x = clamp(player.pos.x, -maxXZ, maxXZ);
    player.vel.x *= -0.2;
  }
  if (Math.abs(player.pos.z) > maxXZ) {
    player.pos.z = clamp(player.pos.z, -maxXZ, maxXZ);
    player.vel.z *= -0.2;
  }
  if (player.pos.y < SERVER_CONFIG.killPlaneY) {
    player.pos = { ...SERVER_CONFIG.spawnPoint };
    player.vel = v3(0, 0, 0);
    player.correctionsSent += 1;
  }

  player.wasAirborne = !grounded && !isClimbing;
  player.bodyGrounded = grounded;
  player.landingSquash = Math.max(0, player.landingSquash - dt * 2.4);

  // Atualiza mãos mundiais após deslocamento final do tronco + IK analítico 2-ossos
  const finalLeftShoulder = add(
    player.pos,
    rotateY(v3(-P.shoulderOffsetX, P.shoulderOffsetY, 0), player.headYaw)
  );
  const finalRightShoulder = add(
    player.pos,
    rotateY(v3(P.shoulderOffsetX, P.shoulderOffsetY, 0), player.headYaw)
  );

  const leftIK = solveTwoBoneIK(
    finalLeftShoulder,
    leftRes.handWorld,
    0.56,
    0.58,
    rotateY(v3(-0.6, -0.5, 0.7), player.headYaw)
  );
  const rightIK = solveTwoBoneIK(
    finalRightShoulder,
    rightRes.handWorld,
    0.56,
    0.58,
    rotateY(v3(0.6, -0.5, 0.7), player.headYaw)
  );

  player.prevLeftHandWorld = leftIK.clampedHand;
  player.prevRightHandWorld = rightIK.clampedHand;
  player.leftHandWorld = leftIK.clampedHand;
  player.rightHandWorld = rightIK.clampedHand;
  player.leftElbowWorld = leftIK.elbow;
  player.rightElbowWorld = rightIK.elbow;
  player.leftHandLocal = input.leftHandLocal;
  player.rightHandLocal = input.rightHandLocal;

  // Inclinação procedural do tronco baseada na velocidade local
  const localVel = rotateY(player.vel, -player.headYaw);
  player.torsoPitch = clamp(-localVel.z * 0.04, -0.45, 0.45);
  player.torsoRoll = clamp(localVel.x * 0.035, -0.35, 0.35);

  // Estado de animação sincronizado entre todos os clientes
  if (isClimbing) {
    player.animState = 'CLIMBING';
  } else if (player.landingSquash > 0.08) {
    player.animState = 'LANDING';
  } else if (leftRes.pushStrength > 3.2 && leftRes.pushStrength >= rightRes.pushStrength) {
    player.animState = 'PUSH_LEFT';
  } else if (rightRes.pushStrength > 3.2) {
    player.animState = 'PUSH_RIGHT';
  } else if (!grounded && length(player.vel) > 1.8) {
    player.animState = 'AIRBORNE';
  } else {
    player.animState = 'IDLE';
  }

  player.biome = getBiomeAt(player.pos.x, player.pos.z, player.pos.y);

  return {
    leftPush: round3(leftRes.pushStrength),
    rightPush: round3(rightRes.pushStrength),
    isClimbing,
  };
}

/**
 * Empacota o estado do jogador para o snapshot autoritativo (otimizado para 20 Hz).
 */
export function serializePlayerForSnapshot(p) {
  return {
    id: p.id,
    n: p.displayName,
    m: p.controlMode,
    sk: p.skin,
    ht: p.hat,
    tl: p.equippedTool,
    fl: p.flashlightOn ? 1 : 0,
    hp: p.hp,
    ack: p.lastProcessedSeq,
    p: packV3(p.pos),
    v: packV3(p.vel),
    yw: round3(p.headYaw),
    pt: round3(p.headPitch),
    tp: round3(p.torsoPitch),
    tr: round3(p.torsoRoll),
    lh: packV3(p.leftHandWorld),
    rh: packV3(p.rightHandWorld),
    le: packV3(p.leftElbowWorld),
    re: packV3(p.rightElbowWorld),
    lt: p.leftTouching ? 1 : 0,
    rt: p.rightTouching ? 1 : 0,
    sq: round3(p.landingSquash),
    an: p.animState,
    bi: p.biome,
  };
}
