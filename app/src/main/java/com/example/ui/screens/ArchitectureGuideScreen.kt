package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.example.R

private data class GuideSection(
    val badge: String,
    val title: String,
    val summary: String,
    val filePath: String,
    val icon: ImageVector,
    val isDebugAccent: Boolean,
    val snippet: String,
)

private val GUIDE_SECTIONS = listOf(
    GuideSection(
        badge = "CONTRACT",
        title = "FrameSource Interface",
        summary = "Decouples UI and ImageAnalysis from whether frames come from real CameraX hardware or a debug image injector.",
        filePath = "src/main/java/com/example/camera/FrameSource.kt",
        icon = Icons.Rounded.Layers,
        isDebugAccent = false,
        snippet = """
interface FrameSource {
    val mode: FrameSourceMode
    val state: StateFlow<FrameSourceState>
    val previewBitmap: StateFlow<Bitmap?>
    fun bind(owner: LifecycleOwner, surface: Preview.SurfaceProvider?, analyzer: ImageAnalysis.Analyzer)
    fun start()
    fun stop()
    fun release()
}
        """.trimIndent(),
    ),
    GuideSection(
        badge = "RELEASE",
        title = "CameraXFrameSource",
        summary = "Production implementation living in src/main/. Binds real Preview + ImageAnalysis (OUTPUT_IMAGE_FORMAT_RGBA_8888, STRATEGY_KEEP_ONLY_LATEST).",
        filePath = "src/main/java/com/example/camera/CameraXFrameSource.kt",
        icon = Icons.Rounded.Videocam,
        isDebugAccent = false,
        snippet = """
val imageAnalysis = ImageAnalysis.Builder()
    .setBackpressureStrategy(STRATEGY_KEEP_ONLY_LATEST)
    .setOutputImageFormat(OUTPUT_IMAGE_FORMAT_RGBA_8888)
    .build()
    .also { it.setAnalyzer(analysisExecutor, analyzer) }
provider.bindToLifecycle(lifecycleOwner, selector, preview, imageAnalysis)
        """.trimIndent(),
    ),
    GuideSection(
        badge = "ISOLATION",
        title = "Debug vs Release Source Sets",
        summary = "MockImageFrameSource and StaticBitmapImageProxy live strictly inside src/debug/. Release APKs compile src/release/FrameSourceProvider.kt with zero mock references.",
        filePath = "src/debug/ vs src/release/ FrameSourceProvider.kt",
        icon = Icons.Rounded.Security,
        isDebugAccent = true,
        snippet = """
// src/debug/.../FrameSourceProvider.kt
object FrameSourceProvider {
    val isMockSourceAvailable = BuildConfig.DEBUG
    fun createMockSource(ctx: Context): FrameSource? =
        if (BuildConfig.DEBUG) MockImageFrameSource(ctx) else null
}

// src/release/.../FrameSourceProvider.kt
object FrameSourceProvider {
    val isMockSourceAvailable = false
    fun createMockSource(ctx: Context): FrameSource? = null
}
        """.trimIndent(),
    ),
    GuideSection(
        badge = "ZERO-PERM",
        title = "Android Photo Picker",
        summary = "Select local test images (book covers, QR codes, calibration charts) with zero storage permissions using ActivityResultContracts.PickVisualMedia().",
        filePath = "MainActivity.kt",
        icon = Icons.Rounded.PhotoLibrary,
        isDebugAccent = true,
        snippet = """
val photoPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
) { uri -> uri?.let(viewModel::onTestImagePicked) }

photoPicker.launch(
    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
)
        """.trimIndent(),
    ),
    GuideSection(
        badge = "TEST",
        title = "Robolectric Pipeline Test",
        summary = "Emit deterministic StaticBitmapImageProxy frames through FrameAnalyzerPipeline on the JVM—no camera hardware or emulator required.",
        filePath = "src/test/java/com/example/camera/MockImageFrameSourceTest.kt",
        icon = Icons.Rounded.Science,
        isDebugAccent = false,
        snippet = """
val pipeline = FrameAnalyzerPipeline(clockNanos = { fakeClock })
val source = MockImageFrameSource(context, clockNanos = { fakeClock })
source.attachAnalyzer(pipeline)
source.setBitmap(brightTestBitmap)
assertTrue(source.emitSingleFrame())
assertEquals(1L, pipeline.metrics.value.framesProcessed)
        """.trimIndent(),
    ),
)

@Composable
fun ArchitectureGuideScreen(
    onSnippetCopied: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("architecture_guide_list"),
        horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = 16.dp,
            vertical = 12.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.guide_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.guide_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            PipelineDiagramCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp),
            )
        }

        items(GUIDE_SECTIONS, key = { it.title }) { section ->
            GuideSectionCard(
                section = section,
                onCopySnippet = {
                    clipboard.setText(AnnotatedString(section.snippet))
                    onSnippetCopied("Copied ${section.title} snippet")
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp),
            )
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }
}

@Composable
private fun PipelineDiagramCard(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "FRAME PIPELINE TOPOLOGY",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.Start),
            )
            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                DiagramNode(
                    label = "CameraXFrameSource",
                    sublabel = "src/main/",
                    accentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                DiagramNode(
                    label = "MockImageFrameSource",
                    sublabel = "src/debug/ only",
                    accentColor = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.weight(1f),
                )
            }

            Icon(
                imageVector = Icons.Rounded.ArrowDownward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )

            DiagramNode(
                label = "FrameSource interface + FrameSourceProvider",
                sublabel = "Guarded by BuildConfig.DEBUG source sets",
                accentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth(),
            )

            Icon(
                imageVector = Icons.Rounded.ArrowDownward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )

            DiagramNode(
                label = "FrameAnalyzerPipeline (ImageAnalysis.Analyzer)",
                sublabel = "Receives identical RGBA_8888 ImageProxy buffers",
                accentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun DiagramNode(
    label: String,
    sublabel: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, accentColor.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = accentColor,
            maxLines = 1,
        )
        Text(
            text = sublabel,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun GuideSectionCard(
    section: GuideSection,
    onCopySnippet: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = if (section.isDebugAccent) {
        MaterialTheme.colorScheme.secondary
    } else {
        MaterialTheme.colorScheme.primary
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = section.icon,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Column {
                        Text(
                            text = section.badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = accent,
                        )
                        Text(
                            text = section.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                IconButton(
                    onClick = onCopySnippet,
                    modifier = Modifier.testTag("copy_snippet_${section.badge.lowercase()}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Copy ${section.title} code snippet",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Text(
                text = section.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Text(
                text = section.filePath,
                style = MaterialTheme.typography.labelSmall,
                color = accent,
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.background)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp),
            ) {
                Text(
                    text = section.snippet,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
        }
    }
}
