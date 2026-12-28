package com.example.ui

import android.opengl.GLSurfaceView
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Construction
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ControlMode
import com.example.data.GraphicsQuality
import com.example.data.HatType
import com.example.data.MonkeySkin
import com.example.data.ToolType
import com.example.engine.OpenXrBridge
import com.example.engine.WorldRenderer3D

@Composable
fun GamePlayScreen(viewModel: GameViewModel) {
    BackHandler { viewModel.leaveRoom() }

    val context = LocalContext.current
    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val profile = viewModel.currentProfile
    val mode = ControlMode.fromId(profile.controlMode)
    val quality = GraphicsQuality.fromId(profile.graphicsQuality)
    val skin = MonkeySkin.fromId(profile.equippedSkin)
    val hat = HatType.fromId(profile.equippedHat)
    val tool = ToolType.fromId(profile.equippedTool)

    val cameraMode by viewModel.cameraMode.collectAsStateWithLifecycle()
    val flashlightOn by viewModel.flashlightOn.collectAsStateWithLifecycle()
    val biome by viewModel.hudBiome.collectAsStateWithLifecycle()
    val hp by viewModel.hudHp.collectAsStateWithLifecycle()
    val animState by viewModel.hudAnim.collectAsStateWithLifecycle()
    val networkBadge by viewModel.networkBadge.collectAsStateWithLifecycle()
    val roomPlayers by viewModel.roomPlayers.collectAsStateWithLifecycle()
    val roomWalls by viewModel.roomWalls.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    // Carregamento sob demanda do módulo VR: no modo Mobile nenhum recurso/sensor VR é inicializado.
    val wantsVrModule = mode == ControlMode.VR_OPENXR || cameraMode == com.example.data.CameraViewMode.VR_STEREO
    val xrBridge = remember(wantsVrModule) {
        if (wantsVrModule) OpenXrBridge(context) else null
    }

    // Feedback háptico sutil nos empurrões de mão e ativação sob demanda do módulo VR
    DisposableEffect(xrBridge) {
        val vibrator = try {
            context.getSystemService(Vibrator::class.java)
        } catch (_: Exception) {
            null
        }
        viewModel.physics.onHapticImpulse = { intensity ->
            if (vibrator != null && vibrator.hasVibrator() && intensity > 0.35f) {
                try {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                        vibrator.vibrate(
                            VibrationEffect.createOneShot(18L, (intensity * 110).toInt().coerceIn(30, 120))
                        )
                    }
                } catch (_: Exception) {
                }
            }
        }
        xrBridge?.start()
        onDispose {
            xrBridge?.stop()
            viewModel.physics.onHapticImpulse = null
        }
    }

    val dynamicBoxes = remember(roomWalls) {
        roomWalls.map { w ->
            com.example.engine.BoxCollider(
                id = w.id,
                center = com.example.engine.Vec3(w.posX.toFloat(), w.posY.toFloat(), w.posZ.toFloat()),
                halfExtents = com.example.engine.Vec3(1.4f, 1.1f, 0.225f),
                color = floatArrayOf(0.24f, 0.85f, 0.56f),
                climbable = true,
                surfaceType = "reinforced"
            )
        }
    }

    val renderer = remember(xrBridge) {
        WorldRenderer3D(viewModel.physics) { dt, nowMs ->
            val liveProfile = viewModel.currentProfile
            val liveMode = ControlMode.fromId(liveProfile.controlMode)
            if (liveMode == ControlMode.VR_OPENXR && xrBridge?.sensorActive == true) {
                viewModel.physics.headYaw = xrBridge.headYaw
                viewModel.physics.headPitch = xrBridge.headPitch
            }
            val liveWalls = viewModel.roomWalls.value
            val liveWallBoxes = liveWalls.map { w ->
                com.example.engine.BoxCollider(
                    id = w.id,
                    center = com.example.engine.Vec3(w.posX.toFloat(), w.posY.toFloat(), w.posZ.toFloat()),
                    halfExtents = com.example.engine.Vec3(1.4f, 1.1f, 0.225f),
                    color = floatArrayOf(0.24f, 0.85f, 0.56f),
                    climbable = true,
                    surfaceType = "reinforced"
                )
            }
            viewModel.physics.step(dt, nowMs, liveMode, liveWallBoxes)
            WorldRenderer3D.RenderFrameState(
                skin = MonkeySkin.fromId(liveProfile.equippedSkin),
                hat = HatType.fromId(liveProfile.equippedHat),
                tool = ToolType.fromId(liveProfile.equippedTool),
                flashlightOn = viewModel.flashlightOn.value,
                cameraMode = viewModel.cameraMode.value,
                quality = GraphicsQuality.fromId(liveProfile.graphicsQuality),
                dynamicWalls = liveWalls,
                remotePlayers = viewModel.getRemotePlayersForRenderer()
            )
        }
    }

    val joystickSize = (112f * profile.joystickScale.toFloat().coerceIn(0.65f, 1.5f)).dp

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. Viewport 3D Nativo OpenGL ES 3.0
        AndroidView(
            factory = { ctx ->
                GLSurfaceView(ctx).apply {
                    setEGLContextClientVersion(3)
                    setRenderer(renderer)
                    renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        viewModel.physics.addCameraLook(
                            deltaYaw = -dragAmount.x * 0.0045f,
                            deltaPitch = -dragAmount.y * 0.0038f
                        )
                    }
                }
        )

        // 2. HUD Superior (Bioma, HP, Moedas, Jogadores Cross-Play, Sair)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                FilledTonalIconButton(
                    onClick = { viewModel.leaveRoom() },
                    modifier = Modifier.testTag("leave_room_button"),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                    )
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Sair da sala")
                }

                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(99.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Default.Favorite, contentDescription = "Vida", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                            Text("$hp", style = MaterialTheme.typography.labelLarge)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Default.MonetizationOn, contentDescription = "Moedas", tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(16.dp))
                            Text("${profile.coins}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Default.People, contentDescription = "Jogadores", tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(16.dp))
                            Text("${roomPlayers.size.coerceAtLeast(1)}", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }

                FilledTonalIconButton(
                    onClick = { viewModel.cycleCameraMode() },
                    modifier = Modifier.testTag("cycle_camera_button"),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                    )
                ) {
                    Icon(Icons.Default.Cameraswitch, contentDescription = "Alternar câmera")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = "$biome · $animState · ${cameraMode.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Default.Public, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(12.dp))
                        Text(networkBadge, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            AnimatedVisibility(visible = statusMessage != null) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f),
                    shape = RoundedCornerShape(12.dp),
                    onClick = { viewModel.clearMessage() }
                ) {
                    Text(
                        text = statusMessage ?: "",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }

        // 3. Controles Inferiores (Dual Hand Joysticks / Convencional / VR OpenXR + Barra de Sobrevivência)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Barra de ferramentas de sobrevivência
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SurvivalChipButton(
                    icon = Icons.Default.FlashlightOn,
                    label = if (flashlightOn) "Lanterna ON" else "Lanterna",
                    active = flashlightOn,
                    tag = "btn_flashlight",
                    onClick = { viewModel.toggleFlashlight() }
                )
                Spacer(Modifier.width(8.dp))
                SurvivalChipButton(
                    icon = Icons.Default.Bolt,
                    label = "Atordoar",
                    active = tool == ToolType.STUN_BATON,
                    tag = "btn_stun",
                    onClick = { viewModel.triggerStunAction() }
                )
                Spacer(Modifier.width(8.dp))
                SurvivalChipButton(
                    icon = Icons.Default.Construction,
                    label = "Parede (15)",
                    active = tool == ToolType.BUILD_HAMMER,
                    tag = "btn_build_wall",
                    onClick = { viewModel.buildWallAction() }
                )
            }

            if (mode == ControlMode.MOBILE_DUAL || mode == ControlMode.VR_OPENXR) {
                // DUAL HAND JOYSTICKS: cada stick controla diretamente uma mão física!
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        GrabToggleButton("Agarrar E", viewModel.physics.leftGrabbing) {
                            viewModel.physics.leftGrabbing = it
                        }
                        HandJoystick(
                            label = "MÃO E",
                            size = joystickSize,
                            accent = MaterialTheme.colorScheme.primary,
                            onStickChanged = { x, y ->
                                viewModel.physics.leftStickX = x
                                viewModel.physics.leftStickY = y
                            }
                        )
                    }

                    if (mode == ControlMode.VR_OPENXR) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = if (xrBridge?.isOpenXrRuntimeAvailable == true) "OpenXR ativo" else "VR Giroscópio ativo",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        GrabToggleButton("Agarrar D", viewModel.physics.rightGrabbing) {
                            viewModel.physics.rightGrabbing = it
                        }
                        HandJoystick(
                            label = "MÃO D",
                            size = joystickSize,
                            accent = MaterialTheme.colorScheme.secondary,
                            onStickChanged = { x, y ->
                                viewModel.physics.rightStickX = x
                                viewModel.physics.rightStickY = y
                            }
                        )
                    }
                }
            } else {
                // MODO CONVENCIONAL: gera impulsos físicos alternados das mãos
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    HandJoystick(
                        label = "MOVER",
                        size = joystickSize,
                        accent = MaterialTheme.colorScheme.primary,
                        onStickChanged = { x, y ->
                            viewModel.physics.convMoveX = x
                            viewModel.physics.convMoveY = y
                        }
                    )

                    Surface(
                        onClick = { viewModel.physics.convJumpPushQueued = true },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier
                            .size(72.dp)
                            .testTag("btn_push_jump")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                "IMPULSO",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondary
                            )
                        }
                    }
                }
            }
        }

        // Suprime aviso de parâmetro não usado mantendo reactivity
        if (profileState is com.example.data.UiState.Error) {
            Box(Modifier.size(0.dp))
        }
    }
}

