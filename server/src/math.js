/**
 * Utilitários matemáticos 3D determinísticos (sem alocações excessivas nos hot loops).
 */
export function v3(x = 0, y = 0, z = 0) {
  return { x, y, z };
}

export function add(a, b) {
  return { x: a.x + b.x, y: a.y + b.y, z: a.z + b.z };
}

export function sub(a, b) {
  return { x: a.x - b.x, y: a.y - b.y, z: a.z - b.z };
}

export function scale(a, s) {
  return { x: a.x * s, y: a.y * s, z: a.z * s };
}

export function dot(a, b) {
  return a.x * b.x + a.y * b.y + a.z * b.z;
}

export function cross(a, b) {
  return {
    x: a.y * b.z - a.z * b.y,
    y: a.z * b.x - a.x * b.z,
    z: a.x * b.y - a.y * b.x,
  };
}

export function lengthSq(a) {
  return a.x * a.x + a.y * a.y + a.z * a.z;
}

export function length(a) {
  return Math.sqrt(lengthSq(a));
}

export function distance(a, b) {
  return length(sub(a, b));
}

export function normalize(a) {
  const len = length(a);
  if (len < 1e-6) return { x: 0, y: 1, z: 0 };
  return { x: a.x / len, y: a.y / len, z: a.z / len };
}

export function clamp(value, min, max) {
  if (value < min) return min;
  if (value > max) return max;
  return value;
}

export function clampMagnitude(v, maxLen) {
  const lenSq = lengthSq(v);
  if (lenSq <= maxLen * maxLen) return v;
  const inv = maxLen / Math.sqrt(lenSq);
  return { x: v.x * inv, y: v.y * inv, z: v.z * inv };
}

export function lerp(a, b, t) {
  return a + (b - a) * t;
}

export function lerpV3(a, b, t) {
  return {
    x: lerp(a.x, b.x, t),
    y: lerp(a.y, b.y, t),
    z: lerp(a.z, b.z, t),
  };
}

export function normalizeAngle(rad) {
  let a = rad;
  while (a > Math.PI) a -= Math.PI * 2;
  while (a < -Math.PI) a += Math.PI * 2;
  return a;
}

export function rotateY(v, yawRad) {
  const c = Math.cos(yawRad);
  const s = Math.sin(yawRad);
  return {
    x: v.x * c + v.z * s,
    y: v.y,
    z: -v.x * s + v.z * c,
  };
}

export function isFiniteNumber(n) {
  return typeof n === 'number' && Number.isFinite(n);
}

export function isFiniteV3(v) {
  return (
    v != null &&
    isFiniteNumber(v.x) &&
    isFiniteNumber(v.y) &&
    isFiniteNumber(v.z)
  );
}

/**
 * Resolve colisão entre uma esfera (mão ou tronco) e uma AABB.
 * Retorna normal apontando da caixa para fora e profundidade de penetração.
 */
export function intersectSphereAABB(center, radius, box) {
  const minX = box.x - box.hx;
  const maxX = box.x + box.hx;
  const minY = box.y - box.hy;
  const maxY = box.y + box.hy;
  const minZ = box.z - box.hz;
  const maxZ = box.z + box.hz;

  const cx = clamp(center.x, minX, maxX);
  const cy = clamp(center.y, minY, maxY);
  const cz = clamp(center.z, minZ, maxZ);

  const dx = center.x - cx;
  const dy = center.y - cy;
  const dz = center.z - cz;
  const distSq = dx * dx + dy * dy + dz * dz;

  if (distSq >= radius * radius) return null;

  const dist = Math.sqrt(distSq);
  if (dist > 1e-5) {
    return {
      normal: { x: dx / dist, y: dy / dist, z: dz / dist },
      penetration: radius - dist,
      point: { x: cx, y: cy, z: cz },
      climbable: Boolean(box.climbable),
      surfaceType: box.surfaceType || 'stone',
    };
  }

  // Esfera completamente dentro da AABB: empurra pela face mais próxima
  const penLeft = Math.abs(center.x - minX);
  const penRight = Math.abs(maxX - center.x);
  const penDown = Math.abs(center.y - minY);
  const penUp = Math.abs(maxY - center.y);
  const penBack = Math.abs(center.z - minZ);
  const penFront = Math.abs(maxZ - center.z);
  const minPen = Math.min(penLeft, penRight, penDown, penUp, penBack, penFront);

  let normal = { x: 0, y: 1, z: 0 };
  if (minPen === penLeft) normal = { x: -1, y: 0, z: 0 };
  else if (minPen === penRight) normal = { x: 1, y: 0, z: 0 };
  else if (minPen === penDown) normal = { x: 0, y: -1, z: 0 };
  else if (minPen === penBack) normal = { x: 0, y: 0, z: -1 };
  else if (minPen === penFront) normal = { x: 0, y: 0, z: 1 };

  return {
    normal,
    penetration: minPen + radius,
    point: { x: cx, y: cy, z: cz },
    climbable: Boolean(box.climbable),
    surfaceType: box.surfaceType || 'stone',
  };
}

