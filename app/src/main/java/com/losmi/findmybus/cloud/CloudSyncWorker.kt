package com.losmi.findmybus.cloud

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

class CloudSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        AppCloudServices.initialize(applicationContext)
        if (!AppCloudServices.isConfigured) return Result.success()
        return try {
            val cloud = AppCloudServices.cloud
            if (cloud.authState.value is AuthState.SignedIn) cloud.sync()
            Result.success()
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (e: PocketBaseException) {
            if (e.status == 401 || e.status == 403) Result.success() else Result.retry()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
