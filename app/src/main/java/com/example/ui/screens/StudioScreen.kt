package com.example.ui.screens

import android.net.Uri
import androidx.camera.core.Preview
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LifecycleOwner
import com.example.BuildConfig
import com.example.R
import com.example.camera.FrameSourceMode
import com.example.camera.FrameSourceState
import com.example.ui.CameraLabUiState
import com.example.ui.components.DebugToggle
import com.example.ui.components.FloatingOverlayControlCard
import com.example.ui.components.FramePreviewContainer
import com.example.ui.components.TelemetryStrip

private val FPS_OPTIONS = listOf(1, 5, 10, 15, 30)

@Composable
fun StudioScreen(
    uiState: CameraLabUiState,
    lifecycleOwner: LifecycleOwner,
    onModeSelected: (FrameSourceMode) -> Unit,
    onAttachLiveSurface: (LifecycleOwner, Preview.SurfaceProvider) -> Unit,
    onRequestCameraPermission: () -> Unit,
    onSelectTestImage: () -> Unit,
    onLoadSampleChart: () -> Unit,
    onClearMockImage: () -> Unit,
    onToggleMockStreaming: () -> Unit,
    onTargetFpsSelected: (Int) -> Unit,
    onToggleGrid: () -> Unit,
    onResetMetrics: () -> Unit,
    onGrantOverlayPermission: () -> Unit,
    onToggleFloatingOverlay: () -> Unit,
    onOverlayOpacityChange: (Float) -> Unit,
    onOverlayWidthSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth >= 700.dp

        if (isWide) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.Top,
            ) {
                FramePreviewContainer(
                    activeMode = uiState.activeMode,
                    sourceState = uiState.sourceState,
                    metrics = uiState.metrics,
                    mockBitmap = uiState.mockPreviewBitmap,
                    isCameraPermissionGranted = uiState.isCameraPermissionGranted,
                    showGridOverlay = uiState.showGridOverlay,
                    onAttachLiveSurface = onAttachLiveSurface,
                    lifecycleOwner = lifecycleOwner,
                    onRequestCameraPermission = onRequestCameraPermission,
                    onToggleGrid = onToggleGrid,
                    onClearMockImage = onClearMockImage,
                    onLoadSampleChart = onLoadSampleChart,
                    modifier = Modifier.weight(1.15f),
                )
                Column(
                    modifier = Modifier
                        .weight(0.85f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    ControlsColumnContent(
                        uiState = uiState,
                        onModeSelected = onModeSelected,
                        onSelectTestImage = onSelectTestImage,
                        onLoadSampleChart = onLoadSampleChart,
                        onToggleMockStreaming = onToggleMockStreaming,
                        onTargetFpsSelected = onTargetFpsSelected,
                        onResetMetrics = onResetMetrics,
                        onGrantOverlayPermission = onGrantOverlayPermission,
                        onToggleFloatingOverlay = onToggleFloatingOverlay,
                        onOverlayOpacityChange = onOverlayOpacityChange,
                        onOverlayWidthSelected = onOverlayWidthSelected,
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 600.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    FramePreviewContainer(
                        activeMode = uiState.activeMode,
                        sourceState = uiState.sourceState,
                        metrics = uiState.metrics,
                        mockBitmap = uiState.mockPreviewBitmap,
                        isCameraPermissionGranted = uiState.isCameraPermissionGranted,
                        showGridOverlay = uiState.showGridOverlay,
                        onAttachLiveSurface = onAttachLiveSurface,
                        lifecycleOwner = lifecycleOwner,
                        onRequestCameraPermission = onRequestCameraPermission,
                        onToggleGrid = onToggleGrid,
                        onClearMockImage = onClearMockImage,
                        onLoadSampleChart = onLoadSampleChart,
                    )

                    ControlsColumnContent(
                        uiState = uiState,
                        onModeSelected = onModeSelected,
                        onSelectTestImage = onSelectTestImage,
                        onLoadSampleChart = onLoadSampleChart,
                        onToggleMockStreaming = onToggleMockStreaming,
                        onTargetFpsSelected = onTargetFpsSelected,
                        onResetMetrics = onResetMetrics,
                        onGrantOverlayPermission = onGrantOverlayPermission,
                        onToggleFloatingOverlay = onToggleFloatingOverlay,
                        onOverlayOpacityChange = onOverlayOpacityChange,
                        onOverlayWidthSelected = onOverlayWidthSelected,
                    )
                }
            }
        }
    }
}

