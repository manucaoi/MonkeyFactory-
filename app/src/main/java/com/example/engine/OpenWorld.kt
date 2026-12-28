package com.example.engine

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class BoxCollider(
    val id: String,
    val center: Vec3,
    val halfExtents: Vec3,
    val color: FloatArray,
    val climbable: Boolean = true,
    val surfaceType: String = "stone",
    val emissive: Float = 0f
)

data class CylinderCollider(
    val id: String,
    val x: Float,
    val z: Float,
    val radius: Float,
    val yBase: Float,
    val yTop: Float,
    val color: FloatArray,
    val climbable: Boolean = true,
    val surfaceType: String = "wood"
)

data class CoinNode(
    val id: String,
    val position: Vec3,
    val value: Long,
    var available: Boolean = true,
    var respawnAtMs: Long = 0L
)

data class ContactHit(
    val normal: Vec3,
    val penetration: Float,
    val point: Vec3,
    val climbable: Boolean,
    val surfaceType: String
)

/**
 * Espelho determinístico 1:1 do mundo aberto autoritativo (/server/src/worldColliders.js).
 * Contém Floresta Esmeralda, Montanhas, Lago/Rio, Cachoeira, Cavernas Cristalinas,
 * Vilarejo Abandonado, Instalação Misteriosa e Ruínas Secretas Flutuantes.
 */
object OpenWorld {
    const val WORLD_HALF_SIZE = 180f
    const val KILL_PLANE_Y = -25f
    const val WATER_LEVEL_Y = -0.75f
    val SPAWN_POINT = Vec3(0f, 2.2f, 0f)

    fun sampleTerrainHeight(x: Float, z: Float): Float {
        val rolling =
            sin(x * 0.045f) * cos(z * 0.042f) * 2.4f +
                sin(x * 0.095f + 1.3f) * sin(z * 0.088f - 0.5f) * 1.1f

        val centerDist = sqrt(x * x + z * z)
        val spawnFlatten = ((centerDist - 8f) / 14f).coerceIn(0f, 1f)
        var h = rolling * spawnFlatten

        // Montanhas ao Norte (z < -28)
        if (z < -28f) {
            val nf = ((-z - 28f) / 55f).coerceIn(0f, 1f)
            h += nf * nf * 18.0f + sin(x * 0.12f) * nf * 4.2f
        }

        // Bacia do Lago / Rio ao Leste
        val lakeDist = hypot(x - 42f, z - 8f)
        if (lakeDist < 22f) {
            val depth = 1f - lakeDist / 22f
            h -= depth * depth * 3.8f
        }

        // Platô da Cachoeira (x > 52)
        if (x > 52f) {
            val cliff = ((x - 52f) / 18f).coerceIn(0f, 1f)
            h += cliff * 14.5f
        }

        // Colina da Instalação Misteriosa (Sudoeste)
        val labDist = hypot(x + 48f, z - 38f)
        if (labDist < 24f) {
            val plateau = ((24f - labDist) / 10f).coerceIn(0f, 1f)
            h = h * (1f - plateau) + 4.8f * plateau
        }

        return h
    }

    fun sampleTerrainNormal(x: Float, z: Float): Vec3 {
        val eps = 0.35f
        val hL = sampleTerrainHeight(x - eps, z)
        val hR = sampleTerrainHeight(x + eps, z)
        val hD = sampleTerrainHeight(x, z - eps)
        val hU = sampleTerrainHeight(x, z + eps)
        return Vec3(hL - hR, 2f * eps, hD - hU).normalized()
    }

    fun getBiomeLabel(pos: Vec3): String = when {
        pos.y > 16f -> "Ruínas Secretas"
        pos.x < -30f && pos.z < 10f -> "Cavernas Cristalinas"
        pos.x < -24f && pos.z >= 10f -> "Instalação Misteriosa"
        pos.z > 28f -> "Vilarejo Abandonado"
        pos.x > 26f && hypot(pos.x - 42f, pos.z - 8f) < 22f -> "Lago & Rio Turquesa"
        pos.x > 50f -> "Cachoeira Alta"
        pos.z < -30f -> "Montanhas do Norte"
        else -> "Floresta Esmeralda"
    }

