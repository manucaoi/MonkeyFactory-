package com.example.data

import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class GameRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Faça login com Google antes de acessar o multiplayer.")
    }

    fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        val docRef = db.collection("users").document(userId)
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsError ?: error, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureProfileExists(userId: String, displayName: String): Result<UserProfile> {
        val docRef = db.collection("users").document(userId)
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Usuário autenticado divergente." }
            val existing = docRef.get().await()
            if (existing.exists()) {
                val parsed = existing.toObject(
                    UserProfile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: UserProfile(userId = uid, displayName = displayName)
                Result.success(parsed)
            } else {
                val safeName = displayName.trim().take(24).ifEmpty { "Gilla" }
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "coins" to 120L,
                    "ownedSkins" to listOf("plastic_glossy"),
                    "ownedHats" to listOf("none"),
                    "ownedTools" to listOf("none", "flashlight"),
                    "equippedSkin" to "plastic_glossy",
                    "equippedHat" to "none",
                    "equippedTool" to "flashlight",
                    "controlMode" to ControlMode.MOBILE_DUAL.id,
                    "graphicsQuality" to GraphicsQuality.MEDIUM.id,
                    "joystickScale" to 1.0,
                    "joystickSensitivity" to 1.0,
                    "joystickReach" to 1.0,
                    "wallsBuiltTotal" to 0L,
                    "monstersStunnedTotal" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
                Result.success(UserProfile(userId = uid, displayName = safeName))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateProfileFields(userId: String, updates: Map<String, Any>): Result<Unit> {
        val docRef = db.collection("users").document(userId)
        return try {
            val uid = requireUserId()
            check(uid == userId) { "Operação negada." }
            val payload = updates.toMutableMap().apply {
                put("updatedAt", FieldValue.serverTimestamp())
            }
            docRef.update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun addCoins(userId: String, delta: Long): Result<Unit> {
        if (delta <= 0L) return Result.success(Unit)
        return updateProfileFields(userId, mapOf("coins" to FieldValue.increment(delta)))
    }

    suspend fun purchaseAndEquipItem(
        profile: UserProfile,
        category: String,
        itemId: String,
        cost: Long
    ): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val (ownedKey, equipKey, currentOwned) = when (category) {
            "skins" -> Triple("ownedSkins", "equippedSkin", profile.ownedSkins)
            "hats" -> Triple("ownedHats", "equippedHat", profile.ownedHats)
            else -> Triple("ownedTools", "equippedTool", profile.ownedTools)
        }

        return if (currentOwned.contains(itemId)) {
            updateProfileFields(uid, mapOf(equipKey to itemId))
        } else {
            if (profile.coins < cost) {
                Result.failure(IllegalStateException("Moedas insuficientes! Colete moedas pelo mapa."))
            } else {
                updateProfileFields(
                    uid,
                    mapOf(
                        "coins" to (profile.coins - cost).coerceAtLeast(0L),
                        ownedKey to (currentOwned + itemId),
                        equipKey to itemId
                    )
                )
            }
        }
    }

    fun observePublicRooms(): Flow<List<GameRoom>> =
        db.collection("rooms")
            .whereEqualTo("visibility", "public")
            .snapshots()
            .map { snap ->
                snap.toObjects(GameRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsError == null && error is CancellationException) throw error
                handleFirestoreError(fsError ?: error, OperationType.LIST, "rooms")
                throw error
            }

    suspend fun ensureDefaultRoomAndCreate(
        name: String,
        rawCode: String,
        isPrivate: Boolean,
        controlMode: ControlMode
    ): Result<GameRoom> {
        val safeCode = rawCode.uppercase().replace(Regex("[^A-Z0-9_-]"), "").take(18).ifEmpty { "FLORESTA-01" }
        val safeName = name.trim().take(32).ifEmpty { "Sala $safeCode" }
        val docRef = db.collection("rooms").document(safeCode)
        return try {
            val uid = requireUserId()
            val snap = docRef.get().await()
            if (snap.exists()) {
                val room = snap.toObject(GameRoom::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                val members = (room?.memberUids ?: emptyList()).let {
                    if (it.contains(uid)) it else (it + uid).take(16)
                }
                docRef.update(
                    mapOf(
                        "memberUids" to members,
                        "vrCount" to (if (controlMode == ControlMode.VR_OPENXR) (room?.vrCount ?: 0L) + 1L else room?.vrCount ?: 0L),
                        "mobileCount" to (if (controlMode != ControlMode.VR_OPENXR) (room?.mobileCount ?: 0L) + 1L else room?.mobileCount ?: 0L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                Result.success(room ?: GameRoom(id = safeCode, name = safeName, code = safeCode))
            } else {
                val visibility = if (isPrivate) "private" else "public"
                val payload = mapOf(
                    "ownerId" to uid,
                    "name" to safeName,
                    "code" to safeCode,
                    "visibility" to visibility,
                    "memberUids" to listOf(uid),
                    "vrCount" to if (controlMode == ControlMode.VR_OPENXR) 1L else 0L,
                    "mobileCount" to if (controlMode != ControlMode.VR_OPENXR) 1L else 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
                Result.success(
                    GameRoom(
                        id = safeCode,
                        ownerId = uid,
                        name = safeName,
                        code = safeCode,
                        visibility = visibility,
                        memberUids = listOf(uid)
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    fun observeRoomPlayers(roomId: String): Flow<List<RoomPlayer>> =
        db.collection("rooms").document(roomId).collection("players")
            .whereEqualTo("visibility", "public")
            .snapshots()
            .map { snap ->
                snap.toObjects(RoomPlayer::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsError == null && error is CancellationException) throw error
                handleFirestoreError(fsError ?: error, OperationType.LIST, "rooms/$roomId/players")
                throw error
            }

    suspend fun publishLocalPlayerState(
        roomId: String,
        visibility: String,
        playerState: RoomPlayer
    ): Result<Unit> {
        val docRef = db.collection("rooms").document(roomId)
            .collection("players").document(playerState.userId)
        return try {
            val uid = requireUserId()
            check(uid == playerState.userId) { "UID divergente." }
            val payload = mapOf(
                "userId" to uid,
                "roomId" to roomId,
                "visibility" to visibility,
                "displayName" to playerState.displayName.take(24).ifEmpty { "Gilla" },
                "controlMode" to playerState.controlMode,
                "skin" to playerState.skin,
                "hat" to playerState.hat,
                "tool" to playerState.tool,
                "flashlightOn" to playerState.flashlightOn,
                "posX" to playerState.posX.coerceIn(-250.0, 250.0),
                "posY" to playerState.posY.coerceIn(-40.0, 120.0),
                "posZ" to playerState.posZ.coerceIn(-250.0, 250.0),
                "velX" to playerState.velX.coerceIn(-40.0, 40.0),
                "velY" to playerState.velY.coerceIn(-40.0, 40.0),
                "velZ" to playerState.velZ.coerceIn(-40.0, 40.0),
                "yaw" to playerState.yaw,
                "pitch" to playerState.pitch,
                "leftHandX" to playerState.leftHandX,
                "leftHandY" to playerState.leftHandY,
                "leftHandZ" to playerState.leftHandZ,
                "rightHandX" to playerState.rightHandX,
                "rightHandY" to playerState.rightHandY,
                "rightHandZ" to playerState.rightHandZ,
                "animState" to playerState.animState.take(24),
                "biome" to playerState.biome.take(32),
                "hp" to playerState.hp.coerceIn(0L, 100L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun removePlayerFromRoom(roomId: String, userId: String): Result<Unit> {
        val docRef = db.collection("rooms").document(roomId).collection("players").document(userId)
        return try {
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docRef.path)
            Result.failure(e)
        }
    }

    fun observeRoomWalls(roomId: String): Flow<List<DefensiveWall>> =
        db.collection("rooms").document(roomId).collection("walls")
            .whereEqualTo("visibility", "public")
            .snapshots()
            .map { snap ->
                snap.toObjects(DefensiveWall::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .catch { error ->
                val fsError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsError == null && error is CancellationException) throw error
                handleFirestoreError(fsError ?: error, OperationType.LIST, "rooms/$roomId/walls")
                throw error
            }

    suspend fun buildDefensiveWall(
        roomId: String,
        visibility: String,
        x: Double,
        y: Double,
        z: Double
    ): Result<String> {
        val wallId = "wall_${UUID.randomUUID().toString().take(8)}"
        val docRef = db.collection("rooms").document(roomId).collection("walls").document(wallId)
        return try {
            val uid = requireUserId()
            val payload = mapOf(
                "ownerId" to uid,
                "roomId" to roomId,
                "visibility" to visibility,
                "posX" to x.coerceIn(-220.0, 220.0),
                "posY" to y.coerceIn(-30.0, 80.0),
                "posZ" to z.coerceIn(-220.0, 220.0),
                "hp" to 100L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(wallId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docRef.path)
            Result.failure(e)
        }
    }
}
