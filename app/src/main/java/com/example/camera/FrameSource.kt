package com.example.camera

import android.graphics.Bitmap
import android.net.Uri
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.flow.StateFlow

/**
 * Defines which frame producer is currently driving the preview surface and [ImageAnalysis.Analyzer].
 */
enum class FrameSourceMode {
    LIVE_CAMERA,
    MOCK_IMAGE,
}

/**
 * Lifecycle state exposed by any [FrameSource] implementation.
 */
sealed interface FrameSourceState {
    data object Idle : FrameSourceState
    data object Starting : FrameSourceState
    data class Streaming(val sourceLabel: String) : FrameSourceState
    data class Stopped(val reason: String? = null) : FrameSourceState
    data class Error(val message: String, val cause: Throwable? = null) : FrameSourceState
}

/**
 * Telemetry snapshot emitted by [FrameAnalyzerPipeline] after processing real [androidx.camera.core.ImageProxy] frames.
 */
data class FrameMetrics(
    val width: Int = 0,
    val height: Int = 0,
    val formatLabel: String = "—",
    val rotationDegrees: Int = 0,
    val framesProcessed: Long = 0L,
    val measuredFps: Float = 0f,
    val meanLuminance: Float = 0f,
    val lastTimestampNanos: Long = 0L,
    val lastSourceTag: String = "none",
    val lumaHistogram: List<Float> = List(12) { 0f },
)

/**
 * Clean abstraction allowing production CameraX feeds and debug-only mock image streams
 * to drive the exact same downstream [ImageAnalysis.Analyzer] pipeline.
 *
 * Production builds only compile [CameraXFrameSource] from `src/main/`.
 * Debug builds can additionally supply `MockImageFrameSource` from `src/debug/`.
 */
interface FrameSource {
    val mode: FrameSourceMode
    val displayName: String
    val state: StateFlow<FrameSourceState>

    /**
     * Non-null only for non-CameraX sources (such as the debug mock image producer)
     * so the Compose preview container can render the emitted bitmap frame without
     * coupling UI code to `src/debug/` classes.
     */
    val previewBitmap: StateFlow<Bitmap?>

    /**
     * Optional currently loaded image URI (used by mock image sources for UI display).
     */
    val selectedUri: StateFlow<Uri?>

    /**
     * Attaches this source to the host [LifecycleOwner] and routes frames to the
     * optional CameraX [surfaceProvider] and downstream [analyzer].
     */
    fun bind(
        lifecycleOwner: LifecycleOwner,
        surfaceProvider: Preview.SurfaceProvider?,
        analyzer: ImageAnalysis.Analyzer,
    )

    /** Starts or resumes frame emission. */
    fun start()

    /** Pauses or stops frame emission without destroying configuration. */
    fun stop()

    /** Releases underlying executors, bitmaps, or CameraX bindings. */
    fun release()

    /** Optional hook to load a user-selected local image URI (no-op for live camera). */
    suspend fun loadImageUri(uri: Uri): Result<Unit> = Result.failure(
        UnsupportedOperationException("Loading static image URIs is not supported by $displayName"),
    )

    /** Optional hook to load an already-cached local image file (no-op for live camera). */
    suspend fun loadImageFile(
        file: java.io.File,
        label: String? = null,
    ): Result<Unit> = Result.failure(
        UnsupportedOperationException("Loading local image files is not supported by $displayName"),
    )

    /** Optional hook to clear any loaded mock image (no-op for live camera). */
    fun clearImage() {}

    /** Optional hook to adjust mock frame emission FPS (no-op for live camera). */
    fun setTargetFps(fps: Int) {}
}
