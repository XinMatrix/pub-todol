package com.todol.appearance

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import androidx.core.graphics.ColorUtils

internal enum class WindowArea { CONTENT, TOOLS, TRAY }

internal enum class InterfaceStyle(
    val key: String, val label: String, val description: String, val surfaceColor: Int,
) {
    CLASSIC("classic", "简洁", "原版待办区", 0xFFF2F7F5.toInt()),
    RETRO("retro", "复古", "暖色羊皮纸，轻微做旧的边角", 0xFFFAEFD4.toInt());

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
        WindowArea.TOOLS -> ColorUtils.blendARGB(ColorUtils.blendARGB(paper, 0xFFD3A96B.toInt(), 0.25f), accent, 0.08f)
        WindowArea.TRAY -> ColorUtils.blendARGB(ColorUtils.blendARGB(paper, 0xFFC59152.toInt(), 0.38f), accent, 0.12f)
    }
    private var corners = emptyList<Corner>()
    private var drawableAlpha = 255

    private data class Corner(
        val x: Float, val y: Float, val dx: Int, val dy: Int,
        val shadedArea: RectF, val stain: RadialGradient,
    )

    override fun onBoundsChange(bounds: Rect) {
        if (bounds.isEmpty) {
            corners = emptyList()
            return
        }

        val radius = minOf(62f * density, bounds.width() / 4f, bounds.height() * 0.9f)
        fun corner(x: Float, y: Float, dx: Int, dy: Int): Corner {
            val endX = x + dx * radius
            val endY = y + dy * radius
            return Corner(
                x, y, dx, dy,
                RectF(minOf(x, endX), minOf(y, endY), maxOf(x, endX), maxOf(y, endY)),
                RadialGradient(
                    x, y, radius,
                    intArrayOf(0x997B4B25.toInt(), 0x388D582F, 0x008D582F),
                    floatArrayOf(0f, 0.46f, 1f), Shader.TileMode.CLAMP,
                ),
            )
        }

        val left = bounds.left.toFloat()
        val right = bounds.right.toFloat()
        val top = bounds.top.toFloat()
        val bottom = bounds.bottom.toFloat()
        corners = buildList {
            if (area != WindowArea.TRAY) {
                add(corner(left, top, 1, 1))
                add(corner(right, top, -1, 1))
            }
            if (area != WindowArea.TOOLS) {
                add(corner(left, bottom, 1, -1))
                add(corner(right, bottom, -1, -1))
            }
        }
    }

    override fun draw(canvas: Canvas) {
        paint.color = fill
        paint.alpha = drawableAlpha
        canvas.drawRect(bounds, paint)
        for (corner in corners) {
            paint.color = Color.WHITE
            paint.alpha = drawableAlpha
            paint.shader = corner.stain
            canvas.drawRect(corner.shadedArea, paint)
            paint.shader = null

            // A few short fibers near the corner give the shading a paper texture.
            paint.color = 0xFF6F4829.toInt()
            paint.alpha = drawableAlpha * 46 / 255
            paint.strokeWidth = density * 0.65f
            val scale = minOf(density, corner.shadedArea.height() / 36f)
            for (index in 0 until 10) {
                val x = corner.x + corner.dx * (4 + (index * 13) % 33) * scale
                val y = corner.y + corner.dy * (3 + (index * 7) % 24) * scale
                val endX = x + corner.dx * (1 + index % 3) * scale
                val endY = y + corner.dy * (index % 2) * scale
                canvas.drawLine(x, y, endX, endY, paint)
            }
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
