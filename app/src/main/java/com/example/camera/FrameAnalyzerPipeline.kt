package com.example.camera

import android.graphics.ImageFormat
import android.graphics.PixelFormat
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max
import kotlin.math.min

/**
 * Shared downstream [ImageAnalysis.Analyzer] used identically by both [CameraXFrameSource]
 * and debug-only `MockImageFrameSource`.
 *
 * Reads the real [ImageProxy] plane buffer to compute resolution, format label, rolling FPS,
 * average perceptual luminance (0..255), and a 12-bin luminance histogram, then closes the proxy.
 */
class FrameAnalyzerPipeline(
    private val clockNanos: () -> Long = { System.nanoTime() },
) : ImageAnalysis.Analyzer {

    private val _metrics = MutableStateFlow(FrameMetrics())
    val metrics: StateFlow<FrameMetrics> = _metrics.asStateFlow()

    private val lock = Any()
    private var frameCount = 0L
    private var fpsWindowStartNanos = 0L
    private var fpsWindowFrames = 0
    private var currentFps = 0f

    /** Optional listener invoked for each analyzed snapshot (useful for unit tests and assertions). */
    @Volatile
    var onFrameAnalyzed: ((FrameMetrics) -> Unit)? = null

    override fun analyze(image: ImageProxy) {
        try {
            val width = image.width
            val height = image.height
            val format = image.format
            val rotation = image.imageInfo.rotationDegrees
            val timestamp = image.imageInfo.timestamp
            val sourceTag = image.imageInfo.tagBundle.getTag(TAG_SOURCE)?.toString() ?: "cameraX"

            val stats = computeLuminanceStats(image)
            val nowNanos = clockNanos()

            val updated = synchronized(lock) {
                frameCount += 1
                if (fpsWindowStartNanos == 0L) {
                    fpsWindowStartNanos = nowNanos
                }
                fpsWindowFrames += 1
                val elapsedNanos = nowNanos - fpsWindowStartNanos
                if (elapsedNanos >= 500_000_000L) {
                    currentFps = (fpsWindowFrames * 1_000_000_000f) / elapsedNanos.toFloat()
                    fpsWindowStartNanos = nowNanos
                    fpsWindowFrames = 0
                } else if (frameCount == 1L && currentFps == 0f) {
                    currentFps = 0f
                }

                FrameMetrics(
                    width = width,
                    height = height,
                    formatLabel = formatToLabel(format),
                    rotationDegrees = rotation,
                    framesProcessed = frameCount,
                    measuredFps = currentFps,
                    meanLuminance = stats.meanLuminance,
                    lastTimestampNanos = timestamp,
                    lastSourceTag = sourceTag,
                    lumaHistogram = stats.histogram,
                )
            }

            _metrics.value = updated
            onFrameAnalyzed?.invoke(updated)
        } finally {
            image.close()
        }
    }

    fun reset() {
        synchronized(lock) {
            frameCount = 0L
            fpsWindowStartNanos = 0L
            fpsWindowFrames = 0
            currentFps = 0f
        }
        _metrics.value = FrameMetrics()
    }

    private data class LuminanceStats(
        val meanLuminance: Float,
        val histogram: List<Float>,
    )

    private fun computeLuminanceStats(image: ImageProxy): LuminanceStats {
        val planes = image.planes
        if (planes.isEmpty() || image.width <= 0 || image.height <= 0) {
            return LuminanceStats(0f, List(HISTOGRAM_BINS) { 0f })
        }

        val bins = IntArray(HISTOGRAM_BINS)
        var sum = 0.0
        var samples = 0

        val plane = planes[0]
        val buffer = plane.buffer.duplicate()
        buffer.rewind()
        val capacity = buffer.remaining()
        val rowStride = plane.rowStride
        val pixelStride = max(1, plane.pixelStride)

        // Subsample across the frame so analysis stays fast at high resolutions.
        val stepY = max(1, image.height / 48)
        val stepX = max(1, image.width / 48)

        val isRgba = image.format == PixelFormat.RGBA_8888

        var y = 0
        while (y < image.height) {
            val rowOffset = y * rowStride
            var x = 0
            while (x < image.width) {
                val index = rowOffset + x * pixelStride
                val luma: Int = if (isRgba && index + 2 < capacity) {
                    val r = buffer.get(index).toInt() and 0xFF
                    val g = buffer.get(index + 1).toInt() and 0xFF
                    val b = buffer.get(index + 2).toInt() and 0xFF
                    ((0.299f * r) + (0.587f * g) + (0.114f * b)).toInt().coerceIn(0, 255)
                } else if (index < capacity) {
                    buffer.get(index).toInt() and 0xFF
                } else {
                    break
                }

                sum += luma
                samples += 1
                val bin = min(HISTOGRAM_BINS - 1, (luma * HISTOGRAM_BINS) / 256)
                bins[bin] += 1
                x += stepX
            }
            y += stepY
        }

        if (samples == 0) {
            return LuminanceStats(0f, List(HISTOGRAM_BINS) { 0f })
        }

        val maxBin = bins.maxOrNull()?.coerceAtLeast(1) ?: 1
        return LuminanceStats(
            meanLuminance = (sum / samples).toFloat(),
            histogram = bins.map { it.toFloat() / maxBin.toFloat() },
        )
    }

    private fun formatToLabel(format: Int): String = when (format) {
        PixelFormat.RGBA_8888 -> "RGBA_8888"
        ImageFormat.YUV_420_888 -> "YUV_420_888"
        ImageFormat.JPEG -> "JPEG"
        else -> "FMT_$format"
    }

    companion object {
        const val TAG_SOURCE = "frame_source_id"
        private const val HISTOGRAM_BINS = 12
    }
}
