package com.todol.sync

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.core.database.sqlite.transaction
import com.todol.User
import com.todol.database.DatabaseBackup
import com.todol.database.noteTables
import com.todol.queryDatabase
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

internal object DailyBackup {
    fun dueThrough(now: ZonedDateTime): LocalDate =
        now.toLocalDate().minusDays(if (now.toLocalTime() < LocalTime.NOON) 2 else 1)

    fun runAt(now: ZonedDateTime, started: LocalDate, covered: LocalDate?, defer: Boolean): ZonedDateTime {
        val due = dueThrough(now)
        val firstOutstanding = if (covered == null) started else maxOf(started, covered.plusDays(1))
        if (!defer && firstOutstanding <= due) return now
        return maxOf(firstOutstanding, due.plusDays(1)).plusDays(1).atTime(LocalTime.NOON).atZone(now.zone)
    }

    @Synchronized
    fun beforeChange(context: Context, db: SQLiteDatabase, today: LocalDate = LocalDate.now()) {
        val config = GiteeConfig(context)
        if (!config.automatic || !config.hasToken) return
        val started = config.startDailyTracking(today)
        if (config.lastWriteDay == today) return
        val previous = today.minusDays(1)
        if (previous >= started && config.coveredThrough?.let { it >= previous } != true) {
            runCatching { freeze(context, db, previous) }.onFailure {
                config.status("昨日备份快照暂未保存，请检查存储空间")
            }
        }
        config.recordChange(today)
    }

    @Synchronized
    fun closedDay(
        context: Context, db: SQLiteDatabase, started: LocalDate, covered: LocalDate?,
        lastWrite: LocalDate, through: LocalDate,
    ): Pair<LocalDate, Map<String, List<User>>>? {
        val first = if (covered == null) started else maxOf(started, covered.plusDays(1))
        if (first > through) return null
        if (lastWrite <= through) freeze(context, db, through)
        val (day, file) = storedSnapshots(context)
            .filter { (day, _) -> day in first..through }
            .maxByOrNull { it.first } ?: return null
        val rows = SQLiteDatabase.openDatabase(
            file.absolutePath, null, SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
        ).use { copy -> copy.noteTables().associateWith { queryDatabase(copy, it) } }
        return day to rows
    }

    fun currentRows(db: SQLiteDatabase): Map<String, List<User>> =
        db.transaction(exclusive = false) { noteTables().associateWith { queryDatabase(this, it) } }

    private fun directory(context: Context) = File(context.noBackupFilesDir, "todol-daily-backup")

    private fun storedSnapshots(context: Context): List<Pair<LocalDate, File>> =
        directory(context).listFiles().orEmpty().mapNotNull { file ->
            if (!file.isFile || file.extension != "db") return@mapNotNull null
            runCatching { LocalDate.parse(file.nameWithoutExtension) }.getOrNull()?.let { it to file }
        }

    private fun freeze(context: Context, db: SQLiteDatabase, day: LocalDate) {
        val directory = directory(context)
        check(directory.isDirectory || directory.mkdirs())
        val destination = File(directory, "$day.db")
        if (destination.isFile) return
        val temporary = File.createTempFile("snapshot-", ".tmp", directory)
        try {
            DatabaseBackup.createSnapshot(db, temporary)
            check(temporary.renameTo(destination))
        } finally {
            SQLiteDatabase.deleteDatabase(temporary)
        }
        // Keep both cutoffs that could still be due before or after the next noon.
        storedSnapshots(context).sortedByDescending { it.first }.drop(2).forEach { (_, file) -> file.delete() }
    }
}