package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.camera.FrameMetrics
import com.example.camera.FrameSourceMode
import java.util.Locale

/**
 * Compact instrumentation readout proving both CameraX and MockImageFrameSource feed
 * identical [androidx.camera.core.ImageProxy] buffers into [com.example.camera.FrameAnalyzerPipeline].
 */
@Composable
fun TelemetryStrip(
    metrics: FrameMetrics,
    activeMode: FrameSourceMode,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accentColor = if (activeMode == FrameSourceMode.LIVE_CAMERA) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.secondary
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.label_telemetry),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                IconButton(
                    onClick = onReset,
                    modifier = Modifier.testTag("reset_metrics_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.action_reset_metrics),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MetricCell(
                    label = "FRAMES",
                    value = metrics.framesProcessed.toString(),
                    accentColor = accentColor,
                    modifier = Modifier.weight(1f),
                )
                MetricCell(
                    label = "LUMA",
                    value = if (metrics.framesProcessed > 0) {
                        String.format(Locale.US, "%.0f", metrics.meanLuminance)
                    } else {
                        "—"
                    },
                    accentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                MetricCell(
                    label = "SOURCE",
                    value = when (metrics.lastSourceTag) {
                        "mock_image" -> "MOCK"
                        "none" -> "IDLE"
                        else -> "CAM"
                    },
                    accentColor = accentColor,
                    modifier = Modifier.weight(1f),
                )
                MetricCell(
                    label = "ROT",
                    value = "${metrics.rotationDegrees}°",
                    accentColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(0.9f),
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 10.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "LUMA\nHIST",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LuminanceHistogram(
                    bins = metrics.lumaHistogram,
                    barColor = accentColor,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp),
                )
            }
        }
    }
}

@Composable
private fun MetricCell(
    label: String,
    value: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                color = accentColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun LuminanceHistogram(
    bins: List<Float>,
    barColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        if (bins.isEmpty()) return@Canvas
        val count = bins.size
        val gap = 4.dp.toPx()
        val totalGap = gap * (count - 1)
        val barWidth = ((size.width - totalGap) / count).coerceAtLeast(2f)
        val radius = CornerRadius(3.dp.toPx(), 3.dp.toPx())

        bins.forEachIndexed { index, normalized ->
            val x = index * (barWidth + gap)
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(x, 0f),
                size = Size(barWidth, size.height),
                cornerRadius = radius,
            )
            val clamped = normalized.coerceIn(0f, 1f)
            if (clamped > 0f) {
                val barHeight = (size.height * clamped).coerceAtLeast(3.dp.toPx())
                drawRoundRect(
                    color = barColor.copy(alpha = 0.45f + 0.55f * clamped),
                    topLeft = Offset(x, size.height - barHeight),
                    size = Size(barWidth, barHeight),
                    cornerRadius = radius,
                )
            }
        }
    }
}
