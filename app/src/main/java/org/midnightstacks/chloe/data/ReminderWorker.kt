package org.midnightstacks.chloe.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.*
import kotlinx.coroutines.flow.first
import org.midnightstacks.chloe.MainActivity
import java.util.concurrent.TimeUnit

class ReminderWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val copyId = inputData.getString("copyId") ?: return Result.success()
        val dao = LibraryDb.get(applicationContext).dao()
        val loan = dao.openLoan(copyId) ?: return Result.success()
        if (loan.dueAt == null || loan.dueAt > System.currentTimeMillis()) return Result.success()
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return Result.success()
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(NotificationChannel("loan_due", "Loan due dates", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(applicationContext, 0, Intent(applicationContext, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val title = dao.titleForCopy(copyId) ?: "A book"
        val notification = NotificationCompat.Builder(applicationContext, "loan_due").setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Loan due").setContentText("$title has a due date today.").setContentIntent(open).setAutoCancel(true).build()
        manager.notify(copyId.hashCode(), notification)
        return Result.success()
    }
}

object ReminderScheduler {
    suspend fun scheduleActive(context: Context, dao: LibraryDao) {
        val workManager = WorkManager.getInstance(context)
        dao.activeLoans().first().filter { it.dueAt != null }.forEach { loan ->
            val wait = (requireNotNull(loan.dueAt) - System.currentTimeMillis()).coerceAtLeast(0L)
            val request = OneTimeWorkRequestBuilder<ReminderWorker>().setInitialDelay(wait, TimeUnit.MILLISECONDS).setInputData(workDataOf("copyId" to loan.copyId)).build()
            workManager.enqueueUniqueWork("loan-due-${loan.copyId}", ExistingWorkPolicy.REPLACE, request)
        }
    }

    fun cancel(context: Context, copyId: String) {
        WorkManager.getInstance(context).cancelUniqueWork("loan-due-$copyId")
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(copyId.hashCode())
    }
}
