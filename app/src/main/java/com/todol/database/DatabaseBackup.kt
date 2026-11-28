package com.todol.database

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

object DatabaseBackup {
    private const val MIME_TYPE = "application/octet-stream"
    private val fileTimestamp = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS", Locale.ROOT)

    fun fileName(): String = "TODOL_DATABASE_${LocalDateTime.now().format(fileTimestamp)}.db"

    fun export(context: Context, database: SQLiteDatabase, document: Uri?): String {
        val snapshot = File.createTempFile("todol-database-", ".db", context.cacheDir)
        try {
            createSnapshot(database, snapshot)
            if (document != null) {
                writeSnapshot(context, snapshot, document)
                return "已保存到你选择的位置"
            }
            check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            return "已保存到\n${publishToDownloads(context, snapshot)}"
        } catch (exception: Exception) {
            if (document != null) {
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, document) }
            }
            throw exception
        } finally {
            SQLiteDatabase.deleteDatabase(snapshot)
        }
    }

    internal fun createSnapshot(database: SQLiteDatabase, snapshot: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            database.execSQL("VACUUM INTO ?", arrayOf(snapshot.absolutePath))
        } else {
            copyLegacyDatabase(database, snapshot)
        }
        SQLiteDatabase.openDatabase(
            snapshot.absolutePath, null,
            SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
        ).use { copy ->
            check(DatabaseUtils.stringForQuery(copy, "PRAGMA quick_check", null) == "ok") {
                "SQLite snapshot failed verification"
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun publishToDownloads(context: Context, snapshot: File): String {
        val resolver = context.contentResolver
        val folder = "${Environment.DIRECTORY_DOWNLOADS}/TODOL_SP_DATA"
        val name = fileName()
        val pending = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, MIME_TYPE)
            put(MediaStore.Downloads.RELATIVE_PATH, folder)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, pending)) {
            "Could not create the Downloads entry"
        }
        try {
            writeSnapshot(context, snapshot, uri)
            val ready = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            check(resolver.update(uri, ready, null, null) == 1) {
                "Could not publish the database backup"
            }
        } catch (exception: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw exception
        }
        return "$folder/$name"
    }

    private fun writeSnapshot(context: Context, snapshot: File, uri: Uri) {
        val output = checkNotNull(context.contentResolver.openOutputStream(uri, "w")) {
            "Could not open the backup destination"
        }
        output.use { destination -> snapshot.inputStream().use { it.copyTo(destination) } }
    }

    // Android 9 and 10 can ship SQLite versions without VACUUM INTO.
    private fun copyLegacyDatabase(source: SQLiteDatabase, snapshot: File) {
        SQLiteDatabase.openDatabase(
            snapshot.absolutePath, null,
            SQLiteDatabase.CREATE_IF_NECESSARY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
        ).use { target ->
            source.beginTransactionNonExclusive()
            try {
                target.beginTransaction()
                try {
                    val schemas = mutableListOf<Triple<String, String, String>>()
                    source.rawQuery(
                        "SELECT type, name, sql FROM sqlite_master " +
                            "WHERE sql IS NOT NULL AND name NOT GLOB 'sqlite_*'",
                        null,
                    ).use { cursor ->
                        while (cursor.moveToNext()) {
                            schemas.add(Triple(cursor.getString(0), cursor.getString(1), cursor.getString(2)))
                        }
                    }
                    for ((type, name, sql) in schemas) {
                        if (type == "table") {
                            target.execSQL(sql)
                            copyRows(source, target, name)
                        }
                    }
                    if (DatabaseUtils.longForQuery(
                            source, "SELECT count(*) FROM sqlite_master WHERE name = 'sqlite_sequence'", null,
                        ) > 0
                    ) {
                        target.delete("sqlite_sequence", null, null)
                        copyRows(source, target, "sqlite_sequence")
                    }
                    for ((type, _, sql) in schemas) {
                        if (type != "table") target.execSQL(sql)
                    }
                    target.version = source.version
                    target.setTransactionSuccessful()
                } finally {
                    target.endTransaction()
                }
                source.setTransactionSuccessful()
            } finally {
                source.endTransaction()
            }
        }
    }

    private fun copyRows(source: SQLiteDatabase, target: SQLiteDatabase, tableName: String) {
        val quotedTableName = "\"" + tableName.replace("\"", "\"\"") + "\""
        source.rawQuery("SELECT * FROM $quotedTableName", null).use { cursor ->
            val columns = cursor.columnNames
            while (cursor.moveToNext()) {
                val values = ContentValues(columns.size)
                for ((index, name) in columns.withIndex()) {
                    when (cursor.getType(index)) {
                        Cursor.FIELD_TYPE_NULL -> values.putNull(name)
                        Cursor.FIELD_TYPE_INTEGER -> values.put(name, cursor.getLong(index))
                        Cursor.FIELD_TYPE_FLOAT -> values.put(name, cursor.getDouble(index))
                        Cursor.FIELD_TYPE_STRING -> values.put(name, cursor.getString(index))
                        Cursor.FIELD_TYPE_BLOB -> values.put(name, cursor.getBlob(index))
                    }
                }
                target.insertOrThrow(quotedTableName, null, values)
            }
        }
    }
}
