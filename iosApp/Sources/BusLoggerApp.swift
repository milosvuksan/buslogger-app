import SwiftUI

@main
struct BusLoggerApp: App {
    @Environment(\.scenePhase) private var scenePhase
    @StateObject private var store = JournalStore()
    @StateObject private var cloud = IOSCloudSyncService.shared

    var body: some Scene {
        WindowGroup {
            ContentView()
                .environmentObject(store)
                .environmentObject(cloud)
                .task(id: store.preferences.enabled) {
                    for city in store.preferences.enabled {
                        guard !Task.isCancelled else { return }
                        await store.refreshFleet(city)
                    }
                }
                .task {
                    await cloud.restoreSession { [weak store] in
                        store?.reloadFromCloudDatabase()
                    }
                }
                .onChange(of: scenePhase, perform: { phase in
                    guard phase == .active else { return }
                    Task {
                        await cloud.sync { store.reloadFromCloudDatabase() }
                        cloud.startRealtime()
                    }
                })
        }
    }
}
