package app.soli.android.data

import app.soli.android.BuildConfig
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

data class GatewayEvent(val type: String, val data: JsonElement)

/** WebSocket de eventos em tempo real, com reconexão automática. */
class Gateway(private val api: Api) {
    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .pingInterval(25, TimeUnit.SECONDS)
        .build()

    private var ws: WebSocket? = null
    @Volatile
    private var closed = true

    private val _events = MutableSharedFlow<GatewayEvent>(extraBufferCapacity = 128)
    val events: SharedFlow<GatewayEvent> = _events.asSharedFlow()

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    fun connect() {
        closed = false
        open()
    }

    private fun open() {
        val token = api.token ?: return
        val wsUrl = api.baseUrl
            .replaceFirst("http://", "ws://")
            .replaceFirst("https://", "wss://") + "/gateway?token=" + token
        val request = Request.Builder()
            .url(wsUrl)
            .header("X-Client-Version", BuildConfig.VERSION_NAME)
            .build()
        ws = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                _connected.value = true
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val obj = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
                val type = obj["type"]?.jsonPrimitive?.contentOrNull ?: return
                val data = obj["data"] ?: JsonNull
                _events.tryEmit(GatewayEvent(type, data))
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                _connected.value = false
                scheduleReconnect()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                _connected.value = false
                scheduleReconnect()
            }
        })
    }

    private fun scheduleReconnect() {
        if (closed) return
        thread(name = "soli-gateway-reconnect") {
            Thread.sleep(3000)
            if (!closed) open()
        }
    }

    fun sendTyping(channelId: String) {
        ws?.send("""{"op":"typing","channelId":"$channelId"}""")
    }

    fun sendDmTyping(dmId: String) {
        ws?.send("""{"op":"dm.typing","dmId":"$dmId"}""")
    }

    fun disconnect() {
        closed = true
        ws?.close(1000, "logout")
        ws = null
        _connected.value = false
    }
}
