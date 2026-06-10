package com.parking.app.data.ws

import com.google.gson.Gson
import com.parking.app.BuildConfig
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

data class WSMessage(
    val type: String = "",
    val lot_id: Long = 0,
    val spot_id: Long = 0,
    val state: String = "",
    val label: String = ""
)

object WebSocketManager {
    private val gson = Gson()
    private val client = OkHttpClient.Builder().build()
    private var ws: WebSocket? = null
    private val _events = MutableSharedFlow<WSMessage>(replay = 0, extraBufferCapacity = 64)
    val events: SharedFlow<WSMessage> = _events.asSharedFlow()

    private val wsUrl: String by lazy {
        BuildConfig.BASE_URL
            .replace("http://", "ws://")
            .replace("https://", "wss://")
            .trimEnd('/')
            .replace("/api", "") + "/ws"
    }

    fun connect() {
        if (ws != null) return
        val request = Request.Builder().url(wsUrl).build()
        client.newWebSocket(request, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val msg = gson.fromJson(text, WSMessage::class.java)
                    _events.tryEmit(msg)
                } catch (_: Exception) {}
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                ws = null
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                ws = null
            }
        })
    }

    fun disconnect() {
        ws?.close(1000, "client closing")
        ws = null
    }
}
