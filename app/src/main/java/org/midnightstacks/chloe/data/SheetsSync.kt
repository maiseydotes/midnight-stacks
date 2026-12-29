package org.midnightstacks.chloe.data

import android.content.ContentValues
import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

data class SyncOutcome(val uploaded: Int, val downloaded: Int, val unresolved: Int)

class SheetsSync(private val context: Context, private val db: LibraryDb, private val portable: PortableBackup, private val drive: GoogleDriveBackups, private val client: GoogleSheetsClient = GoogleSheetsClient()) {
    private val dao = db.dao()
    companion object { private val syncLock = Mutex() }

    suspend fun createNew(token: String): String {
        drive.verifyAccount(token)
        require(dao.preferenceNow("googleSheetId") == null) { "A spreadsheet is already connected" }
        val id = client.createBare(token)
        dao.putPreference(Preference("googleSheetId", id)) // Retain an incomplete creation for safe retry.
        dao.putPreference(Preference("sheetSetup", "pending"))
        client.initialize(token, id)
        dao.putPreference(Preference("sheetSetup", "ready"))
        sync(token)
        return id
    }

    suspend fun reconnect(token: String, id: String) {
        drive.verifyAccount(token)
        require(id.matches(Regex("[A-Za-z0-9_-]+"))) { "Invalid spreadsheet ID" }
        client.read(token, id) // Verify all tabs and headers before changing the connection.
        dao.putPreference(Preference("googleSheetId", id))
        dao.putPreference(Preference("sheetSetup", "ready"))
        dao.putPreference(Preference("syncPaused", "false"))
        sync(token)
    }

    suspend fun retrySetup(token: String) {
        drive.verifyAccount(token)
        require(dao.preferenceNow("sheetSetup")?.value == "pending")
        val id = requireNotNull(dao.preferenceNow("googleSheetId")?.value)
        client.initialize(token, id)
        dao.putPreference(Preference("sheetSetup", "ready"))
        sync(token)
    }

    suspend fun sync(token: String): SyncOutcome = syncLock.withLock { withContext(Dispatchers.IO) {
        drive.verifyAccount(token)
        require(dao.preferenceNow("sheetSetup")?.value != "pending") { "Spreadsheet setup is incomplete. Retry setup before syncing." }
        require(dao.preferenceNow("syncPaused")?.value != "true") { "Sync is paused after restore. Review the spreadsheet and reconnect to resume." }
        val id = requireNotNull(dao.preferenceNow("googleSheetId")?.value) { "Connect or create a spreadsheet first" }
        val original = client.read(token, id)
        val local = localRecords()
        val (remote, staleDuplicates) = coalesce(original.rows, local)
        val baselines = dao.baselinesNow().associate { it.key to JSONObject(it.json) }
        val previous = dao.conflicts().first()
        val plan = SyncPlanner.plan(local, remote, baselines, previous)
        plan.conflicts.forEach { dao.putConflict(it) }
        val rechecked = client.read(token, id)
        require(rechecked.raw == original.raw) { "Spreadsheet changed during sync; retrying with a fresh read" }
        val remoteByKey = remote.associateBy { it.key }
        val nextRow = SheetSchema.specs.associate { it.title to ((original.raw[it.title]?.size ?: 1) + 1) }.toMutableMap()
        val writes = mutableListOf<SheetWrite>()
        val oldRows = staleDuplicates.toMutableList()
        val projected = (local.associateBy { it.key } + plan.merged).values.associateBy { it.key }
        plan.merged.values.forEach { record ->
            validate(record)
            val existing = remoteByKey[record.key]
            val rowNumber = if (existing != null && existing.tab == record.tab) existing.rowNumber else nextRow.getValue(record.tab).also { nextRow[record.tab] = it + 1 }
            if (existing != null && existing.tab != record.tab) oldRows += existing
            val cells = SheetSchema.row(record, projected)
            val oldCells = if (existing != null && existing.tab == record.tab) original.raw[record.tab]?.getOrNull(existing.rowNumber - 1) else null
            if (oldCells != cells) writes += SheetWrite(record.tab, rowNumber, cells)
        }
        client.write(token, id, writes)
        val verified = client.read(token, id)
        val expected = plan.merged.mapValues { (_, record) -> record.data }
        expected.forEach { (key, value) ->
            require(verified.rows.any { it.key == key && it.tab == SheetSchema.tab(it.type, value) && sameData(it.data, value) }) { "Spreadsheet write could not be verified" }
        }
        client.clear(token, id, oldRows.distinctBy { "${it.tab}:${it.rowNumber}" })
        val now = System.currentTimeMillis()
        val dashboard = SheetSchema.dashboard((local.associateBy { it.key } + plan.merged).values.toList(), if (plan.conflicts.isEmpty()) 0 else plan.conflicts.size, now.toString())
        client.write(token, id, dashboard.mapIndexed { index, row -> SheetWrite("Dashboard", index + 1, row) })
        applyLocal(plan.merged, local.associateBy { it.key })
        db.withTransaction {
            plan.merged.values.forEach { dao.putBaseline(SyncBaseline(it.key, it.data.toString(), now)) }
            previous.filter { it.rowId in plan.merged.values.map(SheetRecord::id) }.forEach { dao.removeConflict(it.key) }
            if (plan.conflicts.isEmpty()) dao.markChangesSynced(now)
            dao.putPreference(Preference("lastSyncAt", now.toString()))
            dao.putPreference(Preference("lastSyncStatus", if (plan.conflicts.isEmpty()) "Synced" else "Conflicts need review"))
        }
        SyncOutcome(writes.size, plan.merged.count { (key, row) -> local.none { it.key == key && sameData(it.data, row.data) } }, plan.conflicts.size)
    } }

