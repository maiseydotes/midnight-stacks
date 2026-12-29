package org.midnightstacks.chloe.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class SheetSpec(val title: String, val headers: List<String>)
data class SheetRecord(val type: String, val id: String, val data: JSONObject, val tab: String, val rowNumber: Int = 0) {
    val key get() = "$type:$id"
}

object SheetSchema {
    val specs = listOf(
        SheetSpec("Dashboard", listOf("Summary", "Value")),
        SheetSpec("Inventory", listOf("ID", "Type", "Title", "Author", "Edition ID", "ISBN-13", "Bookcase ID", "Status", "Attributes", "Notes", "Record JSON")),
        SheetSpec("Titles", listOf("ID", "Type", "Title", "Author", "Work ID", "ISBN-13", "Format", "Publisher", "Publication date", "Record JSON")),
        SheetSpec("Locations", listOf("ID", "Type", "Name", "Room ID", "Status", "Record JSON")),
        SheetSpec("Series", listOf("ID", "Type", "Name", "Work ID", "Order", "Core", "Total core", "Preferred format", "Record JSON")),
        SheetSpec("Loans", listOf("ID", "Type", "Copy ID", "Borrower ID", "Lent at", "Due at", "Returned at", "Notes", "Record JSON")),
        SheetSpec("Loan History", listOf("ID", "Type", "Copy ID", "Borrower ID", "Lent at", "Due at", "Returned at", "Notes", "Record JSON")),
        SheetSpec("Borrowers", listOf("ID", "Type", "Name", "Phone", "Email", "Record JSON")),
        SheetSpec("Wishlist", listOf("ID", "Type", "Title", "Author", "Priority", "Preferred edition", "ISBN-13", "Notes", "Record JSON")),
        SheetSpec("Archive", listOf("ID", "Type", "Title", "Author", "Edition ID", "ISBN-13", "Bookcase ID", "Status", "Attributes", "Notes", "Record JSON")),
        SheetSpec("Settings", listOf("ID", "Type", "Value", "Record JSON"))
    )
    val byTitle = specs.associateBy { it.title }
    private val dataTables = listOf("rooms", "bookcases", "works", "editions", "edition_works", "copies", "borrowers", "loans", "series", "series_memberships", "wishlist", "preferences")
    private val types = mapOf("room" to "rooms", "bookcase" to "bookcases", "work" to "works", "edition" to "editions", "edition_work" to "edition_works", "copy" to "copies", "borrower" to "borrowers", "loan" to "loans", "series" to "series", "membership" to "series_memberships", "wish" to "wishlist", "setting" to "preferences")
    fun table(type: String): String = requireNotNull(types[type]) { "Unknown row type $type" }
    fun recordId(type: String, data: JSONObject): String = when (type) {
        "edition_work" -> "${data.getString("editionId")}|${data.getString("workId")}"
        "membership" -> "${data.getString("seriesId")}|${data.getString("workId")}"
        "setting" -> data.getString("key")
        else -> data.getString("id")
    }
    fun tab(type: String, data: JSONObject): String = when (type) {
        "room", "bookcase" -> "Locations"
        "work", "edition", "edition_work" -> "Titles"
        "copy" -> if (data.optString("lifecycle") == "ACTIVE") "Inventory" else "Archive"
        "borrower" -> "Borrowers"
        "loan" -> if (data.isNull("returnedAt")) "Loans" else "Loan History"
        "series", "membership" -> "Series"
        "wish" -> "Wishlist"
        "setting" -> "Settings"
        else -> error("Unknown row type $type")
    }

    fun fromBackup(data: JSONObject): List<SheetRecord> {
        val records = mutableListOf<SheetRecord>()
        val reverse = types.entries.associate { it.value to it.key }
        dataTables.forEach { table ->
            val type = reverse.getValue(table)
            val rows = data.getJSONArray(table)
            for (index in 0 until rows.length()) {
                val row = rows.getJSONObject(index)
                if (type == "setting" && row.optString("key") != "libraryColumns" && !row.optString("key").startsWith("setName:")) continue
                records += SheetRecord(type, recordId(type, row), row, tab(type, row))
            }
        }
        records += SheetRecord("setting", "schemaVersion", JSONObject().put("key", "schemaVersion").put("value", "3"), "Settings")
        return records
    }

