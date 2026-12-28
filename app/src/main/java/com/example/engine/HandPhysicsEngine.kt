package com.example.engine

import com.example.data.ControlMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

data class MonsterEntity(
    val id: String,
    val name: String,
    val home: Vec3,
    var pos: Vec3,
    var yaw: Float = 0f,
    var state: String = "PATROL",
    var patrolAngle: Float = 0f,
    val speed: Float = 5.4f,
    val detectRange: Float = 18f,
    var stunnedUntilMs: Long = 0L,
    var lastAttackMs: Long = 0L
)

data class LocalPhysicsSnapshot(
    val pos: Vec3,
    val vel: Vec3,
    val headYaw: Float,
    val headPitch: Float,
    val torsoPitch: Float,
    val torsoRoll: Float,
    val leftHandWorld: Vec3,
    val rightHandWorld: Vec3,
    val leftElbowWorld: Vec3,
    val rightElbowWorld: Vec3,
    val leftTouching: Boolean,
    val rightTouching: Boolean,
    val landingSquash: Float,
    val animState: String,
    val biome: String,
    val hp: Int
)

/**
 * Motor físico autoritativo local (idêntico a /server/src/handPhysics.js).
 * PRIORIDADE ABSOLUTA: locomoção 100% baseada na física e colisão das mãos!
 * Os joysticks Dual Hand e VR OpenXR movem as mãos; o modo Convencional também
 * gera arcos alternados de braço contra o chão para impulsionar o corpo pela mesma lógica.
 */
class HandPhysicsEngine {
    companion object {
        const val GRAVITY = -19.62f
        const val BODY_RADIUS = 0.42f
        const val SHOULDER_OFFSET_X = 0.34f
        const val SHOULDER_OFFSET_Y = 0.22f
        const val HAND_RADIUS = 0.14f
        const val MAX_ARM_REACH = 1.38f
        const val MAX_HAND_SPEED = 28.0f
        const val MAX_BODY_SPEED = 24.0f
        const val MAX_IMPULSE = 16.5f
        const val GROUND_FRICTION = 0.88f
        const val WALL_FRICTION = 0.82f
        const val AIR_DRAG = 0.992f
        const val PUSH_MULTIPLIER = 1.18f
        const val CLIMB_GRIP_STRENGTH = 0.94f
    }

    var pos = OpenWorld.SPAWN_POINT
    var vel = Vec3()
    var headYaw = 0f
    var headPitch = 0f
    var torsoPitch = 0f
    var torsoRoll = 0f
    var hp = 100

    var leftHandLocal = Vec3(-0.38f, -0.35f, -0.45f)
    var rightHandLocal = Vec3(0.38f, -0.35f, -0.45f)
    var leftHandWorld = pos + Vec3(-0.38f, -0.25f, -0.45f)
    var rightHandWorld = pos + Vec3(0.38f, -0.25f, -0.45f)
    private var prevLeftHandWorld = leftHandWorld
    private var prevRightHandWorld = rightHandWorld
    var leftElbowWorld = pos + Vec3(-0.5f, -0.1f, -0.1f)
    var rightElbowWorld = pos + Vec3(0.5f, -0.1f, -0.1f)

    var leftTouching = false
    var rightTouching = false
    var leftGrabbing = false
    var rightGrabbing = false
    private var leftAnchor: Vec3? = null
    private var rightAnchor: Vec3? = null
    private var bodyGrounded = false
    private var wasAirborne = false
    var landingSquash = 0f
    var animState = "IDLE"
    var biome = "Floresta Esmeralda"

    private var convPhase = 0f
    private var idleBreathPhase = 0f
    private var lastStunMs = 0L

    // Input estado volátil (atualizado pela UI Compose / sensores VR)
    @Volatile var leftStickX = 0f
    @Volatile var leftStickY = 0f
    @Volatile var rightStickX = 0f
    @Volatile var rightStickY = 0f
    @Volatile var convMoveX = 0f
    @Volatile var convMoveY = 0f
    @Volatile var convJumpPushQueued = false
    @Volatile var reachScale = 1.0f
    @Volatile var sensitivity = 1.0f

