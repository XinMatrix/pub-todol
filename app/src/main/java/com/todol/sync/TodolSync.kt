package com.todol.sync

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.core.database.sqlite.transaction
import com.todol.database.MyDatabaseHelper
import com.todol.database.noteTables
import com.todol.queryDatabase
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicLong

internal object TodolSync {
    private const val JOB_ID = 42007
    internal val revision = AtomicLong()

    fun schedule(context: Context) {
        val config = GiteeConfig(context)
        if (!config.automatic || !config.hasToken || config.repository.isEmpty()) return
        revision.incrementAndGet()
        val jobs = context.getSystemService(JobScheduler::class.java)
        if (jobs.getPendingJob(JOB_ID) != null) return
        val job = JobInfo.Builder(JOB_ID, ComponentName(context, TodolSyncJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setMinimumLatency(30_000)
            .setBackoffCriteria(60_000, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
            .setPersisted(true)
            .build()
        jobs.schedule(job)
    }

    fun cancel(context: Context) {
        context.getSystemService(JobScheduler::class.java).cancel(JOB_ID)
    }

    @Synchronized
    fun backup(context: Context): String {
        val target = GiteeConfig(context).target()
        val branch = privateBranch(target)
        val files = snapshot(context, target.installation)
        val directory = java.io.File.createTempFile("todol-git-", null, context.cacheDir).apply {
            check(delete() && mkdir())
        }
        try {
            val credentials = UsernamePasswordCredentialsProvider("oauth2", target.token)
            val written = TodolGitBackup.push(directory, target.url, branch, credentials, files)
            val time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))
            return if (written) "$time · 已备份 " + files.size + " 条" else "$time · 仓库已是最新"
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

    private fun snapshot(context: Context, installation: String): Map<String, ByteArray> {
        val rows = MyDatabaseHelper(context).use { helper ->
            helper.writableDatabase.transaction(exclusive = false) {
                noteTables().associateWith { queryDatabase(this, it) }
            }
        }
        val files = linkedMapOf<String, ByteArray>()
        val digest = MessageDigest.getInstance("SHA-256")
        val hex = "0123456789abcdef"
        for ((table, notes) in rows) {
            for (note in notes) {
                if (note.data.isBlank()) continue
                val hash = digest.digest(note.uid.toByteArray(Charsets.UTF_8))
                val key = buildString(hash.size * 2) {
                    for (byte in hash) {
                        val value = byte.toInt() and 0xff
                        append(hex[value shr 4])
                        append(hex[value and 0x0f])
                    }
                }
                val path = "todol/$installation/${key.take(2)}/$key.md"
                val markdown = buildString {
                    appendLine(if (note.state == 1) "# 已完成" else "# 未完成")
                    appendLine()
                    appendLine("- 列表 " + table)
                    appendLine("- 创建 " + note.startTime)
                    if (note.endTime.isNotEmpty()) appendLine("- 完成 " + note.endTime)
                    appendLine()
                    note.data.lineSequence().forEach { appendLine("    " + it) }
                }
                files[path] = markdown.toByteArray(Charsets.UTF_8)
            }
        }
        return files
    }
}

class TodolSyncJob : JobService() {
    private var worker: Thread? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val config = GiteeConfig(this)
        if (!config.automatic || !config.hasToken) return false
        val startRevision = TodolSync.revision.get()
        worker = Thread {
            val result = runCatching { TodolSync.backup(applicationContext) }
            if (!Thread.currentThread().isInterrupted) {
                config.status(result.getOrElse { "自动备份失败，稍后重试" })
                jobFinished(params, result.isFailure)
                if (result.isSuccess && TodolSync.revision.get() != startRevision) {
                    Handler(Looper.getMainLooper()).postDelayed({ TodolSync.schedule(applicationContext) }, 1_000)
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
