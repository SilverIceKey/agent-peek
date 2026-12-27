package com.agentpeek.app.network

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.agentpeek.app.data.AppsResponse
import com.agentpeek.app.data.ClipboardResponse
import com.agentpeek.app.data.HealthResponse
import com.agentpeek.app.data.LaunchAppResponse
import com.agentpeek.app.data.MonitorsResponse
import com.agentpeek.app.data.PcApp
import com.agentpeek.app.data.PcMonitor
import com.agentpeek.app.data.PcWindow
import com.agentpeek.app.data.StreamQuality
import com.agentpeek.app.data.WindowsResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class StreamState(
    val connected: Boolean = false,
    val statusText: String = "连接中…",
    val frame: Bitmap? = null,
    val frameWidth: Int = 0,
    val frameHeight: Int = 0,
    val isPortraitAdapted: Boolean = false,
    val pcClipboardText: String? = null,
    val pcClipboardVersion: Long = 0L,
    val errorMessage: String? = null,
)

class AgentPeekClient {
    private val json = Json { ignoreUnknownKeys = true }
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private val http = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(4, TimeUnit.SECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .build()

    private val restHttp = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .writeTimeout(4, TimeUnit.SECONDS)
        .build()

    suspend fun checkHealth(host: String, port: Int): Result<HealthResponse> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("http://$host:$port/api/health")
                .get()
                .build()
            restHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val body = resp.body?.string() ?: error("空响应")
                json.decodeFromString<HealthResponse>(body)
            }
        }
    }

    suspend fun fetchMonitors(host: String, port: Int): Result<List<PcMonitor>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("http://$host:$port/api/monitors")
                .get()
                .build()
            restHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val body = resp.body?.string() ?: error("空响应")
                json.decodeFromString<MonitorsResponse>(body).monitors
            }
        }
    }

    suspend fun fetchWindows(host: String, port: Int): Result<List<PcWindow>> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("http://$host:$port/api/windows")
                .get()
                .build()
            restHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val body = resp.body?.string() ?: error("空响应")
                json.decodeFromString<WindowsResponse>(body).windows
            }
        }
    }

    suspend fun fetchApps(host: String, port: Int, query: String = ""): Result<List<PcApp>> = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val req = Request.Builder()
                .url("http://$host:$port/api/apps?q=$encoded")
                .get()
                .build()
            restHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val body = resp.body?.string() ?: error("空响应")
                json.decodeFromString<AppsResponse>(body).apps
            }
        }
    }

    suspend fun launchApp(host: String, port: Int, path: String = "", command: String = ""): Result<LaunchAppResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = buildJsonObject {
                    put("path", JsonPrimitive(path))
                    put("command", JsonPrimitive(command))
                }.toString()
                val req = Request.Builder()
                    .url("http://$host:$port/api/apps/launch")
                    .post(payload.toRequestBody(jsonMediaType))
                    .build()
                restHttp.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val body = resp.body?.string() ?: error("空响应")
                    json.decodeFromString<LaunchAppResponse>(body)
                }
            }
        }

    suspend fun getClipboard(host: String, port: Int): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("http://$host:$port/api/clipboard")
                .get()
                .build()
            restHttp.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val body = resp.body?.string() ?: error("空响应")
                json.decodeFromString<ClipboardResponse>(body).text
            }
        }
    }

    suspend fun setClipboard(host: String, port: Int, text: String, paste: Boolean = false): Result<Boolean> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = buildJsonObject {
                    put("text", JsonPrimitive(text))
                    put("paste", JsonPrimitive(paste))
                }.toString()
                val req = Request.Builder()
                    .url("http://$host:$port/api/clipboard")
                    .post(payload.toRequestBody(jsonMediaType))
                    .build()
                restHttp.newCall(req).execute().use { resp ->
                    resp.isSuccessful
                }
            }
        }

    fun openStream(host: String, port: Int, targetId: String): WindowStreamSession {
        return WindowStreamSession(http, json, host, port, targetId)
    }
}

