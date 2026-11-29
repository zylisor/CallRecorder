package com.sakib.callrecorder

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File

/**
 * The photo and the name on the Profile screen.
 *
 * Both stay on this phone: the picked picture is copied into the app's own files folder and shrunk
 * to at most 512 px, and the name is a plain setting. Nothing is uploaded and no account is used.
 */
object Profile {
    private const val PHOTO = "profile_photo.jpg"
    private const val MAX = 512

    private fun file(ctx: Context) = File(ctx.filesDir, PHOTO)

    fun name(ctx: Context): String = Prefs(ctx).profileName

    fun setName(ctx: Context, value: String) {
        Prefs(ctx).profileName = value.trim()
        AppState.profileTick++
    }

    fun hasPhoto(ctx: Context): Boolean = file(ctx).exists()

    /** The photo for the screen; null when there is none, or it cannot be read. */
    fun photo(ctx: Context): ImageBitmap? {
        val f = file(ctx)
        if (!f.exists()) return null
        return try {
            BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap()
        } catch (t: Throwable) {
            null
        }
    }

    /**
     * Copies the picked picture into app storage, shrunk so a modern phone photo is not held in
     * memory at full size. Returns false when the picture cannot be read.
     */
    fun save(ctx: Context, uri: Uri): Boolean {
        val app = ctx.applicationContext
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            app.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= MAX && bounds.outHeight / (sample * 2) >= MAX) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val src = app.contentResolver.openInputStream(uri)
                ?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: return false
            val scale = MAX.toFloat() / maxOf(src.width, src.height, 1)
            val scaled = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    src,
                    (src.width * scale).toInt().coerceAtLeast(1),
                    (src.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                src
            }
            file(app).outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            if (scaled !== src) scaled.recycle()
            src.recycle()
            // The caller bumps AppState.profileTick on the main thread: this may run on a worker.
            true
        } catch (t: Throwable) {
            AppLog.d(app, "Profile: could not save the photo: " + t.javaClass.simpleName + " " + t.message)
            false
        }
    }

    fun clear(ctx: Context) {
        val app = ctx.applicationContext
        val f = file(app)
        if (f.exists()) f.delete()
        AppState.profileTick++
    }
}
