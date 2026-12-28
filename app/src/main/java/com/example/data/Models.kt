package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class ControlMode(val id: String, val label: String, val subtitle: String) {
    MOBILE_DUAL(
        "MOBILE_DUAL",
        "Dual Hand Joysticks",
        "Cada joystick controla diretamente uma mão física."
    ),
    MOBILE_CONV(
        "MOBILE_CONV",
        "Convencional",
        "Joystick de movimento + câmera usando impulsos físicos."
    ),
    VR_OPENXR(
        "VR_OPENXR",
        "VR OpenXR",
        "Visão estereoscópica + rastreamento de cabeça e controles."
    );

    companion object {
        fun fromId(raw: String?): ControlMode =
            entries.firstOrNull { it.id == raw } ?: MOBILE_DUAL
    }
}

enum class GraphicsQuality(
    val id: String,
    val label: String,
    val terrainStep: Int,
    val fogDistance: Float,
    val renderTreesDetail: Int
) {
    LOW("LOW", "Baixa", 3, 75f, 1),
    MEDIUM("MEDIUM", "Média", 2, 115f, 2),
    HIGH("HIGH", "Alta", 1, 165f, 3);

    companion object {
        fun fromId(raw: String?): GraphicsQuality =
            entries.firstOrNull { it.id == raw } ?: MEDIUM
    }
}

enum class CameraViewMode(val label: String) {
    FIRST_PERSON("1ª Pessoa"),
    THIRD_PERSON("3ª Pessoa"),
    VR_STEREO("VR Estéreo")
}

enum class MonkeySkin(
    val id: String,
    val label: String,
    val materialLabel: String,
    val description: String,
    val price: Long,
    val baseColor: FloatArray,
    val bellyColor: FloatArray,
    val accentColor: FloatArray,
    val shininess: Float,
    val specularStrength: Float,
    val rimStrength: Float,
    val emissiveEye: Float
) {
    PLASTIC_GLOSSY(
        id = "plastic_glossy",
        label = "Plástico Brilhante",
        materialLabel = "Verniz Brilhante",
        description = "Macaquinho padrão de brinquedo com brilho intenso e reflexos nítidos.",
        price = 0L,
        baseColor = floatArrayOf(0.16f, 0.78f, 0.44f),
        bellyColor = floatArrayOf(0.62f, 0.96f, 0.70f),
        accentColor = floatArrayOf(1.0f, 0.72f, 0.16f),
        shininess = 96f,
        specularStrength = 0.92f,
        rimStrength = 0.55f,
        emissiveEye = 0.35f
    ),
    GILLA_ORIGINAL(
        id = "gilla_original",
        label = "Gilla Original",
        materialLabel = "Fosco Estilizado",
        description = "Acabamento fosco clássico inspirado no primata original.",
        price = 150L,
        baseColor = floatArrayOf(0.28f, 0.24f, 0.22f),
        bellyColor = floatArrayOf(0.76f, 0.64f, 0.52f),
        accentColor = floatArrayOf(0.95f, 0.85f, 0.70f),
        shininess = 8f,
        specularStrength = 0.08f,
        rimStrength = 0.12f,
        emissiveEye = 0.05f
    ),
    PLUSH_FABRIC(
        id = "plush_fabric",
        label = "Pelúcia",
        materialLabel = "Tecido & Costuras",
        description = "Fibras macias com efeito aveludado e costuras aparentes.",
        price = 250L,
        baseColor = floatArrayOf(0.66f, 0.42f, 0.24f),
        bellyColor = floatArrayOf(0.94f, 0.84f, 0.70f),
        accentColor = floatArrayOf(0.92f, 0.34f, 0.36f),
        shininess = 4f,
        specularStrength = 0.04f,
        rimStrength = 0.85f,
        emissiveEye = 0.0f
    ),
    ROBOT_METAL(
        id = "robot_metal",
        label = "Robô",
        materialLabel = "Metal & LED",
        description = "Chassi metálico articulado com juntas cromadas e olhos luminosos.",
        price = 400L,
        baseColor = floatArrayOf(0.56f, 0.64f, 0.72f),
        bellyColor = floatArrayOf(0.22f, 0.29f, 0.36f),
        accentColor = floatArrayOf(0.24f, 0.92f, 1.0f),
        shininess = 128f,
        specularStrength = 1.0f,
        rimStrength = 0.65f,
        emissiveEye = 1.0f
    );

    companion object {
        fun fromId(raw: String?): MonkeySkin =
            entries.firstOrNull { it.id == raw } ?: PLASTIC_GLOSSY
    }
}