    private suspend fun localRecords(): List<SheetRecord> {
        val buffer = ByteArrayOutputStream()
        portable.writeJson(buffer)
        return SheetSchema.fromBackup(JSONObject(buffer.toString(Charsets.UTF_8.name())))
    }

    private fun coalesce(rows: List<SheetRecord>, local: List<SheetRecord>): Pair<List<SheetRecord>, List<SheetRecord>> {
        val localByKey = local.associateBy { it.key }
        val selected = mutableListOf<SheetRecord>()
        val stale = mutableListOf<SheetRecord>()
        rows.groupBy { it.key }.forEach { (key, group) ->
            if (group.size == 1) selected += group.single()
            else {
                val desired = localByKey[key]?.tab
                val winner = group.singleOrNull { it.tab == desired } ?: error("Repeated spreadsheet ID $key requires review")
                selected += winner
                stale += group.filter { it !== winner }
            }
        }
        return selected to stale
    }

    private fun sameData(first: JSONObject, second: JSONObject): Boolean {
        val keys = first.keys().asSequence().toSet() + second.keys().asSequence().toSet()
        return keys.all { key -> first.opt(key)?.toString() == second.opt(key)?.toString() }
    }

    private fun validate(record: SheetRecord) {
        require(record.id == SheetSchema.recordId(record.type, record.data) && record.tab == SheetSchema.tab(record.type, record.data))
        if (record.type !in listOf("setting", "edition_work", "membership")) require(runCatching { UUID.fromString(record.id) }.isSuccess) { "Invalid ${record.type} ID" }
        if (record.type == "edition") require(record.data.optString("isbn13").let { it.isBlank() || Isbn.normalize(it) == it }) { "Invalid ISBN in spreadsheet" }
        if (record.type == "wish") require(record.data.optString("isbn").let { it.isBlank() || Isbn.normalize(it) == it }) { "Invalid wishlist ISBN" }
        if (record.type == "copy") require(record.data.optString("lifecycle") in listOf("ACTIVE", "ARCHIVED", "TRASH"))
        if (record.type == "setting") require(record.id in listOf("libraryColumns", "schemaVersion") || record.id.removePrefix("setName:").takeIf { record.id.startsWith("setName:") }?.let { runCatching { UUID.fromString(it) }.isSuccess } == true)
        record.data.keys().forEach { key ->
            if (key in listOf("coverUri", "coverOverrideUri")) {
                val value = record.data.optString(key)
                require(value.isBlank() || value.startsWith("https://covers.openlibrary.org/") || value.matches(Regex("covers/[A-Za-z0-9._-]+"))) { "Invalid image path" }
            }
        }
    }

    private suspend fun applyLocal(merged: Map<String, SheetRecord>, local: Map<String, SheetRecord>) = db.withTransaction {
        val database = db.openHelper.writableDatabase
        val order = listOf("room", "bookcase", "work", "edition", "edition_work", "copy", "borrower", "loan", "series", "membership", "wish", "setting")
        merged.values.sortedBy { order.indexOf(it.type) }.forEach { record ->
            if (local[record.key]?.let { sameData(it.data, record.data) } == true) return@forEach
            validate(record)
            val table = SheetSchema.table(record.type)
            val columns = mutableSetOf<String>()
            database.query("PRAGMA table_info($table)").use { cursor -> while (cursor.moveToNext()) columns += cursor.getString(1) }
            require(record.data.keys().asSequence().toSet() == columns) { "Unexpected columns in $table" }
            val values = ContentValues()
            record.data.keys().forEach { key ->
                val raw = record.data.get(key)
                val value = if (key in listOf("coverUri", "coverOverrideUri") && raw is String && raw.startsWith("covers/")) File(context.filesDir, raw).toURI().toString() else raw
                when (value) {
                    JSONObject.NULL -> values.putNull(key)
                    is Int -> values.put(key, value)
                    is Long -> values.put(key, value)
                    is Double -> values.put(key, value)
                    is Boolean -> values.put(key, if (value) 1 else 0)
                    else -> values.put(key, value.toString())
                }
            }
            val where = when (record.type) {
                "setting" -> "`key` = ?" to arrayOf(record.id)
                "edition_work" -> "editionId = ? AND workId = ?" to record.id.split('|').toTypedArray()
                "membership" -> "seriesId = ? AND workId = ?" to record.id.split('|').toTypedArray()
                else -> "id = ?" to arrayOf(record.id)
            }
            val count = database.update(table, 0, values, where.first, where.second)
            if (count == 0) require(database.insert(table, 0, values) != -1L) { "Invalid spreadsheet relationship in $table" }
        }
        database.query("SELECT copyId FROM loans WHERE returnedAt IS NULL GROUP BY copyId HAVING COUNT(*) > 1").use { require(!it.moveToFirst()) { "More than one open loan for a copy" } }
    }
}
