package com.agentpeek.app.ui

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardReturn
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.CropPortrait
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.KeyboardHide
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agentpeek.app.data.PcWindow
import com.agentpeek.app.data.StreamQuality
import com.agentpeek.app.data.ViewCropPreset
import com.agentpeek.app.network.WindowStreamSession
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.min

private data class QuickKeyItem(val label: String, val key: String)

private val QUICK_KEYS = listOf(
    QuickKeyItem("A+", "zoom_in"),
    QuickKeyItem("A-", "zoom_out"),
    QuickKeyItem("Enter", "enter"),
    QuickKeyItem("Esc", "escape"),
    QuickKeyItem("Ctrl+C", "ctrl_c"),
    QuickKeyItem("↑", "up"),
    QuickKeyItem("↓", "down"),
    QuickKeyItem("PgUp", "page_up"),
    QuickKeyItem("PgDn", "page_down"),
    QuickKeyItem("Tab", "tab"),
    QuickKeyItem("退格", "backspace"),
)

@Composable
fun ViewerScreen(
    window: PcWindow,
    session: WindowStreamSession,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val streamState by session.state.collectAsState()

    // For wide IDE windows, default to RIGHT_AGENT so the Agent panel fills the vertical phone screen clearly!
    val defaultPreset = remember(window.hwnd) {
        if (window.isAgentOrIde && window.width > window.height * 1.2f) {
            ViewCropPreset.RIGHT_AGENT
        } else {
            ViewCropPreset.FULL
        }
    }

    var selectedPreset by remember { mutableStateOf<ViewCropPreset?>(defaultPreset) }
    var activeCrop by remember { mutableStateOf<List<Float>?>(defaultPreset.crop) }
    var quality by remember { mutableStateOf(StreamQuality.LOSSLESS) }
    var isLandscape by remember { mutableStateOf(false) }
    var showBottomDock by remember { mutableStateOf(true) }
    var inputText by remember { mutableStateOf("") }
    var autoEnter by remember { mutableStateOf(true) }

    // Viewport zoom/pan state
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var scrollAccumulator by remember { mutableFloatStateOf(0f) }

    // Visual tap ripple feedback
    var tapIndicator by remember { mutableStateOf<Offset?>(null) }
    LaunchedEffect(tapIndicator) {
        if (tapIndicator != null) {
            delay(280)
            tapIndicator = null
        }
    }

    // Keep screen awake while monitoring in bed; restore orientation on exit
    LaunchedEffect(isLandscape) {
        scale = 1f
        offset = Offset.Zero
        // In landscape, auto-collapse the bottom input dock so the window gets maximum vertical space
        showBottomDock = !isLandscape
    }
    DisposableEffect(Unit) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        session.connect(activeCrop, quality)
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            session.disconnect()
        }
    }

    // Maps a screen point inside the viewport Box to normalized [0..1] coords on the current streamed image
    fun mapTouchToNormalized(touch: Offset): Pair<Float, Float>? {
        val bw = boxSize.width.toFloat()
        val bh = boxSize.height.toFloat()
        val iw = streamState.frameWidth.toFloat()
        val ih = streamState.frameHeight.toFloat()
        if (bw <= 0f || bh <= 0f || iw <= 0f || ih <= 0f) return null

        val cx = bw / 2f
        val cy = bh / 2f
        val unscaledX = (touch.x - offset.x - cx) / scale + cx
        val unscaledY = (touch.y - offset.y - cy) / scale + cy

        val fitScale = min(bw / iw, bh / ih)
        val renderedW = iw * fitScale
        val renderedH = ih * fitScale
        val left = (bw - renderedW) / 2f
        val top = (bh - renderedH) / 2f

        val nx = ((unscaledX - left) / renderedW).coerceIn(0f, 1f)
        val ny = ((unscaledY - top) / renderedH).coerceIn(0f, 1f)
        return nx to ny
    }

    // Converts the currently zoomed viewport into a server-side native 1:1 crop!
    fun lockCurrentZoomAsCrop() {
        val topLeft = mapTouchToNormalized(Offset(0f, 0f)) ?: return
        val bottomRight = mapTouchToNormalized(Offset(boxSize.width.toFloat(), boxSize.height.toFloat())) ?: return
        val subX = topLeft.first
        val subY = topLeft.second
        val subW = (bottomRight.first - topLeft.first).coerceAtLeast(0.12f)
        val subH = (bottomRight.second - topLeft.second).coerceAtLeast(0.12f)

        val base = activeCrop ?: listOf(0f, 0f, 1f, 1f)
        val newX = (base[0] + subX * base[2]).coerceIn(0f, 0.88f)
        val newY = (base[1] + subY * base[3]).coerceIn(0f, 0.88f)
        val newW = (subW * base[2]).coerceIn(0.10f, 1f - newX)
        val newH = (subH * base[3]).coerceIn(0.10f, 1f - newY)

        val newCrop = listOf(newX, newY, newW, newH)
        selectedPreset = null
        activeCrop = newCrop
        scale = 1f
        offset = Offset.Zero
        session.sendConfig(newCrop, quality)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        // 1. Top Slim Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SurfaceDark)
                .padding(horizontal = 6.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "返回窗口列表",
                    tint = TextPrimary,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = window.title,
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (streamState.connected) AccentGreen else AccentAmber)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (streamState.frameWidth > 0) {
                            "${streamState.frameWidth}×${streamState.frameHeight} · ${quality.label}"
                        } else {
                            streamState.statusText
                        },
                        color = TextSecondary,
                        fontSize = 11.sp,
                    )
                }
            }

            // Toggle Bottom Input/Key Dock (super handy in landscape!)
            Surface(
                color = if (showBottomDock) AccentCyan.copy(alpha = 0.2f) else SurfaceVariantDark,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, if (showBottomDock) AccentCyan else BorderSubtle),
                modifier = Modifier
                    .clickable { showBottomDock = !showBottomDock }
                    .padding(horizontal = 7.dp, vertical = 5.dp),
            ) {
                Icon(
                    imageVector = if (showBottomDock) Icons.Rounded.KeyboardHide else Icons.Rounded.Keyboard,
                    contentDescription = "显示/隐藏底部输入栏",
                    tint = if (showBottomDock) AccentCyan else TextPrimary,
                    modifier = Modifier.size(16.dp),
                )
            }

            Spacer(modifier = Modifier.width(5.dp))

            // Landscape / Portrait Orientation toggle
            Surface(
                color = if (isLandscape) AccentCyan.copy(alpha = 0.2f) else SurfaceVariantDark,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, if (isLandscape) AccentCyan else BorderSubtle),
                modifier = Modifier
                    .clickable {
                        isLandscape = !isLandscape
                        activity?.requestedOrientation = if (isLandscape) {
                            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                        } else {
                            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        }
                    }
                    .padding(horizontal = 7.dp, vertical = 5.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ScreenRotation,
                    contentDescription = "横竖屏切换",
                    tint = if (isLandscape) AccentCyan else TextPrimary,
                    modifier = Modifier.size(16.dp),
                )
            }

            Spacer(modifier = Modifier.width(5.dp))

            // One-tap Portrait Resize toggle (resizes PC window to phone aspect)
            Surface(
                color = if (streamState.isPortraitAdapted) AccentGreen.copy(alpha = 0.2f) else SurfaceVariantDark,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(
                    1.dp,
                    if (streamState.isPortraitAdapted) AccentGreen else BorderSubtle,
                ),
                modifier = Modifier
                    .clickable {
                        val nextEnable = !streamState.isPortraitAdapted
                        val aspect = if (boxSize.width > 0 && boxSize.height > 0 && !isLandscape) {
                            (boxSize.width.toFloat() / boxSize.height.toFloat()).coerceIn(0.45f, 0.72f)
                        } else {
                            0.54f
                        }
                        if (nextEnable) {
                            // When adapting PC window to portrait, switch to full window view
                            selectedPreset = ViewCropPreset.FULL
                            activeCrop = null
                            scale = 1f
                            offset = Offset.Zero
                            session.sendConfig(null, quality)
                        }
                        session.setPortraitMode(nextEnable, aspect)
                    }
                    .padding(horizontal = 7.dp, vertical = 5.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.CropPortrait,
                        contentDescription = null,
                        tint = if (streamState.isPortraitAdapted) AccentGreen else TextPrimary,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = if (streamState.isPortraitAdapted) "复原" else "竖屏重排",
                        color = if (streamState.isPortraitAdapted) AccentGreen else TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            Spacer(modifier = Modifier.width(5.dp))

            // Quality cycle: 原画(PNG) -> 高清(JPEG 4:4:4) -> 流畅
            Surface(
                color = SurfaceVariantDark,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, BorderSubtle),
                modifier = Modifier
                    .clickable {
                        quality = quality.next()
                        session.sendConfig(activeCrop, quality)
                    }
                    .padding(horizontal = 7.dp, vertical = 5.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.HighQuality,
                        contentDescription = null,
                        tint = AccentCyan,
                        modifier = Modifier.size(15.dp),
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = quality.label,
                        color = TextPrimary,
                        fontSize = 11.sp,
                    )
                }
            }

            if (!streamState.connected) {
                IconButton(
                    onClick = { session.connect(activeCrop, quality) },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "重连",
                        tint = AccentAmber,
                    )
                }
            }
        }

        // 2. View Preset Bar (IDE-friendly region focus + Lock Zoom Crop!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(BgDark)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (scale > 1.15f) {
                Surface(
                    color = AccentGreen.copy(alpha = 0.22f),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, AccentGreen),
                    modifier = Modifier.clickable { lockCurrentZoomAsCrop() },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CropFree,
                            contentDescription = null,
                            tint = AccentGreen,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "锁定此区域",
                            color = AccentGreen,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Surface(
                    color = AccentAmber.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, AccentAmber),
                    modifier = Modifier.clickable {
                        scale = 1f
                        offset = Offset.Zero
                    },
                ) {
                    Text(
                        text = "重置 (${String.format("%.1fx", scale)})",
                        color = AccentAmber,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }

            ViewCropPreset.entries.forEach { preset ->
                val selected = selectedPreset == preset
                Surface(
                    color = if (selected) AccentCyan.copy(alpha = 0.2f) else SurfaceDark,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, if (selected) AccentCyan else BorderSubtle),
                    modifier = Modifier.clickable {
                        selectedPreset = preset
                        activeCrop = preset.crop
                        scale = 1f
                        offset = Offset.Zero
                        session.sendConfig(preset.crop, quality)
                    },
                ) {
                    Text(
                        text = preset.label,
                        color = if (selected) AccentCyan else TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                    )
                }
            }

            if (selectedPreset == null && activeCrop != null) {
                Surface(
                    color = AccentGreen.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, AccentGreen),
                ) {
                    Text(
                        text = "自定义区域",
                        color = AccentGreen,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
        }

        // 3. Live Interactive Stream Canvas
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Color.Black)
                .clipToBounds()
                .onSizeChanged { boxSize = it }
                .pointerInput(streamState.frameWidth, streamState.frameHeight) {
                    detectTapGestures(
                        onTap = { pos ->
                            tapIndicator = pos
                            mapTouchToNormalized(pos)?.let { (nx, ny) ->
                                session.sendClick(nx, ny, "left")
                            }
                        },
                        onDoubleTap = { pos ->
                            tapIndicator = pos
                            mapTouchToNormalized(pos)?.let { (nx, ny) ->
                                session.sendClick(nx, ny, "double")
                            }
                        },
                        onLongPress = { pos ->
                            tapIndicator = pos
                            mapTouchToNormalized(pos)?.let { (nx, ny) ->
                                session.sendClick(nx, ny, "right")
                            }
                        },
                    )
                }
                .pointerInput(streamState.frameWidth, streamState.frameHeight) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        if (abs(zoom - 1f) > 0.01f || scale > 1.05f) {
                            val newScale = (scale * zoom).coerceIn(1f, 5f)
                            scale = newScale
                            if (newScale <= 1.02f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                val maxX = (boxSize.width * (newScale - 1f)) / 2f
                                val maxY = (boxSize.height * (newScale - 1f)) / 2f
                                offset = Offset(
                                    x = (offset.x + pan.x).coerceIn(-maxX, maxX),
                                    y = (offset.y + pan.y).coerceIn(-maxY, maxY),
                                )
                            }
                        } else {
                            // At 1x scale, vertical finger drag scrolls the PC window smoothly
                            scrollAccumulator += pan.y
                            val threshold = 42f
                            if (abs(scrollAccumulator) >= threshold) {
                                val steps = (scrollAccumulator / threshold).toInt()
                                scrollAccumulator -= steps * threshold
                                mapTouchToNormalized(centroid)?.let { (nx, ny) ->
                                    session.sendScroll(nx, ny, steps * 2)
                                }
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val bmp = streamState.frame
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "电脑窗口实时画面",
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.High,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offset.x,
                            translationY = offset.y,
                        ),
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = AccentCyan, strokeWidth = 2.5.dp)
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = streamState.errorMessage ?: "等待画面传输…",
                        color = TextSecondary,
                        fontSize = 13.sp,
                    )
                }
            }

            if (streamState.errorMessage != null && bmp != null) {
                Surface(
                    color = BgDark.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 8.dp),
                ) {
                    Text(
                        text = streamState.errorMessage ?: "",
                        color = AccentAmber,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            tapIndicator?.let { pt ->
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(
                        color = AccentCyan.copy(alpha = 0.75f),
                        radius = 22f,
                        center = pt,
                        style = Stroke(width = 4f),
                    )
                }
            }
        }

        // 4. Bottom Bedside Control Dock (collapsible via top bar keyboard button)
        if (showBottomDock) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceDark)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                // Quick Keys Strip (includes A+ / A- for IDE font zoom!)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    QUICK_KEYS.forEach { item ->
                        val isZoomKey = item.key == "zoom_in" || item.key == "zoom_out"
                        Surface(
                            color = if (isZoomKey) AccentCyan.copy(alpha = 0.16f) else SurfaceVariantDark,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (isZoomKey) AccentCyan.copy(alpha = 0.5f) else BorderSubtle),
                            modifier = Modifier.clickable { session.sendKey(item.key) },
                        ) {
                            Text(
                                text = item.label,
                                color = if (isZoomKey) AccentCyan else TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = if (isZoomKey) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Native Phone Input Bar (works with Chinese IME & Voice-to-Text)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = { Text("输入指令给 Agent（支持语音输入）…", fontSize = 13.sp) },
                        maxLines = 3,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentCyan,
                            unfocusedBorderColor = BorderSubtle,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedContainerColor = BgDark,
                            unfocusedContainerColor = BgDark,
                        ),
                    )

                    // Toggle Auto-Enter
                    Surface(
                        color = if (autoEnter) AccentCyan.copy(alpha = 0.22f) else SurfaceVariantDark,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (autoEnter) AccentCyan else BorderSubtle),
                        modifier = Modifier
                            .size(44.dp)
                            .clickable { autoEnter = !autoEnter },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardReturn,
                                contentDescription = "发送后自动回车",
                                tint = if (autoEnter) AccentCyan else TextSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    // Send Button
                    Surface(
                        color = if (inputText.isNotBlank()) AccentCyan else SurfaceVariantDark,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .size(44.dp)
                            .clickable(enabled = inputText.isNotBlank()) {
                                val toSend = inputText
                                inputText = ""
                                session.sendText(toSend, autoEnter)
                            },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "发送",
                                tint = if (inputText.isNotBlank()) BgDark else TextSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
