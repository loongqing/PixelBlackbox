package top.niunaijun.blackboxa.view.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.LruCache
import android.widget.ImageView
import androidx.annotation.RequiresApi
import top.niunaijun.blackbox.BlackBoxCore
import java.util.concurrent.Executors

/**
 * Loads, masks and caches icons of sandbox apps.
 *
 * Sandbox apps are not installed on the device, so their icons come from the BlackBox package
 * manager using the [android.content.pm.ApplicationInfo] captured while listing them. Adaptive
 * icons are clipped to a rounded square so they look like Pixel launcher icons; legacy icons are
 * drawn as provided. Loading happens off the main thread and results are applied only when the
 * target view still shows the same app.
 */
object AppIconLoader {

    private const val TAG = "AppIconLoader"
    private const val ICON_CORNER_RATIO = 0.22f

    /** Icon cache capped by bytes so a full app drawer cannot exhaust the heap. */
    private val cache = object : LruCache<String, Bitmap>(maxCacheBytes()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private val executor = Executors.newFixedThreadPool(3) { runnable ->
        Thread(runnable, "blackbox-app-icon").apply { isDaemon = true }
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    private fun maxCacheBytes(): Int {
        val heapBytes = Runtime.getRuntime().maxMemory()
        val budget = (heapBytes / 16).toInt()
        return budget.coerceIn(6 * 1024 * 1024, 24 * 1024 * 1024)
    }

    fun cached(app: LauncherApp, sizePx: Int): Bitmap? = cache.get(cacheKey(app, sizePx))

    fun loadSync(context: Context, app: LauncherApp, sizePx: Int): Bitmap {
        val key = cacheKey(app, sizePx)
        cache.get(key)?.let { return it }
        val bitmap = render(context.applicationContext, app, sizePx)
        cache.put(key, bitmap)
        return bitmap
    }

    /** Warms the cache so the home screen and dock can be built without decoding on the main thread. */
    fun preload(context: Context, apps: List<LauncherApp>, sizePx: Int) {
        for (app in apps) {
            try {
                loadSync(context, app, sizePx)
            } catch (t: Throwable) {
                Log.w(TAG, "Unable to preload icon for ${app.packageName}: ${t.message}")
            }
        }
    }

    fun loadAsync(context: Context, app: LauncherApp, sizePx: Int, target: ImageView) {
        val key = cacheKey(app, sizePx)
        target.tag = key
        val cachedIcon = cache.get(key)
        if (cachedIcon != null) {
            target.setImageBitmap(cachedIcon)
            return
        }
        target.setImageDrawable(null)
        val appContext = context.applicationContext
        executor.execute {
            val bitmap = render(appContext, app, sizePx)
            mainHandler.post {
                if (target.tag == key) {
                    target.setImageBitmap(bitmap)
                }
            }
        }
    }

    private fun cacheKey(app: LauncherApp, sizePx: Int): String = "${app.key}@$sizePx"

    private fun render(context: Context, app: LauncherApp, sizePx: Int): Bitmap {
        val size = sizePx.coerceAtLeast(1)
        val drawable = loadDrawable(context, app)
                ?: return fallbackBitmap(app, size)
        return try {
            drawableToBitmap(drawable, size)
        } catch (t: Throwable) {
            fallbackBitmap(app, size)
        }
    }

    private fun loadDrawable(context: Context, app: LauncherApp): Drawable? {
        if (app.isSettings) {
            return try {
                context.packageManager.getApplicationIcon(context.packageName)
            } catch (t: Throwable) {
                null
            }
        }

        val info = app.applicationInfo
        if (info != null) {
            try {
                val icon = BlackBoxCore.getPackageManager().getApplicationIcon(info)
                if (icon != null) return icon
            } catch (t: Throwable) {
                Log.w(TAG, "Sandbox icon failed for ${app.packageName}: ${t.message}")
            }
        }
        // Last resort: the package may also be installed on the device.
        return try {
            context.packageManager.getApplicationIcon(app.packageName)
        } catch (t: Throwable) {
            null
        }
    }

    private fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            clipAdaptiveIcon(canvas, drawable, sizePx)
        }
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return bitmap
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun clipAdaptiveIcon(canvas: Canvas, drawable: Drawable, sizePx: Int) {
        if (drawable !is AdaptiveIconDrawable) return
        val radius = sizePx * ICON_CORNER_RATIO
        val path = Path().apply {
            addRoundRect(
                    0f,
                    0f,
                    sizePx.toFloat(),
                    sizePx.toFloat(),
                    radius,
                    radius,
                    Path.Direction.CW
            )
        }
        canvas.clipPath(path)
    }

    /** Neutral placeholder for apps whose icon cannot be read. */
    private fun fallbackBitmap(app: LauncherApp, sizePx: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val radius = sizePx * ICON_CORNER_RATIO
        val palette = intArrayOf(
                Color.parseColor("#5C6BC0"),
                Color.parseColor("#26A69A"),
                Color.parseColor("#EF6C00"),
                Color.parseColor("#8D6E63"),
                Color.parseColor("#7E57C2"),
                Color.parseColor("#00897B")
        )
        val color = palette[(app.key.hashCode() and Int.MAX_VALUE) % palette.size]
        paint.color = color
        canvas.drawRoundRect(
                RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()),
                radius,
                radius,
                paint
        )
        val letter = app.label.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
        paint.color = Color.WHITE
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        paint.textSize = sizePx * 0.44f
        val baseline = sizePx / 2f - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText(letter, sizePx / 2f, baseline, paint)
        return bitmap
    }
}
