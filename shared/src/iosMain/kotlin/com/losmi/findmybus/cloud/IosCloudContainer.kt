package com.losmi.findmybus.cloud

class IosCloudContainer(
    baseUrl: String,
    tokenStore: SecureTokenStore,
    deviceId: String,
    deviceName: String
) {
    private val local = OfflineJournalStore(createIosDatabase())
    private val cloud = CloudSyncRepository(
        PocketBaseApi(baseUrl.ifBlank { "https://not-configured.invalid" }),
        local,
        tokenStore,
        deviceId,
        "ios",
        deviceName
    )
    val bridge = JournalSyncBridge(local, cloud)
}
