package com.example.ui

import android.app.Application
import android.content.ContentResolver
import android.graphics.Bitmap
import android.net.Uri
import androidx.camera.core.Preview
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.camera.FrameAnalyzerPipeline
import com.example.camera.FrameMetrics
import com.example.camera.FrameSource
import com.example.camera.FrameSourceMode
import com.example.camera.FrameSourceProvider
import com.example.camera.FrameSourceState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CameraLabUiState(
    val activeMode: FrameSourceMode = FrameSourceMode.LIVE_CAMERA,
    val isMockToggleAvailable: Boolean = FrameSourceProvider.isMockSourceAvailable,
    val sourceState: FrameSourceState = FrameSourceState.Idle,
    val metrics: FrameMetrics = FrameMetrics(),
    val mockPreviewBitmap: Bitmap? = null,
    val selectedImageUri: Uri? = null,
    val selectedImageLabel: String? = null,
    val isMockRunning: Boolean = false,
    val targetFps: Int = 10,
    val showGridOverlay: Boolean = true,
    val isCameraPermissionGranted: Boolean = false,
    val feedbackMessage: String? = null,
)

/**
 * Coordinates the active [FrameSource], shared [FrameAnalyzerPipeline], and UI controls
 * without referencing any `src/debug/` classes directly.
 */
class CameraLabViewModel(application: Application) : AndroidViewModel(application) {

    val analyzerPipeline = FrameAnalyzerPipeline()

    private val liveSource: FrameSource = FrameSourceProvider.createLiveSource(application)
    private val mockSource: FrameSource? = FrameSourceProvider.createMockSource(application)

    private val _uiState = MutableStateFlow(
        CameraLabUiState(
            activeMode = FrameSourceMode.LIVE_CAMERA,
            isMockToggleAvailable = FrameSourceProvider.isMockSourceAvailable && mockSource != null,
        ),
    )
    val uiState: StateFlow<CameraLabUiState> = _uiState.asStateFlow()

    private var boundLifecycleOwner: LifecycleOwner? = null
    private var boundSurfaceProvider: Preview.SurfaceProvider? = null

    init {
        viewModelScope.launch {
            analyzerPipeline.metrics.collectLatest { metrics ->
                _uiState.update { it.copy(metrics = metrics) }
            }
        }
        viewModelScope.launch {
            liveSource.state.collectLatest { state ->
                if (_uiState.value.activeMode == FrameSourceMode.LIVE_CAMERA) {
                    _uiState.update { it.copy(sourceState = state) }
                }
            }
        }
        mockSource?.let { mock ->
            viewModelScope.launch {
                mock.state.collectLatest { state ->
                    if (_uiState.value.activeMode == FrameSourceMode.MOCK_IMAGE) {
                        _uiState.update {
                            it.copy(
                                sourceState = state,
                                isMockRunning = state is FrameSourceState.Streaming,
                            )
                        }
                    }
                }
            }
            viewModelScope.launch {
                mock.previewBitmap.collectLatest { bitmap ->
                    _uiState.update { it.copy(mockPreviewBitmap = bitmap) }
                }
            }
            viewModelScope.launch {
                mock.selectedUri.collectLatest { uri ->
                    _uiState.update { it.copy(selectedImageUri = uri) }
                }
            }
        }
    }

    fun onCameraPermissionResult(granted: Boolean) {
        _uiState.update { it.copy(isCameraPermissionGranted = granted) }
        if (granted && _uiState.value.activeMode == FrameSourceMode.LIVE_CAMERA) {
            bindActiveSourceIfReady()
        }
    }

    fun setMode(mode: FrameSourceMode) {
        if (mode == FrameSourceMode.MOCK_IMAGE && mockSource == null) return
        if (mode == _uiState.value.activeMode) return

        // Stop the outgoing source before activating the new source.
        activeSource().stop()
        analyzerPipeline.reset()

        _uiState.update {
            it.copy(
                activeMode = mode,
                sourceState = activeSourceFor(mode).state.value,
                isMockRunning = mode == FrameSourceMode.MOCK_IMAGE &&
                    mockSource?.state?.value is FrameSourceState.Streaming,
            )
        }

        if (mode == FrameSourceMode.LIVE_CAMERA && _uiState.value.isCameraPermissionGranted) {
            bindActiveSourceIfReady()
        } else if (mode == FrameSourceMode.MOCK_IMAGE) {
            bindActiveSourceIfReady()
        }
    }

