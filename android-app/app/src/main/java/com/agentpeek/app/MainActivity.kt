package com.agentpeek.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.agentpeek.app.data.DiscoveredHost
import com.agentpeek.app.data.PcWindow
import com.agentpeek.app.network.AgentPeekClient
import com.agentpeek.app.network.LanDiscovery
import com.agentpeek.app.ui.AgentPeekTheme
import com.agentpeek.app.ui.ConnectScreen
import com.agentpeek.app.ui.ViewerScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences("agentpeek_prefs", Context.MODE_PRIVATE)
        val client = AgentPeekClient()

        setContent {
            AgentPeekTheme {
                val scope = rememberCoroutineScope()

                var hostInput by remember { mutableStateOf(prefs.getString("last_host", "") ?: "") }
                var portInput by remember { mutableStateOf(prefs.getString("last_port", "19875") ?: "19875") }
                var discoveredHosts by remember { mutableStateOf<List<DiscoveredHost>>(emptyList()) }
                var isScanning by remember { mutableStateOf(false) }
                var isConnecting by remember { mutableStateOf(false) }
                var connectedHost by remember { mutableStateOf<Pair<String, Int>?>(null) }
                var connectedHostName by remember { mutableStateOf<String?>(null) }
                var windows by remember { mutableStateOf<List<PcWindow>>(emptyList()) }
                var errorMessage by remember { mutableStateOf<String?>(null) }
                var selectedWindow by remember { mutableStateOf<PcWindow?>(null) }

                fun scanLan() {
                    scope.launch {
                        isScanning = true
                        discoveredHosts = LanDiscovery.discover()
                        isScanning = false
                        // Auto-fill IP if input is empty and we found a PC
                        if (hostInput.isBlank() && discoveredHosts.isNotEmpty()) {
                            hostInput = discoveredHosts.first().ip
                            portInput = discoveredHosts.first().port.toString()
                        }
                    }
                }

                fun connectTo(host: String, port: Int) {
                    if (host.isBlank()) return
                    scope.launch {
                        isConnecting = true
                        errorMessage = null
                        val health = client.checkHealth(host, port)
                        if (health.isFailure) {
                            errorMessage = "无法连接到 $host:$port（请确认电脑已启动服务且在同一局域网）"
                            isConnecting = false
                            return@launch
                        }
                        val info = health.getOrThrow()
                        prefs.edit()
                            .putString("last_host", host)
                            .putString("last_port", port.toString())
                            .apply()
                        hostInput = host
                        portInput = port.toString()
                        connectedHost = host to port
                        connectedHostName = info.hostname.ifBlank { host }

                        val winsResult = client.fetchWindows(host, port)
                        if (winsResult.isSuccess) {
                            windows = winsResult.getOrThrow()
                        } else {
                            errorMessage = "获取窗口列表失败: ${winsResult.exceptionOrNull()?.message}"
                        }
                        isConnecting = false
                    }
                }

                fun refreshWindows() {
                    val target = connectedHost ?: return
                    scope.launch {
                        val res = client.fetchWindows(target.first, target.second)
                        if (res.isSuccess) {
                            windows = res.getOrThrow()
                            errorMessage = null
                        } else {
                            errorMessage = "刷新窗口失败: ${res.exceptionOrNull()?.message}"
                        }
                    }
                }

                LaunchedEffect(Unit) {
                    scanLan()
                }

                val activeWin = selectedWindow
                val targetHost = connectedHost
                if (activeWin != null && targetHost != null) {
                    BackHandler {
                        selectedWindow = null
                        refreshWindows()
                    }
                    val session = remember(activeWin.hwnd, targetHost) {
                        client.openStream(targetHost.first, targetHost.second, activeWin.hwnd)
                    }
                    ViewerScreen(
                        window = activeWin,
                        session = session,
                        onBack = {
                            selectedWindow = null
                            refreshWindows()
                        },
                    )
                } else {
                    ConnectScreen(
                        hostInput = hostInput,
                        portInput = portInput,
                        onHostChange = { hostInput = it },
                        onPortChange = { portInput = it },
                        discoveredHosts = discoveredHosts,
                        isScanning = isScanning,
                        isConnecting = isConnecting,
                        connectedHostName = connectedHostName,
                        windows = windows,
                        errorMessage = errorMessage,
                        onScanLan = { scanLan() },
                        onConnectHost = { h, p -> connectTo(h, p) },
                        onRefreshWindows = { refreshWindows() },
                        onSelectWindow = { win -> selectedWindow = win },
                    )
                }
            }
        }
    }
}
