package app.seethrough.mobile.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A picture copied into the app's cache, in a format every server can open. */
class Picture(val file: File, val mimeType: String, val title: String, val preview: Bitmap)

class UnreadablePictureException : IOException("not a picture this device can decode")

object PictureImporter {
    /** Larger pictures are scaled down. The model works at 1280 px, so this keeps ample detail. */
    private const val MAX_SIDE = 4096
    private const val PREVIEW_SIDE = 1280
    private val PASS_THROUGH = setOf("image/png", "image/jpeg", "image/webp")

    suspend fun import(context: Context, uri: Uri): Picture = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "pictures").apply { mkdirs() }
        dir.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - DAY_MS }?.forEach { it.delete() }

        val original = File(dir, UUID.randomUUID().toString())
        val input = context.contentResolver.openInputStream(uri) ?: throw UnreadablePictureException()
        input.use { from -> original.outputStream().use { from.copyTo(it) } }

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(original.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            original.delete()
            throw UnreadablePictureException()
        }
        val title = titleOf(context, uri)
        val turn = turnOf(original)
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        val preview = decode(original, longest, PREVIEW_SIDE, turn)

        val mimeType = bounds.outMimeType.orEmpty()
        if (mimeType in PASS_THROUGH && turn == null && longest <= MAX_SIDE) {
            Picture(original, mimeType, title, preview)
        } else {
            // Servers ignore EXIF rotation and cannot open HEIC, so hand them an upright PNG.
            val upright = File(dir, "${original.name}.png")
            decode(original, longest, MAX_SIDE, turn).let { bitmap ->
                upright.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            original.delete()
            Picture(upright, "image/png", title, preview)
        }
    }

    private fun decode(file: File, longest: Int, limit: Int, turn: Matrix?): Bitmap {
        val options = BitmapFactory.Options().apply {
            inSampleSize = 1
            while (longest / (inSampleSize * 2) >= limit) inSampleSize *= 2
        }
        val bitmap = BitmapFactory.decodeFile(file.path, options) ?: throw UnreadablePictureException()
        val scale = limit.toFloat() / maxOf(bitmap.width, bitmap.height)
        val matrix = Matrix().apply {
            if (scale < 1) postScale(scale, scale)
            if (turn != null) postConcat(turn)
        }
        if (matrix.isIdentity) return bitmap
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    /** The transform that puts the picture upright, or null if it already is. */
    private fun turnOf(file: File): Matrix? {
        val exif = runCatching { ExifInterface(file) }.getOrNull() ?: return null
        if (exif.rotationDegrees == 0 && !exif.isFlipped) return null
        return Matrix().apply {
            if (exif.isFlipped) postScale(-1f, 1f)
            postRotate(exif.rotationDegrees.toFloat())
        }
    }

    /** Pickers and share menus count PSDs among the pictures, so look inside. */
    suspend fun isPsd(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(uri)?.use { input -> "8BPS".all { it.code == input.read() } } ?: false
    }

    /** The file's name without its extension, or the date when the sender gives no usable one. */
    fun titleOf(context: Context, uri: Uri): String {
        val name = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull()?.substringBeforeLast('.')?.trim().orEmpty()
        // The photo picker hands out bare numbers instead of file names.
        return name.takeIf { n -> n.any { !it.isDigit() } } ?: defaultTitle()
    }

    fun defaultTitle(): String = SimpleDateFormat("M월 d일 HH:mm", Locale.KOREA).format(Date())

    private const val DAY_MS = 24 * 60 * 60 * 1000L
}
