package com.example.engine

import android.opengl.GLES30
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class MeshBuffer(vertices: FloatArray) {
    val vertexCount: Int = vertices.size / 9 // pos(3) + normal(3) + color(3)
    private val buffer: FloatBuffer = ByteBuffer
        .allocateDirect(vertices.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(vertices)
            position(0)
        }

    fun draw(mode: Int = GLES30.GL_TRIANGLES) {
        val stride = 9 * 4
        buffer.position(0)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, buffer)

        buffer.position(3)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, buffer)

        buffer.position(6)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 3, GLES30.GL_FLOAT, false, stride, buffer)

        GLES30.glDrawArrays(mode, 0, vertexCount)
    }
}

object MeshPrimitives {
    private fun pushVert(
        out: MutableList<Float>,
        px: Float, py: Float, pz: Float,
        nx: Float, ny: Float, nz: Float,
        cr: Float = 1f, cg: Float = 1f, cb: Float = 1f
    ) {
        out.add(px); out.add(py); out.add(pz)
        out.add(nx); out.add(ny); out.add(nz)
        out.add(cr); out.add(cg); out.add(cb)
    }

    fun createBox(): MeshBuffer {
        val v = mutableListOf<Float>()
        val faces = listOf(
            // Front (+Z)
            Triple(floatArrayOf(0f, 0f, 1f), arrayOf(
                floatArrayOf(-0.5f, -0.5f, 0.5f), floatArrayOf(0.5f, -0.5f, 0.5f), floatArrayOf(0.5f, 0.5f, 0.5f),
                floatArrayOf(-0.5f, -0.5f, 0.5f), floatArrayOf(0.5f, 0.5f, 0.5f), floatArrayOf(-0.5f, 0.5f, 0.5f)
            ), Unit),
            // Back (-Z)
            Triple(floatArrayOf(0f, 0f, -1f), arrayOf(
                floatArrayOf(0.5f, -0.5f, -0.5f), floatArrayOf(-0.5f, -0.5f, -0.5f), floatArrayOf(-0.5f, 0.5f, -0.5f),
                floatArrayOf(0.5f, -0.5f, -0.5f), floatArrayOf(-0.5f, 0.5f, -0.5f), floatArrayOf(0.5f, 0.5f, -0.5f)
            ), Unit),
            // Left (-X)
            Triple(floatArrayOf(-1f, 0f, 0f), arrayOf(
                floatArrayOf(-0.5f, -0.5f, -0.5f), floatArrayOf(-0.5f, -0.5f, 0.5f), floatArrayOf(-0.5f, 0.5f, 0.5f),
                floatArrayOf(-0.5f, -0.5f, -0.5f), floatArrayOf(-0.5f, 0.5f, 0.5f), floatArrayOf(-0.5f, 0.5f, -0.5f)
            ), Unit),
            // Right (+X)
            Triple(floatArrayOf(1f, 0f, 0f), arrayOf(
                floatArrayOf(0.5f, -0.5f, 0.5f), floatArrayOf(0.5f, -0.5f, -0.5f), floatArrayOf(0.5f, 0.5f, -0.5f),
                floatArrayOf(0.5f, -0.5f, 0.5f), floatArrayOf(0.5f, 0.5f, -0.5f), floatArrayOf(0.5f, 0.5f, 0.5f)
            ), Unit),
            // Top (+Y)
            Triple(floatArrayOf(0f, 1f, 0f), arrayOf(
                floatArrayOf(-0.5f, 0.5f, 0.5f), floatArrayOf(0.5f, 0.5f, 0.5f), floatArrayOf(0.5f, 0.5f, -0.5f),
                floatArrayOf(-0.5f, 0.5f, 0.5f), floatArrayOf(0.5f, 0.5f, -0.5f), floatArrayOf(-0.5f, 0.5f, -0.5f)
            ), Unit),
            // Bottom (-Y)
            Triple(floatArrayOf(0f, -1f, 0f), arrayOf(
                floatArrayOf(-0.5f, -0.5f, -0.5f), floatArrayOf(0.5f, -0.5f, -0.5f), floatArrayOf(0.5f, -0.5f, 0.5f),
                floatArrayOf(-0.5f, -0.5f, -0.5f), floatArrayOf(0.5f, -0.5f, 0.5f), floatArrayOf(-0.5f, -0.5f, 0.5f)
            ), Unit)
        )
        for ((n, pts, _) in faces) {
            for (p in pts) pushVert(v, p[0], p[1], p[2], n[0], n[1], n[2])
        }
        return MeshBuffer(v.toFloatArray())
    }