    val staticCylinders: List<CylinderCollider> by lazy {
        val coords = listOf(
            floatArrayOf(-10f, -8f, 1.05f, 13f),
            floatArrayOf(11f, -6f, 1.15f, 15f),
            floatArrayOf(-8f, 12f, 0.95f, 11f),
            floatArrayOf(14f, 14f, 1.1f, 14f),
            floatArrayOf(-22f, 4f, 1.2f, 16f),
            floatArrayOf(2f, -20f, 1.3f, 18f),
            floatArrayOf(-18f, -22f, 1.1f, 14f),
            floatArrayOf(22f, -18f, 1.0f, 13f)
        )
        coords.mapIndexed { idx, c ->
            val base = sampleTerrainHeight(c[0], c[1])
            CylinderCollider(
                id = "tree_$idx",
                x = c[0],
                z = c[1],
                radius = c[2],
                yBase = base - 0.5f,
                yTop = base + c[3],
                color = floatArrayOf(0.36f, 0.23f, 0.14f),
                surfaceType = "wood"
            )
        }
    }

    val staticBoxes: List<BoxCollider> by lazy {
        val list = mutableListOf<BoxCollider>()

        // Copas escaláveis das árvores gigantes
        staticCylinders.forEachIndexed { idx, tree ->
            list.add(
                BoxCollider(
                    id = "canopy_$idx",
                    center = Vec3(tree.x, tree.yTop + 0.45f, tree.z),
                    halfExtents = Vec3(tree.radius * 3.1f, 0.55f, tree.radius * 3.1f),
                    color = floatArrayOf(0.11f, 0.54f, 0.28f),
                    surfaceType = "foliage"
                )
            )
            // Segunda camada decorativa da copa
            list.add(
                BoxCollider(
                    id = "canopy_top_$idx",
                    center = Vec3(tree.x, tree.yTop + 1.5f, tree.z),
                    halfExtents = Vec3(tree.radius * 2.1f, 0.6f, tree.radius * 2.1f),
                    color = floatArrayOf(0.16f, 0.68f, 0.34f),
                    surfaceType = "foliage"
                )
            )
        }

        // Paredes de escalada e ponte próximas ao spawn (parkour Gorilla Tag!)
        val bark = floatArrayOf(0.45f, 0.30f, 0.18f)
        list.add(BoxCollider("climb_wall_1", Vec3(-6f, 3.2f, -14f), Vec3(2.2f, 3.5f, 0.5f), bark, surfaceType = "wood"))
        list.add(BoxCollider("climb_wall_2", Vec3(-6f, 3.2f, -10.8f), Vec3(2.2f, 3.5f, 0.5f), bark, surfaceType = "wood"))
        list.add(BoxCollider("bridge_1", Vec3(0f, 6.2f, -12.4f), Vec3(4.5f, 0.35f, 1.8f), floatArrayOf(0.56f, 0.38f, 0.20f), surfaceType = "wood"))
        list.add(BoxCollider("rock_ramp_1", Vec3(9f, 1.8f, 3f), Vec3(2.8f, 1.8f, 2.8f), floatArrayOf(0.40f, 0.44f, 0.46f), surfaceType = "stone"))

        // Vilarejo Abandonado (Sul)
        val cabins = listOf(0f to 38f, -12f to 44f, 14f to 42f, 2f to 54f)
        cabins.forEachIndexed { idx, (x, z) ->
            val base = sampleTerrainHeight(x, z)
            list.add(
                BoxCollider(
                    id = "cabin_$idx",
                    center = Vec3(x, base + 2.1f, z),
                    halfExtents = Vec3(3.6f, 2.1f, 3.0f),
                    color = floatArrayOf(0.39f, 0.28f, 0.20f),
                    surfaceType = "wood"
                )
            )
            // Telhado estilizado
            list.add(
                BoxCollider(
                    id = "cabin_roof_$idx",
                    center = Vec3(x, base + 4.5f, z),
                    halfExtents = Vec3(4.1f, 0.45f, 3.5f),
                    color = floatArrayOf(0.54f, 0.22f, 0.16f),
                    surfaceType = "wood"
                )
            )
        }

        // Instalação Misteriosa (Sudoeste)
        val labBase = sampleTerrainHeight(-48f, 38f)
        list.add(
            BoxCollider(
                id = "lab_core",
                center = Vec3(-48f, labBase + 3.2f, 38f),
                halfExtents = Vec3(6.5f, 3.2f, 5.5f),
                color = floatArrayOf(0.24f, 0.30f, 0.34f),
                surfaceType = "metal"
            )
        )
        list.add(
            BoxCollider(
                id = "lab_beacon",
                center = Vec3(-48f, labBase + 6.9f, 38f),
                halfExtents = Vec3(1.6f, 0.6f, 1.6f),
                color = floatArrayOf(0.18f, 0.92f, 1.0f),
                surfaceType = "crystal",
                emissive = 1.0f
            )
        )
        list.add(
            BoxCollider(
                id = "lab_tower",
                center = Vec3(-42f, labBase + 8.0f, 34f),
                halfExtents = Vec3(2.0f, 8.0f, 2.0f),
                color = floatArrayOf(0.30f, 0.36f, 0.40f),
                surfaceType = "metal"
            )
        )

        // Cavernas Cristalinas (Oeste)
        val caveBase = sampleTerrainHeight(-40f, -14f)
        val rock = floatArrayOf(0.22f, 0.26f, 0.30f)
        list.add(BoxCollider("cave_l", Vec3(-36f, caveBase + 4.5f, -18f), Vec3(2.4f, 4.5f, 2.4f), rock))
        list.add(BoxCollider("cave_r", Vec3(-36f, caveBase + 4.5f, -10f), Vec3(2.4f, 4.5f, 2.4f), rock))
        list.add(BoxCollider("cave_roof", Vec3(-42f, caveBase + 9.2f, -14f), Vec3(8.5f, 1.6f, 7.0f), rock))
        list.add(
            BoxCollider(
                "cave_crystal",
                Vec3(-41f, caveBase + 1.8f, -14f),
                Vec3(0.8f, 1.8f, 0.8f),
                floatArrayOf(0.25f, 0.95f, 1.0f),
                surfaceType = "crystal",
                emissive = 0.9f
            )
        )

        // Área Secreta Flutuante (Ruínas Elevadas com brilho místico)
        list.add(
            BoxCollider(
                "secret_1",
                Vec3(0f, 20.5f, -26f),
                Vec3(5.5f, 0.9f, 5.5f),
                floatArrayOf(0.38f, 0.82f, 0.92f),
                surfaceType = "crystal",
                emissive = 0.35f
            )
        )
        list.add(
            BoxCollider(
                "secret_2",
                Vec3(18f, 23.0f, -14f),
                Vec3(4.0f, 0.8f, 4.0f),
                floatArrayOf(0.95f, 0.72f, 0.24f),
                surfaceType = "crystal",
                emissive = 0.4f
            )
        )

        list
    }

