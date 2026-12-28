package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppScreen
import com.example.data.CameraViewMode
import com.example.data.ControlMode
import com.example.data.DefensiveWall
import com.example.data.GameRepository
import com.example.data.GameRoom
import com.example.data.GraphicsQuality
import com.example.data.HatType
import com.example.data.MonkeySkin
import com.example.data.RoomPlayer
import com.example.data.ToolType
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.engine.HandPhysicsEngine
import com.example.engine.Vec3
import com.example.engine.solveTwoBoneIK
import com.example.network.AuthoritativeGameClient
import com.example.network.RemotePlayerSnapshot
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class GameViewModel(
    private val repository: GameRepository,
    val currentUserId: String,
    private val displayNameFallback: String
) : ViewModel() {

    val physics = HandPhysicsEngine()
    val netClient = AuthoritativeGameClient()

    private val _currentScreen = MutableStateFlow(AppScreen.HOME)
    val currentScreen: StateFlow<AppScreen> = _currentScreen.asStateFlow()

    private val _activeRoom = MutableStateFlow<GameRoom?>(null)
    val activeRoom: StateFlow<GameRoom?> = _activeRoom.asStateFlow()

    private val _cameraMode = MutableStateFlow(CameraViewMode.THIRD_PERSON)
    val cameraMode: StateFlow<CameraViewMode> = _cameraMode.asStateFlow()

    private val _flashlightOn = MutableStateFlow(false)
    val flashlightOn: StateFlow<Boolean> = _flashlightOn.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _networkBadge = MutableStateFlow("Firestore Cross-Play")
    val networkBadge: StateFlow<String> = _networkBadge.asStateFlow()

    private val _nodeServerUrl = MutableStateFlow("ws://10.0.2.2:8080/ws")
    val nodeServerUrl: StateFlow<String> = _nodeServerUrl.asStateFlow()

    private val _hudBiome = MutableStateFlow("Floresta Esmeralda")
    val hudBiome: StateFlow<String> = _hudBiome.asStateFlow()

    private val _hudHp = MutableStateFlow(100)
    val hudHp: StateFlow<Int> = _hudHp.asStateFlow()

    private val _hudAnim = MutableStateFlow("IDLE")
    val hudAnim: StateFlow<String> = _hudAnim.asStateFlow()

    private val _roomPlayers = MutableStateFlow<List<RoomPlayer>>(emptyList())
    val roomPlayers: StateFlow<List<RoomPlayer>> = _roomPlayers.asStateFlow()

    private val _roomWalls = MutableStateFlow<List<DefensiveWall>>(emptyList())
    val roomWalls: StateFlow<List<DefensiveWall>> = _roomWalls.asStateFlow()

    val profileState: StateFlow<UiState<UserProfile>> = repository.observeProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile>> { prof ->
            if (prof != null) {
                physics.reachScale = prof.joystickReach.toFloat().coerceIn(0.6f, 1.6f)
                physics.sensitivity = prof.joystickSensitivity.toFloat().coerceIn(0.5f, 2.5f)
                UiState.Success(prof)
            } else {
                UiState.Loading
            }
        }
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            Log.w("GameVM", "Erro ao observar perfil", fsError ?: error)
            emit(UiState.Error((fsError ?: error).message ?: "Falha ao carregar perfil"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    val publicRoomsState: StateFlow<UiState<List<GameRoom>>> = repository.observePublicRooms()
        .map<List<GameRoom>, UiState<List<GameRoom>>> { UiState.Success(it) }
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            Log.w("GameVM", "Erro ao listar salas", fsError ?: error)
            emit(UiState.Error((fsError ?: error).message ?: "Falha ao listar salas"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    private var roomSyncJob: Job? = null
    private var playersListenJob: Job? = null
    private var wallsListenJob: Job? = null

    init {
        viewModelScope.launch {
            repository.ensureProfileExists(currentUserId, displayNameFallback)
        }
        physics.onCoinCollected = { value ->
            viewModelScope.launch {
                repository.addCoins(currentUserId, value)
                showMessage("+$value moedas coletadas!")
            }
        }
        physics.onMonsterHit = { newHp ->
            _hudHp.value = newHp
            if (newHp <= 0) showMessage("Você foi derrotado! Respawn na clareira.")
        }
        netClient.onStatusChanged = { _, label ->
            _networkBadge.value = label
        }
        netClient.onServerCorrection = { sPos, sVel ->
            physics.applyServerCorrection(sPos, sVel)
        }
        netClient.onRemoteEvent = { msg ->
            showMessage(msg)
        }
    }

    val currentProfile: UserProfile
        get() = (profileState.value as? UiState.Success)?.data
            ?: UserProfile(userId = currentUserId, displayName = displayNameFallback)

    fun navigateTo(screen: AppScreen) {
        _currentScreen.value = screen
    }

    fun updateNodeServerUrl(url: String) {
        _nodeServerUrl.value = url
    }

    fun clearMessage() {
        _statusMessage.value = null
    }

    private fun showMessage(msg: String) {
        _statusMessage.value = msg
    }

    fun selectControlMode(mode: ControlMode) {
        if (mode == ControlMode.VR_OPENXR) {
            _cameraMode.value = CameraViewMode.VR_STEREO
        } else if (_cameraMode.value == CameraViewMode.VR_STEREO) {
            _cameraMode.value = CameraViewMode.THIRD_PERSON
        }
        viewModelScope.launch {
            repository.updateProfileFields(currentUserId, mapOf("controlMode" to mode.id))
        }
    }

    fun cycleCameraMode() {
        _cameraMode.value = when (_cameraMode.value) {
            CameraViewMode.FIRST_PERSON -> CameraViewMode.THIRD_PERSON
            CameraViewMode.THIRD_PERSON -> CameraViewMode.VR_STEREO
            CameraViewMode.VR_STEREO -> CameraViewMode.FIRST_PERSON
        }
    }

    fun setGraphicsQuality(quality: GraphicsQuality) {
        viewModelScope.launch {
            repository.updateProfileFields(currentUserId, mapOf("graphicsQuality" to quality.id))
            showMessage("Qualidade gráfica: ${quality.label}")
        }
    }

    fun updateJoystickTuning(scale: Double, sensitivity: Double, reach: Double) {
        physics.reachScale = reach.toFloat()
        physics.sensitivity = sensitivity.toFloat()
        viewModelScope.launch {
            repository.updateProfileFields(
                currentUserId,
                mapOf(
                    "joystickScale" to scale.coerceIn(0.6, 1.6),
                    "joystickSensitivity" to sensitivity.coerceIn(0.5, 2.5),
                    "joystickReach" to reach.coerceIn(0.6, 1.6)
                )
            )
        }
    }

    fun buyOrEquipSkin(skin: MonkeySkin) {
        viewModelScope.launch {
            val res = repository.purchaseAndEquipItem(currentProfile, "skins", skin.id, skin.price)
            res.onSuccess { showMessage("${skin.label} equipada!") }
                .onFailure { showMessage(it.message ?: "Erro ao equipar skin") }
        }
    }

    fun buyOrEquipHat(hat: HatType) {
        viewModelScope.launch {
            val res = repository.purchaseAndEquipItem(currentProfile, "hats", hat.id, hat.price)
            res.onSuccess { showMessage("${hat.label} equipado!") }
                .onFailure { showMessage(it.message ?: "Erro ao equipar acessório") }
        }
    }

    fun buyOrEquipTool(tool: ToolType) {
        viewModelScope.launch {
            val res = repository.purchaseAndEquipItem(currentProfile, "tools", tool.id, tool.price)
            res.onSuccess { showMessage("${tool.label} selecionado!") }
                .onFailure { showMessage(it.message ?: "Erro ao equipar ferramenta") }
        }
    }

    fun toggleFlashlight() {
        _flashlightOn.value = !_flashlightOn.value
    }

    fun triggerStunAction() {
        val prof = currentProfile
        if (!prof.ownedTools.contains(ToolType.STUN_BATON.id) && prof.equippedTool != ToolType.STUN_BATON.id) {
            showMessage("Compre o Bastão Choque na Loja primeiro.")
            return
        }
        val stunned = physics.triggerStunPulse(System.currentTimeMillis())
        netClient.sendStunPulse()
        if (stunned > 0) {
            showMessage("$stunned monstro(s) atordoado(s)!")
            viewModelScope.launch {
                repository.updateProfileFields(
                    currentUserId,
                    mapOf("monstersStunnedTotal" to prof.monstersStunnedTotal + stunned)
                )
            }
        } else {
            showMessage("Pulso de choque disparado!")
        }
    }

    fun buildWallAction() {
        val room = _activeRoom.value ?: return
        val prof = currentProfile
        if (!prof.ownedTools.contains(ToolType.BUILD_HAMMER.id) && prof.equippedTool != ToolType.BUILD_HAMMER.id) {
            showMessage("Compre o Martelo na Loja para construir paredes.")
            return
        }
        if (prof.coins < 15L) {
            showMessage("Precisa de 15 moedas para construir parede.")
            return
        }
        val targetPos = physics.getBuildWallPosition()
        netClient.sendBuildWall(targetPos)
        viewModelScope.launch {
            val built = repository.buildDefensiveWall(
                room.id,
                room.visibility,
                targetPos.x.toDouble(),
                targetPos.y.toDouble(),
                targetPos.z.toDouble()
            )
            built.onSuccess {
                repository.updateProfileFields(
                    currentUserId,
                    mapOf(
                        "coins" to (prof.coins - 15L).coerceAtLeast(0L),
                        "wallsBuiltTotal" to prof.wallsBuiltTotal + 1L
                    )
                )
                showMessage("Parede defensiva construída!")
            }.onFailure {
                showMessage("Falha ao sincronizar parede.")
            }
        }
    }

    fun joinRoomAndPlay(
        name: String = "Floresta Esmeralda",
        code: String = "FLORESTA-01",
        isPrivate: Boolean = false
    ) {
        val prof = currentProfile
        val mode = ControlMode.fromId(prof.controlMode)
        viewModelScope.launch {
            val res = repository.ensureDefaultRoomAndCreate(name, code, isPrivate, mode)
            res.onSuccess { room ->
                _activeRoom.value = room
                _currentScreen.value = AppScreen.PLAYING
                if (mode == ControlMode.VR_OPENXR) {
                    _cameraMode.value = CameraViewMode.VR_STEREO
                }
                startRoomSync(room)
                netClient.connect(
                    serverUrl = _nodeServerUrl.value,
                    playerId = currentUserId,
                    displayName = prof.displayName,
                    roomCode = room.code,
                    controlMode = mode.id,
                    skin = prof.equippedSkin,
                    hat = prof.equippedHat,
                    tool = prof.equippedTool
                )
            }.onFailure {
                showMessage("Erro ao entrar na sala: ${it.message}")
            }
        }
    }

    fun leaveRoom() {
        val room = _activeRoom.value
        stopRoomSync()
        netClient.disconnect()
        _activeRoom.value = null
        _currentScreen.value = AppScreen.HOME
        if (room != null) {
            viewModelScope.launch {
                repository.removePlayerFromRoom(room.id, currentUserId)
            }
        }
    }

    private fun startRoomSync(room: GameRoom) {
        stopRoomSync()

        playersListenJob = viewModelScope.launch {
            repository.observeRoomPlayers(room.id)
                .catch { e -> Log.w("GameVM", "RoomPlayers listener encerrado: ${e.message}") }
                .collect { _roomPlayers.value = it }
        }

        wallsListenJob = viewModelScope.launch {
            repository.observeRoomWalls(room.id)
                .catch { e -> Log.w("GameVM", "RoomWalls listener encerrado: ${e.message}") }
                .collect { _roomWalls.value = it }
        }

        // Loop periódico: sincroniza estado físico no Node.js (alta taxa) e Firestore (persistente/cross-play)
        roomSyncJob = viewModelScope.launch {
            var tick = 0
            while (isActive) {
                val prof = currentProfile
                _hudBiome.value = physics.biome
                _hudHp.value = physics.hp
                _hudAnim.value = physics.animState

                if (netClient.isConnected) {
                    netClient.sendHandInput(
                        headYaw = physics.headYaw,
                        headPitch = physics.headPitch,
                        leftHandLocal = physics.leftHandLocal,
                        rightHandLocal = physics.rightHandLocal,
                        grabLeft = physics.leftGrabbing,
                        grabRight = physics.rightGrabbing,
                        flashlightOn = _flashlightOn.value
                    )
                }

                // Sincroniza Firestore a cada ~750ms para economizar quota mantendo cross-play real
                if (tick % 10 == 0) {
                    repository.publishLocalPlayerState(
                        room.id,
                        room.visibility,
                        RoomPlayer(
                            userId = currentUserId,
                            roomId = room.id,
                            visibility = room.visibility,
                            displayName = prof.displayName,
                            controlMode = prof.controlMode,
                            skin = prof.equippedSkin,
                            hat = prof.equippedHat,
                            tool = prof.equippedTool,
                            flashlightOn = _flashlightOn.value,
                            posX = physics.pos.x.toDouble(),
                            posY = physics.pos.y.toDouble(),
                            posZ = physics.pos.z.toDouble(),
                            velX = physics.vel.x.toDouble(),
                            velY = physics.vel.y.toDouble(),
                            velZ = physics.vel.z.toDouble(),
                            yaw = physics.headYaw.toDouble(),
                            pitch = physics.headPitch.toDouble(),
                            leftHandX = physics.leftHandWorld.x.toDouble(),
                            leftHandY = physics.leftHandWorld.y.toDouble(),
                            leftHandZ = physics.leftHandWorld.z.toDouble(),
                            rightHandX = physics.rightHandWorld.x.toDouble(),
                            rightHandY = physics.rightHandWorld.y.toDouble(),
                            rightHandZ = physics.rightHandWorld.z.toDouble(),
                            animState = physics.animState,
                            biome = physics.biome,
                            hp = physics.hp.toLong()
                        )
                    )
                }
                tick++
                delay(75L)
            }
        }
    }

    private fun stopRoomSync() {
        roomSyncJob?.cancel(); roomSyncJob = null
        playersListenJob?.cancel(); playersListenJob = null
        wallsListenJob?.cancel(); wallsListenJob = null
    }

    fun getRemotePlayersForRenderer(): List<RemotePlayerSnapshot> {
        if (netClient.isConnected) {
            return netClient.getInterpolatedRemotePlayers()
        }
        return _roomPlayers.value
            .filter { it.userId != currentUserId }
            .map { rp ->
                val p = Vec3(rp.posX.toFloat(), rp.posY.toFloat(), rp.posZ.toFloat())
                val lh = Vec3(rp.leftHandX.toFloat(), rp.leftHandY.toFloat(), rp.leftHandZ.toFloat())
                val rh = Vec3(rp.rightHandX.toFloat(), rp.rightHandY.toFloat(), rp.rightHandZ.toFloat())
                val yaw = rp.yaw.toFloat()
                val lIK = solveTwoBoneIK(p + Vec3(-0.34f, 0.22f, 0f), lh)
                val rIK = solveTwoBoneIK(p + Vec3(0.34f, 0.22f, 0f), rh)
                RemotePlayerSnapshot(
                    id = rp.userId,
                    name = rp.displayName,
                    mode = rp.controlMode,
                    skin = rp.skin,
                    hat = rp.hat,
                    tool = rp.tool,
                    flashlightOn = rp.flashlightOn,
                    pos = p,
                    vel = Vec3(rp.velX.toFloat(), rp.velY.toFloat(), rp.velZ.toFloat()),
                    yaw = yaw,
                    pitch = rp.pitch.toFloat(),
                    leftHand = lh,
                    rightHand = rh,
                    leftElbow = lIK.elbow,
                    rightElbow = rIK.elbow,
                    animState = rp.animState
                )
            }
    }

    override fun onCleared() {
        super.onCleared()
        stopRoomSync()
        netClient.disconnect()
    }
}
