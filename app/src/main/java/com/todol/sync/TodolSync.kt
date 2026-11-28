package com.todol.sync

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.todol.database.MyDatabaseHelper
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

internal object TodolSync {
    private const val OLD_JOB_ID = 42007
    internal const val JOB_ID = 42008

    fun schedule(context: Context, afterRun: Boolean = false) {
        val jobs = context.getSystemService(JobScheduler::class.java)
        if (jobs.getPendingJob(OLD_JOB_ID) != null) jobs.cancel(OLD_JOB_ID)
        val config = GiteeConfig(context)
        if (!config.automatic || !config.hasToken || config.repository.isEmpty()) return
        if (!afterRun && jobs.getPendingJob(JOB_ID) != null) return
        val now = ZonedDateTime.now()
        val started = config.startDailyTracking(now.toLocalDate())
        val runAt = DailyBackup.runAt(now, started, config.coveredThrough, afterRun)
        val job = JobInfo.Builder(JOB_ID, ComponentName(context, TodolSyncJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setMinimumLatency(Duration.between(now, runAt).toMillis())
            .setBackoffCriteria(30 * 60_000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
            .setPersisted(true)
            .build()
        jobs.schedule(job)
    }

    fun cancel(context: Context) {
        val jobs = context.getSystemService(JobScheduler::class.java)
        jobs.cancel(OLD_JOB_ID)
        jobs.cancel(JOB_ID)
    }

    fun verifyAccess(context: Context) {
        val config = GiteeConfig(context)
        val target = config.target()
        privateBranch(target)
        config.confirmAccess(target)
    }

    fun errorMessage(failure: Throwable): String = failure.message?.takeIf {
        it in setOf("请先配置 Gitee 备份", "请使用私有仓库备份待办",
            "无法访问该 Gitee 仓库，请检查地址和令牌", "仓库正在更新，稍后可重试",
            "仓库拒绝写入，请检查令牌和分支权限", "备份路径有同名文件，请先在 Gitee 中移开该文件")
    } ?: "尚未完成，请检查网络和仓库权限后重试"

    @Synchronized
    fun backup(context: Context): String {
        val config = GiteeConfig(context)
        val target = config.target()
        val today = LocalDate.now()
        val rows = MyDatabaseHelper(context).use { DailyBackup.currentRows(it.writableDatabase) }
        val message = upload(context, target, today, rows)
        if (config.repository == target.repository && config.automatic) {
            // A manual upload includes today's data. Do not replace it with yesterday's state.
            config.cover(today.minusDays(1))
        }
        return message
    }

    @Synchronized
    fun backupDaily(context: Context): String? {
        val config = GiteeConfig(context)
        if (!config.automatic || !config.hasToken) return null
        val now = ZonedDateTime.now()
        val started = config.startDailyTracking(now.toLocalDate())
        val through = DailyBackup.dueThrough(now)
        val target = config.target()
        val captured = MyDatabaseHelper(context).use { helper ->
            DailyBackup.closedDay(context, helper.writableDatabase, started, config.coveredThrough,
                config.lastWriteDay ?: started, through)
        } ?: return null
        val (date, rows) = captured
        val message = upload(context, target, date, rows)
        if (config.repository == target.repository && config.automatic) config.cover(date)
        return message
    }

    private fun upload(context: Context, target: GiteeTarget, day: LocalDate, rows: Map<String, List<com.todol.User>>): String {
        val branch = privateBranch(target)
        val files = BackupDocuments.render(day, rows)
        val directory = File.createTempFile("todol-git-", null, context.cacheDir).apply {
            check(delete() && mkdir())
        }
        try {
            val credentials = UsernamePasswordCredentialsProvider("oauth2", target.token)
            val written = TodolGitBackup.push(directory, target.url, branch, credentials, files, target.installation)
            val config = GiteeConfig(context)
            if (config.repository == target.repository) {
                BackupReceipt.record(context, target, day, rows)
                config.confirmAccess(target)
            }
            val time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))
            return if (written) "$time · 已备份截至 $day" else "$time · 仓库已是最新"
        } finally {
            directory.deleteRecursively()
        }
    }

    private fun privateBranch(target: GiteeTarget): String {
        val url = URL("https://gitee.com/api/v5/repos/" + target.repository)
        val connection = url.openConnection() as HttpURLConnection
        return try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("Authorization", "Bearer " + target.token)
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "TODOL-Android")
            check(connection.responseCode == 200) { "无法访问该 Gitee 仓库，请检查地址和令牌" }
            val repo = connection.inputStream.bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
            check(repo.optBoolean("private", false)) { "请使用私有仓库备份待办" }
            repo.optString("default_branch").ifBlank { "master" }
        } finally {
            connection.disconnect()
        }
    }
}

class TodolSyncJob : JobService() {
    private var worker: Thread? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val config = GiteeConfig(this)
        if (!config.automatic || !config.hasToken) return false
        if (params.jobId != TodolSync.JOB_ID) {
            TodolSync.schedule(this)
            return false
        }
        worker = Thread {
            val result = runCatching { TodolSync.backupDaily(applicationContext) }
            if (!Thread.currentThread().isInterrupted) {
                result.getOrNull()?.let(config::status)
                result.exceptionOrNull()?.let { config.status("每日备份失败 · " + TodolSync.errorMessage(it)) }
                jobFinished(params, result.isFailure)
                if (result.isSuccess) {
                    Handler(Looper.getMainLooper()).postDelayed({ TodolSync.schedule(applicationContext, afterRun = true) }, 1_000)
                }
            }
        }.also(Thread::start)
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        worker?.interrupt()
        worker = null
        return GiteeConfig(this).automatic
    }
}