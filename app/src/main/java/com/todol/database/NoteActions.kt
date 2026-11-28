package com.todol.database

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.core.database.sqlite.transaction
import com.todol.User
import com.todol.insertUser
import com.todol.queryDatabase
import com.todol.updateEndTime
import com.todol.updateState
import java.time.LocalDateTime

internal enum class NoteAction { PIN, COMPLETE, REOPEN }

internal fun applyNoteAction(
    db: SQLiteDatabase, table: String, uid: String, action: NoteAction, deferCompletionMove: Boolean = false,
): Boolean =
    db.transaction {
        val rows = queryDatabase(this, table)
        val index = rows.indexOfFirst { it.uid == uid }
        if (index < 0 || rows[index].data.isEmpty()) return@transaction false
        val note = rows[index]
        if (action != NoteAction.PIN) {
            val completed = action == NoteAction.COMPLETE
            val now = LocalDateTime.now()
            val end = if (completed) {
                listOf(now.year, now.monthValue, now.dayOfMonth, now.hour, now.minute).joinToString("_")
            } else ""
            updateEndTime(this, table, note.id, end)
            updateState(this, table, note.id, if (completed) 1 else 0)
            if (completed && note.child == 1) {
                for (child in queryDatabase(this, note.uid)) {
                    updateState(this, note.uid, child.id, 1)
                    updateEndTime(this, note.uid, child.id, end)
                }
            }
        }
        if (action == NoteAction.COMPLETE && deferCompletionMove) return@transaction true
        val target = if (action == NoteAction.COMPLETE) 0 else rows.lastIndex
        if (index != target) moveRow(this, table, rows, index, target)
        true
    }

internal fun moveCompletedNoteToBottom(db: SQLiteDatabase, table: String, uid: String): Boolean =
    db.transaction {
        val rows = queryDatabase(this, table)
        val index = rows.indexOfFirst { it.uid == uid && it.state == 1 }
        if (index <= 0) return@transaction false
        moveRow(this, table, rows, index, 0)
        true
    }

private fun moveRow(db: SQLiteDatabase, table: String, rows: List<User>, from: Int, to: Int) {
    // The existing schema uses the row ID for ordering. Move the whole row, including its metadata.
    val temporaryId = rows.first().id.toLong() - 1
    fun updateId(old: Long, new: Long) {
        val id = ContentValues().apply { put("id", new) }
        check(db.update(table, id, "id = ?", arrayOf(old.toString())) == 1)
    }

    updateId(rows[from].id.toLong(), temporaryId)
    val step = if (to > from) 1 else -1
    var index = from
    while (index != to) {
        val next = index + step
        updateId(rows[next].id.toLong(), rows[index].id.toLong())
        index = next
    }
    updateId(temporaryId, rows[to].id.toLong())
}

internal fun moveNoteBetweenLists(db: SQLiteDatabase, source: String, uid: String): Boolean =
    db.transaction {
        val destination = when (source) {
            "SHORT" -> "LONG"
            "LONG" -> "SHORT"
            else -> return@transaction false
        }
        val note = queryDatabase(this, source).firstOrNull { it.uid == uid } ?: return@transaction false
        val result = insertUser(
            this, destination, note.uid, note.data, note.state, note.remindTime, note.child,
            note.startTime, note.endTime, note.place, note.filePath, note.dayCheck, note.starCheck
        )
        check(result != -1L)
        check(delete(source, "id = ?", arrayOf(note.id.toString())) == 1)
        true
    }
