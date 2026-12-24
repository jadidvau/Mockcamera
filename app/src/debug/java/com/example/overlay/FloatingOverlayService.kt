package com.example.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.camera.MockImageFrameSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import kotlin.math.roundToInt

/**
 * Debug-only foreground [Service] that draws a draggable, unmistakably labeled
 * visual reference overlay (`REF OVERLAY`) on top of other apps using Android's
 * standard user-consented `SYSTEM_ALERT_WINDOW` permission.
 *
 * NOTE: This renders solely in the screen compositor for visual framing/alignment
 * reference. It does NOT hook, modify, or replace any other app's camera feed.
 */
class FloatingOverlayService : Service() {

    private var windowManager: WindowManager? = null
    private var rootContainer: LinearLayout? = null
    private var imageView: ImageView? = null
    private var currentBitmap: Bitmap? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private var currentOpacity: Float = DEFAULT_OPACITY
    private var currentWidthDp: Int = DEFAULT_WIDTH_DP

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_UPDATE -> {
                currentOpacity = intent.getFloatExtra(EXTRA_OPACITY, currentOpacity)
                    .coerceIn(MIN_OPACITY, 1f)
                currentWidthDp = intent.getIntExtra(EXTRA_WIDTH_DP, currentWidthDp)
                    .coerceIn(MIN_WIDTH_DP, MAX_WIDTH_DP)
                applyVisualProperties()
                return START_STICKY
            }

