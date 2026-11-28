package com.todol.appearance

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import androidx.core.graphics.ColorUtils
import com.todol.R

internal enum class WindowArea { CONTENT, TOOLS, TRAY }

internal enum class InterfaceStyle(
    val key: String, val label: String, val description: String, val surfaceColor: Int,
) {
    CLASSIC("classic", "简洁", "原版待办区", 0xFFF2F7F5.toInt()),
    RETRO("retro", "复古", "手绘游戏羊皮纸，浅色纸面和折痕边角", 0xFFFAEFD4.toInt());

    val textColor: Int get() = Color.BLACK
    val subdued: Int get() = Color.GRAY

    fun background(context: Context, area: WindowArea, accent: Int): Drawable {
        if (this == CLASSIC) {
            return ColorDrawable(when (area) {
                WindowArea.CONTENT -> surfaceColor
                WindowArea.TOOLS -> ColorUtils.blendARGB(surfaceColor, accent, 0.16f)
                WindowArea.TRAY -> accent
            })
        }
        return ParchmentPanel(area, parchmentBitmap(context))
    }

    companion object {
        private const val PREF = "interfaceStyle"
        private var parchment: Bitmap? = null

        private fun parchmentBitmap(context: Context): Bitmap =
            parchment ?: BitmapFactory.decodeResource(context.resources, R.drawable.parchment_texture)
                .also { parchment = it }

        fun current(context: Context): InterfaceStyle = when (prefs(context).getString(PREF, null)) {
            "retro", "pixel" -> RETRO
            else -> CLASSIC
        }

        fun save(context: Context, style: InterfaceStyle) {
            prefs(context).edit().putString(PREF, style.key).apply()
        }

        private fun prefs(context: Context) = context.getSharedPreferences("myPrefs", Context.MODE_PRIVATE)
    }
}

private class ParchmentPanel(private val area: WindowArea, private val paper: Bitmap) : Drawable() {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val source = Rect()

    override fun onBoundsChange(bounds: Rect) {
        if (bounds.isEmpty) return
        // The two short bands sample the texture at the panel's scale to keep the folds visible.
        val bandHeight = (paper.width.toFloat() * bounds.height() / bounds.width())
            .toInt().coerceIn(1, paper.height)
        when (area) {
            WindowArea.CONTENT -> source.set(0, 0, paper.width, paper.height)
            WindowArea.TOOLS -> {
                val top = (paper.height - bandHeight) / 2
                source.set(0, top, paper.width, top + bandHeight)
            }
            WindowArea.TRAY -> source.set(0, paper.height - bandHeight, paper.width, paper.height)
        }
    }

    override fun draw(canvas: Canvas) {
        if (!bounds.isEmpty) canvas.drawBitmap(paper, source, bounds, paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Android")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