    // Entidades locais / offline sincronizadas
    val coins = OpenWorld.createInitialCoins().toMutableList()
    val monsters = mutableListOf(
        MonsterEntity(
            id = "sentinela_floresta",
            name = "Sentinela da Mata",
            home = Vec3(18f, OpenWorld.sampleTerrainHeight(18f, -22f) + 1.25f, -22f),
            pos = Vec3(18f, OpenWorld.sampleTerrainHeight(18f, -22f) + 1.25f, -22f),
            speed = 5.4f,
            detectRange = 18f
        ),
        MonsterEntity(
            id = "sombra_vilarejo",
            name = "Sombra do Vilarejo",
            home = Vec3(-6f, OpenWorld.sampleTerrainHeight(-6f, 46f) + 1.25f, 46f),
            pos = Vec3(-6f, OpenWorld.sampleTerrainHeight(-6f, 46f) + 1.25f, 46f),
            speed = 5.9f,
            detectRange = 20f
        ),
        MonsterEntity(
            id = "guardiao_lab",
            name = "Guardião da Instalação",
            home = Vec3(-46f, OpenWorld.sampleTerrainHeight(-46f, 26f) + 1.25f, 26f),
            pos = Vec3(-46f, OpenWorld.sampleTerrainHeight(-46f, 26f) + 1.25f, 26f),
            speed = 6.4f,
            detectRange = 22f
        )
    )

    var onCoinCollected: ((Long) -> Unit)? = null
    var onHapticImpulse: ((Float) -> Unit)? = null
    var onMonsterHit: ((Int) -> Unit)? = null

    fun applyServerCorrection(serverPos: Vec3, serverVel: Vec3) {
        val error = pos.distanceTo(serverPos)
        if (error > 0.18f) {
            val alpha = if (error > 2.2f) 1f else 0.25f
            pos = pos.lerpTo(serverPos, alpha)
            vel = vel.lerpTo(serverVel, alpha)
        }
    }

    fun addCameraLook(deltaYaw: Float, deltaPitch: Float) {
        headYaw += deltaYaw * sensitivity
        headPitch = (headPitch + deltaPitch * sensitivity).coerceIn(-1.25f, 1.25f)
    }

    private fun updateHandTargetsFromControls(mode: ControlMode, dt: Float) {
        idleBreathPhase += dt * 2.2f
        val reach = (MAX_ARM_REACH * reachScale).coerceIn(0.85f, MAX_ARM_REACH)

        when (mode) {
            ControlMode.MOBILE_DUAL -> {
                // Cada joystick controla diretamente uma mão em espaço 3D local!
                // Puxar o stick para baixo estende a mão até o solo para impulsionar o corpo.
                val lx = -0.34f + leftStickX * 0.55f * reach
                val ly = -0.28f - abs(leftStickY) * 0.92f * reach + if (leftStickY > 0.1f) -leftStickY * 0.25f else 0f
                val lz = -0.38f - leftStickY * 0.62f * reach

                val rx = 0.34f + rightStickX * 0.55f * reach
                val ry = -0.28f - abs(rightStickY) * 0.92f * reach + if (rightStickY > 0.1f) -rightStickY * 0.25f else 0f
                val rz = -0.38f - rightStickY * 0.62f * reach

                leftHandLocal = Vec3(lx, ly.coerceIn(-1.22f, 0.7f), lz).clamped(MAX_ARM_REACH)
                rightHandLocal = Vec3(rx, ry.coerceIn(-1.22f, 0.7f), rz).clamped(MAX_ARM_REACH)
            }

            ControlMode.MOBILE_CONV -> {
                // Modo Convencional ainda move o corpo EXCLUSIVAMENTE por ciclos físicos de empurrão das mãos!
                val mag = kotlin.math.hypot(convMoveX, convMoveY).coerceIn(0f, 1f)
                if (convJumpPushQueued) {
                    leftHandLocal = Vec3(-0.32f, -1.20f, -0.32f).clamped(MAX_ARM_REACH)
                    rightHandLocal = Vec3(0.32f, -1.20f, -0.32f).clamped(MAX_ARM_REACH)
                    convJumpPushQueued = false
                } else if (mag > 0.08f) {
                    convPhase += dt * (6.2f + mag * 4.5f)
                    val sL = sin(convPhase)
                    val cL = cos(convPhase)
                    val sR = sin(convPhase + PI.toFloat())
                    val cR = cos(convPhase + PI.toFloat())

                    // Arco de braço que bate no solo e empurra para trás (movendo o corpo para frente!)
                    val lx = -0.34f + convMoveX * sL * 0.45f
                    val ly = -0.58f + cL * 0.56f
                    val lz = -0.36f - convMoveY * sL * 0.58f

                    val rx = 0.34f + convMoveX * sR * 0.45f
                    val ry = -0.58f + cR * 0.56f
                    val rz = -0.36f - convMoveY * sR * 0.58f

                    leftHandLocal = Vec3(lx, ly, lz).clamped(MAX_ARM_REACH)
                    rightHandLocal = Vec3(rx, ry, rz).clamped(MAX_ARM_REACH)
                } else {
                    val sway = sin(idleBreathPhase) * 0.04f
                    leftHandLocal = leftHandLocal.lerpTo(Vec3(-0.38f, -0.34f + sway, -0.45f), dt * 8f)
                    rightHandLocal = rightHandLocal.lerpTo(Vec3(0.38f, -0.34f - sway, -0.45f), dt * 8f)
                }
            }

            ControlMode.VR_OPENXR -> {
                // Alimentado pelos controles 6DoF do OpenXrBridge (com fallback suave dos joysticks se emulador)
                val lx = -0.34f + leftStickX * 0.6f * reach
                val ly = -0.30f - abs(leftStickY) * 0.9f * reach
                val lz = -0.40f - leftStickY * 0.6f * reach
                val rx = 0.34f + rightStickX * 0.6f * reach
                val ry = -0.30f - abs(rightStickY) * 0.9f * reach
                val rz = -0.40f - rightStickY * 0.6f * reach
                leftHandLocal = leftHandLocal.lerpTo(Vec3(lx, ly, lz).clamped(MAX_ARM_REACH), dt * 14f)
                rightHandLocal = rightHandLocal.lerpTo(Vec3(rx, ry, rz).clamped(MAX_ARM_REACH), dt * 14f)
            }
        }
    }