enum class HatType(val id: String, val label: String, val price: Long, val color: FloatArray) {
    NONE("none", "Sem Chapéu", 0L, floatArrayOf(0f, 0f, 0f)),
    CAP_AMBER("cap_amber", "Boné Âmbar", 60L, floatArrayOf(1.0f, 0.65f, 0.12f)),
    EXPLORER_HAT("explorer_hat", "Chapéu Explorador", 90L, floatArrayOf(0.58f, 0.42f, 0.24f)),
    NEON_GLASSES("neon_glasses", "Óculos Neon", 140L, floatArrayOf(0.22f, 0.95f, 1.0f)),
    VR_VISOR("vr_visor", "Capacete VR", 200L, floatArrayOf(0.14f, 0.18f, 0.24f)),
    CROWN_GOLD("crown_gold", "Coroa Dourada", 350L, floatArrayOf(1.0f, 0.84f, 0.15f));

    companion object {
        fun fromId(raw: String?): HatType =
            entries.firstOrNull { it.id == raw } ?: NONE
    }
}

enum class ToolType(val id: String, val label: String, val description: String, val price: Long) {
    NONE("none", "Mãos Livres", "Sem equipamento adicional.", 0L),
    FLASHLIGHT("flashlight", "Lanterna", "Ilumina cavernas e áreas escuras.", 0L),
    BUILD_HAMMER("build_hammer", "Martelo", "Constrói paredes defensivas escaláveis (15 moedas).", 100L),
    STUN_BATON("stun_baton", "Bastão Choque", "Atordoa monstros próximos por 4,5 segundos.", 120L);

    companion object {
        fun fromId(raw: String?): ToolType =
            entries.firstOrNull { it.id == raw } ?: FLASHLIGHT
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Gilla",
    val coins: Long = 120L,
    val ownedSkins: List<String> = listOf("plastic_glossy"),
    val ownedHats: List<String> = listOf("none"),
    val ownedTools: List<String> = listOf("none", "flashlight"),
    val equippedSkin: String = "plastic_glossy",
    val equippedHat: String = "none",
    val equippedTool: String = "flashlight",
    val controlMode: String = "MOBILE_DUAL",
    val graphicsQuality: String = "MEDIUM",
    val joystickScale: Double = 1.0,
    val joystickSensitivity: Double = 1.0,
    val joystickReach: Double = 1.0,
    val wallsBuiltTotal: Long = 0L,
    val monstersStunnedTotal: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class GameRoom(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val name: String = "Floresta Esmeralda",
    val code: String = "FLORESTA-01",
    val visibility: String = "public",
    val memberUids: List<String> = emptyList(),
    val vrCount: Long = 0L,
    val mobileCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RoomPlayer(
    @DocumentId val id: String = "",
    val userId: String = "",
    val roomId: String = "",
    val visibility: String = "public",
    val displayName: String = "Gilla",
    val controlMode: String = "MOBILE_DUAL",
    val skin: String = "plastic_glossy",
    val hat: String = "none",
    val tool: String = "flashlight",
    val flashlightOn: Boolean = false,
    val posX: Double = 0.0,
    val posY: Double = 2.0,
    val posZ: Double = 0.0,
    val velX: Double = 0.0,
    val velY: Double = 0.0,
    val velZ: Double = 0.0,
    val yaw: Double = 0.0,
    val pitch: Double = 0.0,
    val leftHandX: Double = -0.35,
    val leftHandY: Double = 1.7,
    val leftHandZ: Double = -0.45,
    val rightHandX: Double = 0.35,
    val rightHandY: Double = 1.7,
    val rightHandZ: Double = -0.45,
    val animState: String = "IDLE",
    val biome: String = "EMERALD_FOREST",
    val hp: Long = 100L,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class DefensiveWall(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val roomId: String = "",
    val visibility: String = "public",
    val posX: Double = 0.0,
    val posY: Double = 1.0,
    val posZ: Double = 0.0,
    val hp: Long = 100L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class AppScreen {
    HOME,
    ROOMS,
    SHOP,
    INVENTORY,
    SETTINGS,
    PLAYING
}
