package com.example.overlay

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * Release source-set stub of [FloatingOverlayManager].
 *
 * Production builds exclude `FloatingOverlayService` and `SYSTEM_ALERT_WINDOW` entirely.
 */
object FloatingOverlayManager {
    val isSupported: Boolean = false

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    fun hasOverlayPermission(context: Context): Boolean = false

    fun openPermissionSettings(context: Context) {}

    fun startOverlay(context: Context, imageFile: File, opacity: Float, widthDp: Int) {}

    fun updateOverlay(context: Context, opacity: Float, widthDp: Int) {}

    fun stopOverlay(context: Context) {}
}