@Composable
private fun ControlsColumnContent(
    uiState: CameraLabUiState,
    onModeSelected: (FrameSourceMode) -> Unit,
    onSelectTestImage: () -> Unit,
    onLoadSampleChart: () -> Unit,
    onToggleMockStreaming: () -> Unit,
    onTargetFpsSelected: (Int) -> Unit,
    onResetMetrics: () -> Unit,
    onGrantOverlayPermission: () -> Unit,
    onToggleFloatingOverlay: () -> Unit,
    onOverlayOpacityChange: (Float) -> Unit,
    onOverlayWidthSelected: (Int) -> Unit,
) {
    // 1. In-app DebugToggle guarded by BuildConfig.DEBUG + source-set provider
    DebugToggle(
        activeMode = uiState.activeMode,
        isAvailable = uiState.isMockToggleAvailable,
        onModeSelected = onModeSelected,
    )

    // 2. Primary action controls (Select Test Image + Start / Stop Mock Source)
    if (BuildConfig.DEBUG && uiState.isMockToggleAvailable) {
        MockSourceControlCard(
            selectedImageLabel = uiState.selectedImageLabel,
            selectedImageUri = uiState.selectedImageUri,
            hasImage = uiState.mockPreviewBitmap != null,
            isRunning = uiState.isMockRunning,
            isMockModeActive = uiState.activeMode == FrameSourceMode.MOCK_IMAGE,
            targetFps = uiState.targetFps,
            sourceState = uiState.sourceState,
            onSelectTestImage = onSelectTestImage,
            onLoadSampleChart = onLoadSampleChart,
            onToggleMockStreaming = onToggleMockStreaming,
            onTargetFpsSelected = onTargetFpsSelected,
        )
    }

    // 3. Debug-only Floating Reference Overlay (visual screen window; never touches other apps' cameras)
    if (BuildConfig.DEBUG && uiState.isOverlaySupported) {
        FloatingOverlayControlCard(
            hasPermission = uiState.hasOverlayPermission,
            hasImage = uiState.mockPreviewBitmap != null,
            isRunning = uiState.isOverlayRunning,
            opacity = uiState.overlayOpacity,
            widthDp = uiState.overlayWidthDp,
            onGrantPermission = onGrantOverlayPermission,
            onToggleOverlay = onToggleFloatingOverlay,
            onOpacityChange = onOverlayOpacityChange,
            onWidthSelected = onOverlayWidthSelected,
        )
    }

    // 4. Shared pipeline telemetry readout
    TelemetryStrip(
        metrics = uiState.metrics,
        activeMode = uiState.activeMode,
        onReset = onResetMetrics,
    )

    // 4. Live error feedback banner if camera or decoding failed
    AnimatedVisibility(
        visible = uiState.sourceState is FrameSourceState.Error,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
    ) {
        val message = (uiState.sourceState as? FrameSourceState.Error)?.message.orEmpty()
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(12.dp),
            )
        }
    }

    Spacer(modifier = Modifier.height(6.dp))
}

@Composable
private fun MockSourceControlCard(
    selectedImageLabel: String?,
    selectedImageUri: Uri?,
    hasImage: Boolean,
    isRunning: Boolean,
    isMockModeActive: Boolean,
    targetFps: Int,
    sourceState: FrameSourceState,
    onSelectTestImage: () -> Unit,
    onLoadSampleChart: () -> Unit,
    onToggleMockStreaming: () -> Unit,
    onTargetFpsSelected: (Int) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isMockModeActive) {
                MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outline
            },
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "MOCK INJECTOR",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Text(
                        text = selectedImageLabel
                            ?: selectedImageUri?.lastPathSegment
                            ?: stringResource(R.string.status_no_image),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (!hasImage) {
                    OutlinedButton(
                        onClick = onLoadSampleChart,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("quick_chart_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoGraph,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Chart",
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }

            // Required primary buttons: Select Test Image (PickVisualMedia) & Start/Stop Mock Source
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onSelectTestImage,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("select_test_image_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhotoLibrary,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.action_select_test_image),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Button(
                    onClick = onToggleMockStreaming,
                    enabled = hasImage,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isRunning) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.secondary
                        },
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("start_stop_mock_button"),
                ) {
                    Icon(
                        imageVector = if (isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isRunning) "Stop Mock" else "Start Mock",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Target emission rate chips
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.label_fps_target),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = when (sourceState) {
                            is FrameSourceState.Streaming -> sourceState.sourceLabel
                            is FrameSourceState.Stopped -> sourceState.reason ?: stringResource(R.string.status_paused)
                            FrameSourceState.Starting -> stringResource(R.string.status_binding)
                            FrameSourceState.Idle -> stringResource(R.string.status_idle)
                            is FrameSourceState.Error -> "Error"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FPS_OPTIONS.forEach { fps ->
                        val selected = targetFps == fps
                        FilterChip(
                            selected = selected,
                            onClick = { onTargetFpsSelected(fps) },
                            label = {
                                Text(
                                    text = "$fps",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = selected,
                                borderColor = MaterialTheme.colorScheme.outline,
                                selectedBorderColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f),
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("fps_chip_$fps"),
                        )
                    }
                }
            }
        }
    }
}
