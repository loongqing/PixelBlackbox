package top.niunaijun.blackboxa.view.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.util.Log
import android.view.View
import java.util.concurrent.Executors

/**
 * Full screen wallpaper backdrop for the launcher.
 *
 * The launcher keeps its own wallpaper copy in [LauncherWallpaperStore]: the system wallpaper is
 * imported once on first launch and never read again, so the launcher wallpaper is independent
 * from the device wallpaper. A hand made gradient is used when no copy is available, and a subtle
 * vertical scrim keeps white launcher text readable on bright wallpapers.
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

    private var gradient: LinearGradient? = null
    private var glow: RadialGradient? = null

    /** Incremented on every reload so an in-flight decode cannot replace a newer wallpaper. */
    private var loadGeneration = 0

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

    override fun onDetachedFromWindow() {
        loadGeneration++
        wallpaper?.recycle()
        wallpaper = null
        super.onDetachedFromWindow()
    }

    /**
     * Re-reads the app-private wallpaper. Called after the user picks a new in-app wallpaper.
     * This never talks to the system wallpaper.
     */
    fun reloadWallpaper() {
        loadGeneration++
        wallpaper?.recycle()
        wallpaper = null
        invalidate()
        loadWallpaper(width, height)
    }

    private fun loadWallpaper(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        val generation = ++loadGeneration
        val appContext = context.applicationContext
        val targetWidth = width
        val targetHeight = height

        executor.execute {
            LauncherWallpaperStore.ensureInitialized(appContext)
            val source = LauncherWallpaperStore.loadWallpaper(appContext)
            val bitmap = if (source != null) {
                try {
                    renderWallpaperBitmap(source, targetWidth, targetHeight)
                } catch (t: Throwable) {
                    Log.w(tag, "Unable to render the launcher wallpaper: ${t.message}")
                    null
                } finally {
                    source.recycle()
                }
            } else {
                null
            }

            mainHandler.post {
                if (generation != loadGeneration) {
                    bitmap?.recycle()
                    return@post
                }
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
}
