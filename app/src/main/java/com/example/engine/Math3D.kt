package com.example.engine

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class Vec3(val x: Float = 0f, val y: Float = 0f, val z: Float = 0f) {
    operator fun plus(other: Vec3): Vec3 = Vec3(x + other.x, y + other.y, z + other.z)
    operator fun minus(other: Vec3): Vec3 = Vec3(x - other.x, y - other.y, z - other.z)
    operator fun times(scalar: Float): Vec3 = Vec3(x * scalar, y * scalar, z * scalar)
    fun dot(other: Vec3): Float = x * other.x + y * other.y + z * other.z
    fun cross(other: Vec3): Vec3 = Vec3(
        y * other.z - z * other.y,
        z * other.x - x * other.z,
        x * other.y - y * other.x
    )
    fun lengthSq(): Float = x * x + y * y + z * z
    fun length(): Float = sqrt(lengthSq())
    fun normalized(): Vec3 {
        val len = length()
        return if (len < 1e-5f) Vec3(0f, 1f, 0f) else Vec3(x / len, y / len, z / len)
    }
    fun clamped(maxLen: Float): Vec3 {
        val lsq = lengthSq()
        if (lsq <= maxLen * maxLen) return this
        val inv = maxLen / sqrt(lsq)
        return Vec3(x * inv, y * inv, z * inv)
    }
    fun distanceTo(other: Vec3): Float = (this - other).length()
    fun lerpTo(other: Vec3, t: Float): Vec3 {
        val k = t.coerceIn(0f, 1f)
        return Vec3(
            x + (other.x - x) * k,
            y + (other.y - y) * k,
            z + (other.z - z) * k
        )
    }
}

fun rotateY(v: Vec3, yawRad: Float): Vec3 {
    val c = cos(yawRad)
    val s = sin(yawRad)
    return Vec3(
        v.x * c + v.z * s,
        v.y,
        -v.x * s + v.z * c
    )
}

fun lerpAngle(from: Float, to: Float, t: Float): Float {
    var diff = to - from
    while (diff > PI.toFloat()) diff -= (2.0 * PI).toFloat()
    while (diff < -PI.toFloat()) diff += (2.0 * PI).toFloat()
    return from + diff * t.coerceIn(0f, 1f)
}

data class IKResult(val elbow: Vec3, val clampedHand: Vec3)

/**
 * Cinemática Inversa analítica de 2 ossos idêntica à do servidor Node.js (/server/src/math.js).
 * Calcula a posição natural do cotovelo entre ombro e mão física.
 */
fun solveTwoBoneIK(
    shoulder: Vec3,
    target: Vec3,
    upperLen: Float = 0.56f,
    lowerLen: Float = 0.58f,
    bendHint: Vec3 = Vec3(0f, -1f, 0f)
): IKResult {
    val toTarget = target - shoulder
    val maxReach = (upperLen + lowerLen - 0.02f).coerceAtLeast(0.05f)
    val minReach = kotlin.math.abs(upperLen - lowerLen) + 0.04f
    val rawDist = toTarget.length()
    val dist = rawDist.coerceIn(minReach, maxReach)
    val dir = if (rawDist > 1e-5f) toTarget * (1f / rawDist) else Vec3(0f, -1f, 0f)

    val cosAngle = (
        (upperLen * upperLen + dist * dist - lowerLen * lowerLen) /
            (2f * upperLen * dist)
        ).coerceIn(-1f, 1f)
    val along = upperLen * cosAngle
    val perpLen = sqrt((upperLen * upperLen - along * along).coerceAtLeast(0f))

    val proj = bendHint.dot(dir)
    var perp = bendHint - dir * proj
    if (perp.lengthSq() < 1e-5f) {
        perp = dir.cross(Vec3(0f, 0f, 1f))
        if (perp.lengthSq() < 1e-5f) perp = Vec3(1f, 0f, 0f)
    }
    perp = perp.normalized()

    val elbow = shoulder + dir * along + perp * perpLen
    val clampedHand = shoulder + dir * dist
    return IKResult(elbow = elbow, clampedHand = clampedHand)
}