    private data class HandContactResult(
        val worldPos: Vec3,
        val impulse: Vec3,
        val touching: Boolean,
        val anchor: Vec3?,
        val pushStrength: Float,
        val climbing: Boolean
    )

    private fun resolveHand(
        desiredWorld: Vec3,
        prevWorld: Vec3,
        isGrabbing: Boolean,
        anchor: Vec3?,
        dt: Float,
        dynamicWalls: List<BoxCollider>
    ): HandContactResult {
        var delta = desiredWorld - prevWorld
        val maxStep = MAX_HAND_SPEED * dt
        if (delta.length() > maxStep) {
            delta = delta.clamped(maxStep)
        }
        var target = prevWorld + delta
        val handVel = if (dt > 1e-5f) delta * (1f / dt) else Vec3()

        val contacts = OpenWorld.collectContacts(target, HAND_RADIUS, dynamicWalls)
        if (contacts.isEmpty()) {
            return HandContactResult(target, Vec3(), false, null, 0f, false)
        }

        val hit = contacts.maxByOrNull { it.penetration }!!
        target += hit.normal * hit.penetration

        var newAnchor: Vec3? = null
        var climbing = false
        var impulse = Vec3()

        if (isGrabbing && hit.climbable) {
            newAnchor = anchor ?: hit.point
            climbing = true
            val pull = newAnchor - desiredWorld
            impulse = (pull * (CLIMB_GRIP_STRENGTH / dt.coerceAtLeast(0.016f))).clamped(MAX_IMPULSE)
        } else {
            val vInto = handVel.dot(hit.normal)
            if (vInto < -0.15f) {
                val normalImpulse = hit.normal * (-vInto * PUSH_MULTIPLIER)
                val tangentVel = handVel - hit.normal * vInto
                val frictionImpulse = tangentVel * (-WALL_FRICTION * 0.92f)
                impulse = (normalImpulse + frictionImpulse).clamped(MAX_IMPULSE)
            } else if (hit.penetration > 0.01f) {
                impulse = (hit.normal * (hit.penetration * 18f).coerceAtMost(2.8f)).clamped(MAX_IMPULSE * 0.4f)
            }
        }

        return HandContactResult(
            worldPos = target,
            impulse = impulse,
            touching = true,
            anchor = newAnchor,
            pushStrength = impulse.length(),
            climbing = climbing
        )
    }

