package org.midnightstacks.chloe.data

import org.json.JSONObject

data class SyncPlan(val merged: Map<String, SheetRecord>, val conflicts: List<SyncConflict>, val blockedKeys: Set<String>)

object SyncPlanner {
    private fun value(data: JSONObject?, field: String): Any? = data?.opt(field)?.takeUnless { it == JSONObject.NULL }
    private fun comparable(value: Any?): String = value?.toString() ?: "<null>"
    private fun same(first: Any?, second: Any?) = comparable(first) == comparable(second)

    fun plan(local: List<SheetRecord>, remote: List<SheetRecord>, baseline: Map<String, JSONObject>, previousConflicts: List<SyncConflict> = emptyList()): SyncPlan {
        require(local.distinctBy { it.key }.size == local.size) { "Repeated local IDs" }
        require(remote.distinctBy { it.key }.size == remote.size) { "Repeated spreadsheet IDs" }
        val localMap = local.associateBy { it.key }
        val remoteMap = remote.associateBy { it.key }
        val resolved = previousConflicts.associateBy { it.key }
        val merged = mutableMapOf<String, SheetRecord>()
        val conflicts = mutableListOf<SyncConflict>()
        val blocked = mutableSetOf<String>()
        (localMap.keys + remoteMap.keys).forEach { key ->
            val own = localMap[key]
            val sheet = remoteMap[key]
            val base = baseline[key]
            if (own == null && sheet == null) return@forEach
            if (own == null && base != null) {
                blocked += key
                conflicts += SyncConflict("$key:missing-local", sheet?.tab.orEmpty(), sheet?.id.orEmpty(), "Record missing locally", "Missing", sheet?.data?.toString().orEmpty())
                return@forEach
            }
            if (own == null) { merged[key] = requireNotNull(sheet); return@forEach }
            if (sheet == null) { merged[key] = own; return@forEach } // A cleared row is not a deletion request.
            val result = JSONObject()
            val fields = (own.data.keys().asSequence().toSet() + sheet.data.keys().asSequence().toSet() + (base?.keys()?.asSequence()?.toSet() ?: emptySet()))
            fields.forEach { field ->
                val left = value(own.data, field)
                val right = value(sheet.data, field)
                val shared = value(base, field)
                val chosen = when {
                    same(left, right) -> left
                    same(left, shared) -> right
                    same(right, shared) -> left
                    else -> {
                        val conflictKey = "$key:$field"
                        val old = resolved[conflictKey]
                        val localText = comparable(left)
                        val remoteText = comparable(right)
                        if (old != null && old.localValue == localText && old.remoteValue == remoteText && old.resolution in listOf("LOCAL", "REMOTE")) {
                            if (old.resolution == "LOCAL") left else right
                        } else {
                            blocked += key
                            conflicts += SyncConflict(conflictKey, own.tab, own.id, field, localText, remoteText)
                            left
                        }
                    }
                }
                result.put(field, chosen ?: JSONObject.NULL)
            }
            if (key !in blocked) merged[key] = SheetRecord(own.type, own.id, result, SheetSchema.tab(own.type, result), sheet.rowNumber)
        }
        return SyncPlan(merged, conflicts, blocked)
    }
}
