package com.todol.sync

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.todol.R

class GiteeSettingsActivity : AppCompatActivity() {
    private lateinit var config: GiteeConfig
    private lateinit var repository: EditText
    private lateinit var token: EditText
    private lateinit var automatic: Switch
    private lateinit var status: TextView
    private lateinit var save: Button
    private lateinit var backup: Button
    private lateinit var disconnect: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        config = GiteeConfig(this)
        val scroll = ScrollView(this)
        scroll.setBackgroundColor(color(R.color.todo_surface))
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(18), dp(24), dp(32))
        }
        scroll.addView(column)
        setContentView(scroll)

        column.addView(button("返回") { finish() })
        column.addView(label("Gitee 备份", 28, true))
        column.addView(label("已完成按完成日期归档，未完成按备份日期保存。", 15))
        column.addView(label("私有仓库", 14, true))
        repository = input("https://gitee.com/owner/repo", InputType.TYPE_TEXT_VARIATION_URI).apply {
            setText(config.repository)
        }
        column.addView(repository)
        column.addView(label("访问令牌", 14, true))
        token = input(
            if (config.hasToken) "已保存，留空沿用" else "输入有仓库写权限的令牌",
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
        )
        token.isSaveEnabled = false
        column.addView(token)
        automatic = Switch(this).apply {
            text = "每天中午 12 点自动备份"
            setTextColor(color(R.color.todo_ink))
            isChecked = config.automatic
            minHeight = dp(54)
        }
        column.addView(automatic)
        column.addView(label("备份截至前一天的记录。离线或系统延迟时，恢复后补备。", 14))
        status = label(config.lastStatus.ifEmpty { "尚未备份" }, 14)
        status.accessibilityLiveRegion = android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE
        column.addView(status)
        save = button("保存设置") { if (saveSettings()) status.text = "已保存设置" }
        backup = button("立即备份") { if (saveSettings()) backupNow() }
        disconnect = button("断开 Gitee") {
            config.clear()
            TodolSync.cancel(this)
            repository.text.clear()
            token.text.clear()
            token.hint = "输入有仓库写权限的令牌"
            automatic.isChecked = false
            status.text = "已断开 Gitee"
        }
        backup.backgroundTintList = ColorStateList.valueOf(color(R.color.todo_accent))
        backup.setTextColor(color(android.R.color.white))
        listOf(save, backup, disconnect).forEach(column::addView)
    }

    override fun onResume() {
        super.onResume()
        if (::status.isInitialized && config.lastStatus.isNotEmpty()) status.text = config.lastStatus
    }

    private fun saveSettings(): Boolean {
        return try {
            config.save(repository.text.toString(), token.text.toString(), automatic.isChecked)
            token.text.clear()
            token.hint = "已保存，留空沿用"
            if (automatic.isChecked) TodolSync.schedule(this) else TodolSync.cancel(this)
            true
        } catch (failure: IllegalArgumentException) {
            status.text = failure.message ?: "请检查设置"
            false
        } catch (_: Exception) {
            status.text = "无法保存设置，请重试"
            false
        }
    }

    private fun backupNow() {
        val context = applicationContext
        status.text = "正在备份到 Gitee…"
        listOf(save, backup, disconnect).forEach { it.isEnabled = false }
        Thread {
            val message = try {
                TodolSync.backup(context)
            } catch (failure: IllegalStateException) {
                failure.message?.takeIf {
                    it in setOf("请先配置 Gitee 备份", "请使用私有仓库备份待办",
                        "无法访问该 Gitee 仓库，请检查地址和令牌", "仓库正在更新，稍后可重试",
                        "仓库拒绝写入，请检查令牌和分支权限", "备份路径有同名文件，请先在 Gitee 中移开该文件")
                } ?: "备份未完成，请检查网络和仓库权限后重试"
            } catch (_: Exception) {
                "备份未完成，请检查网络和仓库权限后重试"
            }
            config.status(message)
            runOnUiThread {
                if (!isDestroyed) {
                    status.text = message
                    listOf(save, backup, disconnect).forEach { it.isEnabled = true }
                }
            }
        }.start()
    }

    private fun color(id: Int) = ContextCompat.getColor(this, id)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun label(value: String, size: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(color(if (bold) R.color.todo_ink else R.color.todo_muted))
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(10), 0, dp(7))
    }

    private fun input(placeholder: String, variation: Int) = EditText(this).apply {
        hint = placeholder
        inputType = InputType.TYPE_CLASS_TEXT or variation
        isSingleLine = true
        setTextColor(color(R.color.todo_ink))
        setHintTextColor(color(R.color.todo_muted))
        setBackgroundResource(R.drawable.todo_note_background)
        setPadding(dp(12), 0, dp(12), 0)
        minHeight = dp(48)
    }

    private fun button(value: String, action: () -> Unit) = Button(this).apply {
        text = value
        isAllCaps = false
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50))
        setOnClickListener { action() }
    }
}
