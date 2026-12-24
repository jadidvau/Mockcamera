package com.example.overlay

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.example.BuildConfig
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * Debug source-set implementation of [FloatingOverlayManager].
 *
 * Manages the user-consented visual reference overlay strictly inside debug builds.
 * Never hooks, intercepts, or replaces any other app's camera feed.
 */
object FloatingOverlayManager {
    val isSupported: Boolean
        get() = BuildConfig.DEBUG

    val isRunning: StateFlow<Boolean>
        get() = FloatingOverlayService.isRunning

    fun hasOverlayPermission(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(context)
        } else {
            true
        }

    fun openPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(intent) }
        }
    }

    fun startOverlay(context: Context, imageFile: File, opacity: Float, widthDp: Int) {
        if (!BuildConfig.DEBUG || !hasOverlayPermission(context)) return
        FloatingOverlayService.start(context, imageFile, opacity, widthDp)
    }

    fun updateOverlay(context: Context, opacity: Float, widthDp: Int) {
        if (!BuildConfig.DEBUG || !isRunning.value) return
        FloatingOverlayService.update(context, opacity, widthDp)
    }

    fun stopOverlay(context: Context) {
        FloatingOverlayService.stop(context)
    }
}
