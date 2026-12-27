package com.agentpeek.app.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.ActivityInfo
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.CropPortrait
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardHide
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agentpeek.app.data.PcMonitor
import com.agentpeek.app.data.PcWindow
import com.agentpeek.app.data.StreamQuality
import com.agentpeek.app.data.StreamTarget
import com.agentpeek.app.data.TouchMode
import com.agentpeek.app.data.ViewCropPreset
import com.agentpeek.app.network.AgentPeekClient
import com.agentpeek.app.network.WindowStreamSession
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

private data class QuickKeyItem(val label: String, val key: String, val accent: Boolean = false)

private val KEYBOARD_ACCESSORY_KEYS = listOf(
    QuickKeyItem("Enter", "enter", accent = true),
    QuickKeyItem("Esc", "escape"),
    QuickKeyItem("Ctrl+C", "ctrl_c"),
    QuickKeyItem("Ctrl+V", "ctrl_v"),
    QuickKeyItem("Tab", "tab"),
    QuickKeyItem("↑", "up"),
    QuickKeyItem("↓", "down"),
    QuickKeyItem("A+", "zoom_in"),
    QuickKeyItem("A-", "zoom_out"),
    QuickKeyItem("退格", "backspace"),
)

private val SYSTEM_SHORTCUTS = listOf(
    QuickKeyItem("Win 菜单", "win"),
    QuickKeyItem("显示桌面", "win_d"),
    QuickKeyItem("切窗口", "alt_tab"),
    QuickKeyItem("资源管理器", "win_e"),
    QuickKeyItem("任务管理器", "ctrl_shift_esc"),
    QuickKeyItem("关闭窗口", "alt_f4"),
)

private const val IME_SENTINEL = " "

