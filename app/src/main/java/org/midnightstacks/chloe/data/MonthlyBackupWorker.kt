package org.midnightstacks.chloe.data

import android.content.Context
import androidx.work.*
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import java.time.YearMonth
import java.util.concurrent.TimeUnit

class MonthlyBackupWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val db = LibraryDb.get(applicationContext)
        val dao = db.dao()
        if (dao.preferenceNow("googleAccountId") == null || dao.preferenceNow("lastBackupMonth")?.value == YearMonth.now().toString()) return Result.success()
        return try {
            val request = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.file"))).build()
            val authorization = Tasks.await(Identity.getAuthorizationClient(applicationContext).authorize(request), 30, TimeUnit.SECONDS)
            val token = authorization.accessToken
            if (authorization.hasResolution() || token.isNullOrBlank()) {
                dao.putPreference(Preference("backupStatus", "Reconnect Google to resume monthly backups"))
                Result.success()
            } else {
                GoogleDriveBackups(applicationContext, dao, PortableBackup(applicationContext, db)).backup(token, monthly = true)
                dao.putPreference(Preference("backupStatus", "Monthly backup complete"))
                Result.success()
            }
        } catch (error: Exception) {
            dao.putPreference(Preference("backupStatus", error.message?.take(120) ?: "Monthly backup failed"))
            Result.retry()
        }
    }

    companion object {
        fun schedule(context: Context) {
            val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            val manager = WorkManager.getInstance(context)
            manager.enqueueUniqueWork("monthly-backup-open", ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<MonthlyBackupWorker>().setConstraints(network).build())
            manager.enqueueUniquePeriodicWork("monthly-backup-daily", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<MonthlyBackupWorker>(1, TimeUnit.DAYS).setConstraints(network).build())
        }
    }
}
