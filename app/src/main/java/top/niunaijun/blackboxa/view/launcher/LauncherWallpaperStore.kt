package top.niunaijun.blackboxa.view.launcher

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Owns the launcher wallpaper file.
 *
 * The system wallpaper is copied into app-private storage exactly once, the first time the
 * launcher runs. From then on the launcher only reads that copy, so changing the device wallpaper
 * no longer changes the launcher and picking a launcher wallpaper never writes to the system
 * wallpaper.
 *
 * All methods do file or bitmap work and must be called off the main thread.
 */
object LauncherWallpaperStore {

    private const val TAG = "LauncherWallpaperStore"
    private const val PREFS_NAME = "blackbox_launcher_wallpaper"
    private const val KEY_SYNCED = "system_wallpaper_synced"
    private const val FILE_NAME = "wallpaper.jpg"
    private const val JPEG_QUALITY = 92
    private const val MAX_SOURCE_SIDE = 2560

    /**
     * Copies the current system wallpaper into the private wallpaper file on the first call.
     * Later calls are no-ops, even if the system wallpaper changes or the copy failed.
     */
    @Synchronized
    fun ensureInitialized(context: Context) {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_SYNCED, false)) return

        // Mark first so a crash during the copy cannot make the launcher pick up a different
        // system wallpaper on the next start.
        prefs.edit().putBoolean(KEY_SYNCED, true).commit()
        if (wallpaperFile(appContext).isFile) return

        try {
            val bitmap = renderSystemWallpaper(appContext) ?: return
            try {
                writeBitmap(appContext, bitmap)
            } finally {
                bitmap.recycle()
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to import the system wallpaper: ${t.message}")
        }
    }

    /** Reads the stored launcher wallpaper, or null when the gradient fallback should be used. */
    fun loadWallpaper(context: Context): Bitmap? {
        val file = wallpaperFile(context)
        if (!file.isFile) return null
        return try {
            BitmapFactory.decodeFile(file.absolutePath)
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to read the launcher wallpaper: ${t.message}")
            null
        }
    }

    /** Copies an image picked by the user into the private wallpaper file. */
    @Synchronized
    fun saveFromUri(context: Context, uri: Uri): Boolean {
        val appContext = context.applicationContext
        val decoded = try {
            decodePickedImage(appContext, uri)
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to decode the picked wallpaper: ${t.message}")
            null
        } ?: return false

        val bitmap = scaleDown(decoded)
        if (bitmap !== decoded) decoded.recycle()
        return try {
            val saved = writeBitmap(appContext, bitmap)
            if (saved) {
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .putBoolean(KEY_SYNCED, true)
                        .apply()
            }
            saved
        } finally {
            bitmap.recycle()
        }
    }

    private fun wallpaperFile(context: Context): File {
        val dir = File(context.filesDir, "launcher")
        if (!dir.isDirectory) dir.mkdirs()
        return File(dir, FILE_NAME)
    }

    private fun writeBitmap(context: Context, bitmap: Bitmap): Boolean {
        val target = wallpaperFile(context)
        val temp = File(target.parentFile, "$FILE_NAME.tmp")
        return try {
            val compressed = FileOutputStream(temp).use { stream ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, stream)
            }
            if (!compressed) {
                temp.delete()
                return false
            }
            if (temp.renameTo(target)) {
                true
            } else {
                temp.copyTo(target, overwrite = true)
                temp.delete()
                true
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to save the launcher wallpaper: ${t.message}")
            temp.delete()
            false
        }
    }

    private fun renderSystemWallpaper(context: Context): Bitmap? {
        val drawable = WallpaperManager.getInstance(context).drawable ?: return null
        val width = context.resources.displayMetrics.widthPixels.coerceAtLeast(1)
        val height = context.resources.displayMetrics.heightPixels.coerceAtLeast(1)
        val sourceWidth = drawable.intrinsicWidth.takeIf { it > 0 } ?: width
        val sourceHeight = drawable.intrinsicHeight.takeIf { it > 0 } ?: height

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val scale = max(width.toFloat() / sourceWidth, height.toFloat() / sourceHeight)
        val drawnWidth = (sourceWidth * scale).roundToInt().coerceAtLeast(1)
        val drawnHeight = (sourceHeight * scale).roundToInt().coerceAtLeast(1)
        val left = (width - drawnWidth) / 2
        val top = (height - drawnHeight) / 2
        drawable.setBounds(left, top, left + drawnWidth, top + drawnHeight)
        drawable.draw(canvas)
        return bitmap
    }

    private fun decodePickedImage(context: Context, uri: Uri): Bitmap? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            decodeWithImageDecoder(context, uri)
        } else {
            decodeWithBitmapFactory(context, uri)
        }
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun decodeWithImageDecoder(context: Context, uri: Uri): Bitmap? {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
            val longest = max(info.size.width, info.size.height)
            if (longest > MAX_SOURCE_SIDE) {
                val scale = MAX_SOURCE_SIDE.toFloat() / longest
                decoder.setTargetSize(
                        (info.size.width * scale).roundToInt().coerceAtLeast(1),
                        (info.size.height * scale).roundToInt().coerceAtLeast(1)
                )
            }
        }
    }

    private fun decodeWithBitmapFactory(context: Context, uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        while (max(bounds.outWidth, bounds.outHeight) / sampleSize > MAX_SOURCE_SIDE) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        }
    }

    private fun scaleDown(source: Bitmap): Bitmap {
        val longest = max(source.width, source.height)
        if (longest <= MAX_SOURCE_SIDE) return source
        val scale = MAX_SOURCE_SIDE.toFloat() / longest
        val width = (source.width * scale).roundToInt().coerceAtLeast(1)
        val height = (source.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, width, height, true)
    }
}

/** Center-crops [source] into a screen sized bitmap; never returns a recycled source. */
internal fun renderWallpaperBitmap(source: Bitmap, width: Int, height: Int): Bitmap {
    val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    if (source.width <= 0 || source.height <= 0) return output

    val scale = max(width.toFloat() / source.width, height.toFloat() / source.height)
    val drawnWidth = (source.width * scale).roundToInt().coerceAtLeast(1)
    val drawnHeight = (source.height * scale).roundToInt().coerceAtLeast(1)
    val left = (width - drawnWidth) / 2
    val top = (height - drawnHeight) / 2
    val destination = Rect(left, top, left + drawnWidth, top + drawnHeight)
    Canvas(output).drawBitmap(source, null, destination, null)
    return output
}
