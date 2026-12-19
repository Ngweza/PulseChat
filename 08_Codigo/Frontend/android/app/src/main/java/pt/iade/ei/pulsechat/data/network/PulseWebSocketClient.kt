
package pt.iade.ei.pulsechat.data.network

import io.socket.client.IO
import io.socket.client.Ack
import io.socket.client.Socket
import io.socket.engineio.client.transports.WebSocket
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import org.json.JSONObject

enum class ConnectionStatus {
    CONNECTED,
    RECONNECTING,
    OFFLINE
}

class PulseWebSocketClient(
    private val serverUrl: String = "http://10.0.2.2:8080"
) {
    private var socket: Socket? = null

    private val _connectionStatus =
        MutableStateFlow(ConnectionStatus.OFFLINE)

    val connectionStatus: StateFlow<ConnectionStatus> =
        _connectionStatus.asStateFlow()

    private val _incomingMessages =
        MutableSharedFlow<Pair<String, String>>(extraBufferCapacity = 256)

    val incomingMessages: SharedFlow<Pair<String, String>> =
        _incomingMessages.asSharedFlow()

    private val _conversationEvents = MutableSharedFlow<Triple<String, String, String>>(extraBufferCapacity = 64)
    val conversationEvents: SharedFlow<Triple<String, String, String>> = _conversationEvents.asSharedFlow()

    private val _serverInstance = MutableStateFlow<String?>(null)

    val serverInstance: StateFlow<String?> =
        _serverInstance.asStateFlow()

    fun connect() {
        if (socket != null) return

        val token = SessionManager.token

        if (token.isNullOrBlank()) {
            _connectionStatus.value = ConnectionStatus.OFFLINE
            return
        }

        _connectionStatus.value = ConnectionStatus.RECONNECTING

        try {
            val options = IO.Options().apply {
                transports = arrayOf(WebSocket.NAME)
                reconnection = true
                reconnectionAttempts = Int.MAX_VALUE
                reconnectionDelay = 1000
                reconnectionDelayMax = 30000
                auth = mapOf("token" to token)
            }

            socket = IO.socket(serverUrl, options)

            socket?.on(Socket.EVENT_CONNECT) {
                _connectionStatus.value = ConnectionStatus.CONNECTED
            }

            socket?.on(Socket.EVENT_DISCONNECT) {
                _connectionStatus.value = ConnectionStatus.RECONNECTING
            }

            socket?.on("connect_error") { args ->
                _connectionStatus.value = ConnectionStatus.RECONNECTING
            }

            socket?.on("new_message") { args ->
                val message = args.firstOrNull()?.toString()
                if (message != null && SessionManager.token == token) {
                    _incomingMessages.tryEmit(token to message)
                }
            }
            listOf("conversation_request_received", "conversation_request_accepted", "conversation_request_rejected").forEach { event ->
                socket?.on(event) { args ->
                    android.util.Log.d("PulseSocket", "Evento recebido: $event")
                    val payload = args.firstOrNull()?.toString()
                    if (payload != null && SessionManager.token == token) {
                        _conversationEvents.tryEmit(Triple(token, event, payload))
                    }
                }
            }

            socket?.on("server_info") { args ->
                val info = args.firstOrNull() as? JSONObject
                _serverInstance.value = info?.optString("instance")
            }

            socket?.connect()

        } catch (e: Exception) {
            _connectionStatus.value = ConnectionStatus.OFFLINE
        }
    }

    fun joinRoom(roomId: String) {
        if (socket?.connected() != true) return

        val payload = JSONObject().apply {
            put("roomId", roomId)
        }

        socket?.emit("join_room", payload)
    }

    fun sendMessage(roomId: String, content: String): Boolean {
        if (socket?.connected() != true) return false

        val payload = JSONObject().apply {
            put("roomId", roomId)
            put("content", content)
        }

        socket?.emit("send_message", payload)
        return true
    }

    fun sendMessageWithAck(roomId: String, content: String, onResult: (JSONObject) -> Unit) {
        val activeSocket = socket
        if (activeSocket?.connected() != true) {
            onResult(JSONObject().put("ok", false).put("error", "Sem ligação ao servidor."))
            return
        }
        val payload = JSONObject().put("roomId", roomId).put("content", content)
        val completed = java.util.concurrent.atomic.AtomicBoolean(false)
        val handler = android.os.Handler(android.os.Looper.getMainLooper())
        val timeout = Runnable {
            if (completed.compareAndSet(false, true)) onResult(JSONObject().put("ok", false).put("uncertain", true).put("error", "Envio ainda não confirmado pelo servidor."))
        }
        handler.postDelayed(timeout, 10000L)
        activeSocket.emit("send_message", payload, Ack { args ->
            if (!completed.compareAndSet(false, true)) return@Ack
            handler.removeCallbacks(timeout)
            val result = args.firstOrNull() as? JSONObject ?: JSONObject().put("ok", false).put("uncertain", true).put("error", "Confirmação inválida.")
            handler.post { onResult(result) }
        })
    }

    fun disconnect() {
        socket?.off()
        socket?.disconnect()
        socket?.close()
        socket = null
        _serverInstance.value = null

        _connectionStatus.value = ConnectionStatus.OFFLINE
    }
}
object PulseSocketManager {
    val client = PulseWebSocketClient()
}
