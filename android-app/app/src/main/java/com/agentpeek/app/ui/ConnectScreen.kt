package com.agentpeek.app.ui

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Monitor
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agentpeek.app.data.DiscoveredHost
import com.agentpeek.app.data.PcMonitor
import com.agentpeek.app.data.PcWindow

@Composable
fun ConnectScreen(
    hostInput: String,
    portInput: String,
    onHostChange: (String) -> Unit,
    onPortChange: (String) -> Unit,
    discoveredHosts: List<DiscoveredHost>,
    isScanning: Boolean,
    isConnecting: Boolean,
    connectedHostName: String?,
    monitors: List<PcMonitor>,
    windows: List<PcWindow>,
    errorMessage: String?,
    onScanLan: () -> Unit,
    onConnectHost: (String, Int) -> Unit,
    onRefreshWindows: () -> Unit,
    onSelectMonitor: (PcMonitor) -> Unit,
    onSelectWindow: (PcWindow) -> Unit,
    onOpenAppLauncher: () -> Unit,
    onOpenClipboard: () -> Unit,
) {
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    val connectionPanel: @Composable (Modifier) -> Unit = { mod ->
        Column(modifier = mod) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "AgentPeek",
                        color = TextPrimary,
                        fontSize = if (isLandscape) 20.sp else 24.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "局域网单窗口 & 全屏远程控制",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(
                    onClick = onScanLan,
                    enabled = !isScanning,
                    border = BorderStroke(1.dp, BorderSubtle),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    if (isScanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = AccentCyan,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.WifiFind,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = AccentCyan,
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("扫描局域网", color = TextPrimary, fontSize = 12.sp)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Card(
                colors = CardDefaults.cardColors(containerColor = SurfaceDark),
                border = BorderStroke(1.dp, BorderSubtle),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    if (discoveredHosts.isNotEmpty()) {
                        Text(
                            text = "已发现的局域网电脑（点击直连）",
                            color = AccentGreen,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        discoveredHosts.forEach { host ->
                            Surface(
                                color = SurfaceVariantDark,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp)
                                    .clickable { onConnectHost(host.ip, host.port) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Computer,
                                        contentDescription = null,
                                        tint = AccentCyan,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = host.name,
                                            color = TextPrimary,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                        )
                                        Text(
                                            text = "${host.ip}:${host.port}",
                                            color = TextSecondary,
                                            fontSize = 11.sp,
                                        )
                                    }
                                    Text(
                                        text = "连接",
                                        color = AccentCyan,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = hostInput,
                            onValueChange = onHostChange,
                            label = { Text("电脑局域网 IP", fontSize = 12.sp) },
                            placeholder = { Text("例如 192.168.5.4", fontSize = 13.sp) },
                            singleLine = true,
                            modifier = Modifier.weight(1.7f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AccentCyan,
                                unfocusedBorderColor = BorderSubtle,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary,
                            ),
                        )
                        OutlinedTextField(
                            value = portInput,
                            onValueChange = onPortChange,
                            label = { Text("端口", fontSize = 12.sp) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(0.8f),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AccentCyan,
                                unfocusedBorderColor = BorderSubtle,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary,
                            ),
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Button(
                        onClick = {
                            val port = portInput.toIntOrNull() ?: 19875
                            onConnectHost(hostInput.trim(), port)
                        },
                        enabled = hostInput.isNotBlank() && !isConnecting,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = AccentCyan),
                    ) {
                        if (isConnecting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = BgDark,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("连接中…", color = BgDark, fontWeight = FontWeight.SemiBold)
                        } else {
                            Text(
                                text = if (connectedHostName != null) "重新连接 / 刷新" else "连接电脑",
                                color = BgDark,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    if (errorMessage != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(text = errorMessage, color = AccentAmber, fontSize = 12.sp)
                    }
                }
            }
        }
    }

    val windowsPanel: @Composable (Modifier) -> Unit = { mod ->
        Column(modifier = mod) {
            if (connectedHostName != null) {
                // Quick Action Hero Row: Full Desktop, Launch Apps, Shared Clipboard
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val primaryMon = monitors.firstOrNull()
                    HomeQuickActionTile(
                        icon = Icons.Rounded.Monitor,
                        title = "全屏桌面",
                        subtitle = primaryMon?.let { "${it.width}×${it.height}" } ?: "预览整屏",
                        accent = AccentGreen,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (primaryMon != null) {
                                onSelectMonitor(primaryMon)
                            } else {
                                onSelectMonitor(PcMonitor(1, "主显示器"))
                            }
                        },
                    )
                    HomeQuickActionTile(
                        icon = Icons.Rounded.Apps,
                        title = "打开软件",
                        subtitle = "启动电脑应用",
                        accent = AccentCyan,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenAppLauncher,
                    )
                    HomeQuickActionTile(
                        icon = Icons.Rounded.ContentCopy,
                        title = "剪切板",
                        subtitle = "双向同步",
                        accent = AccentAmber,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenClipboard,
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (connectedHostName != null) AccentGreen else TextSecondary)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (connectedHostName != null) {
                            "$connectedHostName 的窗口 (${windows.size})"
                        } else {
                            "选择要查看的电脑窗口"
                        },
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                    )
                }
                if (connectedHostName != null) {
                    IconButton(onClick = onRefreshWindows) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "刷新窗口",
                            tint = AccentCyan,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            if (windows.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (connectedHostName == null) {
                            "请先在电脑运行 start-server.bat\n然后点击自动发现的电脑或输入局域网 IP"
                        } else {
                            "未检测到可见窗口，可直接点上方「全屏桌面」或「打开软件」"
                        },
                        color = TextSecondary,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    items(windows, key = { it.hwnd }) { win ->
                        WindowRowCard(window = win, onClick = { onSelectWindow(win) })
                    }
                }
            }
        }
    }

    if (isLandscape) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(BgDark)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            connectionPanel(
                Modifier
                    .weight(0.45f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
            )
            windowsPanel(
                Modifier
                    .weight(0.55f)
                    .fillMaxHeight()
            )
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(BgDark)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
        ) {
            Spacer(modifier = Modifier.height(10.dp))
            connectionPanel(Modifier.fillMaxWidth())
            Spacer(modifier = Modifier.height(12.dp))
            windowsPanel(Modifier.fillMaxWidth().weight(1f))
        }
    }
}

@Composable
private fun HomeQuickActionTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        color = SurfaceDark,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.height(6.dp))
            Text(title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(subtitle, color = TextSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun WindowRowCard(
    window: PcWindow,
    onClick: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (window.isAgentOrIde) SurfaceVariantDark else SurfaceDark,
        ),
        border = BorderStroke(
            1.dp,
            if (window.isAgentOrIde) AccentCyan.copy(alpha = 0.4f) else BorderSubtle,
        ),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (window.isAgentOrIde) Icons.Rounded.Terminal else Icons.Rounded.DesktopWindows,
                contentDescription = null,
                tint = if (window.isAgentOrIde) AccentCyan else TextSecondary,
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = window.title,
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = window.processName,
                        color = AccentCyan.copy(alpha = 0.85f),
                        fontSize = 12.sp,
                    )
                    Text(
                        text = "${window.width}×${window.height}",
                        color = TextSecondary,
                        fontSize = 12.sp,
                    )
                    if (window.minimized) {
                        Text(text = "已最小化", color = AccentAmber, fontSize = 11.sp)
                    }
                    if (window.isPortraitAdapted) {
                        Text(text = "竖屏适配中", color = AccentGreen, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}