    fun attachLivePreview(
        lifecycleOwner: LifecycleOwner,
        surfaceProvider: Preview.SurfaceProvider,
    ) {
        boundLifecycleOwner = lifecycleOwner
        boundSurfaceProvider = surfaceProvider
        if (_uiState.value.activeMode == FrameSourceMode.LIVE_CAMERA &&
            _uiState.value.isCameraPermissionGranted
        ) {
            liveSource.bind(lifecycleOwner, surfaceProvider, analyzerPipeline)
        }
    }

    fun attachMockLifecycle(lifecycleOwner: LifecycleOwner) {
        boundLifecycleOwner = lifecycleOwner
        mockSource?.bind(lifecycleOwner, surfaceProvider = null, analyzer = analyzerPipeline)
    }

    fun onTestImagePicked(uri: Uri) {
        val mock = mockSource ?: return
        viewModelScope.launch {
            val result = mock.loadImageUri(uri)
            result.onSuccess {
                // Switch to mock mode automatically if the user explicitly picks a test image.
                if (_uiState.value.activeMode != FrameSourceMode.MOCK_IMAGE) {
                    setMode(FrameSourceMode.MOCK_IMAGE)
                }
                val label = uri.lastPathSegment?.takeLast(28) ?: "Selected image"
                _uiState.update {
                    it.copy(
                        selectedImageLabel = label,
                        feedbackMessage = "Loaded test image into MockImageFrameSource",
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        feedbackMessage = err.localizedMessage ?: "Failed to load selected image",
                    )
                }
            }
        }
    }

    fun loadBundledTestChart() {
        val mock = mockSource ?: return
        val app = getApplication<Application>()
        val chartUri = Uri.Builder()
            .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
            .authority(app.packageName)
            .appendPath(R.drawable.img_test_chart.toString())
            .build()

        viewModelScope.launch {
            val result = mock.loadImageUri(chartUri)
            result.onSuccess {
                if (_uiState.value.activeMode != FrameSourceMode.MOCK_IMAGE) {
                    setMode(FrameSourceMode.MOCK_IMAGE)
                }
                _uiState.update {
                    it.copy(
                        selectedImageLabel = "Built-in Calibration Chart",
                        feedbackMessage = "Loaded built-in calibration chart",
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        feedbackMessage = err.localizedMessage ?: "Failed to load test chart",
                    )
                }
            }
        }
    }

    fun clearSelectedImage() {
        mockSource?.clearImage()
        analyzerPipeline.reset()
        _uiState.update {
            it.copy(
                selectedImageLabel = null,
                isMockRunning = false,
                feedbackMessage = "Cleared mock test image",
            )
        }
    }

    fun toggleMockStreaming() {
        val mock = mockSource ?: return
        if (_uiState.value.mockPreviewBitmap == null) {
            _uiState.update {
                it.copy(feedbackMessage = "Select a test image or load the test chart first.")
            }
            return
        }
        if (_uiState.value.activeMode != FrameSourceMode.MOCK_IMAGE) {
            setMode(FrameSourceMode.MOCK_IMAGE)
        }
        if (_uiState.value.isMockRunning) {
            mock.stop()
        } else {
            boundLifecycleOwner?.let { owner ->
                mock.bind(owner, surfaceProvider = null, analyzer = analyzerPipeline)
            }
            mock.start()
        }
    }

    fun setMockTargetFps(fps: Int) {
        _uiState.update { it.copy(targetFps = fps) }
        mockSource?.setTargetFps(fps)
    }

    fun toggleGridOverlay() {
        _uiState.update { it.copy(showGridOverlay = !it.showGridOverlay) }
    }

    fun resetMetrics() {
        analyzerPipeline.reset()
    }

    fun consumeFeedbackMessage() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }

    private fun bindActiveSourceIfReady() {
        val owner = boundLifecycleOwner ?: return
        when (_uiState.value.activeMode) {
            FrameSourceMode.LIVE_CAMERA -> {
                val surface = boundSurfaceProvider
                if (surface != null && _uiState.value.isCameraPermissionGranted) {
                    liveSource.bind(owner, surface, analyzerPipeline)
                }
            }
            FrameSourceMode.MOCK_IMAGE -> {
                mockSource?.bind(owner, surfaceProvider = null, analyzer = analyzerPipeline)
            }
        }
    }

    private fun activeSource(): FrameSource = activeSourceFor(_uiState.value.activeMode)

    private fun activeSourceFor(mode: FrameSourceMode): FrameSource = when (mode) {
        FrameSourceMode.LIVE_CAMERA -> liveSource
        FrameSourceMode.MOCK_IMAGE -> mockSource ?: liveSource
    }

    override fun onCleared() {
        super.onCleared()
        liveSource.release()
        mockSource?.release()
    }
}
