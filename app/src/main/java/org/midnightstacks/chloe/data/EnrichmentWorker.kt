package org.midnightstacks.chloe.data

import android.content.Context
import androidx.work.*
import java.util.concurrent.TimeUnit

class EnrichmentWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val db = LibraryDb.get(applicationContext)
        val dao = db.dao()
        val isbns = dao.pendingLookups()
        for (isbn in isbns) {
            try {
                if (dao.lookupNow(isbn) != null) continue
                val suggestion = OpenLibrarySearch.lookupIsbn(isbn)
                dao.putLookup(suggestion)
                dao.applyCatalogToScans(isbn, suggestion.title, suggestion.author)
            } catch (_: Exception) { return Result.retry() }
        }
        return if (isbns.size == 20) Result.retry() else Result.success()
    }

}

object EnrichmentScheduler {
    fun schedule(context: Context) {
        val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        WorkManager.getInstance(context).enqueueUniqueWork("isbn-enrichment", ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<EnrichmentWorker>().setConstraints(network).setInitialDelay(10, TimeUnit.SECONDS).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build())
        WorkManager.getInstance(context).enqueueUniquePeriodicWork("isbn-enrichment-periodic", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<EnrichmentWorker>(1, TimeUnit.DAYS).setConstraints(network).build())
    }
}
