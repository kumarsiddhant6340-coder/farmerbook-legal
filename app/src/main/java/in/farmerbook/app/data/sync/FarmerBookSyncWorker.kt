package `in`.farmerbook.app.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import `in`.farmerbook.app.data.auth.SecureSessionStore
import `in`.farmerbook.app.data.local.FarmerBookDatabase
import `in`.farmerbook.app.data.preferences.AppPreferences
import java.util.concurrent.TimeUnit

/**
 * Persistent background WorkManager worker that survives app kill and device restart.
 * - Data sync runs on ANY connected network (Wi-Fi or mobile data).
 * - Photo sync respects "Sirf Wi-Fi par photo bhejo" setting (default OFF = Wi-Fi + mobile data).
 */
class FarmerBookSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = AppPreferences(applicationContext).state.value
        // STRICT DEMO ISOLATION: Never sync when in Demo mode!
        if (prefs.demoModeActive || !prefs.onboardingCompleted) return Result.success()

        val session = SecureSessionStore(applicationContext).read()
        if (!session.isSignedIn || !session.hasDriveToken || !session.hasLinkedSheet) {
            return Result.success()
        }

        val db = FarmerBookDatabase.getInstance(applicationContext)
        val engine = FarmerBookSyncEngine(db.dao())
        val isPhotoOnly = inputData.getBoolean(KEY_PHOTO_ONLY, false)

        val outcome = if (isPhotoOnly) {
            engine.runPhotoSync(
                ownerSub = session.googleSub,
                accessToken = session.accessToken,
                spreadsheetId = session.spreadsheetId,
                biltiFolderId = session.biltiFolderId,
                billFolderId = session.billFolderId,
            )
        } else {
            val dataRes = engine.runDataSync(
                ownerSub = session.googleSub,
                accessToken = session.accessToken,
                spreadsheetId = session.spreadsheetId,
            )
            if (dataRes is SyncRunResult.Completed && !prefs.wifiOnlyPhotoUpload) {
                engine.runPhotoSync(
                    ownerSub = session.googleSub,
                    accessToken = session.accessToken,
                    spreadsheetId = session.spreadsheetId,
                    biltiFolderId = session.biltiFolderId,
                    billFolderId = session.billFolderId,
                )
            }
            dataRes
        }

        return when (outcome) {
            is SyncRunResult.Completed -> {
                if (outcome.failed > 0) Result.retry() else Result.success()
            }
            SyncRunResult.AlreadyRunning -> Result.retry()
            SyncRunResult.TokenExpired,
            SyncRunResult.MissingOrRevoked,
            SyncRunResult.NoSession,
            -> Result.success() // Do not spin battery when re-auth is required
        }
    }

    companion object {
        private const val UNIQUE_DATA_WORK = "farmerbook_sheet_sync"
        private const val UNIQUE_PHOTO_WORK = "farmerbook_photo_sync"
        private const val KEY_PHOTO_ONLY = "photo_only"

        fun enqueueDataSync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<FarmerBookSyncWorker>()
                .setConstraints(constraints)
                .setInputData(workDataOf(KEY_PHOTO_ONLY to false))
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(UNIQUE_DATA_WORK, ExistingWorkPolicy.REPLACE, req)
        }

        fun enqueuePhotoSync(context: Context, wifiOnly: Boolean) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<FarmerBookSyncWorker>()
                .setConstraints(constraints)
                .setInputData(workDataOf(KEY_PHOTO_ONLY to true))
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 20, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(UNIQUE_PHOTO_WORK, ExistingWorkPolicy.REPLACE, req)
        }

        fun cancelAll(context: Context) {
            runCatching {
                val wm = WorkManager.getInstance(context.applicationContext)
                wm.cancelUniqueWork(UNIQUE_DATA_WORK)
                wm.cancelUniqueWork(UNIQUE_PHOTO_WORK)
            }
        }
    }
}
