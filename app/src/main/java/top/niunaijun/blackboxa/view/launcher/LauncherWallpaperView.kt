package top.niunaijun.blackboxa.view.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.util.Log
import android.view.View
import java.util.concurrent.Executors

/**
 * Full screen wallpaper backdrop for the launcher.
 *
 * The system wallpaper is rendered into a screen sized bitmap on a background thread, with a
 * hand made gradient used as fallback. A subtle vertical scrim keeps white launcher text readable
 * on bright wallpapers.
 */
class LauncherWallpaperView @JvmOverloads constructor(
        context: Context,
        attrs: AttributeSet? = null
) : View(context, attrs) {

    private val tag = "LauncherWallpaper"

    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val shaderPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private var wallpaper: Bitmap? = null
    private var loading = false

    private var gradient: LinearGradient? = null
    private var glow: RadialGradient? = null

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "blackbox-wallpaper").apply { isDaemon = true }
    }
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return

        gradient = LinearGradient(
                0f,
                0f,
                w.toFloat(),
                h.toFloat(),
                intArrayOf(0xFF0B1020.toInt(), 0xFF17233D.toInt(), 0xFF23283B.toInt()),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
        )

        val radius = (kotlin.math.max(w, h) * 0.72f).coerceAtLeast(1f)
        glow = RadialGradient(
                w * 0.78f,
                h * 0.12f,
                radius,
                intArrayOf(0x4C4F6BFF.toInt(), 0x00000000),
                null,
                Shader.TileMode.CLAMP
        )

        scrimPaint.shader = LinearGradient(
                0f,
                0f,
                0f,
                h.toFloat(),
                intArrayOf(0x99000000.toInt(), 0x1A000000, 0x66000000.toInt()),
                floatArrayOf(0f, 0.38f, 1f),
                Shader.TileMode.CLAMP
        )

        loadWallpaper(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        shaderPaint.shader = gradient
        canvas.drawRect(0f, 0f, w, h, shaderPaint)

        glow?.let {
            shaderPaint.shader = it
            canvas.drawRect(0f, 0f, w, h, shaderPaint)
        }

        wallpaper?.let { bitmap ->
            if (!bitmap.isRecycled) {
                canvas.drawBitmap(bitmap, 0f, 0f, bitmapPaint)
            }
        }

        canvas.drawRect(0f, 0f, w, h, scrimPaint)
    }

    /**
     * Re-reads the system wallpaper. Called after the user picks a new one.
     */
    fun reloadWallpaper() {
        wallpaper?.recycle()
        wallpaper = null
        invalidate()
        loadWallpaper(width, height)
    }

    private fun loadWallpaper(width: Int, height: Int) {
        if (loading || width <= 0 || height <= 0) return
        loading = true
        val appContext = context.applicationContext
        val targetWidth = width
        val targetHeight = height

        executor.execute {
            var result: Bitmap? = null
            try {
                val manager = android.app.WallpaperManager.getInstance(appContext)
                val drawable: Drawable? = manager.drawable
                if (drawable != null) {
                    result = renderWallpaper(drawable, targetWidth, targetHeight)
                }
            } catch (t: Throwable) {
                Log.w(tag, "Unable to read system wallpaper: ${t.message}")
            }

            val bitmap = result
            mainHandler.post {
                loading = false
                if (bitmap != null && width > 0 && height > 0) {
                    val previous = wallpaper
                    wallpaper = bitmap
                    if (previous != null && previous !== bitmap && !previous.isRecycled) {
                        previous.recycle()
                    }
                    invalidate()
                }
            }
        }
    }

    /** Draws the wallpaper center-cropped straight into a screen sized bitmap. */
    private fun renderWallpaper(drawable: Drawable, width: Int, height: Int): Bitmap {
        val sourceWidth = drawable.intrinsicWidth.takeIf { it > 0 } ?: width
        val sourceHeight = drawable.intrinsicHeight.takeIf { it > 0 } ?: height

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val scale = kotlin.math.max(
                width.toFloat() / sourceWidth,
                height.toFloat() / sourceHeight
        )
        val drawnWidth = (sourceWidth * scale).toInt().coerceAtLeast(1)
        val drawnHeight = (sourceHeight * scale).toInt().coerceAtLeast(1)
        val left = (width - drawnWidth) / 2
        val top = (height - drawnHeight) / 2

        drawable.setBounds(left, top, left + drawnWidth, top + drawnHeight)
        drawable.draw(canvas)
        return bitmap
    }
}