    fun createInitialCoins(): List<CoinNode> = listOf(
        CoinNode("coin_0", Vec3(0f, 7.6f, -12.4f), 5L),
        CoinNode("coin_1", Vec3(-6f, 4.6f, -12.4f), 5L),
        CoinNode("coin_2", Vec3(9f, 4.5f, 3f), 5L),
        CoinNode("coin_3", Vec3(11f, 16.5f, -6f), 10L),
        CoinNode("coin_4", Vec3(-10f, 14.5f, -8f), 10L),
        CoinNode("coin_5", Vec3(42f, 0.2f, 8f), 12L),
        CoinNode("coin_6", Vec3(0f, 4.9f, 38f), 8L),
        CoinNode("coin_7", Vec3(-48f, 12.2f, 38f), 15L),
        CoinNode("coin_8", Vec3(-40f, 11.8f, -14f), 15L),
        CoinNode("coin_9", Vec3(0f, 22.8f, -26f), 30L),
        CoinNode("coin_10", Vec3(18f, 25.2f, -14f), 40L),
        // Moeda próxima ao spawn para recompensa imediata de teste
        CoinNode("coin_spawn", Vec3(0f, 1.3f, -5.5f), 5L)
    )

    fun intersectSphereAABB(center: Vec3, radius: Float, box: BoxCollider): ContactHit? {
        val minX = box.center.x - box.halfExtents.x
        val maxX = box.center.x + box.halfExtents.x
        val minY = box.center.y - box.halfExtents.y
        val maxY = box.center.y + box.halfExtents.y
        val minZ = box.center.z - box.halfExtents.z
        val maxZ = box.center.z + box.halfExtents.z

        val cx = center.x.coerceIn(minX, maxX)
        val cy = center.y.coerceIn(minY, maxY)
        val cz = center.z.coerceIn(minZ, maxZ)

        val dx = center.x - cx
        val dy = center.y - cy
        val dz = center.z - cz
        val distSq = dx * dx + dy * dy + dz * dz
        if (distSq >= radius * radius) return null

        val dist = sqrt(distSq)
        if (dist > 1e-5f) {
            return ContactHit(
                normal = Vec3(dx / dist, dy / dist, dz / dist),
                penetration = radius - dist,
                point = Vec3(cx, cy, cz),
                climbable = box.climbable,
                surfaceType = box.surfaceType
            )
        }

        val penL = abs(center.x - minX)
        val penR = abs(maxX - center.x)
        val penD = abs(center.y - minY)
        val penU = abs(maxY - center.y)
        val penB = abs(center.z - minZ)
        val penF = abs(maxZ - center.z)
        val minPen = min(min(penL, penR), min(min(penD, penU), min(penB, penF)))
        val n = when (minPen) {
            penL -> Vec3(-1f, 0f, 0f)
            penR -> Vec3(1f, 0f, 0f)
            penD -> Vec3(0f, -1f, 0f)
            penU -> Vec3(0f, 1f, 0f)
            penB -> Vec3(0f, 0f, -1f)
            else -> Vec3(0f, 0f, 1f)
        }
        return ContactHit(n, minPen + radius, Vec3(cx, cy, cz), box.climbable, box.surfaceType)
    }

