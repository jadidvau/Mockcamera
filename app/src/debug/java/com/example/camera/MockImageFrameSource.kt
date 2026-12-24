package com.example.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import kotlin.math.max

/**
 * Debug-only [FrameSource] that decodes a local image [Uri] (picked via Android Photo Picker
 * or a bundled test-chart resource URI) and repeatedly emits it on the same preview surface
 * and [ImageAnalysis.Analyzer] / [androidx.camera.core.ImageProxy] pipeline used by CameraX.
 *
 * Strictly isolated inside `src/debug/` so it is completely excluded from release builds.
 */
class MockImageFrameSource(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val emissionDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val clockNanos: () -> Long = { System.nanoTime() },
    private val imageDecoder: (Uri) -> Bitmap? = { uri ->
        decodeScaledBitmap(context.applicationContext, uri, MAX_ANALYSIS_DIMENSION)
    },
    initialTargetFps: Int = DEFAULT_TARGET_FPS,
) : FrameSource {

    private val scope = CoroutineScope(SupervisorJob() + emissionDispatcher)
    private var emitJob: Job? = null
    private var analyzer: ImageAnalysis.Analyzer? = null
    private var activeBitmap: Bitmap? = null
    private var cachedRgbaBytes: ByteArray? = null
    private var targetFps: Int = initialTargetFps.coerceIn(MIN_FPS, MAX_FPS)
    private var isRunning: Boolean = false

    override val mode: FrameSourceMode = FrameSourceMode.MOCK_IMAGE
    override val displayName: String = "Mock Test Image"

    private val _state = MutableStateFlow<FrameSourceState>(FrameSourceState.Idle)
    override val state: StateFlow<FrameSourceState> = _state.asStateFlow()

    private val _previewBitmap = MutableStateFlow<Bitmap?>(null)
    override val previewBitmap: StateFlow<Bitmap?> = _previewBitmap.asStateFlow()

    private val _selectedUri = MutableStateFlow<Uri?>(null)
    override val selectedUri: StateFlow<Uri?> = _selectedUri.asStateFlow()

    override fun bind(
        lifecycleOwner: LifecycleOwner,
        surfaceProvider: Preview.SurfaceProvider?,
        analyzer: ImageAnalysis.Analyzer,
    ) {
        this.analyzer = analyzer
        if (activeBitmap != null && isRunning) {
            launchEmitLoop()
        } else if (activeBitmap == null) {
            _state.value = FrameSourceState.Idle
        }
    }

    /**
     * Allows unit tests to attach an [ImageAnalysis.Analyzer] directly without mocking a
     * full Android [LifecycleOwner].
     */
    fun attachAnalyzer(analyzer: ImageAnalysis.Analyzer) {
        this.analyzer = analyzer
    }

    /**
     * Directly loads an in-memory [Bitmap] (convenient for deterministic JVM/Robolectric tests).
     */
    fun setBitmap(bitmap: Bitmap, label: String = "in_memory_chart") {
        stop()
        activeBitmap = bitmap
        cachedRgbaBytes = extractRgbaBytes(bitmap)
        _previewBitmap.value = bitmap
        _state.value = FrameSourceState.Stopped("Ready: $label (${bitmap.width}×${bitmap.height})")
    }

    override suspend fun loadImageUri(uri: Uri): Result<Unit> = runCatching {
        val decoded = withContext(ioDispatcher) {
            imageDecoder(uri)
                ?: error("Unable to decode image from URI: $uri")
        }
        val rgbaBytes = withContext(ioDispatcher) {
            extractRgbaBytes(decoded)
        }
        val wasRunning = isRunning
        stopEmissionOnly()
        activeBitmap = decoded
        cachedRgbaBytes = rgbaBytes
        _selectedUri.value = uri
        _previewBitmap.value = decoded

        if (wasRunning) {
            isRunning = true
            launchEmitLoop()
        } else {
            _state.value = FrameSourceState.Stopped(
                "Loaded ${decoded.width}×${decoded.height}",
            )
        }
    }.onFailure { throwable ->
        _state.value = FrameSourceState.Error(
            message = throwable.localizedMessage ?: "Failed to load selected image",
            cause = throwable,
        )
    }

    override fun clearImage() {
        stop()
        activeBitmap = null
        cachedRgbaBytes = null
        _selectedUri.value = null
        _previewBitmap.value = null
        _state.value = FrameSourceState.Idle
    }

    override fun setTargetFps(fps: Int) {
        targetFps = fps.coerceIn(MIN_FPS, MAX_FPS)
        if (isRunning) {
            stopEmissionOnly()
            launchEmitLoop()
        }
    }

    override fun start() {
        if (activeBitmap == null) {
            _state.value = FrameSourceState.Error("Select a test image before starting the mock source.")
            return
        }
        isRunning = true
        launchEmitLoop()
    }

    override fun stop() {
        isRunning = false
        stopEmissionOnly()
        _state.value = if (activeBitmap != null) {
            FrameSourceState.Stopped("Mock source paused")
        } else {
            FrameSourceState.Idle
        }
    }

    override fun release() {
        isRunning = false
        stopEmissionOnly()
        analyzer = null
        activeBitmap = null
        cachedRgbaBytes = null
        _previewBitmap.value = null
        scope.cancel()
    }

    /**
     * Emits exactly one [StaticBitmapImageProxy] frame synchronously into the attached analyzer.
     * Returns `true` if a frame was emitted, `false` if no bitmap or analyzer is attached.
     */
    fun emitSingleFrame(sourceTag: String = SOURCE_TAG): Boolean {
        val bitmap = activeBitmap ?: return false
        val bytes = cachedRgbaBytes ?: return false
        val targetAnalyzer = analyzer ?: return false

        val proxy = StaticBitmapImageProxy(
            widthPx = bitmap.width,
            heightPx = bitmap.height,
            rgbaBytes = bytes,
            timestampNanos = clockNanos(),
            rotationDegrees = 0,
            sourceTag = sourceTag,
        )
        targetAnalyzer.analyze(proxy)
        return true
    }

    private fun launchEmitLoop() {
        emitJob?.cancel()
        val bitmap = activeBitmap ?: return
        val intervalMs = max(1L, 1_000L / targetFps)
        _state.value = FrameSourceState.Streaming(
            sourceLabel = "Mock ${bitmap.width}×${bitmap.height} @ ${targetFps}fps",
        )
        emitJob = scope.launch {
            while (isActive && isRunning) {
                emitSingleFrame()
                delay(intervalMs)
            }
        }
    }

    private fun stopEmissionOnly() {
        emitJob?.cancel()
        emitJob = null
    }

    companion object {
        const val SOURCE_TAG = "mock_image"
        const val DEFAULT_TARGET_FPS = 10
        const val MIN_FPS = 1
        const val MAX_FPS = 30
        const val MAX_ANALYSIS_DIMENSION = 960

        private fun extractRgbaBytes(bitmap: Bitmap): ByteArray {
            val width = bitmap.width
            val height = bitmap.height
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            val rgba = ByteArray(pixels.size * StaticBitmapImageProxy.BYTES_PER_PIXEL)
            var out = 0
            for (color in pixels) {
                rgba[out++] = ((color ushr 16) and 0xFF).toByte() // R
                rgba[out++] = ((color ushr 8) and 0xFF).toByte()  // G
                rgba[out++] = (color and 0xFF).toByte()           // B
                rgba[out++] = ((color ushr 24) and 0xFF).toByte() // A
            }
            return rgba
        }

        private fun decodeScaledBitmap(
            context: Context,
            uri: Uri,
            maxDimension: Int,
        ): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openStream(context, uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            } ?: return null

            val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            return openStream(context, uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            }
        }

        private fun openStream(context: Context, uri: Uri): InputStream? =
            context.contentResolver.openInputStream(uri)

        private fun calculateInSampleSize(width: Int, height: Int, maxDimension: Int): Int {
            var sampleSize = 1
            if (width <= 0 || height <= 0) return sampleSize
            while (max(width / sampleSize, height / sampleSize) > maxDimension) {
                sampleSize *= 2
            }
            return sampleSize
        }
    }
}
