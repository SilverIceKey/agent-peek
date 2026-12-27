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
import com.agentpeek.app.data.PcMonitor
import com.agentpeek.app.data.PcWindow
import com.agentpeek.app.data.StreamTarget
import com.agentpeek.app.network.AgentPeekClient
import com.agentpeek.app.network.LanDiscovery
import com.agentpeek.app.ui.AgentPeekTheme
import com.agentpeek.app.ui.AppLauncherDialog
import com.agentpeek.app.ui.ClipboardSyncDialog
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
                var autoSyncClipboard by remember { mutableStateOf(prefs.getBoolean("auto_sync_clip", true)) }
                var discoveredHosts by remember { mutableStateOf<List<DiscoveredHost>>(emptyList()) }
                var isScanning by remember { mutableStateOf(false) }
                var isConnecting by remember { mutableStateOf(false) }
                var connectedHost by remember { mutableStateOf<Pair<String, Int>?>(null) }
                var connectedHostName by remember { mutableStateOf<String?>(null) }
                var monitors by remember { mutableStateOf<List<PcMonitor>>(emptyList()) }
                var windows by remember { mutableStateOf<List<PcWindow>>(emptyList()) }
                var errorMessage by remember { mutableStateOf<String?>(null) }
                var selectedTarget by remember { mutableStateOf<StreamTarget?>(null) }

                var showHomeAppLauncher by remember { mutableStateOf(false) }
                var showHomeClipboard by remember { mutableStateOf(false) }

                fun scanLan() {
                    scope.launch {
                        isScanning = true
                        discoveredHosts = LanDiscovery.discover()
                        isScanning = false
                        if (hostInput.isBlank() && discoveredHosts.isNotEmpty()) {
                            hostInput = discoveredHosts.first().ip
                            portInput = discoveredHosts.first().port.toString()
                        }
                    }
                }

                fun refreshTargets(host: String, port: Int) {
                    scope.launch {
                        val monRes = client.fetchMonitors(host, port)
                        if (monRes.isSuccess) monitors = monRes.getOrThrow()
                        val winRes = client.fetchWindows(host, port)
                        if (winRes.isSuccess) {
                            windows = winRes.getOrThrow()
                            errorMessage = null
                        } else {
                            errorMessage = "刷新窗口失败: ${winRes.exceptionOrNull()?.message}"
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

                        val monRes = client.fetchMonitors(host, port)
                        if (monRes.isSuccess) monitors = monRes.getOrThrow()
                        val winsResult = client.fetchWindows(host, port)
                        if (winsResult.isSuccess) {
                            windows = winsResult.getOrThrow()
                        } else {
                            errorMessage = "获取窗口列表失败: ${winsResult.exceptionOrNull()?.message}"
                        }
                        isConnecting = false
                    }
                }

                LaunchedEffect(Unit) {
                    scanLan()
                }

                val activeTarget = selectedTarget
                val targetHost = connectedHost
                if (activeTarget != null && targetHost != null) {
                    BackHandler {
                        selectedTarget = null
                        refreshTargets(targetHost.first, targetHost.second)
                    }
                    val session = remember(activeTarget.targetId, targetHost) {
                        client.openStream(targetHost.first, targetHost.second, activeTarget.targetId)
                    }
                    ViewerScreen(
                        target = activeTarget,
                        session = session,
                        client = client,
                        host = targetHost.first,
                        port = targetHost.second,
                        monitors = monitors,
                        windows = windows,
                        autoSyncClipboard = autoSyncClipboard,
                        onToggleAutoSyncClipboard = { enabled ->
                            autoSyncClipboard = enabled
                            prefs.edit().putBoolean("auto_sync_clip", enabled).apply()
                        },
                        onRefreshTargets = { refreshTargets(targetHost.first, targetHost.second) },
                        onSwitchTarget = { next -> selectedTarget = next },
                        onBack = {
                            selectedTarget = null
                            refreshTargets(targetHost.first, targetHost.second)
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
                        monitors = monitors,
                        windows = windows,
                        errorMessage = errorMessage,
                        onScanLan = { scanLan() },
                        onConnectHost = { h, p -> connectTo(h, p) },
                        onRefreshWindows = {
                            targetHost?.let { refreshTargets(it.first, it.second) }
                        },
                        onSelectMonitor = { mon -> selectedTarget = StreamTarget.Monitor(mon) },
                        onSelectWindow = { win -> selectedTarget = StreamTarget.Window(win) },
                        onOpenAppLauncher = { showHomeAppLauncher = true },
                        onOpenClipboard = { showHomeClipboard = true },
                    )

                    if (showHomeAppLauncher && targetHost != null) {
                        AppLauncherDialog(
                            client = client,
                            host = targetHost.first,
                            port = targetHost.second,
                            onDismiss = { showHomeAppLauncher = false },
                            onLaunched = {
                                refreshTargets(targetHost.first, targetHost.second)
                            },
                        )
                    }

                    if (showHomeClipboard && targetHost != null) {
                        ClipboardSyncDialog(
                            client = client,
                            host = targetHost.first,
                            port = targetHost.second,
                            autoSyncEnabled = autoSyncClipboard,
                            onToggleAutoSync = { enabled ->
                                autoSyncClipboard = enabled
                                prefs.edit().putBoolean("auto_sync_clip", enabled).apply()
                            },
                            onDismiss = { showHomeClipboard = false },
                            onStatus = { },
                        )
                    }
                }
            }
        }
    }
}
