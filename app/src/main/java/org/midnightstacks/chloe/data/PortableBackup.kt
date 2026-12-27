package org.midnightstacks.chloe.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class BackupPreview(val file: File, val createdAt: Long, val copies: Int, val loans: Int, val images: Int)

class PortableBackup(private val context: Context, private val db: LibraryDb) {
    private val tables = listOf("rooms", "bookcases", "works", "editions", "edition_works", "copies", "borrowers", "loans", "series", "series_memberships", "wishlist", "scan_sessions", "scan_items", "changes", "preferences", "lookup_suggestions", "sync_baselines", "sync_conflicts")
    private val coverDirectory get() = File(context.filesDir, "covers")

    private fun hash(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private suspend fun snapshotBytes(): ByteArray = db.withTransaction {
            val root = JSONObject().put("schema", 1).put("createdAt", System.currentTimeMillis())
            val database = db.openHelper.readableDatabase
            tables.forEach { table ->
                val rows = JSONArray()
                database.query("SELECT * FROM $table").use { cursor ->
                    while (cursor.moveToNext()) rows.put(cursorRow(cursor))
                }
                root.put(table, rows)
            }
            root.toString().toByteArray(Charsets.UTF_8)
    }

    suspend fun writeJson(output: OutputStream) = withContext(Dispatchers.IO) { output.use { it.write(snapshotBytes()) } }

    suspend fun writeCsv(output: OutputStream) = withContext(Dispatchers.IO) {
        fun cell(value: String): String {
            val safe = if (value.firstOrNull() in listOf('=', '+', '-', '@') || (value.isNotEmpty() && value.all(Char::isDigit))) "'$value" else value
            return "\"${safe.replace("\"", "\"\"")}\""
        }
        output.bufferedWriter(Charsets.UTF_8).use { writer ->
            writer.appendLine("Copy ID,Title,Author,ISBN-13,Format,Location,Status,Attributes")
            db.dao().activeBooks().first().forEach { book ->
                writer.appendLine(listOf(book.copyId, book.title, book.author, book.isbn13, book.format, book.borrowerName?.let { "On loan" } ?: book.caseName?.let { "${book.roomName} · $it" } ?: "Unassigned", "Active", book.attributes).joinToString(",") { cell(it) })
            }
        }
    }

    suspend fun write(output: OutputStream) = withContext(Dispatchers.IO) {
        val data = snapshotBytes()
        val manifest = JSONObject().put("format", "midnight-stacks-backup").put("version", 1).put("dataSha256", hash(data))
        val imageList = JSONArray()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("data.json")); zip.write(data); zip.closeEntry()
            coverDirectory.listFiles()?.filter { it.isFile && it.name.matches(Regex("[A-Za-z0-9._-]+")) }?.forEach { file ->
                val bytes = file.readBytes()
                imageList.put(JSONObject().put("name", file.name).put("sha256", hash(bytes)))
                zip.putNextEntry(ZipEntry("images/${file.name}")); zip.write(bytes); zip.closeEntry()
            }
            manifest.put("images", imageList)
            zip.putNextEntry(ZipEntry("manifest.json")); zip.write(manifest.toString().toByteArray(Charsets.UTF_8)); zip.closeEntry()
        }
    }

    private fun cursorRow(cursor: Cursor): JSONObject {
        val row = JSONObject()
        for (column in 0 until cursor.columnCount) {
            val value: Any = when (cursor.getType(column)) {
                Cursor.FIELD_TYPE_NULL -> JSONObject.NULL
                Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(column)
                Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(column)
                Cursor.FIELD_TYPE_BLOB -> throw IllegalStateException("Unexpected binary field")
                else -> cursor.getString(column)
            }
            val key = cursor.getColumnName(column)
            if (key == "coverUri" || key == "coverOverrideUri") {
                val path = if (value is String) Uri.parse(value).path else null
                val image = path?.let(::File)
                row.put(key, if (image != null && image.parentFile?.canonicalPath == coverDirectory.canonicalPath) "covers/${image.name}" else value)
            } else row.put(key, value)
        }
        return row
    }

    suspend fun prepare(input: InputStream): BackupPreview = withContext(Dispatchers.IO) {
        val file = File(context.cacheDir, "restore-${UUID.randomUUID()}.zip")
        input.use { source -> file.outputStream().use { source.copyTo(it) } }
        try {
            ZipFile(file).use { zip ->
                val entries = zip.entries().asSequence().toList()
                require(entries.size <= 10_000 && entries.all { it.name == "data.json" || it.name == "manifest.json" || it.name.matches(Regex("images/[A-Za-z0-9._-]+")) }) { "Unexpected archive path" }
                require(entries.distinctBy { it.name }.size == entries.size) { "Duplicate archive entry" }
                val manifest = JSONObject(readEntry(zip, "manifest.json", 1_000_000).toString(Charsets.UTF_8))
                require(manifest.getString("format") == "midnight-stacks-backup" && manifest.getInt("version") == 1) { "Unsupported backup format" }
                val dataBytes = readEntry(zip, "data.json", 100_000_000)
                require(hash(dataBytes) == manifest.getString("dataSha256")) { "Backup data is corrupted" }
                val data = JSONObject(dataBytes.toString(Charsets.UTF_8))
                require(data.getInt("schema") == 1 && tables.all { data.has(it) }) { "Missing backup records" }
                val images = manifest.getJSONArray("images")
                require(images.length() == entries.count { it.name.startsWith("images/") }) { "Missing cover files" }
                for (index in 0 until images.length()) {
                    val image = images.getJSONObject(index)
                    val name = image.getString("name")
                    require(name.matches(Regex("[A-Za-z0-9._-]+"))) { "Invalid cover filename" }
                    require(hash(readEntry(zip, "images/$name", 50_000_000)) == image.getString("sha256")) { "Cover file is corrupted" }
                }
                validateIds(data)
                BackupPreview(file, data.getLong("createdAt"), data.getJSONArray("copies").length(), data.getJSONArray("loans").length(), images.length())
            }
        } catch (error: Exception) { file.delete(); throw error }
    }

    private fun readEntry(zip: ZipFile, name: String, limit: Int): ByteArray {
        val entry = requireNotNull(zip.getEntry(name)) { "Missing $name" }
        require(!entry.isDirectory && entry.size <= limit) { "$name is too large" }
        return zip.getInputStream(entry).use { source ->
            val result = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = source.read(buffer)
                if (count < 0) break
                require(result.size() + count <= limit) { "$name is too large" }
                result.write(buffer, 0, count)
            }
            result.toByteArray()
        }
    }

    private fun validateIds(data: JSONObject) {
        tables.filter { it !in listOf("edition_works", "series_memberships") }.forEach { table ->
            val rows = data.getJSONArray(table)
            val seen = mutableSetOf<String>()
            for (i in 0 until rows.length()) {
                val row = rows.getJSONObject(i)
                val key = when (table) { "preferences", "sync_baselines", "sync_conflicts" -> "key"; "lookup_suggestions" -> "isbn13"; else -> "id" }
                val id = row.getString(key)
                require(id.isNotBlank() && seen.add(id)) { "Invalid or repeated ID in $table" }
            }
        }
    }

    suspend fun restore(preview: BackupPreview): File = withContext(Dispatchers.IO) {
        // A recovery copy is saved before any database or image is changed.
        val recovery = File(context.filesDir, "pre-restore-${System.currentTimeMillis()}.zip")
        write(recovery.outputStream())
        ZipFile(preview.file).use { zip ->
            val data = JSONObject(readEntry(zip, "data.json", 100_000_000).toString(Charsets.UTF_8))
            val imageNames = zip.entries().asSequence().map { it.name }.filter { it.startsWith("images/") }.toList()
            coverDirectory.mkdirs()
            imageNames.forEach { name ->
                val target = File(coverDirectory, name.substringAfter('/'))
                target.writeBytes(readEntry(zip, name, 50_000_000))
            }
            db.withTransaction {
                val database = db.openHelper.writableDatabase
                tables.asReversed().forEach { database.execSQL("DELETE FROM $it") }
                tables.forEach { table ->
                    val rows = data.getJSONArray(table)
                    for (i in 0 until rows.length()) {
                        val row = rows.getJSONObject(i)
                        val values = ContentValues()
                        row.keys().forEach { key ->
                            val raw = row.get(key)
                            val value = if ((key == "coverUri" || key == "coverOverrideUri") && raw is String && raw.startsWith("covers/")) File(coverDirectory, raw.substringAfter('/')).toURI().toString() else raw
                            when (value) {
                                JSONObject.NULL -> values.putNull(key)
                                is Int -> values.put(key, value)
                                is Long -> values.put(key, value)
                                is Double -> values.put(key, value)
                                is Boolean -> values.put(key, if (value) 1 else 0)
                                else -> values.put(key, value.toString())
                            }
                        }
                        require(database.insert(table, 0, values) != -1L) { "Invalid relationship in $table" }
                    }
                }
                database.execSQL("INSERT OR REPLACE INTO preferences (`key`, value) VALUES ('syncPaused', 'true')")
            }
        }
        preview.file.delete()
        recovery
    }
}