    fun intersectSphereCylinder(center: Vec3, radius: Float, cyl: CylinderCollider): ContactHit? {
        if (center.y + radius < cyl.yBase || center.y - radius > cyl.yTop) return null
        val dx = center.x - cyl.x
        val dz = center.z - cyl.z
        val radial = sqrt(dx * dx + dz * dz)
        val sumR = cyl.radius + radius
        if (radial >= sumR) return null

        if (center.y > cyl.yTop && center.y - cyl.yTop < radius && radial <= cyl.radius) {
            return ContactHit(
                normal = Vec3(0f, 1f, 0f),
                penetration = radius - (center.y - cyl.yTop),
                point = Vec3(center.x, cyl.yTop, center.z),
                climbable = true,
                surfaceType = cyl.surfaceType
            )
        }

        val nx = if (radial > 1e-5f) dx / radial else 1f
        val nz = if (radial > 1e-5f) dz / radial else 0f
        return ContactHit(
            normal = Vec3(nx, 0f, nz),
            penetration = sumR - radial,
            point = Vec3(cyl.x + nx * cyl.radius, center.y.coerceIn(cyl.yBase, cyl.yTop), cyl.z + nz * cyl.radius),
            climbable = cyl.climbable,
            surfaceType = cyl.surfaceType
        )
    }

    fun collectContacts(center: Vec3, radius: Float, dynamicWalls: List<BoxCollider>): List<ContactHit> {
        val hits = mutableListOf<ContactHit>()

        val terrainY = sampleTerrainHeight(center.x, center.z)
        if (center.y - radius < terrainY) {
            hits.add(
                ContactHit(
                    normal = sampleTerrainNormal(center.x, center.z),
                    penetration = terrainY - (center.y - radius),
                    point = Vec3(center.x, terrainY, center.z),
                    climbable = true,
                    surfaceType = "terrain"
                )
            )
        }

        for (box in staticBoxes) {
            intersectSphereAABB(center, radius, box)?.let { hits.add(it) }
        }
        for (cyl in staticCylinders) {
            intersectSphereCylinder(center, radius, cyl)?.let { hits.add(it) }
        }
        for (wall in dynamicWalls) {
            intersectSphereAABB(center, radius, wall)?.let { hits.add(it) }
        }
        return hits
    }
}