    fun step(
        dt: Float,
        nowMs: Long,
        mode: ControlMode,
        dynamicWalls: List<BoxCollider>
    ): LocalPhysicsSnapshot {
        val clampedDt = dt.coerceIn(0.004f, 0.035f)
        updateHandTargetsFromControls(mode, clampedDt)

        val lShoulder = pos + rotateY(Vec3(-SHOULDER_OFFSET_X, SHOULDER_OFFSET_Y, 0f), headYaw)
        val rShoulder = pos + rotateY(Vec3(SHOULDER_OFFSET_X, SHOULDER_OFFSET_Y, 0f), headYaw)

        val lDesired = lShoulder + rotateY(leftHandLocal, headYaw)
        val rDesired = rShoulder + rotateY(rightHandLocal, headYaw)

        val lRes = resolveHand(lDesired, prevLeftHandWorld, leftGrabbing, leftAnchor, clampedDt, dynamicWalls)
        val rRes = resolveHand(rDesired, prevRightHandWorld, rightGrabbing, rightAnchor, clampedDt, dynamicWalls)

        leftTouching = lRes.touching
        rightTouching = rRes.touching
        leftAnchor = lRes.anchor
        rightAnchor = rRes.anchor

        val totalImpulse = (lRes.impulse + rRes.impulse).clamped(MAX_IMPULSE * 1.35f)
        if (totalImpulse.length() > 2.4f) {
            onHapticImpulse?.invoke((totalImpulse.length() / MAX_IMPULSE).coerceIn(0.1f, 1f))
        }
        vel += totalImpulse * 0.72f

        val isClimbing = lRes.climbing || rRes.climbing
        val gravScale = if (isClimbing) 0.14f else 1.0f
        vel = Vec3(vel.x, vel.y + GRAVITY * gravScale * clampedDt, vel.z)
        vel *= if (isClimbing) 0.78f else AIR_DRAG
        vel = vel.clamped(MAX_BODY_SPEED)

        pos += vel * clampedDt

        // Colisão física do tronco
        val bodyHits = OpenWorld.collectContacts(pos, BODY_RADIUS, dynamicWalls)
        var grounded = false
        for (hit in bodyHits) {
            pos += hit.normal * hit.penetration
            val vn = vel.dot(hit.normal)
            if (vn < 0f) {
                if (hit.normal.y > 0.6f && wasAirborne && vn < -7.5f) {
                    landingSquash = (abs(vn) / 14f).coerceIn(0.15f, 0.45f)
                }
                vel += hit.normal * (-1.06f * vn)
                if (hit.normal.y > 0.55f) {
                    grounded = true
                    vel = Vec3(vel.x * GROUND_FRICTION, vel.y, vel.z * GROUND_FRICTION)
                }
            }
        }

        // Limites do mapa e respawn
        val maxXZ = OpenWorld.WORLD_HALF_SIZE
        if (abs(pos.x) > maxXZ) {
            pos = Vec3(pos.x.coerceIn(-maxXZ, maxXZ), pos.y, pos.z)
            vel = Vec3(vel.x * -0.2f, vel.y, vel.z)
        }
        if (abs(pos.z) > maxXZ) {
            pos = Vec3(pos.x, pos.y, pos.z.coerceIn(-maxXZ, maxXZ))
            vel = Vec3(vel.x, vel.y, vel.z * -0.2f)
        }
        if (pos.y < OpenWorld.KILL_PLANE_Y) {
            pos = OpenWorld.SPAWN_POINT
            vel = Vec3()
        }

        wasAirborne = !grounded && !isClimbing
        bodyGrounded = grounded
        landingSquash = (landingSquash - clampedDt * 2.4f).coerceAtLeast(0f)

        // Atualiza IK 2-ossos pós-movimento
        val finalLS = pos + rotateY(Vec3(-SHOULDER_OFFSET_X, SHOULDER_OFFSET_Y, 0f), headYaw)
        val finalRS = pos + rotateY(Vec3(SHOULDER_OFFSET_X, SHOULDER_OFFSET_Y, 0f), headYaw)
        val lIK = solveTwoBoneIK(finalLS, lRes.worldPos, bendHint = rotateY(Vec3(-0.6f, -0.5f, 0.7f), headYaw))
        val rIK = solveTwoBoneIK(finalRS, rRes.worldPos, bendHint = rotateY(Vec3(0.6f, -0.5f, 0.7f), headYaw))
        prevLeftHandWorld = lIK.clampedHand
        prevRightHandWorld = rIK.clampedHand
        leftHandWorld = lIK.clampedHand
        rightHandWorld = rIK.clampedHand
        leftElbowWorld = lIK.elbow
        rightElbowWorld = rIK.elbow

        // Inclinação procedural do tronco
        val localVel = rotateY(vel, -headYaw)
        torsoPitch = (-localVel.z * 0.04f).coerceIn(-0.45f, 0.45f)
        torsoRoll = (localVel.x * 0.035f).coerceIn(-0.35f, 0.35f)

        animState = when {
            isClimbing -> "CLIMBING"
            landingSquash > 0.08f -> "LANDING"
            lRes.pushStrength > 3.2f && lRes.pushStrength >= rRes.pushStrength -> "PUSH_LEFT"
            rRes.pushStrength > 3.2f -> "PUSH_RIGHT"
            !grounded && vel.length() > 1.8f -> "AIRBORNE"
            else -> "IDLE"
        }

        biome = OpenWorld.getBiomeLabel(pos)

        // Coleta moedas pelo mapa aberto
        for (c in coins) {
            if (!c.available && nowMs >= c.respawnAtMs) c.available = true
            if (c.available && pos.distanceTo(c.position) <= 2.3f) {
                c.available = false
                c.respawnAtMs = nowMs + 35000L
                onCoinCollected?.invoke(c.value)
            }
        }

        // IA local dos monstros (espelhada do servidor)
        stepMonsters(clampedDt, nowMs, dynamicWalls)

        return LocalPhysicsSnapshot(
            pos = pos,
            vel = vel,
            headYaw = headYaw,
            headPitch = headPitch,
            torsoPitch = torsoPitch,
            torsoRoll = torsoRoll,
            leftHandWorld = leftHandWorld,
            rightHandWorld = rightHandWorld,
            leftElbowWorld = leftElbowWorld,
            rightElbowWorld = rightElbowWorld,
            leftTouching = leftTouching,
            rightTouching = rightTouching,
            landingSquash = landingSquash,
            animState = animState,
            biome = biome,
            hp = hp
        )
    }

