package com.example.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Verifies the shared [FrameAnalyzerPipeline] using [MockImageFrameSource] and
 * [StaticBitmapImageProxy] on the local JVM with Robolectric (no camera hardware required).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MockImageFrameSourceTest {

    @Test
    fun `emitSingleFrame pushes RGBA ImageProxy through analyzer and closes proxy`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dispatcher = StandardTestDispatcher(testScheduler)
        var fakeClockNanos = 1_000_000_000L

        val pipeline = FrameAnalyzerPipeline(clockNanos = { fakeClockNanos })
        val source = MockImageFrameSource(
            context = context,
            ioDispatcher = dispatcher,
            emissionDispatcher = dispatcher,
            clockNanos = { fakeClockNanos },
        )

        val solidWhite = Bitmap.createBitmap(32, 24, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
        }

        source.attachAnalyzer(pipeline)
        source.setBitmap(solidWhite, label = "white_chart")

        // First frame establishes baseline timestamp
        assertTrue("Expected frame to emit", source.emitSingleFrame())
        fakeClockNanos += 1_000_000_000L // +1.0s
        assertTrue("Expected second frame to emit", source.emitSingleFrame())

        val metrics = pipeline.metrics.value
        assertEquals(32, metrics.width)
        assertEquals(24, metrics.height)
        assertEquals("RGBA_8888", metrics.formatLabel)
        assertEquals(2L, metrics.framesProcessed)
        assertEquals(MockImageFrameSource.SOURCE_TAG, metrics.lastSourceTag)
        assertEquals(255f, metrics.meanLuminance, 2f)
        assertTrue("Expected positive measured FPS", metrics.measuredFps > 0f)

        source.release()
    }

    @Test
    fun `loadImageUri populates previewBitmap and emits dark chart luminance accurately`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dispatcher = StandardTestDispatcher(testScheduler)

        val darkBitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLACK)
        }
        val fakeUri = Uri.parse("content://test/mock_chart.png")

        val pipeline = FrameAnalyzerPipeline()
        val source = MockImageFrameSource(
            context = context,
            ioDispatcher = dispatcher,
            emissionDispatcher = dispatcher,
            imageDecoder = { darkBitmap },
        )
        source.attachAnalyzer(pipeline)

        val result = source.loadImageUri(fakeUri)
        assertTrue("Expected loadImageUri success", result.isSuccess)
        assertNotNull("Expected previewBitmap to be populated", source.previewBitmap.value)
        assertEquals(fakeUri, source.selectedUri.value)

        assertTrue(source.emitSingleFrame())
        assertEquals(0f, pipeline.metrics.value.meanLuminance, 1f)

        source.clearImage()
        assertFalse("Expected no emission after clearing image", source.emitSingleFrame())
        source.release()
    }

    @Test
    fun `loadImageFile decodes cached PNG file and immediately emits previewBitmap`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dispatcher = StandardTestDispatcher(testScheduler)

        val cachedFile = java.io.File(context.cacheDir, MockImageFrameSource.CACHED_IMAGE_FILENAME)
        val bitmap = Bitmap.createBitmap(24, 18, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
        }
        java.io.FileOutputStream(cachedFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }

        val pipeline = FrameAnalyzerPipeline()
        val source = MockImageFrameSource(
            context = context,
            ioDispatcher = dispatcher,
            emissionDispatcher = dispatcher,
            fileDecoder = { file ->
                assertTrue(file.exists() && file.length() > 0L)
                bitmap
            },
        )
        source.attachAnalyzer(pipeline)

        val result = source.loadImageFile(cachedFile, label = "Photo Picker Image")
        assertTrue("Expected loadImageFile success", result.isSuccess)
        assertNotNull("Expected previewBitmap immediately populated", source.previewBitmap.value)
        assertTrue(source.emitSingleFrame())
        assertEquals(24, pipeline.metrics.value.width)
        assertEquals(18, pipeline.metrics.value.height)

        source.clearImage()
        assertFalse("Expected cached file deleted on explicit clear", cachedFile.exists())
        source.release()
    }

    @Test
    fun `loadImageFile reports actionable exception class and message when file is missing`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val missingFile = java.io.File(context.cacheDir, "does_not_exist.png")

        val source = MockImageFrameSource(
            context = context,
            ioDispatcher = dispatcher,
            emissionDispatcher = dispatcher,
        )

        val result = source.loadImageFile(missingFile)
        assertTrue(result.isFailure)
        val state = source.state.value as FrameSourceState.Error
        assertTrue(
            "Expected exception class name in error message, got: ${state.message}",
            state.message.contains("IllegalStateException"),
        )
        source.release()
    }
}
