package com.todol.database

import android.content.Context
import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.core.database.sqlite.transaction
import com.todol.createSheetIfNotExists
import com.todol.insertStar
import com.todol.insertUser
import com.todol.queryDatabase
import com.todol.queryUserStar
import java.io.File
import java.time.LocalDate

private val childTable = Regex("SON_[0-9_]+")
private val archiveTable = Regex("_[0-9]{4}_[0-9]{1,2}_[0-9]{1,2}")

internal fun archiveDate(table: String): LocalDate? {
    if (!archiveTable.matches(table)) return null
    val (year, month, day) = table.drop(1).split('_').map(String::toInt)
    return runCatching { LocalDate.of(year, month, day) }.getOrNull()
}

internal fun SQLiteDatabase.noteTables(): List<String> {
    val names = mutableListOf<String>()
    rawQuery("SELECT name FROM sqlite_master WHERE type = 'table' ORDER BY name", null).use { cursor ->
        while (cursor.moveToNext()) {
            val name = cursor.getString(0)
            if (name == "SHORT" || name == "LONG" || childTable.matches(name) || archiveDate(name) != null) {
                names.add(name)
            }
        }
    }
    return names
}

internal object DatabaseRestore {
    data class Outcome(val added: Int, val existing: Int, val favorites: Int)

    fun importFile(context: Context, destination: SQLiteDatabase, document: Uri): Outcome {
        val staged = File.createTempFile("todol-import-", ".db", context.cacheDir)
        try {
            checkNotNull(context.contentResolver.openInputStream(document)).use { input ->
                staged.outputStream().use { input.copyTo(it) }
            }
            SQLiteDatabase.openDatabase(
                staged.absolutePath, null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
            ).use { source ->
                require(source.version == 1 && DatabaseUtils.stringForQuery(source, "PRAGMA integrity_check", null) == "ok")
                return merge(source, destination)
            }
        } finally {
            SQLiteDatabase.deleteDatabase(staged)
        }
    }

    fun merge(source: SQLiteDatabase, destination: SQLiteDatabase): Outcome {
        val tables = source.noteTables()
        require(tables.containsAll(listOf("SHORT", "LONG")))
        val imported = tables.associateWith { queryDatabase(source, it) }
        val favorites = queryUserStar(source)
        return destination.transaction {
            val currentTables = noteTables().toSet()
            val known = currentTables.flatMapTo(mutableSetOf()) { table ->
                queryDatabase(this, table).map { it.uid }
            }
            val validChildren = currentTables + tables
            for (table in tables) createSheetIfNotExists(this, table)
            var added = 0
            var existing = 0
            for ((table, rows) in imported) {
                for (note in rows) {
                    require(note.uid.isNotBlank())
                    if (!known.add(note.uid)) {
                        existing++
                        continue
                    }
                    require(note.child != 1 || (childTable.matches(note.uid) && note.uid in validChildren))
                    check(insertUser(
                        this, table, note.uid, note.data, note.state, note.remindTime, note.child,
                        note.startTime, note.endTime, note.place, note.filePath, note.dayCheck, note.starCheck
                    ) != -1L)
                    added++
                }
            }
            val knownFavorites = queryUserStar(this).toMutableSet()
            var addedFavorites = 0
            for (favorite in favorites) {
                if (knownFavorites.add(favorite)) {
                    check(insertStar(this, favorite) != -1L)
                    addedFavorites++
                }
            }
            Outcome(added, existing, addedFavorites)
        }
    }
}
