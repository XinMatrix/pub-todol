package com.todol.sync

import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.todol.R
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

class GiteeSettingsActivity : AppCompatActivity() {
    private lateinit var config: GiteeConfig
    private lateinit var repository: EditText
    private lateinit var token: EditText
    private lateinit var completion: TextView
    private lateinit var counts: TextView
    private lateinit var timetable: TextView
    private lateinit var status: TextView
    private lateinit var save: Button
    private lateinit var backup: Button
    private lateinit var disconnect: Button
    private var refreshId = 0
    private val dateTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    private val deferredRefresh = Runnable { refreshOverview() }
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key in setOf("lastStatus", "dailyStart", "dailyCovered", "verifiedRepository")) {
            status.removeCallbacks(deferredRefresh)
            status.postDelayed(deferredRefresh, 200)
        }
    }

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

        val overview = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(5), dp(14), dp(10))
            setBackgroundResource(R.drawable.todo_note_background)
        }
        column.addView(overview)
        completion = label("正在核对备份状态…", 17, true)
        counts = label("正在统计本机待办…", 15)
        timetable = label("", 14)
        status = label(config.lastStatus, 14).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        listOf(completion, counts, timetable, status).forEach(overview::addView)
        column.addView(label("已完成按完成日期归档，未完成按备份日期保存。待办会即时写入本机。", 14))

        column.addView(label("Gitee 私有仓库", 14, true))
        repository = input("https://gitee.com/owner/repo", InputType.TYPE_TEXT_VARIATION_URI).apply {
            setText(config.repository)
        }
        column.addView(repository)
        column.addView(label("访问令牌", 14, true))
        token = input(
            if (config.hasToken) "已保存，留空沿用" else "输入有仓库写权限的令牌",
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
        ).apply { isSaveEnabled = false }
        column.addView(token)
        save = button("保存并验证访问") {
            if (saveSettings()) runBackupAction("正在验证仓库访问…") {
                TodolSync.verifyAccess(applicationContext)
                "仓库访问已验证。已安排每日自动备份。"
            }
        }
        backup = button("立即备份") {
            if (saveSettings()) runBackupAction("正在备份到 Gitee…") { TodolSync.backup(applicationContext) }
        }
        disconnect = button("断开 Gitee") {
            config.clear()
            TodolSync.cancel(this)
            repository.text.clear()
            token.text.clear()
            token.hint = "输入有仓库写权限的令牌"
            refreshOverview()
        }
        backup.backgroundTintList = ColorStateList.valueOf(color(R.color.todo_accent))
        backup.setTextColor(color(android.R.color.white))
        listOf(save, backup, disconnect).forEach(column::addView)
    }

    override fun onStart() {
        super.onStart()
        config.observe(listener)
        TodolSync.schedule(this)
        refreshOverview()
    }

    override fun onStop() {
        config.stopObserving(listener)
        status.removeCallbacks(deferredRefresh)
        refreshId++
        super.onStop()
    }

    private fun refreshOverview() {
        val request = ++refreshId
        val currentRepository = config.repository
        val currentDevice = config.installation
        val configured = config.automatic
        val local = applicationContext
        val now = ZonedDateTime.now()
        timetable.text = if (configured) {
            val first = config.startDailyTracking(now.toLocalDate())
            val next = DailyBackup.runAt(now, first, config.coveredThrough, false)
            val nextLine = if (next == now) "已到计划时间，等待联网或系统执行"
                else "下次计划 ${next.format(dateTime)}"
            "每天本地时间中午 12 点，备份截至前一天\n$nextLine"
        } else {
            "配置并验证仓库后，每天本地时间中午 12 点自动备份"
        }
        if (save.isEnabled) status.text = config.lastStatus.ifBlank {
            if (configured && !config.verified) "令牌已保存，尚待验证仓库访问" else ""
        }
        Thread {
            val details = runCatching { BackupReceipt.overview(local, currentRepository, currentDevice) }.getOrNull()
            runOnUiThread {
                if (request != refreshId || isDestroyed) return@runOnUiThread
                completion.text = when {
                    details?.success != null -> "已备份 · ${details.success.withZoneSameInstant(now.zone).format(dateTime)}"
                    !configured -> "尚未配置 Gitee"
                    else -> "尚无本版确认的备份"
                }
                counts.text = when {
                    details == null -> "暂时无法读取本机条数"
                    details.backedUp == null -> "本机 ${details.total} 条\n已备份和待备份条数将在成功备份后核对"
                    else -> buildString {
                        append("本机 ${details.total} 条 · 已备份 ${details.backedUp} 条 · 待备份 ${details.pending} 条")
                        details.through?.let { append("\n上次备份范围截至 ").append(it) }
                        if ((details.pending ?: 0) > 0) append("\n待备份包含新增和修改过的待办。")
                    }
                }
            }
        }.start()
    }

    private fun saveSettings(): Boolean {
        return try {
            config.save(repository.text.toString(), token.text.toString())
            token.text.clear()
            token.hint = "已保存，留空沿用"
            TodolSync.schedule(this)
            true
        } catch (failure: IllegalArgumentException) {
            status.text = failure.message ?: "请检查设置"
            false
        } catch (_: Exception) {
            status.text = "无法保存设置，请重试"
            false
        }
    }

    private fun runBackupAction(progress: String, action: () -> String) {
        status.text = progress
        listOf(save, backup, disconnect).forEach { it.isEnabled = false }
        Thread {
            val message = runCatching(action).getOrElse { TodolSync.errorMessage(it) }
            config.status(message)
            runOnUiThread {
                if (!isDestroyed) {
                    listOf(save, backup, disconnect).forEach { it.isEnabled = true }
                    refreshOverview()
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
        setPadding(0, dp(8), 0, dp(6))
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