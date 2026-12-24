package com.example.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Log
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
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

/**
 * Debug-only [FrameSource] that decodes a local cached image file (copied immediately from
 * the Android Photo Picker URI) and emits it on the same preview surface and
 * [ImageAnalysis.Analyzer] / [androidx.camera.core.ImageProxy] pipeline used by CameraX.
 *
 * Strictly isolated inside `src/debug/` so it is completely excluded from release builds.
 */
class MockImageFrameSource(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val emissionDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val clockNanos: () -> Long = { System.nanoTime() },
    private val imageDecoder: ((Uri) -> Bitmap?)? = null,
    private val fileDecoder: (File) -> Bitmap? = { file ->
        decodeBitmapFromFile(file, MAX_DECODE_DIMENSION)
    },
    initialTargetFps: Int = DEFAULT_TARGET_FPS,
) : FrameSource {

    private val appContext = context.applicationContext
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

    /**
     * Decodes an already-cached local [File] (copied inside the Photo Picker callback on
     * `Dispatchers.IO`) and immediately emits it to the mock preview surface.
     */
    override suspend fun loadImageFile(
        file: File,
        label: String?,
    ): Result<Unit> = runCatching {
        val decoded = withContext(ioDispatcher) {
            if (!file.exists() || file.length() <= 0L) {
                throw IllegalStateException("Cached image file is missing or empty: ${file.name}")
            }
            fileDecoder(file)
                ?: throw IllegalStateException("Decoder returned null for file: ${file.name}")
        }
        val rgbaBytes = withContext(ioDispatcher) {
            extractRgbaBytes(decoded)
        }
        applyDecodedBitmap(
            bitmap = decoded,
            rgbaBytes = rgbaBytes,
            sourceUri = Uri.fromFile(file),
            label = label ?: file.name,
        )
    }.onFailure { throwable ->
        val detail = formatException(throwable)
        Log.e(TAG, "Failed to decode cached image file: $detail", throwable)
        _state.value = FrameSourceState.Error(
            message = "Image decode failed ($detail)",
            cause = throwable,
        )
    }

    /**
     * Copies a `content://` or `android.resource://` [Uri] into `cacheDir/mock_selected_image`
     * in a single `InputStream` read (never using `uri.path` or `takePersistableUriPermission`),
     * then decodes from that local cached file.
     */
    override suspend fun loadImageUri(uri: Uri): Result<Unit> = runCatching {
        val customDecoder = imageDecoder
        if (customDecoder != null) {
            val decoded = withContext(ioDispatcher) {
                customDecoder(uri)
                    ?: throw IllegalStateException("Custom imageDecoder returned null for URI: $uri")
            }
            val rgbaBytes = withContext(ioDispatcher) {
                extractRgbaBytes(decoded)
            }
            applyDecodedBitmap(
                bitmap = decoded,
                rgbaBytes = rgbaBytes,
                sourceUri = uri,
                label = "Selected image",
            )
            return@runCatching
        }

        val cachedFile = withContext(ioDispatcher) {
            copyUriToCacheFile(appContext, uri)
        }
        val decoded = withContext(ioDispatcher) {
            fileDecoder(cachedFile)
                ?: throw IllegalStateException("Decoder returned null for cached URI file: ${cachedFile.name}")
        }
        val rgbaBytes = withContext(ioDispatcher) {
            extractRgbaBytes(decoded)
        }
        applyDecodedBitmap(
            bitmap = decoded,
            rgbaBytes = rgbaBytes,
            sourceUri = Uri.fromFile(cachedFile),
            label = cachedFile.name,
        )
    }.onFailure { throwable ->
        val detail = formatException(throwable)
        Log.e(TAG, "Failed to load image URI: $detail", throwable)
        _state.value = FrameSourceState.Error(
            message = "Unable to load image ($detail)",
            cause = throwable,
        )
    }

    private fun applyDecodedBitmap(
        bitmap: Bitmap,
        rgbaBytes: ByteArray,
        sourceUri: Uri,
        label: String,
    ) {
        val wasRunning = isRunning
        stopEmissionOnly()
        activeBitmap = bitmap
        cachedRgbaBytes = rgbaBytes
        _selectedUri.value = sourceUri
        // Immediately emit to Compose preview surface so the user sees the new image right away.
        _previewBitmap.value = bitmap

        if (wasRunning) {
            isRunning = true
            launchEmitLoop()
        } else {
            _state.value = FrameSourceState.Stopped(
                "Loaded $label (${bitmap.width}×${bitmap.height})",
            )
        }
    }

    override fun clearImage() {
        stop()
        activeBitmap = null
        cachedRgbaBytes = null
        _selectedUri.value = null
        _previewBitmap.value = null
        runCatching {
            val cachedFile = getCacheImageFile(appContext)
            if (cachedFile.exists()) cachedFile.delete()
        }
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
        // Intentionally keep cacheDir/mock_selected_image on disk so it stays preserved.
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
        private const val TAG = "MockImageFrameSource"
        const val SOURCE_TAG = "mock_image"
        const val CACHED_IMAGE_FILENAME = "mock_selected_image"
        const val DEFAULT_TARGET_FPS = 10
        const val MIN_FPS = 1
        const val MAX_FPS = 30
        const val MAX_DECODE_DIMENSION = 1920

        fun getCacheImageFile(context: Context): File =
            File(context.applicationContext.cacheDir, CACHED_IMAGE_FILENAME)

        /**
         * Copies [uri] bytes into `context.cacheDir/mock_selected_image` in a single read pass.
         * Never accesses `uri.path` and never calls `takePersistableUriPermission`.
         */
        fun copyUriToCacheFile(context: Context, uri: Uri): File {
            val appCtx = context.applicationContext
            val targetFile = getCacheImageFile(appCtx)
            val tempFile = File(appCtx.cacheDir, "$CACHED_IMAGE_FILENAME.tmp")
            val inputStream = appCtx.contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("ContentResolver returned null InputStream for selected URI")

            var bytesCopied = 0L
            try {
                inputStream.use { input ->
                    FileOutputStream(tempFile).use { output ->
                        bytesCopied = input.copyTo(output)
                        output.flush()
                    }
                }
                if (bytesCopied <= 0L) {
                    throw IllegalStateException("Selected URI produced 0 bytes")
                }
                if (targetFile.exists()) {
                    targetFile.delete()
                }
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }
                return targetFile
            } catch (e: Throwable) {
                if (tempFile.exists()) tempFile.delete()
                Log.e(TAG, "copyUriToCacheFile failed: ${formatException(e)}", e)
                throw e
            }
        }

        /**
         * Decodes a local image [File]:
         * - API 28+: [ImageDecoder] with software allocator, mutable bitmap, and `setTargetSize` downscaling.
         * - API < 28 or fallback: two-pass [BitmapFactory.decodeFile] with `inSampleSize` downscaling.
         */
        fun decodeBitmapFromFile(
            file: File,
            maxDimension: Int = MAX_DECODE_DIMENSION,
        ): Bitmap? {
            if (!file.exists() || file.length() <= 0L) {
                throw IllegalStateException("Cached file missing or empty: ${file.name}")
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    val source = ImageDecoder.createSource(file)
                    return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        decoder.isMutableRequired = true
                        val srcWidth = info.size.width
                        val srcHeight = info.size.height
                        val largest = max(srcWidth, srcHeight)
                        if (largest > maxDimension && maxDimension > 0) {
                            val scale = maxDimension.toFloat() / largest.toFloat()
                            val targetW = max(1, (srcWidth * scale).toInt())
                            val targetH = max(1, (srcHeight * scale).toInt())
                            decoder.setTargetSize(targetW, targetH)
                        }
                    }
                } catch (e: Throwable) {
                    Log.e(
                        TAG,
                        "ImageDecoder failed, falling back to BitmapFactory: ${formatException(e)}",
                        e,
                    )
                }
            }

            return try {
                decodeFileWithBitmapFactory(file, maxDimension)
            } catch (e: Throwable) {
                Log.e(TAG, "BitmapFactory.decodeFile failed: ${formatException(e)}", e)
                throw e
            }
        }

        private fun decodeFileWithBitmapFactory(file: File, maxDimension: Int): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw IllegalStateException(
                    "Invalid image dimensions (${bounds.outWidth}×${bounds.outHeight}) for ${file.name}",
                )
            }

            val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
            val decodeOptions = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inMutable = true
            }
            return BitmapFactory.decodeFile(file.absolutePath, decodeOptions)
        }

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

        private fun calculateInSampleSize(width: Int, height: Int, maxDimension: Int): Int {
            var sampleSize = 1
            if (width <= 0 || height <= 0 || maxDimension <= 0) return sampleSize
            while (max(width / sampleSize, height / sampleSize) > maxDimension) {
                sampleSize *= 2
            }
            return sampleSize
        }

        fun formatException(e: Throwable): String =
            "${e.javaClass.simpleName}: ${e.message ?: "no details"}"
    }
}