@Composable
private fun SurvivalChipButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
        modifier = Modifier
            .height(48.dp)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp)
            )
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun GrabToggleButton(label: String, initial: Boolean, onToggle: (Boolean) -> Unit) {
    var grabbing by remember { mutableStateOf(initial) }
    Surface(
        onClick = {
            grabbing = !grabbing
            onToggle(grabbing)
        },
        shape = RoundedCornerShape(99.dp),
        color = if (grabbing) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        modifier = Modifier.height(48.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                Icons.Default.PanTool,
                contentDescription = label,
                tint = if (grabbing) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(16.dp)
            )
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = if (grabbing) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun HandJoystick(
    label: String,
    size: Dp,
    accent: Color,
    onStickChanged: (Float, Float) -> Unit
) {
    var thumbX by remember { mutableFloatStateOf(0f) }
    var thumbY by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .size(size)
            .pointerInput(Unit) {
                val maxRadius = size.toPx() * 0.36f
                detectDragGestures(
                    onDragStart = { },
                    onDragEnd = {
                        thumbX = 0f; thumbY = 0f
                        onStickChanged(0f, 0f)
                    },
                    onDragCancel = {
                        thumbX = 0f; thumbY = 0f
                        onStickChanged(0f, 0f)
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val nx = thumbX + dragAmount.x
                        val ny = thumbY + dragAmount.y
                        val dist = kotlin.math.hypot(nx, ny)
                        if (dist > maxRadius) {
                            thumbX = nx / dist * maxRadius
                            thumbY = ny / dist * maxRadius
                        } else {
                            thumbX = nx
                            thumbY = ny
                        }
                        // Y invertido: cima = +1, baixo = -1 (bate no solo!)
                        onStickChanged(thumbX / maxRadius, -thumbY / maxRadius)
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = this.size.minDimension / 2f
            drawCircle(color = Color.Black.copy(alpha = 0.42f), radius = r)
            drawCircle(color = accent.copy(alpha = 0.6f), radius = r - 2f, style = Stroke(width = 3.5f))
            drawCircle(
                color = accent.copy(alpha = 0.92f),
                radius = r * 0.38f,
                center = Offset(center.x + thumbX, center.y + thumbY)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 6.dp)
        )
    }
}
