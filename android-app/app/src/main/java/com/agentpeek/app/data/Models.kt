package com.agentpeek.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DiscoveredHost(
    val name: String,
    val ip: String,
    val port: Int = 19875,
    val version: String = "1.2.0",
)

@Serializable
data class HealthResponse(
    val ok: Boolean = false,
    val hostname: String = "",
    val ips: List<String> = emptyList(),
    val port: Int = 19875,
    val version: String = "",
)

@Serializable
data class MonitorsResponse(
    val monitors: List<PcMonitor> = emptyList(),
)

@Serializable
data class PcMonitor(
    val id: Int,
    val name: String,
    val left: Int = 0,
    val top: Int = 0,
    val width: Int = 1920,
    val height: Int = 1080,
)

@Serializable
data class WindowsResponse(
    val windows: List<PcWindow> = emptyList(),
)

@Serializable
data class PcWindow(
    val hwnd: Long,
    val title: String,
    @SerialName("process_name") val processName: String,
    val pid: Int = 0,
    val x: Int = 0,
    val y: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
    val minimized: Boolean = false,
    val priority: Int = 0,
    @SerialName("is_portrait_adapted") val isPortraitAdapted: Boolean = false,
) {
    val isAgentOrIde: Boolean
        get() = priority >= 70
}

@Serializable
data class AppsResponse(
    val apps: List<PcApp> = emptyList(),
)

@Serializable
data class PcApp(
    val name: String,
    val path: String,
    val category: String = "",
    val priority: Int = 0,
)

@Serializable
data class LaunchAppResponse(
    val ok: Boolean = false,
    val message: String = "",
)

@Serializable
data class ClipboardResponse(
    val ok: Boolean = false,
    val text: String = "",
)

sealed interface StreamTarget {
    val targetId: String
    val displayTitle: String
    val width: Int
    val height: Int
    val isFullDesktop: Boolean

    data class Window(val window: PcWindow) : StreamTarget {
        override val targetId: String get() = window.hwnd.toString()
        override val displayTitle: String get() = window.title
        override val width: Int get() = window.width
        override val height: Int get() = window.height
        override val isFullDesktop: Boolean get() = false
    }

    data class Monitor(val monitor: PcMonitor) : StreamTarget {
        override val targetId: String get() = "monitor:${monitor.id}"
        override val displayTitle: String get() = monitor.name
        override val width: Int get() = monitor.width
        override val height: Int get() = monitor.height
        override val isFullDesktop: Boolean get() = true
    }
}

enum class TouchMode(val label: String) {
    DIRECT("触屏直点"),
    TOUCHPAD("触控板"),
}

enum class ViewCropPreset(
    val label: String,
    val crop: List<Float>?, // [x, y, w, h] normalized 0..1
) {
    FULL("全画面", null),
    RIGHT_AGENT("右栏 Agent", listOf(0.64f, 0.0f, 0.36f, 1.0f)),
    BOTTOM_RIGHT("右下聚焦", listOf(0.52f, 0.35f, 0.48f, 0.65f)),
    RIGHT_HALF("右半屏", listOf(0.50f, 0.0f, 0.50f, 1.0f)),
    LEFT_HALF("左半屏", listOf(0.0f, 0.0f, 0.50f, 1.0f)),
}

enum class StreamQuality(
    val label: String,
    val jpegQuality: Int,
    val maxWidth: Int,
    val fps: Int,
    val format: String,
) {
    LOSSLESS("原画", 95, 0, 8, "png"),
    HIGH("高清", 92, 1600, 12, "jpeg"),
    BALANCED("流畅", 82, 1080, 15, "jpeg");

    fun next(): StreamQuality = when (this) {
        LOSSLESS -> HIGH
        HIGH -> BALANCED
        BALANCED -> LOSSLESS
    }
}
