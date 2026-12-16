package com.losmi.findmybus.cloud

import android.content.Context
import android.os.Build
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import com.losmi.findmybus.BuildConfig
import com.losmi.findmybus.util.JournalCodec
import com.losmi.findmybus.model.LineOption
import org.json.JSONArray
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
    lateinit var catalog: com.losmi.findmybus.transit.TransitCatalogRepository
        private set
    private var realtimeJob: Job? = null

    val isConfigured: Boolean get() = BuildConfig.POCKETBASE_URL.isNotBlank()

    @Synchronized
    fun initialize(context: Context) {
        if (::local.isInitialized) return
        val appContext = context.applicationContext
        val database = AndroidDatabaseFactory(appContext).create()
        local = OfflineJournalStore(database)
        catalog = com.losmi.findmybus.transit.TransitCatalogRepository(database, BuildConfig.POCKETBASE_URL)
        val preferences = PreferenceManager.getDefaultSharedPreferences(appContext)
        val deviceId = preferences.getString("cloud_device_id", null) ?: UUID.randomUUID().toString().also {
            preferences.edit { putString("cloud_device_id", it) }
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
        if (isConfigured) {
            cloud.restoreCachedSession()
            val connectivity = appContext.getSystemService(ConnectivityManager::class.java)
            connectivity?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                private var validatedNetwork: Network? = null
                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                    if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                        if (validatedNetwork == network) validatedNetwork = null
                    } else if (validatedNetwork != network) {
                        validatedNetwork = network
                        scheduleSync()
                    }
                }

                override fun onLost(network: Network) {
                    if (validatedNetwork == network) validatedNetwork = null
                }
            })
        }
        scheduleBackgroundSync(appContext)
    }

    fun scheduleSync() {
        if (isConfigured && cloud.authState.value is AuthState.SignedIn) {
            scope.launch { runCatching { cloud.sync() } }
            startRealtime()
        }
    }

    @Synchronized
    fun startRealtime() {
        if (!isConfigured || cloud.authState.value !is AuthState.SignedIn || realtimeJob?.isActive == true) return
        realtimeJob = scope.launch { cloud.watchRealtime() }
    }

    @Synchronized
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
        // Only pre-sync preferences can be attributed to a guest. Later copies were shared by all accounts.
        if (local.loadSettings(OfflineJournalStore.GUEST_NAMESPACE) == null) {
            val defaultId = preferences.getString("default_journal_id", null)
            val lines = runCatching {
                val array = JSONArray(preferences.getString("line_options", "[]"))
                List(array.length()) { index ->
                    val item = array.getJSONObject(index)
                    LineOption(item.getString("number"), item.getString("title"))
                }
            }.getOrNull().orEmpty()
            val models = runCatching {
                val array = JSONArray(preferences.getString("bus_models", "[]"))
                List(array.length()) { array.getString(it) }
            }.getOrNull().orEmpty()
            if (defaultId != null || lines.isNotEmpty() || models.isNotEmpty()) {
                local.saveSettings(OfflineJournalStore.GUEST_NAMESPACE, LocalSettings(defaultId, lines, models), false)
            }
        }
        preferences.edit { putBoolean("cloud_sql_migrated", true) }
    }
}
