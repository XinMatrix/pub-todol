package com.todol.sync

import com.todol.User
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class DailyBackupTest {
    private val day = LocalDate.parse("2026-11-20")
    private val zone = ZoneId.of("Asia/Shanghai")

    @Test
    fun uploadTargetsYesterdayAtMidnight() {
        val evening = day.atTime(23, 59).atZone(zone)
        val midnight = day.plusDays(1).atStartOfDay(zone)
        assertEquals(day.minusDays(1), DailyBackup.dueThrough(evening))
        assertEquals(day, DailyBackup.dueThrough(midnight))
        assertEquals(midnight, DailyBackup.runAt(evening, day, null, false))
        assertEquals(midnight, DailyBackup.runAt(midnight, day, null, false))
        assertEquals(midnight.plusDays(1), DailyBackup.runAt(midnight, day, day, true))
        assertEquals(midnight.plusDays(1), DailyBackup.runAt(midnight, day, day, false))
    }

    @Test
    fun documentsSeparateCompletedAndPendingAndSortByCompletionTime() {
        val late = note("later", "18:20任务", "2026_11_20_18_20")
        val early = note("early", "早一点完成", "2026_11_20_8_30")
        val previous = note("old", "更早的历史", "2026_11_19_20_0")
        val pending = note("pending", "未完成的正文\n还有一行", "")
        val files = BackupDocuments.render(day, mapOf("SHORT" to listOf(late, pending), "_2026_11_20" to listOf(early, previous)))
        assertEquals(setOf("finished/2026_11_19.txt", "finished/2026_11_20.txt", "now/2026_11_20.txt"), files.keys)
        val completed = files.getValue("finished/2026_11_20.txt").toString(Charsets.UTF_8)
        assertTrue(completed.indexOf("08:30") in 0 until completed.indexOf("18:20"))
        assertFalse(completed.contains("未完成的正文"))
        val active = files.getValue("now/2026_11_20.txt").toString(Charsets.UTF_8)
        assertTrue(active.contains("未完成的正文\n  还有一行"))
        assertFalse(active.contains("早一点完成"))
    }

    private fun note(uid: String, text: String, end: String) = User(
        1, uid, text, if (end.isEmpty()) 0 else 1, "", 0, "2026_11_19_8_0", end, "", "", "0", "0",
    )
}