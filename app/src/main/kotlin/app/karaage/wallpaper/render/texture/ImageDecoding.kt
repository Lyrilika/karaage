package app.karaage.wallpaper.render.texture

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorSpace
import app.karaage.wallpaper.format.ApplePng
import java.io.File
import java.nio.ByteBuffer

object ImageDecoding {
    private const val MAX_SOURCE_PIXELS = 400_000_000L
    private const val MARGIN = 2
    private const val MAX_APPLE_PNG_BYTES = 60L * 1024 * 1024

    fun sampleSize(width: Int, height: Int, neededWidth: Float, neededHeight: Float, maxSide: Int): Int {
        var sample = 1
        while (width / (sample * 2) >= neededWidth && height / (sample * 2) >= neededHeight) sample *= 2
        while (width / sample > maxSide || height / sample > maxSide) sample *= 2
        return sample
    }

    private fun isApplePng(file: File): Boolean {
        if (file.length() > MAX_APPLE_PNG_BYTES) return false
        return file.inputStream().use { ApplePng.matches(it.readNBytes(32)) }
    }

    private fun decodeApplePng(file: File, maxSide: Int): Decoded? {
        val image = try {
            ApplePng.decode(file.readBytes())
        } catch (_: OutOfMemoryError) {
            null
        } ?: return null
        val full = Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888)
        full.copyPixelsFromBuffer(ByteBuffer.wrap(image.rgba))
        val longest = maxOf(image.width, image.height)
        if (longest <= maxSide) return Decoded(full, image.width, image.height)
        val scale = maxSide.toFloat() / longest
        val small = Bitmap.createScaledBitmap(
            full,
            (image.width * scale).toInt().coerceAtLeast(1),
            (image.height * scale).toInt().coerceAtLeast(1),
            true,
        )
        full.recycle()
        return Decoded(small, image.width, image.height)
    }

    fun trim(decoded: Decoded): Decoded {
        val bitmap = decoded.bitmap
        if (!bitmap.hasAlpha() || bitmap.config != Bitmap.Config.ARGB_8888) return decoded
        val w = bitmap.width
        val h = bitmap.height
        val row = IntArray(w)
        fun isEmpty(y: Int): Boolean {
            bitmap.getPixels(row, 0, w, 0, y, w, 1)
            return row.all { it == 0 }
        }
        var y0 = 0
        while (y0 < h && isEmpty(y0)) y0++
        if (y0 == h) return cut(decoded, intArrayOf(0, 0, 1, 1))
        var y1 = h
        while (isEmpty(y1 - 1)) y1--
        var x0 = w
        var x1 = 0
        for (y in y0 until y1) {
            if (x0 == 0 && x1 == w) break
            bitmap.getPixels(row, 0, w, 0, y, w, 1)
            var x = 0
            while (x < x0 && row[x] == 0) x++
            x0 = x
            x = w
            while (x > x1 && row[x - 1] == 0) x--
            x1 = x
        }
        x0 = maxOf(0, x0 - MARGIN)
        y0 = maxOf(0, y0 - MARGIN)
        x1 = minOf(w, x1 + MARGIN)
        y1 = minOf(h, y1 + MARGIN)
        if ((x1 - x0).toLong() * (y1 - y0) * 10 > w.toLong() * h * 9) return decoded
        return cut(decoded, intArrayOf(x0, y0, x1, y1))
    }

    fun cut(decoded: Decoded, box: IntArray): Decoded {
        val bitmap = decoded.bitmap
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        val small = Bitmap.createBitmap(bitmap, box[0], box[1], box[2] - box[0], box[3] - box[1])
        if (small !== bitmap) bitmap.recycle()
        val crop = floatArrayOf(box[0] / w, box[1] / h, box[2] / w, box[3] / h)
        return Decoded(small, decoded.sourceWidth, decoded.sourceHeight, crop, box)
    }

    class Decoded(
        val bitmap: Bitmap,
        val sourceWidth: Int,
        val sourceHeight: Int,
        val crop: FloatArray? = null,
        val box: IntArray? = null,
        val reduced: Boolean = bitmap.width < sourceWidth,
    )

    fun decode(file: File, neededWidth: Float, neededHeight: Float, maxSide: Int): Decoded? {
        if (isApplePng(file)) return decodeApplePng(file, maxSide)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0 || w.toLong() * h > MAX_SOURCE_PIXELS) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(w, h, neededWidth, neededHeight, maxSide)
            inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = try {
            BitmapFactory.decodeFile(file.path, options)
        } catch (_: OutOfMemoryError) {
            null
        } ?: return null
        return Decoded(bitmap, w, h)
    }
}
