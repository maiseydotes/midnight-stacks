package org.midnightstacks.chloe.data

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class SheetSchemaTest {
    @Test fun editableCellsPreserveIdentityAndType() {
        val data = JSONObject().put("id", "fixed-id").put("title", "Before").put("author", "Writer")
        val cells = SheetSchema.row(SheetRecord("work", "fixed-id", data, "Titles")).toMutableList()
        cells[2] = "After"
        val parsed = SheetSchema.parse("Titles", cells, 19)
        assertEquals("fixed-id", parsed.id)
        assertEquals(19, parsed.rowNumber)
        assertEquals("After", parsed.data.getString("title"))
        assertEquals("Writer", parsed.data.getString("author"))
    }

    @Test fun formulaAndChangedIdentityAreRejected() {
        val data = JSONObject().put("id", "fixed-id").put("title", "Before").put("author", "Writer")
        val cells = SheetSchema.row(SheetRecord("work", "fixed-id", data, "Titles")).toMutableList()
        cells[2] = "=IMPORTDATA(\"https://example.invalid\")"
        assertThrows(IllegalArgumentException::class.java) { SheetSchema.parse("Titles", cells, 2) }
        cells[2] = "Safe"
        cells[0] = "other-id"
        assertThrows(IllegalArgumentException::class.java) { SheetSchema.parse("Titles", cells, 2) }
    }

    @Test fun dueDateRoundTripsAsDateAndNullBecomesNumber() {
        val due = LocalDate.of(2025, 6, 2).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val data = JSONObject().put("id", "loan-id").put("copyId", "copy-id").put("borrowerId", "borrower-id")
            .put("lentAt", due).put("dueAt", JSONObject.NULL).put("returnedAt", JSONObject.NULL).put("notes", "")
        val cells = SheetSchema.row(SheetRecord("loan", "loan-id", data, "Loans")).toMutableList()
        cells[5] = "2025-06-02"
        val parsed = SheetSchema.parse("Loans", cells, 4)
        assertEquals(due, parsed.data.getLong("dueAt"))
    }

    @Test fun seriesCoreUsesReadableBoolean() {
        val data = JSONObject().put("seriesId", "series").put("workId", "work").put("orderNumber", 1.5).put("core", 1)
        val record = SheetRecord("membership", "series|work", data, "Series")
        val cells = SheetSchema.row(record).toMutableList()
        assertEquals("Yes", cells[5])
        cells[5] = "No"
        assertEquals(0, SheetSchema.parse("Series", cells, 2).data.getInt("core"))
    }
}
