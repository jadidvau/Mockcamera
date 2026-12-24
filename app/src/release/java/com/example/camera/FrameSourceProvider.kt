package com.example.camera

import android.content.Context

/**
 * Release source-set implementation of [FrameSourceProvider].
 *
 * Contains zero references to `MockImageFrameSource` or `StaticBitmapImageProxy`,
 * guaranteeing complete exclusion of test/mock camera code from production builds.
 */
object FrameSourceProvider {
    val isMockSourceAvailable: Boolean = false

    fun createLiveSource(context: Context): FrameSource = CameraXFrameSource(context)

    fun createMockSource(context: Context): FrameSource? = null
}