    private fun stepMonsters(dt: Float, nowMs: Long, dynamicWalls: List<BoxCollider>) {
        for (m in monsters) {
            if (nowMs < m.stunnedUntilMs) {
                m.state = "STUNNED"
                continue
            }
            val dist = m.pos.distanceTo(pos)
            if (dist < m.detectRange) {
                m.state = if (dist < 2.25f) "ATTACK" else "CHASE"
                val dir = (pos - m.pos).normalized()
                m.yaw = atan2(dir.x, dir.z)
                if (m.state == "CHASE") {
                    val next = Vec3(m.pos.x + dir.x * m.speed * dt, m.pos.y, m.pos.z + dir.z * m.speed * dt)
                    val blockedByWall = dynamicWalls.any {
                        OpenWorld.intersectSphereAABB(next, 0.85f, it) != null
                    }
                    if (!blockedByWall) {
                        m.pos = next
                    }
                } else if (nowMs - m.lastAttackMs >= 1600L) {
                    m.lastAttackMs = nowMs
                    hp = (hp - 20).coerceAtLeast(0)
                    vel += Vec3(dir.x * 11f, 5.5f, dir.z * 11f)
                    onMonsterHit?.invoke(hp)
                    if (hp <= 0) {
                        pos = OpenWorld.SPAWN_POINT
                        vel = Vec3()
                        hp = 100
                    }
                }
            } else {
                m.state = "PATROL"
                m.patrolAngle += dt * 0.45f
                val tx = m.home.x + cos(m.patrolAngle) * 8f
                val tz = m.home.z + sin(m.patrolAngle) * 8f
                val dir = Vec3(tx - m.pos.x, 0f, tz - m.pos.z).normalized()
                m.yaw = atan2(dir.x, dir.z)
                m.pos = Vec3(m.pos.x + dir.x * m.speed * 0.35f * dt, m.pos.y, m.pos.z + dir.z * m.speed * 0.35f * dt)
            }
            m.pos = Vec3(m.pos.x, OpenWorld.sampleTerrainHeight(m.pos.x, m.pos.z) + 1.25f, m.pos.z)
        }
    }

    fun triggerStunPulse(nowMs: Long): Int {
        if (nowMs - lastStunMs < 3500L) return 0
        lastStunMs = nowMs
        val fwd = Vec3(-sin(headYaw), 0f, -cos(headYaw))
        var count = 0
        for (m in monsters) {
            val d = pos.distanceTo(m.pos)
            if (d <= 6.2f) {
                val toM = (m.pos - pos).normalized()
                val align = fwd.dot(Vec3(toM.x, 0f, toM.z))
                if (align >= 0.35f || d < 2.6f) {
                    m.stunnedUntilMs = nowMs + 4500L
                    m.state = "STUNNED"
                    count++
                }
            }
        }
        return count
    }

    fun getBuildWallPosition(): Vec3 {
        val fwd = Vec3(-sin(headYaw), 0f, -cos(headYaw))
        val target = pos + fwd * 3.4f
        val groundY = OpenWorld.sampleTerrainHeight(target.x, target.z)
        return Vec3(target.x, maxOf(groundY + 1.1f, pos.y), target.z)
    }
}
