package com.example.camera

import android.content.Context
import com.example.BuildConfig

/**
 * Debug source-set implementation of [FrameSourceProvider].
 *
 * Guarded by [BuildConfig.DEBUG] and the `src/debug/` source set so mock frame injection
 * is physically absent from production release APKs.
 */
object FrameSourceProvider {
    val isMockSourceAvailable: Boolean
        get() = BuildConfig.DEBUG

    fun createLiveSource(context: Context): FrameSource = CameraXFrameSource(context)

    fun createMockSource(context: Context): FrameSource? =
        if (BuildConfig.DEBUG) MockImageFrameSource(context) else null
}