class WindowStreamSession(
    private val client: OkHttpClient,
    private val json: Json,
    private val host: String,
    private val port: Int,
    private val targetId: String,
) {
    private val _state = MutableStateFlow(StreamState())
    val state: StateFlow<StreamState> = _state.asStateFlow()

    @Volatile
    private var webSocket: WebSocket? = null

    fun connect(initialCrop: List<Float>?, initialQuality: StreamQuality) {
        disconnect()
        _state.value = _state.value.copy(
            connected = false,
            statusText = "正在连接…",
            errorMessage = null,
        )
        val req = Request.Builder()
            .url("ws://$host:$port/ws/stream/$targetId")
            .build()

        webSocket = client.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                _state.value = _state.value.copy(
                    connected = true,
                    statusText = "实时连接中",
                    errorMessage = null,
                )
                sendConfig(initialCrop, initialQuality)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                val raw = bytes.toByteArray()
                val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return
                _state.value = _state.value.copy(
                    frame = bmp,
                    frameWidth = bmp.width,
                    frameHeight = bmp.height,
                    errorMessage = null,
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val obj = json.parseToJsonElement(text).jsonObject
                    when (obj["type"]?.jsonPrimitive?.content) {
                        "meta" -> {
                            val w = obj["width"]?.jsonPrimitive?.intOrNull ?: _state.value.frameWidth
                            val h = obj["height"]?.jsonPrimitive?.intOrNull ?: _state.value.frameHeight
                            val portrait = obj["portrait"]?.jsonPrimitive?.booleanOrNull ?: _state.value.isPortraitAdapted
                            _state.value = _state.value.copy(
                                frameWidth = w,
                                frameHeight = h,
                                isPortraitAdapted = portrait,
                            )
                        }
                        "portrait_state" -> {
                            val portrait = obj["portrait"]?.jsonPrimitive?.booleanOrNull ?: _state.value.isPortraitAdapted
                            _state.value = _state.value.copy(isPortraitAdapted = portrait)
                        }
                        "clipboard_data" -> {
                            val clip = obj["text"]?.jsonPrimitive?.content ?: ""
                            _state.value = _state.value.copy(
                                pcClipboardText = clip,
                                pcClipboardVersion = _state.value.pcClipboardVersion + 1L,
                            )
                        }
                        "error" -> {
                            val msg = obj["message"]?.jsonPrimitive?.content ?: "捕获失败"
                            _state.value = _state.value.copy(errorMessage = msg)
                        }
                    }
                } catch (_: Exception) {
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                _state.value = _state.value.copy(
                    connected = false,
                    statusText = "连接断开",
                    errorMessage = t.message ?: "网络异常",
                )
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                _state.value = _state.value.copy(
                    connected = false,
                    statusText = "已断开",
                )
            }
        })
    }

    fun sendConfig(crop: List<Float>?, quality: StreamQuality) {
        val payload = buildJsonObject {
            put("type", JsonPrimitive("config"))
            if (crop != null && crop.size == 4) {
                put("crop", JsonArray(crop.map { JsonPrimitive(it) }))
            } else {
                put("crop", JsonNull)
            }
            put("quality", JsonPrimitive(quality.jpegQuality))
            put("max_width", JsonPrimitive(quality.maxWidth))
            put("format", JsonPrimitive(quality.format))
            put("fps", JsonPrimitive(quality.fps))
        }
        webSocket?.send(payload.toString())
    }

    fun sendClick(nx: Float, ny: Float, button: String = "left") {
        val payload = buildJsonObject {
            put("type", JsonPrimitive("click"))
            put("nx", JsonPrimitive(nx.coerceIn(0f, 1f)))
            put("ny", JsonPrimitive(ny.coerceIn(0f, 1f)))
            put("button", JsonPrimitive(button))
        }
        webSocket?.send(payload.toString())
    }

    fun sendMouseMove(dx: Int, dy: Int) {
        if (dx == 0 && dy == 0) return
        val payload = buildJsonObject {
            put("type", JsonPrimitive("mouse_move"))
            put("dx", JsonPrimitive(dx))
            put("dy", JsonPrimitive(dy))
        }
        webSocket?.send(payload.toString())
    }

    fun sendMouseClickHere(button: String = "left") {
        val payload = buildJsonObject {
            put("type", JsonPrimitive("mouse_click_here"))
            put("button", JsonPrimitive(button))
        }
        webSocket?.send(payload.toString())
    }

    fun sendMouseDown(button: String = "left") {
        val payload = buildJsonObject {
            put("type", JsonPrimitive("mouse_down"))
            put("button", JsonPrimitive(button))
        }
        webSocket?.send(payload.toString())
    }

    fun sendMouseUp(button: String = "left") {
        val payload = buildJsonObject {
            put("type", JsonPrimitive("mouse_up"))
            put("button", JsonPrimitive(button))
        }
        webSocket?.send(payload.toString())
    }

    fun sendScrollHere(delta: Int) {
        val payload = buildJsonObject {
            put("type", JsonPrimitive("scroll_here"))
            put("delta", JsonPrimitive(delta))
        }
        webSocket?.send(payload.toString())
    }

    fun sendScroll(nx: Float, ny: Float, delta: Int) {
        val payload = buildJsonObject {
            put("type", JsonPrimitive("scroll"))
            put("nx", JsonPrimitive(nx.coerceIn(0f, 1f)))
            put("ny", JsonPrimitive(ny.coerceIn(0f, 1f)))
            put("delta", JsonPrimitive(delta))
        }
        webSocket?.send(payload.toString())
    }

    fun sendText(text: String, enter: Boolean) {
        if (text.isEmpty()) return
        val payload = buildJsonObject {
            put("type", JsonPrimitive("text"))
            put("text", JsonPrimitive(text))
            put("enter", JsonPrimitive(enter))
        }
        webSocket?.send(payload.toString())
    }

    fun sendKey(key: String) {
        val payload = buildJsonObject {
            put("type", JsonPrimitive("key"))
            put("key", JsonPrimitive(key))
        }
        webSocket?.send(payload.toString())
    }

    fun setPortraitMode(enable: Boolean, aspect: Float = 0.54f) {
        val payload = buildJsonObject {
            put("type", JsonPrimitive("portrait"))
            put("enable", JsonPrimitive(enable))
            put("aspect", JsonPrimitive(aspect))
        }
        webSocket?.send(payload.toString())
    }

    fun requestClipboard() {
        webSocket?.send("""{"type":"clipboard_get"}""")
    }

    fun pushClipboard(text: String, paste: Boolean = false) {
        val payload = buildJsonObject {
            put("type", JsonPrimitive("clipboard_set"))
            put("text", JsonPrimitive(text))
            put("paste", JsonPrimitive(paste))
        }
        webSocket?.send(payload.toString())
    }

    fun disconnect() {
        webSocket?.close(1000, "client closed")
        webSocket = null
    }
}
