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
            if (cloud.authState.value is AuthState.SignedIn || cloud.restoreSession()) cloud.sync()
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
