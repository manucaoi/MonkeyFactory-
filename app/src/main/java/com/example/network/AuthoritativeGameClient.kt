package com.example.network

import android.util.Log
import com.example.engine.Vec3
import com.example.engine.lerpAngle
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class RemotePlayerSnapshot(
    val id: String,
    val name: String,
    val mode: String,
    val skin: String,
    val hat: String,
    val tool: String,
    val flashlightOn: Boolean,
    val pos: Vec3,
    val vel: Vec3,
    val yaw: Float,
    val pitch: Float,
    val leftHand: Vec3,
    val rightHand: Vec3,
    val leftElbow: Vec3,
    val rightElbow: Vec3,
    val animState: String
)

private data class TimestampedSnapshot(
    val serverTimeMs: Long,
    val players: Map<String, RemotePlayerSnapshot>
)

/**
 * Cliente WebSocket para o servidor autoritativo Node.js (/server).
 * Mantém ring buffer de snapshots e executa interpolação suave (delay padrão 100ms)
 * para jogadores remotos e reconciliação de posição via sequence ACK para o jogador local.
 */
class AuthoritativeGameClient {
    private val client = OkHttpClient.Builder()
        .pingInterval(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private var webSocket: WebSocket? = null
    private val connected = AtomicBoolean(false)
    private val seq = AtomicInteger(0)
    private val snapshots = mutableListOf<TimestampedSnapshot>()
    private var serverClockOffsetMs = 0L
    private var interpDelayMs = 100L

    var isConnected: Boolean
        get() = connected.get()
        private set(value) = connected.set(value)

    var onStatusChanged: ((Boolean, String) -> Unit)? = null
    var onServerCorrection: ((Vec3, Vec3) -> Unit)? = null
    var onRemoteEvent: ((String) -> Unit)? = null

    fun connect(
        serverUrl: String,
        playerId: String,
        displayName: String,
        roomCode: String,
        controlMode: String,
        skin: String,
        hat: String,
        tool: String
    ) {
        disconnect()
        val trimmed = serverUrl.trim()
        if (!trimmed.startsWith("ws://") && !trimmed.startsWith("wss://")) {
            onStatusChanged?.invoke(false, "URL inválida (use ws:// ou wss://)")
            return
        }

        val request = Request.Builder().url(trimmed).build()
        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                isConnected = true
                onStatusChanged?.invoke(true, "Node.js Autoritativo Online")
                val join = JSONObject().apply {
                    put("type", "JOIN")
                    put("playerId", playerId)
                    put("displayName", displayName)
                    put("roomCode", roomCode)
                    put("controlMode", controlMode)
                    put("skin", skin)
                    put("hat", hat)
                    put("equippedTool", tool)
                }
                webSocket.send(join.toString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleMessage(text, playerId)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                isConnected = false
                Log.w("AuthNet", "Servidor Node.js offline: ${t.message}")
                onStatusChanged?.invoke(false, "Modo Firestore / Local")
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                isConnected = false
                onStatusChanged?.invoke(false, "Desconectado")
            }
        })
    }

    fun sendHandInput(
        headYaw: Float,
        headPitch: Float,
        leftHandLocal: Vec3,
        rightHandLocal: Vec3,
        grabLeft: Boolean,
        grabRight: Boolean,
        flashlightOn: Boolean
    ) {
        if (!connected.get()) return
        val msg = JSONObject().apply {
            put("type", "HAND_INPUT")
            put("seq", seq.incrementAndGet())
            put("clientTimeMs", System.currentTimeMillis())
            put("headYaw", headYaw.toDouble())
            put("headPitch", headPitch.toDouble())
            put("leftHandLocal", JSONObject().apply {
                put("x", leftHandLocal.x.toDouble())
                put("y", leftHandLocal.y.toDouble())
                put("z", leftHandLocal.z.toDouble())
            })
            put("rightHandLocal", JSONObject().apply {
                put("x", rightHandLocal.x.toDouble())
                put("y", rightHandLocal.y.toDouble())
                put("z", rightHandLocal.z.toDouble())
            })
            put("grabLeft", grabLeft)
            put("grabRight", grabRight)
            put("flashlightOn", flashlightOn)
        }
        webSocket?.send(msg.toString())
    }

    fun sendBuildWall(pos: Vec3) {
        if (!connected.get()) return
        val msg = JSONObject().apply {
            put("type", "BUILD_WALL")
            put("position", JSONObject().apply {
                put("x", pos.x.toDouble())
                put("y", pos.y.toDouble())
                put("z", pos.z.toDouble())
            })
        }
        webSocket?.send(msg.toString())
    }

    fun sendStunPulse() {
        if (!connected.get()) return
        webSocket?.send(JSONObject().put("type", "STUN_PULSE").toString())
    }

    private fun handleMessage(raw: String, localPlayerId: String) {
        try {
            val json = JSONObject(raw)
            when (json.optString("type")) {
                "WELCOME" -> {
                    val serverMs = json.optLong("serverTimeMs", System.currentTimeMillis())
                    serverClockOffsetMs = serverMs - System.currentTimeMillis()
                    interpDelayMs = json.optLong("interpolationDelayMs", 100L)
                }

                "SNAPSHOT" -> {
                    val serverMs = json.optLong("serverTimeMs", System.currentTimeMillis())
                    serverClockOffsetMs = serverMs - System.currentTimeMillis()
                    val playersJson = json.optJSONArray("players") ?: JSONArray()
                    val map = mutableMapOf<String, RemotePlayerSnapshot>()

                    for (i in 0 until playersJson.length()) {
                        val p = playersJson.getJSONObject(i)
                        val id = p.getString("id")
                        val pos = parseVec3(p.getJSONArray("p"))
                        val vel = parseVec3(p.getJSONArray("v"))
                        if (id == localPlayerId) {
                            onServerCorrection?.invoke(pos, vel)
                            continue
                        }
                        map[id] = RemotePlayerSnapshot(
                            id = id,
                            name = p.optString("n", "Gilla"),
                            mode = p.optString("m", "MOBILE_DUAL"),
                            skin = p.optString("sk", "plastic_glossy"),
                            hat = p.optString("ht", "none"),
                            tool = p.optString("tl", "none"),
                            flashlightOn = p.optInt("fl", 0) == 1,
                            pos = pos,
                            vel = vel,
                            yaw = p.optDouble("yw", 0.0).toFloat(),
                            pitch = p.optDouble("pt", 0.0).toFloat(),
                            leftHand = parseVec3(p.getJSONArray("lh")),
                            rightHand = parseVec3(p.getJSONArray("rh")),
                            leftElbow = parseVec3(p.getJSONArray("le")),
                            rightElbow = parseVec3(p.getJSONArray("re")),
                            animState = p.optString("an", "IDLE")
                        )
                    }

                    synchronized(snapshots) {
                        snapshots.add(TimestampedSnapshot(serverMs, map))
                        while (snapshots.size > 16) snapshots.removeAt(0)
                    }

                    val events = json.optJSONArray("events")
                    if (events != null && events.length() > 0) {
                        val first = events.getJSONObject(0)
                        if (first.optString("type") == "WALL_BUILT") {
                            onRemoteEvent?.invoke("Parede defensiva construída!")
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w("AuthNet", "Pacote ignorado: ${e.message}")
        }
    }

    /**
     * Retorna jogadores remotos interpolados entre dois snapshots autoritativos
     * no tempo renderTime = estimatedServerTime - interpDelayMs.
     */
    fun getInterpolatedRemotePlayers(): List<RemotePlayerSnapshot> {
        val renderTime = (System.currentTimeMillis() + serverClockOffsetMs) - interpDelayMs
        synchronized(snapshots) {
            if (snapshots.isEmpty()) return emptyList()
            if (snapshots.size == 1) return snapshots.last().players.values.toList()

            var prev = snapshots.first()
            var next = snapshots.last()
            for (i in 0 until snapshots.size - 1) {
                val a = snapshots[i]
                val b = snapshots[i + 1]
                if (renderTime >= a.serverTimeMs && renderTime <= b.serverTimeMs) {
                    prev = a
                    next = b
                    break
                }
            }
            val span = (next.serverTimeMs - prev.serverTimeMs).coerceAtLeast(1L).toFloat()
            val alpha = ((renderTime - prev.serverTimeMs).toFloat() / span).coerceIn(0f, 1f)

            return next.players.values.map { target ->
                val origin = prev.players[target.id] ?: return@map target
                target.copy(
                    pos = origin.pos.lerpTo(target.pos, alpha),
                    vel = origin.vel.lerpTo(target.vel, alpha),
                    yaw = lerpAngle(origin.yaw, target.yaw, alpha),
                    pitch = origin.pitch + (target.pitch - origin.pitch) * alpha,
                    leftHand = origin.leftHand.lerpTo(target.leftHand, alpha),
                    rightHand = origin.rightHand.lerpTo(target.rightHand, alpha),
                    leftElbow = origin.leftElbow.lerpTo(target.leftElbow, alpha),
                    rightElbow = origin.rightElbow.lerpTo(target.rightElbow, alpha)
                )
            }
        }
    }

    private fun parseVec3(arr: JSONArray): Vec3 =
        Vec3(arr.getDouble(0).toFloat(), arr.getDouble(1).toFloat(), arr.getDouble(2).toFloat())

    fun disconnect() {
        isConnected = false
        webSocket?.close(1000, "Leaving room")
        webSocket = null
        synchronized(snapshots) { snapshots.clear() }
    }
}
