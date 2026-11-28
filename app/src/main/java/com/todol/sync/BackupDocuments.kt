package com.todol.sync

import com.todol.User
import com.todol.database.archiveDate
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal object BackupDocuments {
    const val FINISHED_HEADER = "TODOL 已完成 · "
    const val NOW_HEADER = "TODOL 未完成 · "
    private val pathDate = DateTimeFormatter.ofPattern("uuuu_MM_dd", Locale.ROOT)
    private val displayTime = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
    private val displayDateTime = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm", Locale.ROOT)

    fun render(through: LocalDate, tables: Map<String, List<User>>): Map<String, ByteArray> = buildMap {
        val finished = tables.flatMap { (table, rows) ->
            rows.filter { it.state == 1 && it.data.isNotBlank() }.map { note ->
                val time = noteTime(note.endTime)
                Completed(time?.toLocalDate() ?: archiveDate(table), time, note.data)
            }
        }.groupBy { it.day }
        for ((day, notes) in finished) {
            val label = day?.toString() ?: "日期未知"
            val file = day?.format(pathDate) ?: "undated"
            val contents = buildString {
                appendLine(FINISHED_HEADER + label)
                for (note in notes.sortedWith(compareBy({ it.time == null }, { it.time }))) {
                    appendNote(note.time?.format(displayTime), note.text, "")
                }
            }
            put("finished/$file.txt", contents.toByteArray(Charsets.UTF_8))
        }

        val pending = buildString {
            appendLine(NOW_HEADER + through.toString())
            val seen = mutableSetOf<String>()
            fun list(table: String, indent: String) {
                for (note in tables[table].orEmpty().asReversed()) {
                    if (note.state != 0 || note.data.isBlank() || !seen.add(note.uid)) continue
                    appendNote(noteTime(note.startTime)?.format(displayDateTime), note.data, indent)
                    if (note.child == 1) list(note.uid, "$indent  ")
                }
            }
            appendLine()
            appendLine("短期待办")
            list("SHORT", "")
            appendLine()
            appendLine("长期待办")
            list("LONG", "")
            val remaining = tables.filterKeys { it.startsWith("SON_") }.filterValues { rows ->
                rows.any { it.state == 0 && it.data.isNotBlank() && it.uid !in seen }
            }
            if (remaining.isNotEmpty()) {
                appendLine()
                appendLine("其他未完成子待办")
                remaining.keys.forEach { list(it, "") }
            }
        }
        put("now/${through.format(pathDate)}.txt", pending.toByteArray(Charsets.UTF_8))
    }

    private data class Completed(val day: LocalDate?, val time: LocalDateTime?, val text: String)

    private fun noteTime(value: String): LocalDateTime? = runCatching {
        val fields = value.split('_').map(String::toInt)
        LocalDateTime.of(fields[0], fields[1], fields[2], fields[3], fields[4])
    }.getOrNull()

    private fun StringBuilder.appendNote(time: String?, text: String, indent: String) {
        append(indent).append("• ")
        if (time != null) append(time).append("  ")
        val lines = text.lineSequence().iterator()
        appendLine(lines.next())
        for (line in lines) append(indent).append("  ").appendLine(line)
    }
}