            else -> {
                val imagePath = intent?.getStringExtra(EXTRA_IMAGE_PATH)
                currentOpacity = intent?.getFloatExtra(EXTRA_OPACITY, DEFAULT_OPACITY)
                    ?.coerceIn(MIN_OPACITY, 1f) ?: DEFAULT_OPACITY
                currentWidthDp = intent?.getIntExtra(EXTRA_WIDTH_DP, DEFAULT_WIDTH_DP)
                    ?.coerceIn(MIN_WIDTH_DP, MAX_WIDTH_DP) ?: DEFAULT_WIDTH_DP

                startInForeground()

                val targetFile = if (!imagePath.isNullOrBlank()) {
                    File(imagePath)
                } else {
                    MockImageFrameSource.getCacheImageFile(this)
                }

                if (!showOrUpdateOverlay(targetFile)) {
                    stopSelf()
                    return START_NOT_STICKY
                }
                _isRunning.value = true
                return START_STICKY
            }
        }
    }

    private fun startInForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun showOrUpdateOverlay(imageFile: File): Boolean {
        val wm = windowManager ?: return false
        val decoded = try {
            MockImageFrameSource.decodeBitmapFromFile(imageFile, maxDimension = 1080)
        } catch (e: Throwable) {
            Log.e(TAG, "Overlay failed to decode image: ${e.javaClass.simpleName}: ${e.message}", e)
            null
        } ?: return false

        val oldBitmap = currentBitmap
        currentBitmap = decoded

        if (rootContainer == null) {
            val container = buildOverlayView(decoded)
            val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

            val params = WindowManager.LayoutParams(
                dpToPx(currentWidthDp),
                WindowManager.LayoutParams.WRAP_CONTENT,
                windowType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = dpToPx(24)
                y = dpToPx(120)
            }

            attachDragListener(container, params, wm)
            try {
                wm.addView(container, params)
                rootContainer = container
                layoutParams = params
            } catch (e: Throwable) {
                Log.e(TAG, "Failed to add overlay window: ${e.javaClass.simpleName}: ${e.message}", e)
                decoded.recycle()
                currentBitmap = null
                return false
            }
        } else {
            imageView?.setImageBitmap(decoded)
            if (oldBitmap != null && oldBitmap !== decoded) {
                oldBitmap.recycle()
            }
        }

        applyVisualProperties()
        return true
    }

    private fun buildOverlayView(bitmap: Bitmap): LinearLayout {
        val radiusPx = dpToPx(14).toFloat()
        val cardBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radiusPx
            setColor(Color.parseColor("#E60B0E11"))
            setStroke(dpToPx(1.5f), Color.parseColor("#F59E0B"))
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg
            elevation = dpToPx(10).toFloat()
            clipToOutline = true
        }

        // Unmistakable top bar: REF OVERLAY badge + always-accessible close button (48dp touch target)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpToPx(10), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpToPx(48),
            )
        }

        val badgeDot = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#F59E0B"))
            }
            layoutParams = LinearLayout.LayoutParams(dpToPx(7), dpToPx(7)).apply {
                marginEnd = dpToPx(6)
            }
        }

        val badgeLabel = TextView(this).apply {
            text = "REF OVERLAY"
            setTextColor(Color.parseColor("#FDE68A"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            letterSpacing = 0.08f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val closeButton = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setColorFilter(Color.parseColor("#EDF2F7"))
            setBackgroundColor(Color.TRANSPARENT)
            contentDescription = getString(R.string.action_stop_overlay)
            layoutParams = LinearLayout.LayoutParams(dpToPx(48), dpToPx(48))
            setOnClickListener { stopSelf() }
        }

        header.addView(badgeDot)
        header.addView(badgeLabel)
        header.addView(closeButton)

        val imgWrapper = FrameLayout(this).apply {
            setPadding(dpToPx(6), 0, dpToPx(6), dpToPx(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        }

        val img = ImageView(this).apply {
            setImageBitmap(bitmap)
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = getString(R.string.cd_floating_overlay_image)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
            )
        }
        imageView = img
        imgWrapper.addView(img)

        container.addView(header)
        container.addView(imgWrapper)
        return container
    }

    private fun attachDragListener(
        view: View,
        params: WindowManager.LayoutParams,
        wm: WindowManager,
    ) {
        view.setOnTouchListener(object : View.OnTouchListener {
            private var startX = 0
            private var startY = 0
            private var touchStartX = 0f
            private var touchStartY = 0f

            override fun onTouch(v: View, event: MotionEvent): Boolean {
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = params.x
                        startY = params.y
                        touchStartX = event.rawX
                        touchStartY = event.rawY
                        return true
                    }

                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - touchStartX).roundToInt()
                        val dy = (event.rawY - touchStartY).roundToInt()
                        params.x = startX + dx
                        params.y = startY + dy
                        runCatching { wm.updateViewLayout(view, params) }
                        return true
                    }

                    MotionEvent.ACTION_UP -> {
                        v.performClick()
                        return true
                    }
                }
                return false
            }
        })
    }

    private fun applyVisualProperties() {
        val container = rootContainer ?: return
        val params = layoutParams ?: return
        val wm = windowManager ?: return
        container.alpha = currentOpacity
        params.width = dpToPx(currentWidthDp)
        runCatching { wm.updateViewLayout(container, params) }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Floating Reference Overlay",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Active while the debug reference overlay is visible on screen."
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, FloatingOverlayService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("Reference Overlay Active")
            .setContentText("Showing visual test chart overlay (does not affect camera feeds).")
            .setOngoing(true)
            .setContentIntent(openPending)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop Overlay", stopPending)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    override fun onDestroy() {
        super.onDestroy()
        rootContainer?.let { view ->
            runCatching { windowManager?.removeView(view) }
        }
        rootContainer = null
        imageView = null
        layoutParams = null
        currentBitmap?.recycle()
        currentBitmap = null
        _isRunning.value = false
    }

    private fun dpToPx(dp: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp.toFloat(),
            resources.displayMetrics,
        ).roundToInt()

    private fun dpToPx(dp: Float): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp,
            resources.displayMetrics,
        ).roundToInt()

    companion object {
        private const val TAG = "FloatingOverlayService"
        private const val CHANNEL_ID = "debug_ref_overlay_channel"
        private const val NOTIFICATION_ID = 4107

        const val ACTION_START = "com.example.overlay.ACTION_START"
        const val ACTION_UPDATE = "com.example.overlay.ACTION_UPDATE"
        const val ACTION_STOP = "com.example.overlay.ACTION_STOP"

        const val EXTRA_IMAGE_PATH = "extra_image_path"
        const val EXTRA_OPACITY = "extra_opacity"
        const val EXTRA_WIDTH_DP = "extra_width_dp"

        const val DEFAULT_OPACITY = 0.85f
        const val MIN_OPACITY = 0.2f
        const val DEFAULT_WIDTH_DP = 220
        const val MIN_WIDTH_DP = 140
        const val MAX_WIDTH_DP = 320

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context, imageFile: File, opacity: Float, widthDp: Int) {
            val intent = Intent(context, FloatingOverlayService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_IMAGE_PATH, imageFile.absolutePath)
                putExtra(EXTRA_OPACITY, opacity)
                putExtra(EXTRA_WIDTH_DP, widthDp)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun update(context: Context, opacity: Float, widthDp: Int) {
            val intent = Intent(context, FloatingOverlayService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_OPACITY, opacity)
                putExtra(EXTRA_WIDTH_DP, widthDp)
            }
            context.startService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, FloatingOverlayService::class.java).apply {
                action = ACTION_STOP
            }
            context.stopService(intent)
        }
    }
}
