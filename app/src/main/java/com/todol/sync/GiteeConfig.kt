package com.todol.sync

import android.content.Context
import java.time.LocalDate
import java.util.UUID

internal data class GiteeTarget(val repository: String, val token: String, val installation: String) {
    val url: String get() = "https://gitee.com/" + repository + ".git"
}

internal class GiteeConfig(context: Context) {
    private val encryption = LocalSecret("todol-gitee-key")
    private val prefs = context.getSharedPreferences("todol_gitee", Context.MODE_PRIVATE)
    val repository: String get() = prefs.getString("repository", "").orEmpty()
    val automatic: Boolean get() = hasToken && repository.isNotEmpty()
    val hasToken: Boolean get() = prefs.contains("token")
    val installation: String? get() = prefs.getString("installation", null)
    val verified: Boolean get() = automatic && prefs.getString("verifiedRepository", null) == repository
    val lastStatus: String get() = prefs.getString("lastStatus", "").orEmpty()

    fun observe(listener: android.content.SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.registerOnSharedPreferenceChangeListener(listener)

    fun stopObserving(listener: android.content.SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.unregisterOnSharedPreferenceChangeListener(listener)

    fun confirmAccess(target: GiteeTarget) {
        if (target.repository == repository) prefs.edit().putString("verifiedRepository", repository).apply()
    }

    val lastWriteDay: LocalDate? get() = date("dailyWrite")
    val coveredThrough: LocalDate? get() = date("dailyCovered")

    fun startDailyTracking(today: LocalDate): LocalDate {
        date("dailyStart")?.let { return it }
        prefs.edit().putString("dailyStart", today.toString())
            .putString("dailyWrite", today.toString()).commit()
        return today
    }

    fun recordChange(today: LocalDate) {
        prefs.edit().putString("dailyWrite", today.toString()).commit()
    }

    fun cover(through: LocalDate) {
        if (coveredThrough?.let { it >= through } == true) return
        prefs.edit().putString("dailyCovered", through.toString()).commit()
    }

    private fun date(key: String): LocalDate? =
        prefs.getString(key, null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    fun status(message: String) {
        prefs.edit().putString("lastStatus", message).apply()
    }

    fun save(address: String, token: String) {
        val repo = address.trim().removePrefix("https://gitee.com/").trimEnd('/').removeSuffix(".git")
        require(Regex("[A-Za-z0-9][A-Za-z0-9_.-]*/[A-Za-z0-9][A-Za-z0-9_.-]*").matches(repo)) {
            "请输入 Gitee 仓库地址，例如 owner/repo"
        }
        val secret = token.trim()
        require(secret.isNotEmpty() || repository == repo && hasToken) { "请填写该仓库的访问令牌" }
        val edit = prefs.edit().putString("repository", repo).remove("automatic")
        if (repository != repo) edit.remove("lastStatus").remove("verifiedRepository")
        if (!automatic || repository != repo) {
            edit.remove("dailyStart").remove("dailyWrite").remove("dailyCovered")
        }
        if (!prefs.contains("installation")) edit.putString("installation", UUID.randomUUID().toString())
        if (secret.isNotEmpty()) edit.putString("token", encryption.encrypt(secret)).remove("verifiedRepository")
        check(edit.commit()) { "无法保存设置" }
    }

    fun target(): GiteeTarget {
        val token = prefs.getString("token", null) ?: error("请先配置 Gitee 备份")
        val installation = prefs.getString("installation", null) ?: error("请重新保存 Gitee 设置")
        return GiteeTarget(repository, encryption.decrypt(token), installation)
    }

    fun clear() {
        // Keep the installation ID so reconnecting the same repo updates the same note paths.
        prefs.edit().remove("repository").remove("token").remove("lastStatus")
            .remove("dailyStart").remove("dailyWrite").remove("dailyCovered")
            .remove("automatic").remove("verifiedRepository").apply()
    }
}
