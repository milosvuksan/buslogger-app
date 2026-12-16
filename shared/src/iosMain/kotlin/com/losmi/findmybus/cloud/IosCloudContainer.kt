package com.losmi.findmybus.cloud

class IosCloudContainer(
    baseUrl: String,
    tokenStore: SecureTokenStore,
    deviceId: String,
    deviceName: String
) {
    private val database = createIosDatabase()
    private val local = OfflineJournalStore(database)
    val catalog = com.losmi.findmybus.transit.TransitCatalogRepository(database, baseUrl)
    private val cloud = CloudSyncRepository(
        PocketBaseApi(baseUrl.ifBlank { "https://not-configured.invalid" }),
        local,
        tokenStore,
        deviceId,
        "ios",
        deviceName
    )
    init {
        if (baseUrl.isNotBlank()) cloud.restoreCachedSession()
    }

    val bridge = JournalSyncBridge(local, cloud)
}
