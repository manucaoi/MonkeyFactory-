package com.example.engine

import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.data.CameraViewMode
import com.example.data.DefensiveWall
import com.example.data.GraphicsQuality
import com.example.data.HatType
import com.example.data.MonkeySkin
import com.example.data.ToolType
import com.example.network.RemotePlayerSnapshot
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Renderizador 3D nativo OpenGL ES 3.0.
 * Suporta 1ª pessoa, 3ª pessoa e VR OpenXR estereoscópico (lado a lado).
 */
class WorldRenderer3D(
    private val physics: HandPhysicsEngine,
    private val onStepFrame: (Float, Long) -> RenderFrameState
) : GLSurfaceView.Renderer {

    data class RenderFrameState(
        val skin: MonkeySkin,
        val hat: HatType,
        val tool: ToolType,
        val flashlightOn: Boolean,
        val cameraMode: CameraViewMode,
        val quality: GraphicsQuality,
        val dynamicWalls: List<DefensiveWall>,
        val remotePlayers: List<RemotePlayerSnapshot>
    )

    private val shader = ShaderProgram()
    private lateinit var boxMesh: MeshBuffer
    private lateinit var sphereMesh: MeshBuffer
    private lateinit var cylMesh: MeshBuffer
    private var terrainMesh: MeshBuffer? = null
    private var builtTerrainStep: Int = -1

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    private var surfaceWidth = 1
    private var surfaceHeight = 1
    private var lastTimeNs = System.nanoTime()
    private var animTimeSec = 0f

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glClearColor(0.11f, 0.23f, 0.25f, 1.0f)

        shader.compile()
        boxMesh = MeshPrimitives.createBox()
        sphereMesh = MeshPrimitives.createSphere(9, 12)
        cylMesh = MeshPrimitives.createCylinder(12)
        terrainMesh = MeshPrimitives.createTerrain(halfExtent = 84f, step = 4.5f)
        builtTerrainStep = GraphicsQuality.MEDIUM.terrainStep
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        surfaceWidth = width.coerceAtLeast(1)
        surfaceHeight = height.coerceAtLeast(1)
        GLES30.glViewport(0, 0, surfaceWidth, surfaceHeight)
    }

    override fun onDrawFrame(gl: GL10?) {
        val nowNs = System.nanoTime()
        val dt = ((nowNs - lastTimeNs) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
        lastTimeNs = nowNs
        animTimeSec += dt

        val state = onStepFrame(dt, System.currentTimeMillis())

        // Atualiza LOD do terreno apenas quando a qualidade muda
        if (state.quality.terrainStep != builtTerrainStep) {
            val step = when (state.quality) {
                GraphicsQuality.LOW -> 7.0f
                GraphicsQuality.MEDIUM -> 4.5f
                GraphicsQuality.HIGH -> 3.0f
            }
            terrainMesh = MeshPrimitives.createTerrain(84f, step)
            builtTerrainStep = state.quality.terrainStep
        }

        // Atmosfera muda sutilmente conforme bioma
        val fogColor = when {
            physics.pos.x < -30f && physics.pos.z < 10f -> floatArrayOf(0.06f, 0.14f, 0.18f) // Caverna
            physics.pos.x < -24f && physics.pos.z >= 10f -> floatArrayOf(0.08f, 0.16f, 0.20f) // Instalação
            physics.pos.y > 16f -> floatArrayOf(0.18f, 0.34f, 0.42f) // Ruínas secretas
            else -> floatArrayOf(0.15f, 0.30f, 0.30f) // Floresta ensolarada
        }
        GLES30.glClearColor(fogColor[0], fogColor[1], fogColor[2], 1.0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        GLES30.glUseProgram(shader.programId)
        GLES30.glUniform3f(shader.uFogColor, fogColor[0], fogColor[1], fogColor[2])
        GLES30.glUniform1f(shader.uFogDistance, state.quality.fogDistance)
        GLES30.glUniform3f(shader.uLightDir, 0.45f, 0.85f, 0.35f)

        val lookDir = Vec3(
            -sin(physics.headYaw) * cos(physics.headPitch),
            sin(physics.headPitch),
            -cos(physics.headYaw) * cos(physics.headPitch)
        ).normalized()
        val headPos = physics.pos + Vec3(0f, 0.56f, 0f)

        GLES30.glUniform1f(shader.uFlashOn, if (state.flashlightOn) 1f else 0f)
        GLES30.glUniform3f(shader.uFlashPos, headPos.x, headPos.y, headPos.z)
        GLES30.glUniform3f(shader.uFlashDir, lookDir.x, lookDir.y, lookDir.z)

        if (state.cameraMode == CameraViewMode.VR_STEREO) {
            val halfW = surfaceWidth / 2
            val aspect = halfW.toFloat() / surfaceHeight.toFloat()
            val rightVec = lookDir.cross(Vec3(0f, 1f, 0f)).normalized()
            val ipdHalf = 0.036f

            // Olho esquerdo
            GLES30.glViewport(0, 0, halfW, surfaceHeight)
            renderSceneEye(headPos - rightVec * ipdHalf, lookDir, aspect, state, drawLocalBody = true)
            // Olho direito
            GLES30.glViewport(halfW, 0, halfW, surfaceHeight)
            renderSceneEye(headPos + rightVec * ipdHalf, lookDir, aspect, state, drawLocalBody = true)
            GLES30.glViewport(0, 0, surfaceWidth, surfaceHeight)
        } else {
            val aspect = surfaceWidth.toFloat() / surfaceHeight.toFloat()
            val camPos = if (state.cameraMode == CameraViewMode.THIRD_PERSON) {
                val dist = 4.2f
                val ideal = headPos - lookDir * dist + Vec3(0f, 1.0f, 0f)
                val terrainFloor = OpenWorld.sampleTerrainHeight(ideal.x, ideal.z) + 0.65f
                Vec3(ideal.x, maxOf(ideal.y, terrainFloor), ideal.z)
            } else {
                headPos
            }
            val targetLook = if (state.cameraMode == CameraViewMode.THIRD_PERSON) {
                (headPos - camPos).normalized()
            } else {
                lookDir
            }
            renderSceneEye(
                camPos,
                targetLook,
                aspect,
                state,
                drawLocalBody = true
            )
        }
    }

    private fun renderSceneEye(
        camPos: Vec3,
        lookDir: Vec3,
        aspect: Float,
        state: RenderFrameState,
        drawLocalBody: Boolean
    ) {
        Matrix.perspectiveM(projMatrix, 0, 68f, aspect, 0.1f, 220f)
        Matrix.setLookAtM(
            viewMatrix, 0,
            camPos.x, camPos.y, camPos.z,
            camPos.x + lookDir.x, camPos.y + lookDir.y, camPos.z + lookDir.z,
            0f, 1f, 0f
        )
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)
        GLES30.glUniform3f(shader.uCameraPos, camPos.x, camPos.y, camPos.z)

        // 1. Terreno multi-bioma colorido por vértice
        Matrix.setIdentityM(modelMatrix, 0)
        bindMatricesAndMaterial(
            color = floatArrayOf(1f, 1f, 1f),
            shininess = 6f,
            spec = 0.04f,
            rim = 0.06f,
            emissive = 0f,
            alpha = 1f,
            useVertexColor = 1f
        )
        terrainMesh?.draw()

        // 2. Estruturas estáticas (copas, vilarejo, instalação, cavernas, ilhas secretas)
        for (box in OpenWorld.staticBoxes) {
            drawBox(
                center = box.center,
                scale = box.halfExtents * 2f,
                color = box.color,
                shininess = if (box.surfaceType == "metal") 80f else 12f,
                spec = if (box.surfaceType == "metal") 0.6f else 0.12f,
                emissive = box.emissive
            )
        }

        // 3. Troncos de árvore escaláveis
        for (cyl in OpenWorld.staticCylinders) {
            val h = cyl.yTop - cyl.yBase
            drawCylinder(
                center = Vec3(cyl.x, cyl.yBase + h / 2f, cyl.z),
                radius = cyl.radius,
                height = h,
                color = cyl.color
            )
        }

        // 4. Paredes defensivas construídas pelos jogadores (sincronizadas!)
        for (wall in state.dynamicWalls) {
            drawBox(
                center = Vec3(wall.posX.toFloat(), wall.posY.toFloat(), wall.posZ.toFloat()),
                scale = Vec3(2.8f, 2.2f, 0.45f),
                color = floatArrayOf(0.24f, 0.85f, 0.56f),
                shininess = 32f,
                spec = 0.35f,
                emissive = 0.15f
            )
        }

        // 5. Moedas flutuantes giratórias
        for (coin in physics.coins) {
            if (!coin.available) continue
            val bob = sin(animTimeSec * 3.0f + coin.position.x) * 0.2f
            drawRotatedBox(
                center = coin.position + Vec3(0f, bob, 0f),
                scale = Vec3(0.55f, 0.55f, 0.16f),
                yawDeg = animTimeSec * 90f,
                color = floatArrayOf(1.0f, 0.78f, 0.15f),
                shininess = 90f,
                spec = 0.9f,
                emissive = 0.55f
            )
        }

        // 6. Monstros de sobrevivência (Sentinelas Sombrios)
        for (m in physics.monsters) {
            val isStunned = m.state == "STUNNED"
            val bodyColor = if (isStunned) floatArrayOf(0.16f, 0.52f, 0.68f) else floatArrayOf(0.18f, 0.08f, 0.12f)
            val eyeColor = if (isStunned) floatArrayOf(0.25f, 0.95f, 1.0f) else floatArrayOf(1.0f, 0.22f, 0.22f)
            val wobble = if (isStunned) sin(animTimeSec * 22f) * 0.08f else 0f
            drawSphere(m.pos + Vec3(wobble, 0f, 0f), Vec3(0.75f, 1.1f, 0.75f), bodyColor, shininess = 24f, spec = 0.3f)
            val fX = sin(m.yaw) * 0.62f
            val fZ = cos(m.yaw) * 0.62f
            drawSphere(m.pos + Vec3(fX - 0.18f, 0.38f, fZ), Vec3(0.14f, 0.14f, 0.14f), eyeColor, emissive = 1.1f)
            drawSphere(m.pos + Vec3(fX + 0.18f, 0.38f, fZ), Vec3(0.14f, 0.14f, 0.14f), eyeColor, emissive = 1.1f)
        }

        // 7. Jogadores remotos cross-play (interpolados!)
        for (remote in state.remotePlayers) {
            drawMonkeyCharacter(
                pos = remote.pos,
                yaw = remote.yaw,
                pitch = remote.pitch,
                leftHand = remote.leftHand,
                rightHand = remote.rightHand,
                leftElbow = remote.leftElbow,
                rightElbow = remote.rightElbow,
                skin = MonkeySkin.fromId(remote.skin),
                hat = HatType.fromId(remote.hat),
                tool = ToolType.fromId(remote.tool),
                leftTouching = false,
                rightTouching = false,
                squash = 0f,
                hideHead = false
            )
        }

        // 8. Nosso personagem (sempre mostra os braços e mãos em 1ª pessoa; corpo inteiro em 3ª!)
        if (drawLocalBody) {
            drawMonkeyCharacter(
                pos = physics.pos,
                yaw = physics.headYaw,
                pitch = physics.headPitch,
                leftHand = physics.leftHandWorld,
                rightHand = physics.rightHandWorld,
                leftElbow = physics.leftElbowWorld,
                rightElbow = physics.rightElbowWorld,
                skin = state.skin,
                hat = state.hat,
                tool = state.tool,
                leftTouching = physics.leftTouching,
                rightTouching = physics.rightTouching,
                squash = physics.landingSquash,
                hideHead = state.cameraMode == CameraViewMode.FIRST_PERSON || state.cameraMode == CameraViewMode.VR_STEREO
            )
        }

        // 9. Lago / Rio Turquesa e Cachoeira (translucidez animada por último)
        val wave = sin(animTimeSec * 2.1f) * 0.06f
        drawBox(
            center = Vec3(42f, OpenWorld.WATER_LEVEL_Y + wave, 8f),
            scale = Vec3(36f, 0.16f, 36f),
            color = floatArrayOf(0.12f, 0.72f, 0.80f),
            shininess = 96f,
            spec = 0.85f,
            alpha = 0.68f
        )
        // Cortina da cachoeira
        drawBox(
            center = Vec3(58f, 6.4f + sin(animTimeSec * 5f) * 0.12f, 8f),
            scale = Vec3(1.2f, 14.5f, 7.5f),
            color = floatArrayOf(0.50f, 0.88f, 0.96f),
            shininess = 64f,
            spec = 0.7f,
            emissive = 0.18f,
            alpha = 0.72f
        )
    }

    private fun drawMonkeyCharacter(
        pos: Vec3,
        yaw: Float,
        pitch: Float,
        leftHand: Vec3,
        rightHand: Vec3,
        leftElbow: Vec3,
        rightElbow: Vec3,
        skin: MonkeySkin,
        hat: HatType,
        tool: ToolType,
        leftTouching: Boolean,
        rightTouching: Boolean,
        squash: Float,
        hideHead: Boolean
    ) {
        val sx = 1f + squash * 0.25f
        val sy = 1f - squash * 0.28f

        // Tronco (sem pernas funcionais — silhueta icônica Gorilla Tag!)
        if (!hideHead) {
            drawSphere(
                pos,
                Vec3(0.42f * sx, 0.50f * sy, 0.38f * sx),
                skin.baseColor,
                skin.shininess,
                skin.specularStrength,
                skin.rimStrength
            )
            // Barriga / Peitoral
            val bellyOffset = rotateY(Vec3(0f, -0.02f, -0.22f), yaw)
            drawSphere(
                pos + bellyOffset,
                Vec3(0.28f * sx, 0.32f * sy, 0.18f),
                skin.bellyColor,
                skin.shininess * 0.7f,
                skin.specularStrength * 0.6f,
                skin.rimStrength
            )

            // Cabeça
            val headPos = pos + Vec3(0f, 0.54f * sy, 0f)
            drawSphere(headPos, Vec3(0.32f, 0.31f, 0.31f), skin.baseColor, skin.shininess, skin.specularStrength, skin.rimStrength)
            // Orelhas
            val lEar = headPos + rotateY(Vec3(-0.32f, 0.04f, 0f), yaw)
            val rEar = headPos + rotateY(Vec3(0.32f, 0.04f, 0f), yaw)
            drawSphere(lEar, Vec3(0.11f, 0.12f, 0.06f), skin.bellyColor, skin.shininess, skin.specularStrength, skin.rimStrength)
            drawSphere(rEar, Vec3(0.11f, 0.12f, 0.06f), skin.bellyColor, skin.shininess, skin.specularStrength, skin.rimStrength)
            // Focinho
            val snout = headPos + rotateY(Vec3(0f, -0.06f, -0.24f), yaw)
            drawSphere(snout, Vec3(0.16f, 0.12f, 0.12f), skin.bellyColor, skin.shininess * 0.6f, skin.specularStrength * 0.5f)
            // Olhos (luminosos no Robô e Plástico!)
            val lEye = headPos + rotateY(Vec3(-0.11f, 0.07f, -0.26f), yaw)
            val rEye = headPos + rotateY(Vec3(0.11f, 0.07f, -0.26f), yaw)
            drawSphere(lEye, Vec3(0.065f, 0.065f, 0.05f), skin.accentColor, shininess = 96f, spec = 0.9f, emissive = skin.emissiveEye)
            drawSphere(rEye, Vec3(0.065f, 0.065f, 0.05f), skin.accentColor, shininess = 96f, spec = 0.9f, emissive = skin.emissiveEye)

            // Chapéu / Acessório
            when (hat) {
                HatType.CAP_AMBER -> drawBox(headPos + Vec3(0f, 0.28f, 0f), Vec3(0.56f, 0.16f, 0.62f), hat.color, 32f, 0.4f)
                HatType.EXPLORER_HAT -> drawCylinder(headPos + Vec3(0f, 0.30f, 0f), 0.42f, 0.18f, hat.color)
                HatType.CROWN_GOLD -> drawCylinder(headPos + Vec3(0f, 0.34f, 0f), 0.26f, 0.20f, hat.color, emissive = 0.35f)
                HatType.VR_VISOR -> drawBox(headPos + rotateY(Vec3(0f, 0.07f, -0.28f), yaw), Vec3(0.46f, 0.18f, 0.18f), hat.color, 96f, 0.9f, emissive = 0.2f)
                HatType.NEON_GLASSES -> drawBox(headPos + rotateY(Vec3(0f, 0.07f, -0.28f), yaw), Vec3(0.44f, 0.10f, 0.10f), hat.color, 96f, 0.9f, emissive = 1.0f)
                HatType.NONE -> Unit
            }
        }

        // Braços articulados com IK de 2 ossos (ombro -> cotovelo -> mão)
        val lShoulder = pos + rotateY(Vec3(-0.34f, 0.22f, 0f), yaw)
        val rShoulder = pos + rotateY(Vec3(0.34f, 0.22f, 0f), yaw)

        drawLimbSegment(lShoulder, leftElbow, 0.11f, skin)
        drawLimbSegment(leftElbow, leftHand, 0.095f, skin)
        drawSphere(leftElbow, Vec3(0.11f, 0.11f, 0.11f), if (skin == MonkeySkin.ROBOT_METAL) skin.accentColor else skin.baseColor, skin.shininess, skin.specularStrength, skin.rimStrength)

        drawLimbSegment(rShoulder, rightElbow, 0.11f, skin)
        drawLimbSegment(rightElbow, rightHand, 0.095f, skin)
        drawSphere(rightElbow, Vec3(0.11f, 0.11f, 0.11f), if (skin == MonkeySkin.ROBOT_METAL) skin.accentColor else skin.baseColor, skin.shininess, skin.specularStrength, skin.rimStrength)

        // Mãos físicas com brilho feedback ao tocar/empurrar superfícies!
        val lHandColor = if (leftTouching) floatArrayOf(1.0f, 0.78f, 0.16f) else skin.bellyColor
        val rHandColor = if (rightTouching) floatArrayOf(1.0f, 0.78f, 0.16f) else skin.bellyColor
        drawSphere(leftHand, Vec3(0.145f, 0.145f, 0.145f), lHandColor, skin.shininess, skin.specularStrength, skin.rimStrength, emissive = if (leftTouching) 0.55f else 0f)
        drawSphere(rightHand, Vec3(0.145f, 0.145f, 0.145f), rHandColor, skin.shininess, skin.specularStrength, skin.rimStrength, emissive = if (rightTouching) 0.55f else 0f)

        // Ferramenta equipada na mão direita
        when (tool) {
            ToolType.FLASHLIGHT -> drawCylinder(rightHand + Vec3(0f, 0.08f, 0f), 0.06f, 0.34f, floatArrayOf(0.95f, 0.78f, 0.20f), emissive = 0.4f)
            ToolType.STUN_BATON -> drawCylinder(rightHand + Vec3(0f, 0.18f, 0f), 0.045f, 0.55f, floatArrayOf(0.24f, 0.94f, 1.0f), emissive = 0.9f)
            ToolType.BUILD_HAMMER -> drawBox(rightHand + Vec3(0f, 0.22f, 0f), Vec3(0.26f, 0.14f, 0.14f), floatArrayOf(0.85f, 0.56f, 0.18f), 48f, 0.6f)
            ToolType.NONE -> Unit
        }
    }

    private fun drawLimbSegment(a: Vec3, b: Vec3, radius: Float, skin: MonkeySkin) {
        val diff = b - a
        val len = diff.length()
        if (len < 0.02f) return
        val mid = (a + b) * 0.5f
        val dir = diff * (1f / len)

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, mid.x, mid.y, mid.z)

        // Rotaciona eixo Y para alinhar com o vetor ombro->cotovelo ou cotovelo->mão
        val dotY = dir.y.coerceIn(-1f, 1f)
        val angleDeg = (acos(dotY) * 180.0 / PI).toFloat()
        val ax = dir.z
        val az = -dir.x
        val axisLen = sqrt(ax * ax + az * az)
        if (axisLen > 1e-4f) {
            Matrix.rotateM(modelMatrix, 0, angleDeg, ax / axisLen, 0f, az / axisLen)
        } else if (dotY < 0f) {
            Matrix.rotateM(modelMatrix, 0, 180f, 1f, 0f, 0f)
        }

        Matrix.scaleM(modelMatrix, 0, radius, len, radius)
        bindMatricesAndMaterial(skin.baseColor, skin.shininess, skin.specularStrength, skin.rimStrength, 0f, 1f, 0f)
        cylMesh.draw()
    }

    private fun drawBox(
        center: Vec3,
        scale: Vec3,
        color: FloatArray,
        shininess: Float = 16f,
        spec: Float = 0.15f,
        emissive: Float = 0f,
        alpha: Float = 1f
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, center.x, center.y, center.z)
        Matrix.scaleM(modelMatrix, 0, scale.x, scale.y, scale.z)
        bindMatricesAndMaterial(color, shininess, spec, 0.15f, emissive, alpha, 0f)
        boxMesh.draw()
    }

    private fun drawRotatedBox(
        center: Vec3,
        scale: Vec3,
        yawDeg: Float,
        color: FloatArray,
        shininess: Float = 32f,
        spec: Float = 0.5f,
        emissive: Float = 0f
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, center.x, center.y, center.z)
        Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
        Matrix.scaleM(modelMatrix, 0, scale.x, scale.y, scale.z)
        bindMatricesAndMaterial(color, shininess, spec, 0.25f, emissive, 1f, 0f)
        boxMesh.draw()
    }

    private fun drawCylinder(
        center: Vec3,
        radius: Float,
        height: Float,
        color: FloatArray,
        emissive: Float = 0f
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, center.x, center.y, center.z)
        Matrix.scaleM(modelMatrix, 0, radius, height, radius)
        bindMatricesAndMaterial(color, 10f, 0.1f, 0.1f, emissive, 1f, 0f)
        cylMesh.draw()
    }

    private fun drawSphere(
        center: Vec3,
        scale: Vec3,
        color: FloatArray,
        shininess: Float = 24f,
        spec: Float = 0.25f,
        rim: Float = 0.25f,
        emissive: Float = 0f
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, center.x, center.y, center.z)
        Matrix.scaleM(modelMatrix, 0, scale.x, scale.y, scale.z)
        bindMatricesAndMaterial(color, shininess, spec, rim, emissive, 1f, 0f)
        sphereMesh.draw()
    }

    private fun bindMatricesAndMaterial(
        color: FloatArray,
        shininess: Float,
        spec: Float,
        rim: Float,
        emissive: Float,
        alpha: Float,
        useVertexColor: Float
    ) {
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(shader.uMvpMatrix, 1, false, mvpMatrix, 0)
        GLES30.glUniformMatrix4fv(shader.uModelMatrix, 1, false, modelMatrix, 0)
        GLES30.glUniform3f(shader.uColor, color[0], color[1], color[2])
        GLES30.glUniform1f(shader.uShininess, shininess)
        GLES30.glUniform1f(shader.uSpecularStrength, spec)
        GLES30.glUniform1f(shader.uRimStrength, rim)
        GLES30.glUniform1f(shader.uEmissive, emissive)
        GLES30.glUniform1f(shader.uAlpha, alpha)
        GLES30.glUniform1f(shader.uUseVertexColor, useVertexColor)
    }
}
