package com.agentpeek.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DiscoveredHost(
    val name: String,
    val ip: String,
    val port: Int = 19875,
    val version: String = "1.0.0",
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

enum class ViewCropPreset(
    val label: String,
    val crop: List<Float>?, // [x, y, w, h] normalized 0..1
) {
    RIGHT_AGENT("右栏 Agent", listOf(0.64f, 0.0f, 0.36f, 1.0f)),
    BOTTOM_RIGHT("右下聚焦", listOf(0.52f, 0.35f, 0.48f, 0.65f)),
    RIGHT_HALF("右半屏", listOf(0.50f, 0.0f, 0.50f, 1.0f)),
    LEFT_HALF("左半屏", listOf(0.0f, 0.0f, 0.50f, 1.0f)),
    FULL("全窗口", null),
}

enum class StreamQuality(
    val label: String,
    val jpegQuality: Int,
    val maxWidth: Int,
    val fps: Int,
    val format: String,
) {
    LOSSLESS("原画", 95, 0, 8, "png"),
    HIGH("高清", 92, 1600, 10, "jpeg"),
    BALANCED("流畅", 82, 1080, 12, "jpeg");

    fun next(): StreamQuality = when (this) {
        LOSSLESS -> HIGH
        HIGH -> BALANCED
        BALANCED -> LOSSLESS
    }
}
