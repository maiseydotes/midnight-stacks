package org.midnightstacks.chloe.data

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SyncPlannerTest {
    private fun work(title: String, author: String) = JSONObject().put("id", "test-id").put("title", title).put("author", author)
    private fun row(data: JSONObject) = SheetRecord("work", "test-id", data, "Titles", 2)

    @Test fun mergesDifferentFieldsFromTheSameBaseline() {
        val baseline = work("Original", "Writer")
        val local = row(work("Changed locally", "Writer"))
        val remote = row(work("Original", "Edited remotely"))
        val plan = SyncPlanner.plan(listOf(local), listOf(remote), mapOf(local.key to baseline))
        assertTrue(plan.conflicts.isEmpty())
        assertEquals("Changed locally", plan.merged.getValue(local.key).data.getString("title"))
        assertEquals("Edited remotely", plan.merged.getValue(local.key).data.getString("author"))
    }

    @Test fun conflictingFieldIsPreservedUntilResolved() {
        val baseline = work("Original", "Writer")
        val local = row(work("Local", "Writer"))
        val remote = row(work("Remote", "Writer"))
        val conflict = SyncPlanner.plan(listOf(local), listOf(remote), mapOf(local.key to baseline)).conflicts.single()
        assertEquals("title", conflict.field)
        val resolved = SyncPlanner.plan(listOf(local), listOf(remote), mapOf(local.key to baseline), listOf(conflict.copy(resolution = "REMOTE")))
        assertTrue(resolved.conflicts.isEmpty())
        assertEquals("Remote", resolved.merged.getValue(local.key).data.getString("title"))
    }

    @Test fun missingSheetRowNeverDeletesLocalRecord() {
        val local = row(work("Owned", "Writer"))
        val plan = SyncPlanner.plan(listOf(local), emptyList(), mapOf(local.key to work("Owned", "Writer")))
        assertEquals("Owned", plan.merged.getValue(local.key).data.getString("title"))
    }
}