    private fun string(data: JSONObject, key: String): String = data.opt(key)?.takeUnless { it == JSONObject.NULL }?.toString().orEmpty()
    private fun date(data: JSONObject, key: String): String = data.optLong(key).takeIf { it > 0 }?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate().toString() }.orEmpty()
    fun row(record: SheetRecord, lookup: Map<String, SheetRecord> = emptyMap()): List<String> {
        val d = record.data
        val base = listOf(record.id, record.type)
        val cells = when (record.type) {
            "copy" -> {
                val edition = lookup["edition:${string(d, "editionId")}"]?.data
                val work = edition?.let { lookup["work:${string(it, "workId")}"]?.data }
                listOf(work?.let { string(it, "title") }.orEmpty(), work?.let { string(it, "author") }.orEmpty(), string(d, "editionId"), edition?.let { string(it, "isbn13") }.orEmpty(), string(d, "bookcaseId"), string(d, "lifecycle"), string(d, "attributes"), string(d, "notes"))
            }
            "work" -> listOf(string(d, "title"), string(d, "author"), "", "", "", "", "")
            "edition" -> listOf("", "", string(d, "workId"), string(d, "isbn13"), string(d, "format"), string(d, "publisher"), string(d, "publicationDate"))
            "edition_work" -> listOf("", "", string(d, "workId"), "", "", "", "")
            "room" -> listOf(string(d, "name"), "", "ACTIVE")
            "bookcase" -> listOf(string(d, "name"), string(d, "roomId"), if (string(d, "retired") == "1" || string(d, "retired") == "true") "RETIRED" else "ACTIVE")
            "series" -> listOf(string(d, "name"), "", "", "", string(d, "totalCore"), string(d, "preferredFormat"))
            "membership" -> listOf("", string(d, "workId"), string(d, "orderNumber"), if (string(d, "core") in listOf("1", "true")) "Yes" else "No", "", "")
            "loan" -> listOf(string(d, "copyId"), string(d, "borrowerId"), date(d, "lentAt"), date(d, "dueAt"), date(d, "returnedAt"), string(d, "notes"))
            "borrower" -> listOf(string(d, "name"), string(d, "phone"), string(d, "email"))
            "wish" -> listOf(string(d, "title"), string(d, "author"), string(d, "priority"), string(d, "preferredEdition"), string(d, "isbn"), string(d, "notes"))
            "setting" -> listOf(string(d, "value"))
            else -> error("Unknown type")
        }
        return base + cells + d.toString()
    }

    fun parse(tab: String, cells: List<String>, rowNumber: Int): SheetRecord {
        val spec = requireNotNull(byTitle[tab])
        require(cells.size >= spec.headers.size && cells.none { it.startsWith("=") }) { "Invalid or formula-based cell in $tab row $rowNumber" }
        val type = cells[1]
        table(type)
        val data = JSONObject(cells.last())
        val id = recordId(type, data)
        require(id == cells[0] && id.isNotBlank() && tab(type, data) == tab) { "Identity or placement mismatch in $tab row $rowNumber" }
        fun overlay(position: Int, field: String) {
            val original = data.opt(field)
            val value = cells[position].trim()
            when (field) {
                "orderNumber" -> data.put(field, if (value.isBlank()) JSONObject.NULL else value.toDoubleOrNull() ?: error("Invalid series order in row $rowNumber"))
                "totalCore" -> data.put(field, if (value.isBlank()) JSONObject.NULL else value.toLongOrNull() ?: error("Invalid number in row $rowNumber"))
                "dueAt" -> data.put(field, if (value.isBlank()) JSONObject.NULL else runCatching { LocalDate.parse(value).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() }.getOrNull() ?: value.toLongOrNull() ?: error("Invalid due date in row $rowNumber"))
                "core" -> data.put(field, when (value.lowercase()) { "1", "true", "yes" -> 1; "0", "false", "no" -> 0; else -> error("Core must be yes or no in row $rowNumber") })
                else -> data.put(field, if (value.isBlank() && original == JSONObject.NULL) JSONObject.NULL else value)
            }
        }
        when (type) {
            "copy" -> { overlay(6, "bookcaseId"); overlay(7, "lifecycle"); overlay(8, "attributes"); overlay(9, "notes") }
            "work" -> { overlay(2, "title"); overlay(3, "author") }
            "edition" -> { overlay(5, "isbn13"); overlay(6, "format"); overlay(7, "publisher"); overlay(8, "publicationDate") }
            "room", "bookcase" -> overlay(2, "name")
            "series" -> { overlay(2, "name"); overlay(6, "totalCore"); overlay(7, "preferredFormat") }
            "membership" -> { overlay(4, "orderNumber"); overlay(5, "core") }
            "loan" -> { overlay(5, "dueAt"); overlay(7, "notes") }
            "borrower" -> { overlay(2, "name"); overlay(3, "phone"); overlay(4, "email") }
            "wish" -> { overlay(2, "title"); overlay(3, "author"); overlay(4, "priority"); overlay(5, "preferredEdition"); overlay(6, "isbn"); overlay(7, "notes") }
            "setting" -> overlay(2, "value")
        }
        require(tab(type, data) == tab) { "Moving records between tabs is managed by the app" }
        return SheetRecord(type, id, data, tab, rowNumber)
    }

    fun dashboard(records: List<SheetRecord>, pending: Int, lastSync: String): List<List<String>> {
        val copies = records.filter { it.type == "copy" && it.data.optString("lifecycle") == "ACTIVE" }
        val loans = records.count { it.type == "loan" && it.data.isNull("returnedAt") }
        val editions = records.filter { it.type == "edition" }.associateBy { it.id }
        val titles = copies.mapNotNull { editions[it.data.optString("editionId")]?.data?.optString("workId") }.distinct().size
        return listOf(listOf("Summary", "Value"), listOf("Physical copies", copies.size.toString()), listOf("Unique titles", titles.toString()), listOf("Open loans", loans.toString()), listOf("Pending local changes", pending.toString()), listOf("Last successful sync", lastSync))
    }
}
