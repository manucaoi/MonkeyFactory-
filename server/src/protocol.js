import { SERVER_CONFIG } from './config.js';
import { isFiniteNumber, isFiniteV3 } from './math.js';

/**
 * Validadores estritos de pacotes recebidos via WebSocket.
 * Descarta NaN, Infinity, IDs inválidos e payloads malformados antes da física.
 */
export function parseClientMessage(raw) {
  if (typeof raw !== 'string' || raw.length > 4096) {
    return { ok: false, error: 'PAYLOAD_TOO_LARGE_OR_INVALID' };
  }
  let msg;
  try {
    msg = JSON.parse(raw);
  } catch {
    return { ok: false, error: 'INVALID_JSON' };
  }
  if (!msg || typeof msg.type !== 'string') {
    return { ok: false, error: 'MISSING_TYPE' };
  }
  return { ok: true, msg };
}

export function validateHandInputPacket(msg) {
  if (!Number.isInteger(msg.seq) || msg.seq < 0) return null;
  if (!isFiniteNumber(msg.headYaw) || !isFiniteNumber(msg.headPitch)) return null;
  if (!isFiniteV3(msg.leftHandLocal) || !isFiniteV3(msg.rightHandLocal)) return null;

  return {
    seq: msg.seq,
    clientTimeMs: isFiniteNumber(msg.clientTimeMs) ? msg.clientTimeMs : 0,
    headYaw: msg.headYaw,
    headPitch: msg.headPitch,
    leftHandLocal: {
      x: msg.leftHandLocal.x,
      y: msg.leftHandLocal.y,
      z: msg.leftHandLocal.z,
    },
    rightHandLocal: {
      x: msg.rightHandLocal.x,
      y: msg.rightHandLocal.y,
      z: msg.rightHandLocal.z,
    },
    grabLeft: Boolean(msg.grabLeft),
    grabRight: Boolean(msg.grabRight),
    flashlightOn: Boolean(msg.flashlightOn),
  };
}

export function sanitizeRoomCode(code) {
  if (typeof code !== 'string') return 'FLORESTA-01';
  const cleaned = code.toUpperCase().replace(/[^A-Z0-9_-]/g, '').slice(0, 18);
  return cleaned || 'FLORESTA-01';
}

export function sanitizeDisplayName(name) {
  if (typeof name !== 'string') return 'Gilla';
  return name.replace(/[<>]/g, '').trim().slice(0, 20) || 'Gilla';
}

export function sanitizeMode(mode) {
  return SERVER_CONFIG.allowedModes.has(mode) ? mode : 'MOBILE_DUAL';
}

export function sanitizeSkin(skin) {
  return SERVER_CONFIG.allowedSkins.has(skin) ? skin : 'plastic_glossy';
}

export function sanitizeHat(hat) {
  return SERVER_CONFIG.allowedHats.has(hat) ? hat : 'none';
}

export function sanitizeTool(tool) {
  return SERVER_CONFIG.allowedTools.has(tool) ? tool : 'flashlight';
}
