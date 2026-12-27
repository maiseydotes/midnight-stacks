package org.midnightstacks.chloe.data

import android.content.Context
import androidx.work.*
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

class EnrichmentWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val db = LibraryDb.get(applicationContext)
        val dao = db.dao()
        val isbns = dao.pendingLookups()
        for (isbn in isbns) {
            try {
                val suggestion = lookup(isbn)
                dao.putLookup(suggestion)
                dao.scanItemsByIsbn(isbn).forEach { item ->
                    if (item.title.isBlank() || item.author.isBlank()) dao.updateScanItem(item.copy(
                        title = item.title.ifBlank { suggestion.title },
                        author = item.author.ifBlank { suggestion.author }
                    ))
                }
                delay(1100) // Open Library's default limit is one request per second.
            } catch (_: Exception) { return Result.retry() }
        }
        return if (isbns.size == 20) Result.retry() else Result.success()
    }

    private fun lookup(isbn: String): LookupSuggestion {
        val connection = (URL("https://openlibrary.org/api/books?bibkeys=ISBN:$isbn&jscmd=data&format=json").openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("User-Agent", "MidnightStacks/1.0 (personal book lookup)")
        }
        try {
            if (connection.responseCode == 429 || connection.responseCode >= 500) error("Lookup temporarily unavailable")
            require(connection.responseCode == 200) { "Lookup failed" }
            val root = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
            val book = root.optJSONObject("ISBN:$isbn") ?: return LookupSuggestion(isbn, "", "", "", "", "", null)
            val authors = book.optJSONArray("authors")
            val author = (0 until (authors?.length() ?: 0)).mapNotNull { authors?.optJSONObject(it)?.optString("name")?.takeIf(String::isNotBlank) }.joinToString(", ")
            val publishers = book.optJSONArray("publishers")
            val publisher = publishers?.optJSONObject(0)?.optString("name").orEmpty()
            return LookupSuggestion(isbn, book.optString("title"), author, book.optJSONObject("cover")?.optString("medium").orEmpty(), publisher, book.optString("publish_date"), book.optInt("number_of_pages").takeIf { it > 0 })
        } finally { connection.disconnect() }
    }
}

object EnrichmentScheduler {
    fun schedule(context: Context) {
        val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        WorkManager.getInstance(context).enqueueUniqueWork("isbn-enrichment", ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<EnrichmentWorker>().setConstraints(network).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build())
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("isbn-enrichment-periodic", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<EnrichmentWorker>(1, TimeUnit.DAYS).setConstraints(network).build())
    }
}
