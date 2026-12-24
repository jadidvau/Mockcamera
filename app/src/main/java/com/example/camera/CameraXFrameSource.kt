package com.example.camera

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Production [FrameSource] backed by real CameraX [Preview] and [ImageAnalysis] use cases.
 *
 * Lives in `src/main/` so it is always available in both debug and release builds.
 */
class CameraXFrameSource(
    context: Context,
    private val cameraSelector: CameraSelector = CameraSelector.DEFAULT_BACK_CAMERA,
) : FrameSource {

    private val appContext = context.applicationContext
    private val analysisExecutor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "camerax-analysis").apply { isDaemon = true }
    }

    private var cameraProvider: ProcessCameraProvider? = null
    private var lastLifecycleOwner: LifecycleOwner? = null
    private var lastSurfaceProvider: Preview.SurfaceProvider? = null
    private var lastAnalyzer: ImageAnalysis.Analyzer? = null
    private var isBound = false

    override val mode: FrameSourceMode = FrameSourceMode.LIVE_CAMERA
    override val displayName: String = "CameraX Live"

    private val _state = MutableStateFlow<FrameSourceState>(FrameSourceState.Idle)
    override val state: StateFlow<FrameSourceState> = _state.asStateFlow()

    // Live camera renders directly into CameraX PreviewView via SurfaceProvider.
    private val _previewBitmap = MutableStateFlow<Bitmap?>(null)
    override val previewBitmap: StateFlow<Bitmap?> = _previewBitmap.asStateFlow()

    private val _selectedUri = MutableStateFlow<Uri?>(null)
    override val selectedUri: StateFlow<Uri?> = _selectedUri.asStateFlow()

    override fun bind(
        lifecycleOwner: LifecycleOwner,
        surfaceProvider: Preview.SurfaceProvider?,
        analyzer: ImageAnalysis.Analyzer,
    ) {
        lastLifecycleOwner = lifecycleOwner
        lastSurfaceProvider = surfaceProvider
        lastAnalyzer = analyzer
        start()
    }

    override fun start() {
        val lifecycleOwner = lastLifecycleOwner ?: return
        val analyzer = lastAnalyzer ?: return
        val surfaceProvider = lastSurfaceProvider

        _state.value = FrameSourceState.Starting
        val future = ProcessCameraProvider.getInstance(appContext)
        future.addListener(
            {
                try {
                    val provider = future.get()
                    cameraProvider = provider
                    provider.unbindAll()

                    val preview = Preview.Builder()
                        .build()
                        .also { useCase ->
                            if (surfaceProvider != null) {
                                useCase.surfaceProvider = surfaceProvider
                            }
                        }

                    val imageAnalysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                        .build()
                        .also { useCase ->
                            useCase.setAnalyzer(analysisExecutor, analyzer)
                        }

                    if (!provider.hasCamera(cameraSelector)) {
                        val fallbackSelector = when {
                            provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) ->
                                CameraSelector.DEFAULT_FRONT_CAMERA
                            else -> null
                        }
                        if (fallbackSelector == null) {
                            _state.value = FrameSourceState.Error(
                                "No compatible camera hardware found on this device.",
                            )
                            return@addListener
                        }
                        provider.bindToLifecycle(
                            lifecycleOwner,
                            fallbackSelector,
                            preview,
                            imageAnalysis,
                        )
                    } else {
                        provider.bindToLifecycle(
                            lifecycleOwner,
                            cameraSelector,
                            preview,
                            imageAnalysis,
                        )
                    }

                    isBound = true
                    _state.value = FrameSourceState.Streaming(sourceLabel = "CameraX")
                } catch (e: Exception) {
                    isBound = false
                    _state.value = FrameSourceState.Error(
                        message = e.localizedMessage ?: "Failed to bind CameraX use cases",
                        cause = e,
                    )
                }
            },
            ContextCompat.getMainExecutor(appContext),
        )
    }

    override fun stop() {
        if (isBound) {
            cameraProvider?.unbindAll()
            isBound = false
        }
        _state.value = FrameSourceState.Stopped("Camera unbound")
    }

    override fun release() {
        stop()
        lastLifecycleOwner = null
        lastSurfaceProvider = null
        lastAnalyzer = null
        analysisExecutor.shutdownNow()
    }
}
