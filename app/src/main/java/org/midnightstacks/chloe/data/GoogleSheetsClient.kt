package org.midnightstacks.chloe.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class SheetWrite(val tab: String, val rowNumber: Int, val cells: List<String>)
data class RemoteSnapshot(val rows: List<SheetRecord>, val raw: Map<String, List<List<String>>>)

class GoogleSheetsClient {
    private val base = "https://sheets.googleapis.com/v4/spreadsheets"
    private fun connection(url: String, token: String, method: String = "GET") = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = method
        connectTimeout = 15000
        readTimeout = 30000
        setRequestProperty("Authorization", "Bearer $token")
        setRequestProperty("Accept", "application/json")
    }
    private fun result(connection: HttpURLConnection): JSONObject {
        require(connection.responseCode in 200..299) { "Google Sheets request failed (${connection.responseCode})" }
        return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
    }
    private fun post(url: String, token: String, body: JSONObject): JSONObject {
        val connection = connection(url, token, "POST")
        try {
            val bytes = body.toString().toByteArray(Charsets.UTF_8)
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            connection.setFixedLengthStreamingMode(bytes.size)
            connection.outputStream.use { it.write(bytes) }
            return result(connection)
        } finally { connection.disconnect() }
    }

    suspend fun createBare(token: String): String = withContext(Dispatchers.IO) {
        val sheets = JSONArray()
        SheetSchema.specs.forEach { spec -> sheets.put(JSONObject().put("properties", JSONObject().put("title", spec.title).put("gridProperties", JSONObject().put("frozenRowCount", 1)))) }
        post(base, token, JSONObject().put("properties", JSONObject().put("title", "Midnight Stacks — Chloe’s Library")).put("sheets", sheets)).getString("spreadsheetId")
    }

    suspend fun initialize(token: String, id: String) = withContext(Dispatchers.IO) {
        val metadata = metadata(token, id)
        val requests = JSONArray()
        SheetSchema.specs.forEach { spec ->
            val sheetId = requireNotNull(metadata[spec.title]) { "Missing ${spec.title} tab" }
            val columns = spec.headers.size
            val entire = JSONObject().put("sheetId", sheetId).put("startRowIndex", 0).put("startColumnIndex", 0).put("endColumnIndex", columns)
            requests.put(JSONObject().put("setBasicFilter", JSONObject().put("filter", JSONObject().put("range", entire))))
            val heading = JSONObject().put("sheetId", sheetId).put("startRowIndex", 0).put("endRowIndex", 1).put("startColumnIndex", 0).put("endColumnIndex", columns)
            val style = JSONObject().put("backgroundColor", JSONObject().put("red", 0.1).put("green", 0.09).put("blue", 0.12)).put("textFormat", JSONObject().put("bold", true).put("foregroundColor", JSONObject().put("red", 0.86).put("green", 0.78).put("blue", 0.96)))
            requests.put(JSONObject().put("repeatCell", JSONObject().put("range", heading).put("cell", JSONObject().put("userEnteredFormat", style)).put("fields", "userEnteredFormat")))
            requests.put(JSONObject().put("updateDimensionProperties", JSONObject().put("range", JSONObject().put("sheetId", sheetId).put("dimension", "COLUMNS").put("startIndex", 0).put("endIndex", columns)).put("properties", JSONObject().put("pixelSize", 180)).put("fields", "pixelSize")))
        }
        post("$base/$id:batchUpdate", token, JSONObject().put("requests", requests))
        write(token, id, SheetSchema.specs.map { SheetWrite(it.title, 1, it.headers) })
    }

    private fun metadata(token: String, id: String): Map<String, Int> {
        require(id.matches(Regex("[A-Za-z0-9_-]+")))
        val connection = connection("$base/$id?fields=sheets(properties(sheetId,title,hidden))", token)
        try {
            val sheets = result(connection).getJSONArray("sheets")
            val titles = mutableMapOf<String, Int>()
            for (i in 0 until sheets.length()) {
                val props = sheets.getJSONObject(i).getJSONObject("properties")
                if (!props.optBoolean("hidden", false)) titles[props.getString("title")] = props.getInt("sheetId")
            }
            require(titles.keys == SheetSchema.byTitle.keys) { "Spreadsheet tabs changed. Sync stopped without changing local data." }
            return titles
        } finally { connection.disconnect() }
    }

    suspend fun read(token: String, id: String): RemoteSnapshot = withContext(Dispatchers.IO) {
        metadata(token, id)
        val ranges = SheetSchema.specs.joinToString("&") { spec ->
            val last = ('A'.code + spec.headers.size - 1).toChar()
            "ranges=" + URLEncoder.encode("'${spec.title}'!A1:$last", "UTF-8")
        }
        val request = connection("$base/$id/values:batchGet?$ranges&valueRenderOption=FORMULA", token)
        try {
            val response = result(request).getJSONArray("valueRanges")
            require(response.length() == SheetSchema.specs.size) { "Incomplete spreadsheet read" }
            val raw = mutableMapOf<String, List<List<String>>>()
            val rows = mutableListOf<SheetRecord>()
            SheetSchema.specs.forEachIndexed { index, spec ->
                val values = response.getJSONObject(index).optJSONArray("values") ?: JSONArray()
                val lines = (0 until values.length()).map { row ->
                    val cells = values.getJSONArray(row)
                    (0 until cells.length()).map { cell -> cells.opt(cell)?.toString().orEmpty() }
                }
                require(lines.firstOrNull() == spec.headers) { "Headers changed in ${spec.title}. Sync stopped." }
                raw[spec.title] = lines
                if (spec.title != "Dashboard") lines.drop(1).forEachIndexed { row, cells ->
                    if (cells.any { it.isNotBlank() }) rows += SheetSchema.parse(spec.title, cells, row + 2)
                }
            }
            RemoteSnapshot(rows, raw)
        } finally { request.disconnect() }
    }

    suspend fun write(token: String, id: String, writes: List<SheetWrite>) = withContext(Dispatchers.IO) {
        if (writes.isEmpty()) return@withContext
        writes.chunked(100).forEach { chunk ->
            val data = JSONArray()
            chunk.forEach { change ->
                require(change.tab in SheetSchema.byTitle && change.rowNumber > 0)
                val end = ('A'.code + change.cells.size - 1).toChar()
                val values = JSONArray().put(JSONArray(change.cells))
                data.put(JSONObject().put("range", "'${change.tab}'!A${change.rowNumber}:$end${change.rowNumber}").put("majorDimension", "ROWS").put("values", values))
            }
            post("$base/$id/values:batchUpdate", token, JSONObject().put("valueInputOption", "RAW").put("data", data))
        }
    }

    suspend fun clear(token: String, id: String, rows: List<SheetRecord>) = withContext(Dispatchers.IO) {
        if (rows.isEmpty()) return@withContext
        val ranges = JSONArray()
        rows.forEach { row ->
            val columns = SheetSchema.byTitle.getValue(row.tab).headers.size
            val end = ('A'.code + columns - 1).toChar()
            ranges.put("'${row.tab}'!A${row.rowNumber}:$end${row.rowNumber}")
        }
        post("$base/$id/values:batchClear", token, JSONObject().put("ranges", ranges))
    }
}