@Composable
fun ViewerScreen(
    target: StreamTarget,
    session: WindowStreamSession,
    client: AgentPeekClient,
    host: String,
    port: Int,
    monitors: List<PcMonitor>,
    windows: List<PcWindow>,
    autoSyncClipboard: Boolean,
    onToggleAutoSyncClipboard: (Boolean) -> Unit,
    onRefreshTargets: () -> Unit,
    onSwitchTarget: (StreamTarget) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val haptic = LocalHapticFeedback.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val imeFocusRequester = remember { FocusRequester() }
    val streamState by session.state.collectAsState()

    val defaultPreset = remember(target.targetId) {
        if (target is StreamTarget.Window && target.window.isAgentOrIde && target.width > target.height * 1.2f) {
            ViewCropPreset.RIGHT_AGENT
        } else {
            ViewCropPreset.FULL
        }
    }

    var selectedPreset by remember(target.targetId) { mutableStateOf<ViewCropPreset?>(defaultPreset) }
    var activeCrop by remember(target.targetId) { mutableStateOf<List<Float>?>(defaultPreset.crop) }
    var quality by remember { mutableStateOf(StreamQuality.LOSSLESS) }
    var touchMode by remember { mutableStateOf(TouchMode.TOUCHPAD) }
    var isDragSelecting by remember { mutableStateOf(false) }
    var isLandscape by remember { mutableStateOf(false) }

    // Direct-to-screen keyboard mode (NO visible input box!)
    var directKeyboardOpen by remember { mutableStateOf(false) }
    var imeBuffer by remember {
        mutableStateOf(TextFieldValue(IME_SENTINEL, selection = TextRange(IME_SENTINEL.length)))
    }

    // UU Remote-style Floating Control Panel & Sub-dialogs
    var showControlPanel by remember { mutableStateOf(false) }
    var showAppLauncher by remember { mutableStateOf(false) }
    var showClipboardDialog by remember { mutableStateOf(false) }
    var showTargetSwitcher by remember { mutableStateOf(false) }

    // Viewport zoom/pan state
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    // Thumb-friendly default floating dock offset (relative to BottomEnd!)
    var ballOffsetX by remember { mutableFloatStateOf(-14f) }
    var ballOffsetY by remember { mutableFloatStateOf(-96f) }

    // Toast feedback banner
    var toastMsg by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(toastMsg) {
        if (toastMsg != null) {
            delay(2000)
            toastMsg = null
        }
    }

    LaunchedEffect(directKeyboardOpen) {
        if (directKeyboardOpen) {
            imeBuffer = TextFieldValue(IME_SENTINEL, selection = TextRange(IME_SENTINEL.length))
            delay(60)
            try {
                imeFocusRequester.requestFocus()
                keyboardController?.show()
            } catch (_: Exception) {
            }
        } else {
            keyboardController?.hide()
        }
    }

    // Auto-sync PC clipboard to Android clipboard when enabled
    LaunchedEffect(streamState.pcClipboardVersion) {
        val text = streamState.pcClipboardText
        if (autoSyncClipboard && streamState.pcClipboardVersion > 0 && !text.isNullOrBlank()) {
            try {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("AgentPeek", text))
                toastMsg = "已同步电脑剪切板"
            } catch (_: Exception) {
            }
        }
    }

    var tapIndicator by remember { mutableStateOf<Offset?>(null) }
    LaunchedEffect(tapIndicator) {
        if (tapIndicator != null) {
            delay(220)
            tapIndicator = null
        }
    }

    LaunchedEffect(isLandscape) {
        scale = 1f
        offset = Offset.Zero
    }

    DisposableEffect(target.targetId) {
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        session.connect(activeCrop, quality)
        onDispose {
            if (isDragSelecting) {
                session.sendMouseUp("left")
                isDragSelecting = false
            }
            session.disconnect()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            keyboardController?.hide()
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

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
        toastMsg = "已锁定当前区域（1:1 清晰度）"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        // Hidden 1dp IME bridge: streams Chinese/English/Voice directly to the PC screen with NO visible input box
        BasicTextField(
            value = imeBuffer,
            onValueChange = { newVal ->
                if (newVal.composition != null) {
                    imeBuffer = newVal
                    return@BasicTextField
                }

                val txt = newVal.text
                if (txt.isEmpty()) {
                    session.sendKey("backspace")
                    imeBuffer = TextFieldValue(IME_SENTINEL, selection = TextRange(IME_SENTINEL.length))
                } else if (txt != IME_SENTINEL) {
                    val committed = if (txt.startsWith(IME_SENTINEL)) {
                        txt.removePrefix(IME_SENTINEL)
                    } else {
                        txt
                    }
                    if (committed.isNotEmpty()) {
                        session.sendText(committed, enter = false)
                    }
                    imeBuffer = TextFieldValue(IME_SENTINEL, selection = TextRange(IME_SENTINEL.length))
                } else {
                    imeBuffer = TextFieldValue(IME_SENTINEL, selection = TextRange(IME_SENTINEL.length))
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(
                onSend = { session.sendKey("enter") },
                onDone = { session.sendKey("enter") },
            ),
            modifier = Modifier
                .size(1.dp)
                .alpha(0f)
                .focusRequester(imeFocusRequester),
        )

        // Immersive Full-Bleed Canvas with Unified UU Gesture Engine
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Color.Black)
                .clipToBounds()
                .onSizeChanged { boxSize = it }
                .pointerInput(streamState.frameWidth, streamState.frameHeight, touchMode) {
                    var lastTapTime = 0L
                    var lastTapPos = Offset.Zero

                    awaitEachGesture {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        val downPos = firstDown.position
                        val downTime = System.currentTimeMillis()
                        val isSecondTap = (downTime - lastTapTime) < 300L &&
                            hypot(downPos.x - lastTapPos.x, downPos.y - lastTapPos.y) < 75f

                        var prevPos = downPos
                        var moved = false
                        var multiTouch = false
                        var longPressFired = false
                        var dragSelectStarted = false
                        var scrollAcc = 0f
                        var moveRemainderX = 0f
                        var moveRemainderY = 0f

                        while (true) {
                            val event = awaitPointerEvent()
                            val activeChanges = event.changes.filter { it.pressed }
                            if (activeChanges.isEmpty()) break

                            if (activeChanges.size >= 2) {
                                multiTouch = true
                                val zoomChange = event.calculateZoom()
                                val panChange = event.calculatePan()
                                val centroid = event.calculateCentroid(useCurrent = true)

                                if (abs(zoomChange - 1f) > 0.025f || scale > 1.05f) {
                                    // Pinch-to-zoom / zoomed pan
                                    val newScale = (scale * zoomChange).coerceIn(1f, 5f)
                                    scale = newScale
                                    if (newScale <= 1.02f) {
                                        scale = 1f
                                        offset = Offset.Zero
                                    } else {
                                        val maxX = (boxSize.width * (newScale - 1f)) / 2f
                                        val maxY = (boxSize.height * (newScale - 1f)) / 2f
                                        offset = Offset(
                                            x = (offset.x + panChange.x).coerceIn(-maxX, maxX),
                                            y = (offset.y + panChange.y).coerceIn(-maxY, maxY),
                                        )
                                    }
                                } else {
                                    // Two-finger parallel vertical drag = silky smooth PC scroll wheel!
                                    scrollAcc += panChange.y
                                    val threshold = 26f
                                    if (abs(scrollAcc) >= threshold) {
                                        val steps = (scrollAcc / threshold).toInt()
                                        scrollAcc -= steps * threshold
                                        if (touchMode == TouchMode.TOUCHPAD) {
                                            session.sendScrollHere(steps)
                                        } else {
                                            mapTouchToNormalized(centroid)?.let { (nx, ny) ->
                                                session.sendScroll(nx, ny, steps)
                                            }
                                        }
                                    }
                                }
                                activeChanges.forEach { it.consume() }
                            } else if (!multiTouch) {
                                val change = activeChanges.first()
                                val pos = change.position
                                val delta = pos - prevPos
                                prevPos = pos

                                val totalDist = hypot(pos.x - downPos.x, pos.y - downPos.y)
                                if (!moved && totalDist > 12f) {
                                    moved = true
                                }

                                if (moved) {
                                    change.consume()
                                    if (touchMode == TouchMode.TOUCHPAD) {
                                        // Double-tap-and-hold drag = left-button drag (select text / move window)!
                                        if (isSecondTap && !dragSelectStarted) {
                                            dragSelectStarted = true
                                            isDragSelecting = true
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            session.sendMouseDown("left")
                                        }
                                        // Smooth pointer acceleration curve (precise slow, fast flick across screen)
                                        val speed = hypot(delta.x, delta.y)
                                        val gain = when {
                                            speed < 4f -> 0.85f
                                            speed < 12f -> 1.4f
                                            speed < 28f -> 2.1f
                                            else -> 2.8f
                                        }
                                        moveRemainderX += delta.x * gain
                                        moveRemainderY += delta.y * gain
                                        val sendDx = moveRemainderX.toInt()
                                        val sendDy = moveRemainderY.toInt()
                                        if (sendDx != 0 || sendDy != 0) {
                                            moveRemainderX -= sendDx
                                            moveRemainderY -= sendDy
                                            session.sendMouseMove(sendDx, sendDy)
                                        }
                                    } else {
                                        // Direct touch mode
                                        if (scale > 1.05f) {
                                            val maxX = (boxSize.width * (scale - 1f)) / 2f
                                            val maxY = (boxSize.height * (scale - 1f)) / 2f
                                            offset = Offset(
                                                x = (offset.x + delta.x).coerceIn(-maxX, maxX),
                                                y = (offset.y + delta.y).coerceIn(-maxY, maxY),
                                            )
                                        } else {
                                            scrollAcc += delta.y
                                            val threshold = 34f
                                            if (abs(scrollAcc) >= threshold) {
                                                val steps = (scrollAcc / threshold).toInt()
                                                scrollAcc -= steps * threshold
                                                mapTouchToNormalized(pos)?.let { (nx, ny) ->
                                                    session.sendScroll(nx, ny, steps * 2)
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    // Long-press right-click (460ms stationary hold)
                                    val heldMs = System.currentTimeMillis() - downTime
                                    if (!longPressFired && heldMs >= 460L) {
                                        longPressFired = true
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        tapIndicator = pos
                                        if (touchMode == TouchMode.TOUCHPAD) {
                                            session.sendMouseClickHere("right")
                                        } else {
                                            mapTouchToNormalized(pos)?.let { (nx, ny) ->
                                                session.sendClick(nx, ny, "right")
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Gesture ended (all fingers lifted)
                        if (dragSelectStarted) {
                            session.sendMouseUp("left")
                            isDragSelecting = false
                        } else if (!moved && !multiTouch && !longPressFired) {
                            // Instant left-click with ZERO double-tap wait latency!
                            tapIndicator = downPos
                            if (touchMode == TouchMode.TOUCHPAD) {
                                session.sendMouseClickHere("left")
                            } else {
                                mapTouchToNormalized(downPos)?.let { (nx, ny) ->
                                    session.sendClick(nx, ny, "left")
                                }
                            }
                            lastTapTime = System.currentTimeMillis()
                            lastTapPos = downPos
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val bmp = streamState.frame
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "电脑实时画面",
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

            // Minimal translucent top-left status pill
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = BgDark.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, BorderSubtle.copy(alpha = 0.8f)),
                    modifier = Modifier.clickable {
                        onRefreshTargets()
                        showTargetSwitcher = true
                    },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (streamState.connected) AccentGreen else AccentAmber)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = target.displayTitle,
                            color = TextPrimary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.width(120.dp),
                        )
                    }
                }

                if (isDragSelecting) {
                    Surface(
                        color = AccentGreen.copy(alpha = 0.9f),
                        shape = RoundedCornerShape(20.dp),
                    ) {
                        Text(
                            text = "划选/拖拽中",
                            color = BgDark,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                    }
                }

                if (scale > 1.15f) {
                    Surface(
                        color = AccentGreen.copy(alpha = 0.88f),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.clickable { lockCurrentZoomAsCrop() },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.CropFree, contentDescription = null, tint = BgDark, modifier = Modifier.size(13.dp))
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("锁定此区域", color = BgDark, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Surface(
                        color = BgDark.copy(alpha = 0.8f),
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, AccentAmber),
                        modifier = Modifier.clickable {
                            scale = 1f
                            offset = Offset.Zero
                        },
                    ) {
                        Text(
                            text = "重置",
                            color = AccentAmber,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }

                if (!streamState.connected) {
                    Surface(
                        color = AccentAmber.copy(alpha = 0.9f),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.clickable { session.connect(activeCrop, quality) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, tint = BgDark, modifier = Modifier.size(13.dp))
                            Spacer(modifier = Modifier.width(3.dp))
                            Text("重连", color = BgDark, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // One-Handed Edge Virtual Scroll Wheel Strip (left-lower edge, thumb-friendly in bed!)
            if (touchMode == TouchMode.TOUCHPAD && !directKeyboardOpen) {
                var wheelAcc by remember { mutableFloatStateOf(0f) }
                Surface(
                    color = SurfaceDark.copy(alpha = 0.62f),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, BorderSubtle.copy(alpha = 0.75f)),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 10.dp, bottom = 96.dp)
                        .width(34.dp)
                        .height(132.dp)
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragEnd = { wheelAcc = 0f },
                                onVerticalDrag = { change, dragAmount ->
                                    change.consume()
                                    wheelAcc += dragAmount
                                    val stepPx = 22f
                                    if (abs(wheelAcc) >= stepPx) {
                                        val steps = (wheelAcc / stepPx).toInt()
                                        wheelAcc -= steps * stepPx
                                        // Drag down -> scroll down (-), drag up -> scroll up (+)
                                        session.sendScrollHere(-steps * 2)
                                    }
                                },
                            )
                        },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.SwapVert,
                            contentDescription = "单手滚轮条",
                            tint = AccentCyan.copy(alpha = 0.85f),
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            // Toast notification pill
            val activeToast = toastMsg ?: streamState.errorMessage
            if (activeToast != null && bmp != null) {
                Surface(
                    color = BgDark.copy(alpha = 0.88f),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 16.dp),
                ) {
                    Text(
                        text = activeToast,
                        color = TextPrimary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
            }

            // Tap ripple feedback
            tapIndicator?.let { pt ->
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(
                        color = AccentCyan.copy(alpha = 0.75f),
                        radius = 20f,
                        center = pt,
                        style = Stroke(width = 3.5f),
                    )
                }
            }

            // Thumb-Friendly Draggable Floating Dock (defaults to lower-right!)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset { IntOffset(ballOffsetX.roundToInt(), ballOffsetY.roundToInt()) }
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val minX = -(boxSize.width - 140f).coerceAtLeast(100f)
                            val minY = -(boxSize.height - 220f).coerceAtLeast(160f)
                            ballOffsetX = (ballOffsetX + dragAmount.x).coerceIn(minX, 0f)
                            ballOffsetY = (ballOffsetY + dragAmount.y).coerceIn(minY, -16f)
                        }
                    },
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Main UU Control Ball
                Surface(
                    color = SurfaceDark.copy(alpha = 0.86f),
                    shape = CircleShape,
                    border = BorderStroke(1.5.dp, AccentCyan.copy(alpha = 0.85f)),
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .size(44.dp)
                        .clickable { showControlPanel = true },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "控制面板",
                            tint = AccentCyan,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                }

                // Direct-to-Screen Keyboard Toggle
                Surface(
                    color = if (directKeyboardOpen) AccentCyan.copy(alpha = 0.9f) else SurfaceDark.copy(alpha = 0.84f),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, if (directKeyboardOpen) AccentCyan else BorderSubtle),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .size(40.dp)
                        .clickable { directKeyboardOpen = !directKeyboardOpen },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (directKeyboardOpen) Icons.Rounded.KeyboardHide else Icons.Rounded.Keyboard,
                            contentDescription = "直接输入键盘",
                            tint = if (directKeyboardOpen) BgDark else TextPrimary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }

                // Mouse Touchpad / Direct Touch Toggle
                Surface(
                    color = if (touchMode == TouchMode.TOUCHPAD) AccentGreen.copy(alpha = 0.9f) else SurfaceDark.copy(alpha = 0.84f),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, if (touchMode == TouchMode.TOUCHPAD) AccentGreen else BorderSubtle),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .size(40.dp)
                        .clickable {
                            touchMode = if (touchMode == TouchMode.DIRECT) TouchMode.TOUCHPAD else TouchMode.DIRECT
                            toastMsg = if (touchMode == TouchMode.TOUCHPAD) {
                                "触控板：滑动移光标 · 双指滚轮 · 双击按住划选"
                            } else {
                                "触屏直点：点哪按哪 · 上下滑滚动"
                            }
                        },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (touchMode == TouchMode.TOUCHPAD) Icons.Rounded.Mouse else Icons.Rounded.TouchApp,
                            contentDescription = "切换鼠标/触屏模式",
                            tint = if (touchMode == TouchMode.TOUCHPAD) BgDark else TextPrimary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }
        }

        // Slim Keyboard Accessory Bar (ONLY visible while direct system keyboard is open)
        if (directKeyboardOpen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceDark)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = SurfaceVariantDark,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, AccentAmber.copy(alpha = 0.6f)),
                    modifier = Modifier.clickable { directKeyboardOpen = false },
                ) {
                    Text(
                        text = "收起",
                        color = AccentAmber,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                    )
                }
                KEYBOARD_ACCESSORY_KEYS.forEach { item ->
                    Surface(
                        color = if (item.accent) AccentCyan.copy(alpha = 0.2f) else SurfaceVariantDark,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, if (item.accent) AccentCyan else BorderSubtle),
                        modifier = Modifier.clickable { session.sendKey(item.key) },
                    ) {
                        Text(
                            text = item.label,
                            color = if (item.accent) AccentCyan else TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = if (item.accent) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }
    }

    // UU Remote-Style Bottom Control Panel Overlay
    if (showControlPanel) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable { showControlPanel = false },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Surface(
                color = SurfaceDark.copy(alpha = 0.97f),
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                border = BorderStroke(1.dp, BorderSubtle),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .clickable(enabled = false) {},
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            IconButton(
                                onClick = {
                                    showControlPanel = false
                                    onBack()
                                },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回首页", tint = TextPrimary)
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            Column {
                                Text(
                                    text = target.displayTitle,
                                    color = TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${streamState.frameWidth}×${streamState.frameHeight} · ${quality.label} · ${touchMode.label}",
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                        IconButton(onClick = { showControlPanel = false }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "关闭面板", tint = TextSecondary)
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ControlPanelTile(
                            icon = Icons.Rounded.DesktopWindows,
                            label = "切换桌面/窗口",
                            active = target.isFullDesktop,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                showControlPanel = false
                                onRefreshTargets()
                                showTargetSwitcher = true
                            },
                        )
                        ControlPanelTile(
                            icon = Icons.Rounded.Apps,
                            label = "打开电脑软件",
                            active = false,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                showControlPanel = false
                                showAppLauncher = true
                            },
                        )
                        ControlPanelTile(
                            icon = Icons.Rounded.ContentCopy,
                            label = "共享剪切板",
                            active = autoSyncClipboard,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                showControlPanel = false
                                showClipboardDialog = true
                            },
                        )
                        ControlPanelTile(
                            icon = Icons.Rounded.ScreenRotation,
                            label = if (isLandscape) "切回竖屏" else "横屏模式",
                            active = isLandscape,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                isLandscape = !isLandscape
                                activity?.requestedOrientation = if (isLandscape) {
                                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                } else {
                                    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                }
                                showControlPanel = false
                            },
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ControlPanelTile(
                            icon = if (touchMode == TouchMode.TOUCHPAD) Icons.Rounded.Mouse else Icons.Rounded.TouchApp,
                            label = touchMode.label,
                            active = touchMode == TouchMode.TOUCHPAD,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                touchMode = if (touchMode == TouchMode.DIRECT) TouchMode.TOUCHPAD else TouchMode.DIRECT
                                showControlPanel = false
                                toastMsg = if (touchMode == TouchMode.TOUCHPAD) {
                                    "触控板：滑动移光标 · 双指滚轮 · 双击按住划选"
                                } else {
                                    "触屏直点：点哪按哪 · 上下滑滚动"
                                }
                            },
                        )
                        ControlPanelTile(
                            icon = Icons.Rounded.Keyboard,
                            label = if (directKeyboardOpen) "关闭键盘" else "呼出键盘",
                            active = directKeyboardOpen,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                showControlPanel = false
                                directKeyboardOpen = !directKeyboardOpen
                            },
                        )
                        ControlPanelTile(
                            icon = Icons.Rounded.HighQuality,
                            label = "画质:${quality.label}",
                            active = quality == StreamQuality.LOSSLESS,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                quality = quality.next()
                                session.sendConfig(activeCrop, quality)
                            },
                        )
                        ControlPanelTile(
                            icon = Icons.Rounded.CropPortrait,
                            label = if (streamState.isPortraitAdapted) "复原窗口" else "竖屏重排",
                            active = streamState.isPortraitAdapted,
                            enabled = !target.isFullDesktop,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val nextEnable = !streamState.isPortraitAdapted
                                val aspect = if (boxSize.width > 0 && boxSize.height > 0 && !isLandscape) {
                                    (boxSize.width.toFloat() / boxSize.height.toFloat()).coerceIn(0.45f, 0.72f)
                                } else {
                                    0.54f
                                }
                                if (nextEnable) {
                                    selectedPreset = ViewCropPreset.FULL
                                    activeCrop = null
                                    scale = 1f
                                    offset = Offset.Zero
                                    session.sendConfig(null, quality)
                                }
                                session.setPortraitMode(nextEnable, aspect)
                                showControlPanel = false
                            },
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text("区域聚焦裁切", color = TextSecondary, fontSize = 11.sp)
                    Spacer(modifier = Modifier.height(5.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ViewCropPreset.entries.forEach { preset ->
                            val selected = selectedPreset == preset
                            Surface(
                                color = if (selected) AccentCyan.copy(alpha = 0.22f) else BgDark,
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, if (selected) AccentCyan else BorderSubtle),
                                modifier = Modifier.clickable {
                                    selectedPreset = preset
                                    activeCrop = preset.crop
                                    scale = 1f
                                    offset = Offset.Zero
                                    session.sendConfig(preset.crop, quality)
                                    showControlPanel = false
                                },
                            ) {
                                Text(
                                    text = preset.label,
                                    color = if (selected) AccentCyan else TextPrimary,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Text("系统快捷操作", color = TextSecondary, fontSize = 11.sp)
                    Spacer(modifier = Modifier.height(5.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SYSTEM_SHORTCUTS.forEach { item ->
                            Surface(
                                color = BgDark,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, BorderSubtle),
                                modifier = Modifier.clickable {
                                    session.sendKey(item.key)
                                    showControlPanel = false
                                },
                            ) {
                                Text(
                                    text = item.label,
                                    color = TextPrimary,
                                    fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAppLauncher) {
        AppLauncherDialog(
            client = client,
            host = host,
            port = port,
            onDismiss = { showAppLauncher = false },
            onLaunched = { msg ->
                toastMsg = msg
                onRefreshTargets()
            },
        )
    }

    if (showClipboardDialog) {
        ClipboardSyncDialog(
            client = client,
            host = host,
            port = port,
            autoSyncEnabled = autoSyncClipboard,
            onToggleAutoSync = onToggleAutoSyncClipboard,
            onDismiss = { showClipboardDialog = false },
            onStatus = { msg -> toastMsg = msg },
        )
    }

    if (showTargetSwitcher) {
        TargetSwitcherDialog(
            monitors = monitors,
            windows = windows,
            currentTargetId = target.targetId,
            onRefresh = onRefreshTargets,
            onSelectTarget = onSwitchTarget,
            onDismiss = { showTargetSwitcher = false },
        )
    }
}

@Composable
private fun ControlPanelTile(
    icon: ImageVector,
    label: String,
    active: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        color = when {
            !enabled -> BgDark.copy(alpha = 0.5f)
            active -> AccentCyan.copy(alpha = 0.2f)
            else -> SurfaceVariantDark
        },
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            1.dp,
            if (active && enabled) AccentCyan else BorderSubtle,
        ),
        modifier = modifier.clickable(enabled = enabled, onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = when {
                    !enabled -> TextSecondary.copy(alpha = 0.4f)
                    active -> AccentCyan
                    else -> TextPrimary
                },
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = label,
                color = when {
                    !enabled -> TextSecondary.copy(alpha = 0.4f)
                    active -> AccentCyan
                    else -> TextPrimary
                },
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