    fun createSphere(stacks: Int = 10, slices: Int = 14): MeshBuffer {
        val v = mutableListOf<Float>()
        for (i in 0 until stacks) {
            val phi1 = (i.toFloat() / stacks) * PI.toFloat()
            val phi2 = ((i + 1).toFloat() / stacks) * PI.toFloat()
            for (j in 0 until slices) {
                val th1 = (j.toFloat() / slices) * 2f * PI.toFloat()
                val th2 = ((j + 1).toFloat() / slices) * 2f * PI.toFloat()

                val p1 = spherePt(phi1, th1)
                val p2 = spherePt(phi2, th1)
                val p3 = spherePt(phi2, th2)
                val p4 = spherePt(phi1, th2)

                pushVert(v, p1.x, p1.y, p1.z, p1.x, p1.y, p1.z)
                pushVert(v, p2.x, p2.y, p2.z, p2.x, p2.y, p2.z)
                pushVert(v, p3.x, p3.y, p3.z, p3.x, p3.y, p3.z)

                pushVert(v, p1.x, p1.y, p1.z, p1.x, p1.y, p1.z)
                pushVert(v, p3.x, p3.y, p3.z, p3.x, p3.y, p3.z)
                pushVert(v, p4.x, p4.y, p4.z, p4.x, p4.y, p4.z)
            }
        }
        return MeshBuffer(v.toFloatArray())
    }

    private fun spherePt(phi: Float, theta: Float): Vec3 = Vec3(
        sin(phi) * cos(theta),
        cos(phi),
        sin(phi) * sin(theta)
    )

    fun createCylinder(segments: Int = 14): MeshBuffer {
        val v = mutableListOf<Float>()
        for (i in 0 until segments) {
            val a1 = (i.toFloat() / segments) * 2f * PI.toFloat()
            val a2 = ((i + 1).toFloat() / segments) * 2f * PI.toFloat()
            val x1 = cos(a1); val z1 = sin(a1)
            val x2 = cos(a2); val z2 = sin(a2)

            // Side
            pushVert(v, x1, -0.5f, z1, x1, 0f, z1)
            pushVert(v, x2, -0.5f, z2, x2, 0f, z2)
            pushVert(v, x2, 0.5f, z2, x2, 0f, z2)
            pushVert(v, x1, -0.5f, z1, x1, 0f, z1)
            pushVert(v, x2, 0.5f, z2, x2, 0f, z2)
            pushVert(v, x1, 0.5f, z1, x1, 0f, z1)

            // Top cap
            pushVert(v, 0f, 0.5f, 0f, 0f, 1f, 0f)
            pushVert(v, x1, 0.5f, z1, 0f, 1f, 0f)
            pushVert(v, x2, 0.5f, z2, 0f, 1f, 0f)
        }
        return MeshBuffer(v.toFloatArray())
    }

    /**
     * Terreno multi-bioma colorido por vértice com suporte a LOD (step 1/2/3).
     */
    fun createTerrain(halfExtent: Float = 84f, step: Float = 3.5f): MeshBuffer {
        val v = mutableListOf<Float>()
        var x = -halfExtent
        while (x < halfExtent) {
            var z = -halfExtent
            while (z < halfExtent) {
                val x1 = x + step
                val z1 = z + step
                val p00 = terrainVertex(x, z)
                val p10 = terrainVertex(x1, z)
                val p11 = terrainVertex(x1, z1)
                val p01 = terrainVertex(x, z1)

                emitTerrainVert(v, p00)
                emitTerrainVert(v, p01)
                emitTerrainVert(v, p11)

                emitTerrainVert(v, p00)
                emitTerrainVert(v, p11)
                emitTerrainVert(v, p10)
                z += step
            }
            x += step
        }
        return MeshBuffer(v.toFloatArray())
    }

    private data class TerrainVert(val p: Vec3, val n: Vec3, val r: Float, val g: Float, val b: Float)

    private fun terrainVertex(x: Float, z: Float): TerrainVert {
        val h = OpenWorld.sampleTerrainHeight(x, z)
        val n = OpenWorld.sampleTerrainNormal(x, z)
        val lakeDist = hypot(x - 42f, z - 8f)

        val (r, g, b) = when {
            h < -0.55f || lakeDist < 17.5f -> Triple(0.68f, 0.60f, 0.40f) // Areia do lago/rio
            z < -34f && h > 7f -> Triple(0.46f, 0.50f, 0.54f) // Rocha montanhosa
            x < -28f && z < 8f -> Triple(0.24f, 0.32f, 0.36f) // Entrada da caverna
            x < -30f && z > 18f -> Triple(0.28f, 0.33f, 0.30f) // Platô da instalação
            z > 28f -> Triple(0.32f, 0.42f, 0.24f) // Grama do vilarejo
            else -> {
                val shade = ((h + 2f) * 0.03f).coerceIn(-0.08f, 0.12f)
                Triple(0.14f + shade, 0.50f + shade * 1.1f, 0.24f + shade * 0.5f) // Floresta esmeralda
            }
        }
        return TerrainVert(Vec3(x, h, z), n, r, g, b)
    }

    private fun emitTerrainVert(out: MutableList<Float>, tv: TerrainVert) {
        pushVert(out, tv.p.x, tv.p.y, tv.p.z, tv.n.x, tv.n.y, tv.n.z, tv.r, tv.g, tv.b)
    }
}
