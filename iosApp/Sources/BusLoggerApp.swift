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
                .task {
                    await cloud.restoreSession {
                        store.reloadFromCloudDatabase()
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
