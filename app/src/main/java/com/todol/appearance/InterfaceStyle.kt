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
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import androidx.core.graphics.ColorUtils
import com.todol.R
import kotlin.math.roundToInt

internal enum class WindowArea(val artwork: Int) {
    CONTENT(R.drawable.theme_content_art),
    TOOLS(R.drawable.theme_tools_art),
    TRAY(R.drawable.theme_tray_art),
}

internal enum class InterfaceStyle(
    val key: String, val label: String, val description: String, val tile: Int,
    private val backdrop: Int, private val ink: Int, private val light: Int, val corner: Float,
) {
    CLASSIC("classic", "简洁", "浅底、原版线条", -1, 0xFFF2F7F5.toInt(), 0xFF172D32.toInt(), 0xFF166B5A.toInt(), 20f),
    PIXEL("pixel", "像素游戏", "方角、复古网格", -1, 0xFF1F1730.toInt(), 0xFFFFEDDA.toInt(), 0xFFE8ACFF.toInt(), 0f),
    ORBIT("orbit", "星轨控制台", "轨道底图、冷光仪表、星芒托盘", 0, 0xFF071625.toInt(), 0xFFE7F5FF.toInt(), 0xFF9BE4FF.toInt(), 9f),
    WINTER("winter", "圣诞冬夜", "落雪松林、红木面板、金灯托盘", 1, 0xFF10251E.toInt(), 0xFFFFF4DE.toInt(), 0xFFF7D8A3.toInt(), 16f),
    CREST("crest", "蓝金竞技场", "蓝晶底纹、雕刻黄铜、徽记托盘", 2, 0xFF141A2E.toInt(), 0xFFFFF0D2.toInt(), 0xFFF5CA81.toInt(), 8f),
    TERMINAL("terminal", "矩阵终端", "绿色符号雨、CRT 条纹、霓虹托盘", 3, 0xFF07190F.toInt(), 0xFFD4FCE4.toInt(), 0xFF74F2A4.toInt(), 3f);

    val surfaceColor: Int get() = backdrop
    val textColor: Int get() = ink
    val subdued: Int get() = ColorUtils.blendARGB(ink, backdrop, 0.28f)
    val typeface: Typeface
        get() = when (this) {
            PIXEL, TERMINAL -> Typeface.MONOSPACE
            CREST -> Typeface.SERIF
            else -> Typeface.DEFAULT
        }

    fun accent(chosenColor: Int): Int = ColorUtils.blendARGB(light, chosenColor, 0.15f)
    fun background(context: Context, area: WindowArea, accent: Int): Drawable =
        Material(this, area, backdrop, this.accent(accent), if (tile >= 0) Art.bitmap(context, area) else null)

    fun completion(accent: Int): Drawable =
        GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(Color.TRANSPARENT, ColorUtils.setAlphaComponent(this.accent(accent), 165), Color.TRANSPARENT),
        )

    companion object {
        private const val PREF = "interfaceStyle"
        fun current(context: Context): InterfaceStyle {
            val selected = prefs(context).getString(PREF, null)
            return values().firstOrNull { it.key == selected } ?: CLASSIC
        }

        fun save(context: Context, style: InterfaceStyle) {
            prefs(context).edit().putString(PREF, style.key).apply()
        }

        private fun prefs(context: Context) = context.getSharedPreferences("myPrefs", Context.MODE_PRIVATE)
    }
}

private object Art {
    private val images = mutableMapOf<WindowArea, Bitmap>()
    fun bitmap(context: Context, area: WindowArea): Bitmap =
        images.getOrPut(area) {
            val options = BitmapFactory.Options().apply { inSampleSize = 2 }
            BitmapFactory.decodeResource(context.resources, area.artwork, options)
        }
}

private class Material(
    private val style: InterfaceStyle,
    private val area: WindowArea,
    private val backdrop: Int,
    private val accent: Int,
    private val bitmap: Bitmap?,
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val source = Rect()
    private val target = RectF()

    override fun onBoundsChange(bounds: Rect) {
        target.set(bounds)
        val art = bitmap ?: return
        if (bounds.isEmpty) return
        val tileWidth = art.width / 2
        val tileHeight = art.height / 2
        val x = style.tile % 2 * tileWidth
        val y = style.tile / 2 * tileHeight
        if (area != WindowArea.CONTENT) {
            source.set(x + 2, y + tileHeight / 5, x + tileWidth - 2, y + tileHeight * 4 / 5)
            return
        }
        val ratio = bounds.width().toFloat() / bounds.height()
        val width = minOf(tileWidth - 4, ((tileHeight - 4) * ratio).roundToInt()).coerceAtLeast(1)
        val height = minOf(tileHeight - 4, ((tileWidth - 4) / ratio).roundToInt()).coerceAtLeast(1)
        val left = x + (tileWidth - width) / 2
        val top = y + (tileHeight - height) / 2
        source.set(left, top, left + width, top + height)
    }

    override fun draw(canvas: Canvas) {
        paint.color = backdrop
        canvas.drawRect(target, paint)
        if (bitmap != null) {
            paint.alpha = when (area) {
                WindowArea.CONTENT -> 85
                WindowArea.TOOLS -> 185
                WindowArea.TRAY -> 212
            }
            canvas.drawBitmap(bitmap, source, target, paint)
        } else if (style == InterfaceStyle.PIXEL) {
            val step = (bounds.width() / 32).coerceAtLeast(5)
            paint.color = ColorUtils.setAlphaComponent(accent, if (area == WindowArea.CONTENT) 19 else 51)
            for (i in 0 until bounds.width() step step) {
                val x = target.left + i
                val y = target.top + if (i / step % 2 == 0) 3 else 7
                canvas.drawRect(x, y, x + step / 2, y + step / 3, paint)
                if (area == WindowArea.TOOLS) canvas.drawRect(x, target.bottom - 5, x + step / 2, target.bottom - 2, paint)
            }
        }
        if (area != WindowArea.CONTENT && style != InterfaceStyle.CLASSIC) {
            paint.color = ColorUtils.setAlphaComponent(accent, 138)
            canvas.drawRect(target.left, target.top, target.right, target.top + 1.3f, paint)
        }
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Android")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}