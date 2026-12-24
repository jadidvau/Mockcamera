package com.example.camera

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.PixelFormat
import android.graphics.Rect
import android.media.Image
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageInfo
import androidx.camera.core.ImageProxy
import androidx.camera.core.impl.TagBundle
import androidx.camera.core.impl.utils.ExifData
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Debug-only [ImageProxy] backed by an in-memory RGBA_8888 [ByteBuffer] copied from a [Bitmap].
 *
 * Allows `MockImageFrameSource` to pass real [ImageProxy] frames into the exact same
 * [androidx.camera.core.ImageAnalysis.Analyzer] used by CameraX in production.
 *
 * Isolated inside `src/debug/` so it is never compiled into release builds.
 */
class StaticBitmapImageProxy(
    private val widthPx: Int,
    private val heightPx: Int,
    private val rgbaBytes: ByteArray,
    timestampNanos: Long,
    rotationDegrees: Int = 0,
    sourceTag: String = "mock_image",
    private val onClose: (() -> Unit)? = null,
) : ImageProxy {

    private val closed = AtomicBoolean(false)
    private var cropRect: Rect = Rect(0, 0, widthPx, heightPx)

    private val frameBuffer: ByteBuffer = ByteBuffer.wrap(rgbaBytes)

    private val planeProxy = object : ImageProxy.PlaneProxy {
        override fun getRowStride(): Int = widthPx * BYTES_PER_PIXEL
        override fun getPixelStride(): Int = BYTES_PER_PIXEL
        override fun getBuffer(): ByteBuffer = frameBuffer.duplicate().apply { rewind() }
    }

    private val info = StaticImageInfo(
        timestampNanos = timestampNanos,
        rotation = rotationDegrees,
        sourceTag = sourceTag,
    )

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            onClose?.invoke()
        }
    }

    fun isClosed(): Boolean = closed.get()

    override fun getCropRect(): Rect = Rect(cropRect)

    override fun setCropRect(rect: Rect?) {
        cropRect = if (rect == null) Rect(0, 0, widthPx, heightPx) else Rect(rect)
    }

    override fun getFormat(): Int = PixelFormat.RGBA_8888

    override fun getHeight(): Int = heightPx

    override fun getWidth(): Int = widthPx

    override fun getPlanes(): Array<ImageProxy.PlaneProxy> = arrayOf(planeProxy)

    override fun getImageInfo(): ImageInfo = info

    @ExperimentalGetImage
    override fun getImage(): Image? = null

    @SuppressLint("RestrictedApi")
    private class StaticImageInfo(
        private val timestampNanos: Long,
        private val rotation: Int,
        sourceTag: String,
    ) : ImageInfo {
        private val tags: TagBundle = TagBundle.create(
            android.util.Pair(FrameAnalyzerPipeline.TAG_SOURCE, sourceTag),
        )

        override fun getTagBundle(): TagBundle = tags

        override fun getTimestamp(): Long = timestampNanos

        override fun getRotationDegrees(): Int = rotation

        override fun populateExifData(exifBuilder: ExifData.Builder) {
            exifBuilder.setOrientationDegrees(rotation)
        }

        override fun getSensorToBufferTransformMatrix(): Matrix = Matrix()
    }

    companion object {
        const val BYTES_PER_PIXEL = 4

        /**
         * Creates a [StaticBitmapImageProxy] from any Android [Bitmap].
         * Converts to [Bitmap.Config.ARGB_8888] if needed so the plane buffer is RGBA byte-aligned.
         */
        fun fromBitmap(
            bitmap: Bitmap,
            timestampNanos: Long = System.nanoTime(),
            rotationDegrees: Int = 0,
            sourceTag: String = "mock_image",
            onClose: (() -> Unit)? = null,
        ): StaticBitmapImageProxy {
            val width = bitmap.width
            val height = bitmap.height
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            val rgba = ByteArray(pixels.size * BYTES_PER_PIXEL)
            var out = 0
            for (color in pixels) {
                rgba[out++] = ((color ushr 16) and 0xFF).toByte() // R
                rgba[out++] = ((color ushr 8) and 0xFF).toByte()  // G
                rgba[out++] = (color and 0xFF).toByte()           // B
                rgba[out++] = ((color ushr 24) and 0xFF).toByte() // A
            }
            return StaticBitmapImageProxy(
                widthPx = width,
                heightPx = height,
                rgbaBytes = rgba,
                timestampNanos = timestampNanos,
                rotationDegrees = rotationDegrees,
                sourceTag = sourceTag,
                onClose = onClose,
            )
        }

        /** Sanity constant exposed for tests verifying format compatibility. */
        val SUPPORTED_FORMAT: Int = PixelFormat.RGBA_8888.also {
            check(it != ImageFormat.UNKNOWN)
        }
    }
}
