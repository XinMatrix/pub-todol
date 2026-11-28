package com.todol.appearance

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import androidx.core.graphics.ColorUtils

internal enum class WindowArea { CONTENT, TOOLS, TRAY }

internal enum class InterfaceStyle(
    val key: String, val label: String, val description: String, val surfaceColor: Int,
) {
    CLASSIC("classic", "简洁", "原版待办区", 0xFFF2F7F5.toInt()),
    RETRO("retro", "复古", "素色纸面，边角纹理", 0xFFF7F2E8.toInt());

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
        return RetroPanel(area, surfaceColor, accent, context.resources.displayMetrics.density)
    }

    companion object {
        private const val PREF = "interfaceStyle"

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

private class RetroPanel(
    private val area: WindowArea, paper: Int, accent: Int, private val density: Float,
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fill = when (area) {
        WindowArea.CONTENT -> paper
        WindowArea.TOOLS -> ColorUtils.blendARGB(paper, accent, 0.17f)
        WindowArea.TRAY -> ColorUtils.blendARGB(paper, accent, 0.65f)
    }
    private val trim = ColorUtils.blendARGB(fill, ColorUtils.blendARGB(accent, Color.BLACK, 0.2f), 0.55f)
    private var drawableAlpha = 255

    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty) return
        paint.color = fill
        paint.alpha = drawableAlpha
        canvas.drawRect(bounds, paint)
        paint.color = trim
        paint.alpha = drawableAlpha
        val inset = 7f * density
        val length = minOf(13f * density, bounds.width() * 0.08f, bounds.height() * 0.32f)
        if (length <= 0 || bounds.height() < inset * 2) return
        fun corner(x: Float, y: Float, dx: Int, dy: Int) {
            canvas.save()
            canvas.translate(x, y)
            canvas.scale(dx.toFloat(), dy.toFloat())
            val stroke = density
            canvas.drawRect(0f, 0f, length, stroke, paint)
            canvas.drawRect(0f, 0f, stroke, length, paint)
            canvas.drawRect(3 * stroke, 3 * stroke, 5 * stroke, 5 * stroke, paint)
            canvas.restore()
        }
        val left = bounds.left + inset
        val right = bounds.right - inset
        val top = bounds.top + inset
        val bottom = bounds.bottom - inset
        if (area != WindowArea.TRAY) {
            corner(left, top, 1, 1)
            corner(right, top, -1, 1)
        }
        if (area != WindowArea.TOOLS) {
            corner(left, bottom, 1, -1)
            corner(right, bottom, -1, -1)
        }
    }

    override fun setAlpha(alpha: Int) {
        drawableAlpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Android")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}