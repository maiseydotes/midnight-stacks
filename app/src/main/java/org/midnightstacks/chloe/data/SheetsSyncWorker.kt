package org.midnightstacks.chloe.data

import android.content.Context
import androidx.work.*
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import java.util.concurrent.TimeUnit

class SheetsSyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val db = LibraryDb.get(applicationContext)
        val dao = db.dao()
        if (dao.preferenceNow("googleSheetId") == null || dao.preferenceNow("syncPaused")?.value == "true" || dao.preferenceNow("sheetSetup")?.value == "pending") return Result.success()
        return try {
            val request = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.file"))).build()
            val auth = Tasks.await(Identity.getAuthorizationClient(applicationContext).authorize(request), 30, TimeUnit.SECONDS)
            if (auth.hasResolution() || auth.accessToken.isNullOrBlank()) {
                dao.putPreference(Preference("lastSyncStatus", "Reconnect Google to resume sync"))
                Result.success()
            } else {
                val backup = PortableBackup(applicationContext, db)
                val drive = GoogleDriveBackups(applicationContext, dao, backup)
                SheetsSync(applicationContext, db, backup, drive).sync(requireNotNull(auth.accessToken))
                Result.success()
            }
        } catch (error: Exception) {
            dao.putPreference(Preference("lastSyncStatus", error.message?.take(120) ?: "Sync failed"))
            Result.retry()
        }
    }

    companion object {
        private fun network() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        fun scheduleImmediate(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork("sheet-sync-after-edit", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<SheetsSyncWorker>().setConstraints(network()).setInitialDelay(15, TimeUnit.SECONDS).setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build())
        }
        fun schedulePeriodic(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork("sheet-sync-periodic", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<SheetsSyncWorker>(1, TimeUnit.HOURS).setConstraints(network()).build())
        }
    }
}