/**
 * Resolve colisão entre esfera e cilindro vertical (troncos de árvore, pilares).
 */
export function intersectSphereCylinder(center, radius, cyl) {
  if (center.y + radius < cyl.yBase || center.y - radius > cyl.yTop) {
    return null;
  }

  const dx = center.x - cyl.x;
  const dz = center.z - cyl.z;
  const radialDist = Math.sqrt(dx * dx + dz * dz);
  const sumRadius = cyl.radius + radius;

  if (radialDist >= sumRadius) return null;

  // Verifica tampa superior se estiver próximo ao topo
  if (center.y > cyl.yTop && center.y - cyl.yTop < radius && radialDist <= cyl.radius) {
    return {
      normal: { x: 0, y: 1, z: 0 },
      penetration: radius - (center.y - cyl.yTop),
      point: { x: center.x, y: cyl.yTop, z: center.z },
      climbable: true,
      surfaceType: cyl.surfaceType || 'wood',
    };
  }

  const nx = radialDist > 1e-5 ? dx / radialDist : 1;
  const nz = radialDist > 1e-5 ? dz / radialDist : 0;
  return {
    normal: { x: nx, y: 0, z: nz },
    penetration: sumRadius - radialDist,
    point: {
      x: cyl.x + nx * cyl.radius,
      y: clamp(center.y, cyl.yBase, cyl.yTop),
      z: cyl.z + nz * cyl.radius,
    },
    climbable: Boolean(cyl.climbable),
    surfaceType: cyl.surfaceType || 'wood',
  };
}

/**
 * Cinemática Inversa analítica de 2 ossos para braço + cotovelo.
 * Permite que o servidor publique posições coerentes de cotovelo para sincronização visual.
 */
export function solveTwoBoneIK(shoulder, target, upperLen = 0.56, lowerLen = 0.58, bendHint = { x: 0, y: -1, z: 0 }) {
  const toTarget = sub(target, shoulder);
  const maxReach = Math.max(0.05, upperLen + lowerLen - 0.02);
  const minReach = Math.abs(upperLen - lowerLen) + 0.04;
  const rawDist = length(toTarget);
  const dist = clamp(rawDist, minReach, maxReach);
  const dir = rawDist > 1e-5 ? scale(toTarget, 1 / rawDist) : { x: 0, y: -1, z: 0 };

  const cosAngle = clamp(
    (upperLen * upperLen + dist * dist - lowerLen * lowerLen) / (2 * upperLen * dist),
    -1,
    1
  );
  const along = upperLen * cosAngle;
  const perpLen = Math.sqrt(Math.max(0, upperLen * upperLen - along * along));

  // Ortogonaliza bendHint em relação a dir
  const hintProj = dot(bendHint, dir);
  let perp = sub(bendHint, scale(dir, hintProj));
  if (lengthSq(perp) < 1e-5) {
    perp = cross(dir, { x: 0, y: 0, z: 1 });
    if (lengthSq(perp) < 1e-5) perp = { x: 1, y: 0, z: 0 };
  }
  perp = normalize(perp);

  return {
    elbow: add(add(shoulder, scale(dir, along)), scale(perp, perpLen)),
    clampedHand: add(shoulder, scale(dir, dist)),
  };
}

export function round3(n) {
  return Math.round(n * 1000) / 1000;
}

export function packV3(v) {
  return [round3(v.x), round3(v.y), round3(v.z)];
}
