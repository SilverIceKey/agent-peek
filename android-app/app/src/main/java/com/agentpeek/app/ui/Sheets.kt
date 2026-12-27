package com.agentpeek.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Monitor
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Upload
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
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.agentpeek.app.data.PcApp
import com.agentpeek.app.data.PcMonitor
import com.agentpeek.app.data.PcWindow
import com.agentpeek.app.data.StreamTarget
import com.agentpeek.app.network.AgentPeekClient
import kotlinx.coroutines.launch

@Composable
fun AppLauncherDialog(
    client: AgentPeekClient,
    host: String,
    port: Int,
    onDismiss: () -> Unit,
    onLaunched: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var apps by remember { mutableStateOf<List<PcApp>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var statusMsg by remember { mutableStateOf<String?>(null) }

    fun loadApps(q: String) {
        scope.launch {
            loading = true
            val res = client.fetchApps(host, port, q)
            if (res.isSuccess) {
                apps = res.getOrThrow()
            } else {
                statusMsg = "获取应用列表失败"
            }
            loading = false
        }
    }

    LaunchedEffect(Unit) { loadApps("") }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = SurfaceDark,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .heightIn(max = 560.dp),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Apps,
                            contentDescription = null,
                            tint = AccentCyan,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "打开电脑软件",
                            color = TextPrimary,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = TextSecondary)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = {
                            query = it
                            loadApps(it)
                        },
                        placeholder = { Text("搜索应用或输入命令 (如 wt / notepad)", fontSize = 12.sp) },
                        leadingIcon = {
                            Icon(Icons.Rounded.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
                        },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentCyan,
                            unfocusedBorderColor = BorderSubtle,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedContainerColor = BgDark,
                            unfocusedContainerColor = BgDark,
                        ),
                    )
                    if (query.isNotBlank()) {
                        Button(
                            onClick = {
                                val cmd = query.trim()
                                scope.launch {
                                    val res = client.launchApp(host, port, command = cmd)
                                    val msg = res.getOrNull()?.message ?: "执行失败"
                                    statusMsg = msg
                                    onLaunched(msg)
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = AccentCyan),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "运行", tint = BgDark, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                if (statusMsg != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(statusMsg ?: "", color = AccentGreen, fontSize = 12.sp)
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (loading && apps.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = AccentCyan, strokeWidth = 2.dp)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(apps, key = { "${it.name}:${it.path}" }) { app ->
                            Surface(
                                color = SurfaceVariantDark,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, BorderSubtle),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        scope.launch {
                                            val res = client.launchApp(host, port, path = app.path)
                                            val msg = res.getOrNull()?.message ?: "启动失败"
                                            statusMsg = msg
                                            onLaunched(msg)
                                        }
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = app.name,
                                            color = TextPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = app.category,
                                            color = TextSecondary,
                                            fontSize = 11.sp,
                                        )
                                    }
                                    Text(
                                        text = "打开",
                                        color = AccentCyan,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ClipboardSyncDialog(
    client: AgentPeekClient,
    host: String,
    port: Int,
    autoSyncEnabled: Boolean,
    onToggleAutoSync: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onStatus: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboardManager = remember {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    }

    var pcClip by remember { mutableStateOf("") }
    var phoneClip by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }

    fun readPhoneClipboard(): String {
        val clip = clipboardManager.primaryClip
        return if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0).coerceToText(context)?.toString() ?: ""
        } else {
            ""
        }
    }

    fun writePhoneClipboard(text: String) {
        clipboardManager.setPrimaryClip(ClipData.newPlainText("AgentPeek", text))
        phoneClip = text
    }

    fun refreshBoth() {
        phoneClip = readPhoneClipboard()
        scope.launch {
            loading = true
            val res = client.getClipboard(host, port)
            if (res.isSuccess) {
                pcClip = res.getOrThrow()
            }
            loading = false
        }
    }

    LaunchedEffect(Unit) { refreshBoth() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = SurfaceDark,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.fillMaxWidth(0.92f),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("共享剪切板", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { refreshBoth() }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "刷新", tint = AccentCyan, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = TextSecondary, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                // Auto-sync toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("电脑复制自动同步到手机", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text("在电脑按 Ctrl+C 后自动写入手机剪切板", color = TextSecondary, fontSize = 11.sp)
                    }
                    Switch(
                        checked = autoSyncEnabled,
                        onCheckedChange = onToggleAutoSync,
                        colors = SwitchDefaults.colors(checkedTrackColor = AccentCyan),
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // PC Clipboard card
                Card(
                    colors = CardDefaults.cardColors(containerColor = BgDark),
                    border = BorderStroke(1.dp, BorderSubtle),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("电脑当前剪切板", color = AccentCyan, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (loading) "读取中…" else pcClip.ifBlank { "（空）" },
                            color = TextPrimary,
                            fontSize = 13.sp,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                if (pcClip.isNotEmpty()) {
                                    writePhoneClipboard(pcClip)
                                    onStatus("已将电脑剪切板复制到手机")
                                }
                            },
                            enabled = pcClip.isNotEmpty(),
                            border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.6f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, tint = AccentCyan, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("拉取到手机剪切板", color = AccentCyan, fontSize = 13.sp)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Phone Clipboard card
                Card(
                    colors = CardDefaults.cardColors(containerColor = BgDark),
                    border = BorderStroke(1.dp, BorderSubtle),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("手机当前剪切板", color = AccentGreen, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = phoneClip.ifBlank { "（空）" },
                            color = TextPrimary,
                            fontSize = 13.sp,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val txt = readPhoneClipboard()
                                    if (txt.isNotEmpty()) {
                                        scope.launch {
                                            val ok = client.setClipboard(host, port, txt, paste = false).getOrDefault(false)
                                            if (ok) {
                                                pcClip = txt
                                                onStatus("已推送到电脑剪切板")
                                            }
                                        }
                                    }
                                },
                                enabled = phoneClip.isNotEmpty(),
                                border = BorderStroke(1.dp, AccentGreen.copy(alpha = 0.6f)),
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            ) {
                                Icon(Icons.Rounded.Upload, contentDescription = null, tint = AccentGreen, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("推到电脑", color = AccentGreen, fontSize = 12.sp)
                            }
                            Button(
                                onClick = {
                                    val txt = readPhoneClipboard()
                                    if (txt.isNotEmpty()) {
                                        scope.launch {
                                            val ok = client.setClipboard(host, port, txt, paste = true).getOrDefault(false)
                                            if (ok) {
                                                pcClip = txt
                                                onStatus("已推送并在电脑粘贴")
                                                onDismiss()
                                            }
                                        }
                                    }
                                },
                                enabled = phoneClip.isNotEmpty(),
                                colors = ButtonDefaults.buttonColors(containerColor = AccentCyan),
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            ) {
                                Icon(Icons.Rounded.ContentPaste, contentDescription = null, tint = BgDark, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("推送并粘贴", color = BgDark, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TargetSwitcherDialog(
    monitors: List<PcMonitor>,
    windows: List<PcWindow>,
    currentTargetId: String,
    onRefresh: () -> Unit,
    onSelectTarget: (StreamTarget) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = SurfaceDark,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .heightIn(max = 540.dp),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("切换桌面 / 窗口", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Row {
                        IconButton(onClick = onRefresh, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "刷新", tint = AccentCyan, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = TextSecondary, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(monitors, key = { "mon_${it.id}" }) { mon ->
                        val active = currentTargetId == "monitor:${mon.id}"
                        Surface(
                            color = if (active) AccentCyan.copy(alpha = 0.2f) else SurfaceVariantDark,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (active) AccentCyan else AccentGreen.copy(alpha = 0.4f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectTarget(StreamTarget.Monitor(mon))
                                    onDismiss()
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.Monitor, contentDescription = null, tint = AccentGreen, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(mon.name, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Text("全屏桌面预览 · ${mon.width}×${mon.height}", color = TextSecondary, fontSize = 11.sp)
                                }
                            }
                        }
                    }

                    items(windows, key = { "win_${it.hwnd}" }) { win ->
                        val active = currentTargetId == win.hwnd.toString()
                        Surface(
                            color = if (active) AccentCyan.copy(alpha = 0.2f) else BgDark,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (active) AccentCyan else BorderSubtle),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSelectTarget(StreamTarget.Window(win))
                                    onDismiss()
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = if (win.isAgentOrIde) Icons.Rounded.Terminal else Icons.Rounded.DesktopWindows,
                                    contentDescription = null,
                                    tint = if (win.isAgentOrIde) AccentCyan else TextSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = win.title,
                                        color = TextPrimary,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${win.processName} · ${win.width}×${win.height}",
                                        color = TextSecondary,
                                        fontSize = 11.sp,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
