package com.todol

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.todol.database.DatabaseRestore
import com.todol.database.MyDatabaseHelper
import com.todol.database.NoteAction
import com.todol.database.applyNoteAction
import com.todol.database.archiveCompletedNotes
import com.todol.database.moveCompletedNoteToBottom
import com.todol.database.moveNoteBetweenLists
import com.todol.database.noteTables
import com.todol.sync.TodolGitBackup
import org.eclipse.jgit.api.Git
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class NoteDataRegressionTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext

    @Test
    fun pinCompleteReopenPreserveOrderAndFields() {
        temporaryDb { db ->
            for (uid in listOf("a", "b", "c", "d")) add(db, uid, "同名", if (uid == "b") "1" else "0")
            // Restore/import can leave gaps in the list's row IDs.
            db.delete("SHORT", "uid = ?", arrayOf("c"))
            assertTrue(applyNoteAction(db, "SHORT", "b", NoteAction.PIN))
            assertEquals(listOf("b", "d", "a"), ordered(db))
            assertTrue(applyNoteAction(db, "SHORT", "b", NoteAction.COMPLETE))
            assertEquals(listOf("d", "a", "b"), ordered(db))
            val completed = queryDatabase(db, "SHORT").first { it.uid == "b" }
            assertEquals(1, completed.state)
            assertTrue(completed.endTime.isNotEmpty())
            assertEquals("1", completed.starCheck)
            assertEquals("/旧附件.png", completed.filePath)
            assertTrue(applyNoteAction(db, "SHORT", "b", NoteAction.REOPEN))
            assertEquals(listOf("b", "d", "a"), ordered(db))
            assertTrue(moveNoteBetweenLists(db, "SHORT", "b"))
            assertEquals(listOf("d", "a"), ordered(db))
            assertEquals("b", queryDatabase(db, "LONG").single().uid)
        }
    }

    @Test
    fun completionSavesStateBeforeMovingAndDoesNotMoveReopenedNotes() {
        temporaryDb { db ->
            add(db, "older", "前一条")
            add(db, "current", "刚完成")
            assertTrue(applyNoteAction(db, "SHORT", "current", NoteAction.COMPLETE, deferCompletionMove = true))
            val completed = queryDatabase(db, "SHORT").last()
            assertEquals("current", completed.uid)
            assertEquals(1, completed.state)
            assertTrue(completed.endTime.isNotEmpty())

            assertTrue(applyNoteAction(db, "SHORT", "current", NoteAction.REOPEN))
            assertEquals(false, moveCompletedNoteToBottom(db, "SHORT", "current"))
            assertEquals(listOf("current", "older"), ordered(db))

            assertTrue(applyNoteAction(db, "SHORT", "current", NoteAction.COMPLETE, deferCompletionMove = true))
            assertTrue(moveCompletedNoteToBottom(db, "SHORT", "current"))
            assertEquals(listOf("older", "current"), ordered(db))
        }
    }

    @Test
    fun midnightArchivesOnlyPastCompletionsAndKeepsHistory() {
        val day = LocalDate.of(2026, 12, 1)
        temporaryDb { db ->
            fun note(table: String, uid: String, end: String = "", child: Int = 0) {
                assertTrue(insertUser(db, table, uid, uid, if (end.isEmpty()) 0 else 1, "", child,
                    "2026_11_28_8_0", end, "", "/旧附件.png", "0", "1") != -1L)
            }
            val activeChildTable = "SON_2026_11_28_8_0_0_1"
            val archivedChildTable = "SON_2026_11_28_8_0_0_2"
            createSheetIfNotExists(db, activeChildTable)
            createSheetIfNotExists(db, archivedChildTable)
            note("SHORT", "completed", "2026_12_1_23_59")
            note("SHORT", "tomorrow", "2026_12_2_0_0")
            note("SHORT", activeChildTable, child = 1)
            note("LONG", archivedChildTable, "2026_12_1_21_0", child = 1)
            note("LONG", "older", "2026_11_30")
            note(activeChildTable, "completedChild", "2026_12_1_20_0")
            note(activeChildTable, "pendingChild")
            note(archivedChildTable, "historyChild", "2026_12_1_21_0")

            archiveCompletedNotes(db, day)
            assertEquals(listOf("completed", "tomorrow", activeChildTable), queryDatabase(db, "SHORT").map { it.uid })
            assertEquals(listOf("older"), queryDatabase(db, "_2026_11_30").map { it.uid })

            repeat(2) { archiveCompletedNotes(db, day.plusDays(1)) }
            assertEquals(listOf("tomorrow", activeChildTable), queryDatabase(db, "SHORT").map { it.uid })
            assertTrue(queryDatabase(db, "LONG").isEmpty())
            assertEquals(listOf("pendingChild"), queryDatabase(db, activeChildTable).map { it.uid })
            assertEquals(listOf("historyChild"), queryDatabase(db, archivedChildTable).map { it.uid })
            val history = queryDatabase(db, "_2026_12_1")
            assertEquals(setOf("completed", "completedChild", archivedChildTable), history.map { it.uid }.toSet())
            assertEquals(3, history.size)
            assertEquals("/旧附件.png", history.first { it.uid == "completed" }.filePath)
        }
    }

    @Test
    fun databaseMergePreservesHistoryAndLocalEdits() {
        temporaryDb { source ->
            temporaryDb { target ->
                add(source, "existing", "旧正文")
                add(target, "existing", "本机编辑")
                createSheetIfNotExists(source, "_2025_1_20")
                insertUser(source, "_2025_1_20", "finished", "历史正文", 1, "", 0,
                    "2025_1_19_8_0", "2025_1_20_8_0", "", "", "0", "1")
                insertStar(source, ShowInfo("2025_1_20_8_0", 1, "历史正文", "2025_1_19_8_0", 100, "", "", ""))
                val first = DatabaseRestore.merge(source, target)
                val repeat = DatabaseRestore.merge(source, target)
                assertEquals(DatabaseRestore.Outcome(1, 1, 1), first)
                assertEquals(DatabaseRestore.Outcome(0, 2, 0), repeat)
                assertEquals("本机编辑", queryDatabase(target, "SHORT").single().data)
                assertEquals("历史正文", queryDatabase(target, "_2025_1_20").single().data)
            }
        }
    }

    @Test
    fun importsFullSnapshotWhenProvided() {
        val devicePath = InstrumentationRegistry.getArguments().getString("snapshot") ?: return
        val snapshot = File(devicePath)
        SQLiteDatabase.openDatabase(snapshot.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { source ->
            val tables = source.noteTables()
            val noteCounts = tables.associateWith { count(source, it) }
            val favorites = count(source, "USER_STAR")
            temporaryDb { target ->
                val uri = Uri.fromFile(snapshot)
                val first = DatabaseRestore.importFile(context, target, uri)
                val second = DatabaseRestore.importFile(context, target, uri)
                assertEquals(DatabaseRestore.Outcome(noteCounts.values.sum(), 0, favorites), first)
                assertEquals(DatabaseRestore.Outcome(0, noteCounts.values.sum(), 0), second)
                assertEquals(noteCounts, target.noteTables().associateWith { count(target, it) })
                assertEquals(favorites, count(target, "USER_STAR"))
            }
        }
    }

    @Test
    fun androidRuntimeCanPushGitBackup() {
        val directory = File.createTempFile("todol-git-test-", null, context.cacheDir)
        check(directory.delete() && directory.mkdir())
        try {
            val remote = File(directory, "remote")
            Git.init().setBare(true).setDirectory(remote).call().use { git ->
                val note = mapOf("todol/phone/fixture.md" to "测试待办".toByteArray())
                assertTrue(TodolGitBackup.push(File(directory, "first"), remote.toURI().toString(), "main", null, note))
                assertEquals(false, TodolGitBackup.push(File(directory, "second"), remote.toURI().toString(), "main", null, note))
                assertTrue(git.repository.resolve("refs/heads/main") != null)
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun previousDaySnapshotDoesNotIncludeTodayEdit() {
        val folder = File(context.cacheDir, "daily-cutoff-test").apply { mkdirs() }
        val isolated = object : android.content.ContextWrapper(context) {
            override fun getNoBackupFilesDir(): File = folder
            override fun getSharedPreferences(name: String, mode: Int) =
                super.getSharedPreferences("daily-cutoff-test-$name", mode)
        }
        val config = com.todol.sync.GiteeConfig(isolated)
        val previous = java.time.LocalDate.of(2026, 11, 20)
        val today = previous.plusDays(1)
        try {
            config.save("example/temporary", "synthetic-test-token")
            config.startDailyTracking(previous)
            temporaryDb { db ->
                add(db, "fixture", "昨天的内容")
                com.todol.sync.DailyBackup.beforeChange(isolated, db, today)
                updateInputData(db, "SHORT", queryDatabase(db, "SHORT").single().id, "今天的改动")
                add(db, "today", "今天新增")
                val cutoff = com.todol.sync.DailyBackup.closedDay(isolated, db, previous, null, today, previous)
                assertEquals(previous, cutoff?.first)
                assertEquals(listOf("昨天的内容"), cutoff?.second?.get("SHORT")?.map { it.data })
                assertEquals(listOf("今天的改动", "今天新增"), queryDatabase(db, "SHORT").map { it.data })
            }
        } finally {
            config.clear()
            folder.deleteRecursively()
        }
    }
    @Test
    fun savedTokenKeepsAutomaticOnAndReceiptDetectsChangedNotes() {
        val folder = File(context.cacheDir, "backup-overview-test").apply { mkdirs() }
        val isolated = object : android.content.ContextWrapper(context) {
            override fun getNoBackupFilesDir(): File = folder
            override fun getSharedPreferences(name: String, mode: Int) =
                super.getSharedPreferences("backup-overview-test-$name", mode)
        }
        val cfg = com.todol.sync.GiteeConfig(isolated)
        val whenBackedUp = java.time.LocalDate.of(2026, 11, 21)
        try {
            cfg.save("example/backup-status", "synthetic-test-token")
            isolated.getSharedPreferences("todol_gitee", 0).edit().putBoolean("automatic", false).commit()
            val reopened = com.todol.sync.GiteeConfig(isolated)
            assertTrue(reopened.automatic)
            com.todol.sync.TodolSync.schedule(isolated)
            val jobs = isolated.getSystemService(android.app.job.JobScheduler::class.java)
            assertTrue(jobs.getPendingJob(com.todol.sync.TodolSync.JOB_ID) != null)
            temporaryDb { db ->
                add(db, "tracked", "上一版正文")
                val before = mapOf("SHORT" to queryDatabase(db, "SHORT"))
                val beforeReceipt = com.todol.sync.BackupReceipt.fingerprints(before)
                com.todol.sync.BackupReceipt.record(isolated, reopened.target(), whenBackedUp, before)
                assertTrue(File(folder, "todol-gitee-receipt.json").isFile)
                updateInputData(db, "SHORT", queryDatabase(db, "SHORT").single().id, "后来我修改了")
                val after = com.todol.sync.BackupReceipt.fingerprints(mapOf("SHORT" to queryDatabase(db, "SHORT")))
                assertTrue(beforeReceipt.getValue("tracked") != after.getValue("tracked"))
            }
        } finally {
            com.todol.sync.TodolSync.cancel(isolated)
            cfg.clear()
            folder.deleteRecursively()
        }
    }
    private fun count(db: SQLiteDatabase, table: String): Int =
        db.rawQuery("SELECT COUNT(*) FROM [$table]", null).use { cursor ->
            check(cursor.moveToFirst())
            cursor.getInt(0)
        }

    private fun ordered(db: SQLiteDatabase) = queryDatabase(db, "SHORT").asReversed().map { it.uid }

    private fun add(db: SQLiteDatabase, uid: String, text: String, star: String = "0") {
        check(insertUser(db, "SHORT", uid, text, 0, "", 0, "2025_1_19_8_0", "", "", "/旧附件.png", "0", star) != -1L)
    }

    private fun temporaryDb(action: (SQLiteDatabase) -> Unit) {
        val file = File.createTempFile("todol-test-", ".db", context.cacheDir)
        try {
            SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
                MyDatabaseHelper(context).onCreate(db)
                db.version = 1
                action(db)
            }
        } finally {
            SQLiteDatabase.deleteDatabase(file)
        }
    }
}
