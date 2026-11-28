package com.todol.sync

import android.content.Context
import android.util.AtomicFile
import com.todol.User
import com.todol.database.MyDatabaseHelper
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.Base64

internal object BackupReceipt {
    data class Overview(val total: Int, val backedUp: Int?, val success: ZonedDateTime?, val through: LocalDate?) {
        val pending: Int? get() = backedUp?.let { total - it }
    }

    @Synchronized
    fun record(context: Context, target: GiteeTarget, through: LocalDate, tables: Map<String, List<User>>) {
        val data = JSONObject()
            .put("repository", target.repository)
            .put("device", target.installation)
            .put("through", through.toString())
            .put("confirmed", ZonedDateTime.now().toString())
            .put("notes", JSONObject(fingerprints(tables)))
        val file = receiptFile(context)
        val output = file.startWrite()
        try {
            output.write(data.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(output)
        } catch (failure: Exception) {
            file.failWrite(output)
            throw failure
        }
    }

    fun overview(context: Context, repository: String, installation: String?): Overview {
        val current = MyDatabaseHelper(context).use { helper ->
            fingerprints(DailyBackup.currentRows(helper.writableDatabase))
        }
        if (repository.isBlank() || installation == null) return Overview(current.size, 0, null, null)
        val previous = runCatching {
            synchronized(this) { JSONObject(receiptFile(context).readFully().toString(Charsets.UTF_8)) }
        }.getOrNull()?.takeIf { it.optString("repository") == repository && it.optString("device") == installation }
        if (previous == null) return Overview(current.size, null, null, null)
        val confirmed = runCatching { ZonedDateTime.parse(previous.getString("confirmed")) }.getOrNull()
        val through = runCatching { LocalDate.parse(previous.getString("through")) }.getOrNull()
        val recorded = previous.optJSONObject("notes") ?: return Overview(current.size, null, confirmed, through)
        val matching = current.count { (uid, digest) -> recorded.optString(uid) == digest }
        return Overview(current.size, matching, confirmed, through)
    }

    internal fun fingerprints(tables: Map<String, List<User>>): Map<String, String> {
        val digest = MessageDigest.getInstance("SHA-256")
        val encoder = Base64.getEncoder().withoutPadding()
        return buildMap {
            for ((table, notes) in tables) {
                for (note in notes) {
                    if (note.data.isBlank()) continue
                    val activeTable = table == "SHORT" || table == "LONG" || table.startsWith("SON_")
                    if (note.state != 1 && !(note.state == 0 && activeTable)) continue
                    val content = JSONArray(listOf(table, note.state, note.data, note.startTime, note.endTime, note.child))
                    put(note.uid, encoder.encodeToString(digest.digest(content.toString().toByteArray(Charsets.UTF_8))))
                }
            }
        }
    }

    private fun receiptFile(context: Context) = AtomicFile(File(context.noBackupFilesDir, "todol-gitee-receipt.json"))
}