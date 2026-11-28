package com.todol.appearance

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import com.todol.R
import com.todol.mainPage.activity.THEME_INDEX

class ThemePickerActivity : AppCompatActivity() {
    private lateinit var surface: CardView
    private lateinit var content: TextView
    private lateinit var tools: TextView
    private lateinit var tray: TextView
    private lateinit var apply: Button
    private lateinit var selected: InterfaceStyle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val previous = InterfaceStyle.current(this)
        selected = InterfaceStyle.values().firstOrNull { it.key == savedInstanceState?.getString("selected") } ?: previous
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(10))
            setBackgroundColor(getColor(R.color.todo_surface))
        }
        setContentView(page)
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(button("返回") { finish() }, LinearLayout.LayoutParams(dp(72), dp(44)))
            addView(label("界面主题", 25f, true))
        }
        page.addView(header)

        val scroll = ScrollView(this).apply { isFillViewport = true }
        page.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(10), 0, dp(6))
        }
        scroll.addView(column)
        surface = CardView(this).apply { cardElevation = dp(2).toFloat() }
        column.addView(surface, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val preview = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        surface.addView(preview)
        content = label("□  写完今天的计划\n☑  整理资料", 16f).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, dp(16), 0)
        }
        tools = label("添加      复制      粘贴", 16f).apply { gravity = Gravity.CENTER }
        tray = label("已完成", 13f).apply { gravity = Gravity.CENTER }
        preview.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(107)))
        preview.addView(tools, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(34)))
        preview.addView(tray, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)))

        val choices = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        column.addView(choices)
        val optionIds = InterfaceStyle.values().associateWith { View.generateViewId() }
        for ((style, id) in optionIds) {
            val option = RadioButton(this).apply {
                this.id = id
                text = style.label + "\n" + style.description
                minHeight = dp(55)
                textSize = 15f
                setTextColor(getColor(R.color.todo_ink))
                buttonTintList = ColorStateList.valueOf(getColor(R.color.todo_accent))
                setPadding(dp(4), dp(4), 0, dp(4))
            }
            choices.addView(option, RadioGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        apply = button("应用主题") {
            InterfaceStyle.save(this, selected)
            setResult(RESULT_OK)
            finish()
        }.apply {
            backgroundTintList = ColorStateList.valueOf(getColor(R.color.todo_accent))
            setTextColor(getColor(android.R.color.white))
        }
        page.addView(apply, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)))
        choices.check(optionIds.getValue(selected))
        choices.setOnCheckedChangeListener { _, id ->
            selected = optionIds.entries.firstOrNull { it.value == id }?.key ?: previous
            renderPreview(previous)
        }
        renderPreview(previous)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("selected", selected.key)
        super.onSaveInstanceState(outState)
    }

    private fun renderPreview(previous: InterfaceStyle) {
        val accent = getColor(accentColor(THEME_INDEX))
        surface.radius = selected.corner * resources.displayMetrics.density
        content.background = selected.background(this, WindowArea.CONTENT, accent)
        tools.background = selected.background(this, WindowArea.TOOLS, accent)
        tray.background = selected.background(this, WindowArea.TRAY, accent)
        content.setTextColor(selected.textColor)
        tools.setTextColor(selected.accent(accent))
        tray.setTextColor(selected.subdued)
        for (element in listOf(content, tools, tray)) element.typeface = selected.typeface
        apply.isEnabled = selected != previous
    }

    private fun label(value: String, size: Float, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(getColor(R.color.todo_ink))
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun button(value: String, action: () -> Unit) = Button(this).apply {
        text = value
        isAllCaps = false
        setOnClickListener { action() }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
}

internal fun accentColor(theme: Int): Int = when (theme) {
    0 -> R.color.redFirstColor
    1 -> R.color.orangeFirstColor
    2 -> R.color.yellowFirstColor
    3 -> R.color.greenFirstColor
    4 -> R.color.cyanFirstColor
    5 -> R.color.blueFirstColor
    6 -> R.color.purpleFirstColor
    else -> R.color.darkFirstColor
}