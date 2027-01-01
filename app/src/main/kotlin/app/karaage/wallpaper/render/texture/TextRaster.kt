package app.karaage.wallpaper.render.texture

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import app.karaage.wallpaper.scene.TextSpec

object TextRaster {
    private const val MAX_SIDE = 4096f

    fun draw(text: TextSpec, width: Float, height: Float, scale: Float): Bitmap {
        val s = minOf(scale, MAX_SIDE / maxOf(width, height, 1f))
        val w = maxOf(1, (width * s).toInt())
        val h = maxOf(1, (height * s).toInt())
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val name = text.font.lowercase()
        val bold = listOf("bold", "heavy", "black", "semibold").any { it in name }
        val italic = "italic" in name || "oblique" in name
        val family = if ("mono" in name || "courier" in name || "menlo" in name) Typeface.MONOSPACE else Typeface.SANS_SERIF
        val style = (if (bold) Typeface.BOLD else 0) or (if (italic) Typeface.ITALIC else 0)
        val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
            textSize = text.size * s
            typeface = Typeface.create(family, style)
            color = Color.argb(text.color[3], text.color[0], text.color[1], text.color[2])
        }
        val alignment = when (text.alignment) {
            "center" -> Layout.Alignment.ALIGN_CENTER
            "right" -> Layout.Alignment.ALIGN_OPPOSITE
            else -> Layout.Alignment.ALIGN_NORMAL
        }
        val layout = StaticLayout.Builder.obtain(text.text, 0, text.text.length, paint, w)
            .setAlignment(alignment)
            .setIncludePad(false)
            .setMaxLines(if (text.wrapped) Int.MAX_VALUE else 1)
            .build()
        layout.draw(Canvas(bitmap))
        return bitmap
    }
}
