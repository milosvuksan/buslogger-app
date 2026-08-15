package com.losmi.findmybus.cloud

import android.content.Context
import android.os.Build
import androidx.preference.PreferenceManager
import com.losmi.findmybus.BuildConfig
import com.losmi.findmybus.util.JournalCodec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.TimeUnit
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager

object AppCloudServices {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    lateinit var local: OfflineJournalStore
        private set
    lateinit var cloud: CloudSyncRepository
        private set
    private var realtimeJob: Job? = null

    val isConfigured: Boolean get() = BuildConfig.POCKETBASE_URL.isNotBlank()

    fun initialize(context: Context) {
        if (::local.isInitialized) return
        val appContext = context.applicationContext
        local = OfflineJournalStore(AndroidDatabaseFactory(appContext).create())
        val preferences = PreferenceManager.getDefaultSharedPreferences(appContext)
        val deviceId = preferences.getString("cloud_device_id", null) ?: UUID.randomUUID().toString().also {
            preferences.edit().putString("cloud_device_id", it).apply()
        }
        cloud = CloudSyncRepository(
            PocketBaseApi(BuildConfig.POCKETBASE_URL.ifBlank { "https://not-configured.invalid" }),
            local,
            AndroidSecureTokenStore(appContext),
            deviceId,
            "android",
            "${Build.MANUFACTURER} ${Build.MODEL}".trim()
        )
        migrateLegacyJournals(preferences)
        if (isConfigured) scope.launch {
            if (cloud.restoreSession()) {
                runCatching { cloud.sync() }
                startRealtime()
            }
        }
        scheduleBackgroundSync(appContext)
    }

    fun scheduleSync() {
        if (isConfigured && cloud.authState.value is AuthState.SignedIn) {
            scope.launch { runCatching { cloud.sync() } }
            startRealtime()
        }
    }

    fun startRealtime() {
        if (!isConfigured || cloud.authState.value !is AuthState.SignedIn || realtimeJob?.isActive == true) return
        realtimeJob = scope.launch { cloud.watchRealtime() }
    }

    fun stopRealtime() {
        realtimeJob?.cancel()
        realtimeJob = null
    }

    private fun scheduleBackgroundSync(context: Context) {
        if (!isConfigured) return
        val request = PeriodicWorkRequestBuilder<CloudSyncWorker>(6, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "findmybus-cloud-sync",
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    private fun migrateLegacyJournals(preferences: android.content.SharedPreferences) {
        if (preferences.getBoolean("cloud_sql_migrated", false)) return
        val journals = preferences.getString("journals", null)?.let {
            runCatching { JournalCodec.decodeJournals(it) }.getOrNull()
        }.orEmpty()
        if (journals.isNotEmpty() && local.loadJournals(OfflineJournalStore.GUEST_NAMESPACE).isEmpty()) {
            local.replaceJournals(OfflineJournalStore.GUEST_NAMESPACE, journals, false)
        }
        preferences.edit().putBoolean("cloud_sql_migrated", true).apply()
    }
}
