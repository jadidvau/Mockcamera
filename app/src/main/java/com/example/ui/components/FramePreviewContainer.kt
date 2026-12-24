package com.example.ui.components

import android.graphics.Bitmap
import androidx.camera.core.Preview
import androidx.camera.view.PreviewView
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.LifecycleOwner
import coil.compose.AsyncImage
import com.example.R
import com.example.camera.FrameMetrics
import com.example.camera.FrameSourceMode
import com.example.camera.FrameSourceState
import java.util.Locale

/**
 * Unified optical viewfinder displaying whichever [FrameSource] is currently active:
 * - [FrameSourceMode.LIVE_CAMERA]: binds CameraX [PreviewView] via `SurfaceProvider`.
 * - [FrameSourceMode.MOCK_IMAGE]: renders the active mock [Bitmap] emitted on the same pipeline.
 */
@Composable
fun FramePreviewContainer(
    activeMode: FrameSourceMode,
    sourceState: FrameSourceState,
    metrics: FrameMetrics,
    mockBitmap: Bitmap?,
    isCameraPermissionGranted: Boolean,
    showGridOverlay: Boolean,
    onAttachLiveSurface: (LifecycleOwner, Preview.SurfaceProvider) -> Unit,
    lifecycleOwner: LifecycleOwner,
    onRequestCameraPermission: () -> Unit,
    onToggleGrid: () -> Unit,
    onClearMockImage: () -> Unit,
    onLoadSampleChart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isLive = activeMode == FrameSourceMode.LIVE_CAMERA
    val accentColor by animateColorAsState(
        targetValue = if (isLive) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.secondary
        },
        label = "viewfinderAccent",
    )
    val isStreaming = sourceState is FrameSourceState.Streaming

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(4f / 3f)
            .testTag("frame_preview_container"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(
            width = 1.5.dp,
            color = if (isStreaming) {
                accentColor.copy(alpha = 0.7f)
            } else {
                MaterialTheme.colorScheme.outline
            },
        ),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                isLive && isCameraPermissionGranted -> {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            PreviewView(ctx).apply {
                                scaleType = PreviewView.ScaleType.FILL_CENTER
                                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                                post {
                                    onAttachLiveSurface(lifecycleOwner, surfaceProvider)
                                }
                            }
                        },
                        update = { view ->
                            view.contentDescription = view.context.getString(R.string.cd_preview_live)
                        },
                    )
                }

                isLive && !isCameraPermissionGranted -> {
                    CameraPermissionEmptyState(
                        onRequestCameraPermission = onRequestCameraPermission,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                !isLive && mockBitmap != null -> {
                    Image(
                        bitmap = mockBitmap.asImageBitmap(),
                        contentDescription = stringResource(R.string.cd_preview_mock),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                else -> {
                    MockEmptyState(
                        onLoadSampleChart = onLoadSampleChart,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            // Subtle dark scrim along top and bottom edges so HUD readouts always maintain crisp contrast
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                MaterialTheme.colorScheme.background.copy(alpha = 0.78f),
                                Color.Transparent,
                            ),
                        ),
                    ),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Transparent,
                                MaterialTheme.colorScheme.background.copy(alpha = 0.82f),
                            ),
                        ),
                    ),
            )

            // Viewfinder reticle brackets + optional rule-of-thirds alignment grid
            if (showGridOverlay) {
                ViewfinderReticleOverlay(
                    accentColor = accentColor,
                    isStreaming = isStreaming,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Top HUD bar: active source badge + grid toggle + optional clear button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SourceStatusBadge(
                    isLive = isLive,
                    isStreaming = isStreaming,
                    accentColor = accentColor,
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!isLive && mockBitmap != null) {
                        IconButton(
                            onClick = onClearMockImage,
                            modifier = Modifier.testTag("clear_mock_image_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.action_clear_image),
                                tint = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    IconButton(
                        onClick = onToggleGrid,
                        modifier = Modifier.testTag("toggle_grid_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GridOn,
                            contentDescription = stringResource(R.string.action_toggle_grid),
                            tint = if (showGridOverlay) {
                                accentColor
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            // Bottom HUD bar: live resolution + FPS + state label
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val resText = if (metrics.width > 0 && metrics.height > 0) {
                    "${metrics.width}×${metrics.height}"
                } else {
                    "NO FRAME"
                }
                Text(
                    text = "$resText · ${metrics.formatLabel}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )

                val fpsText = if (metrics.measuredFps > 0f) {
                    String.format(Locale.US, "%.1f FPS", metrics.measuredFps)
                } else {
                    when (sourceState) {
                        is FrameSourceState.Starting -> "BINDING…"
                        is FrameSourceState.Streaming -> "WAIT…"
                        is FrameSourceState.Stopped -> "PAUSED"
                        is FrameSourceState.Error -> "ERROR"
                        FrameSourceState.Idle -> "IDLE"
                    }
                }
                Text(
                    text = fpsText,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isStreaming) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SourceStatusBadge(
    isLive: Boolean,
    isStreaming: Boolean,
    accentColor: Color,
) {
    val pulseTransition = rememberInfiniteTransition(label = "streamingPulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.28f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 720),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "dotAlpha",
    )

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.background.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.6f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .alpha(if (isStreaming) pulseAlpha else 0.45f)
                    .clip(CircleShape)
                    .background(accentColor),
            )
            Text(
                text = stringResource(if (isLive) R.string.badge_live else R.string.badge_mock),
                style = MaterialTheme.typography.labelSmall,
                color = accentColor,
            )
        }
    }
}

@Composable
private fun ViewfinderReticleOverlay(
    accentColor: Color,
    isStreaming: Boolean,
    modifier: Modifier = Modifier,
) {
    val gridColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.14f)
    val bracketColor = accentColor.copy(alpha = if (isStreaming) 0.9f else 0.45f)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val pad = 16.dp.toPx()
        val len = 18.dp.toPx()
        val stroke = 2.dp.toPx()

        // Rule-of-thirds lines
        drawLine(gridColor, Offset(w / 3f, 0f), Offset(w / 3f, h), strokeWidth = 1.dp.toPx())
        drawLine(gridColor, Offset(w * 2f / 3f, 0f), Offset(w * 2f / 3f, h), strokeWidth = 1.dp.toPx())
        drawLine(gridColor, Offset(0f, h / 3f), Offset(w, h / 3f), strokeWidth = 1.dp.toPx())
        drawLine(gridColor, Offset(0f, h * 2f / 3f), Offset(w, h * 2f / 3f), strokeWidth = 1.dp.toPx())

        // Corner brackets
        val corners = listOf(
            Pair(Offset(pad, pad), Pair(Offset(pad + len, pad), Offset(pad, pad + len))),
            Pair(Offset(w - pad, pad), Pair(Offset(w - pad - len, pad), Offset(w - pad, pad + len))),
            Pair(Offset(pad, h - pad), Pair(Offset(pad + len, h - pad), Offset(pad, h - pad - len))),
            Pair(
                Offset(w - pad, h - pad),
                Pair(Offset(w - pad - len, h - pad), Offset(w - pad, h - pad - len)),
            ),
        )
        corners.forEach { (origin, ends) ->
            drawLine(bracketColor, origin, ends.first, strokeWidth = stroke, cap = StrokeCap.Square)
            drawLine(bracketColor, origin, ends.second, strokeWidth = stroke, cap = StrokeCap.Square)
        }
    }
}

@Composable
private fun CameraPermissionEmptyState(
    onRequestCameraPermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surface)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(52.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.VideocamOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.label_camera_permission_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.label_camera_permission_body),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = onRequestCameraPermission,
            modifier = Modifier.testTag("grant_camera_button"),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
        ) {
            Icon(
                imageVector = Icons.Rounded.CameraAlt,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = stringResource(R.string.action_grant_camera))
        }
    }
}

@Composable
private fun MockEmptyState(
    onLoadSampleChart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_test_chart)
    } else {
        null
    }

    Box(modifier = modifier) {
        // Subtle desaturated preview of our calibration test chart asset as visual atmosphere
        AsyncImage(
            model = R.drawable.img_test_chart,
            contentDescription = stringResource(R.string.cd_test_chart_sample),
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .alpha(0.22f),
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background.copy(alpha = 0.62f))
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .border(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PhotoLibrary,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.label_mock_empty_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.label_mock_empty_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(14.dp))
            OutlinedButton(
                onClick = onLoadSampleChart,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f)),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.secondary,
                ),
                modifier = Modifier.testTag("load_test_chart_button"),
            ) {
                Text(text = stringResource(R.string.action_load_sample_chart))
            }
        }
    }
}
