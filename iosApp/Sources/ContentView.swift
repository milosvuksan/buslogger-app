import SwiftUI

struct ContentView: View {
    @EnvironmentObject private var store: JournalStore
    @State private var selection: AppTab = .home
    @State private var showCreateJournal = false
    @State private var showAddEntry = false

    var body: some View {
        ZStack {
            AppBackground()
            TabView(selection: $selection) {
                HomeTab(selection: $selection, showCreateJournal: $showCreateJournal, showAddEntry: $showAddEntry)
                    .tabItem { Label("Home", systemImage: "house.fill") }
                    .tag(AppTab.home)

                LogbookTab(showCreateJournal: $showCreateJournal, showAddEntry: $showAddEntry)
                    .tabItem { Label("Logbook", systemImage: "text.book.closed.fill") }
                    .tag(AppTab.logbook)

                InsightsTab()
                    .tabItem { Label("Insights", systemImage: "chart.bar.xaxis") }
                    .tag(AppTab.insights)

                LiveTab()
                    .tabItem { Label("Live", systemImage: "map.fill") }
                    .tag(AppTab.live)

                SettingsTab()
                    .tabItem { Label("Settings", systemImage: "gearshape.fill") }
                    .tag(AppTab.settings)
            }
            .tint(AppTheme.accent)
        }
        .sheet(isPresented: $showCreateJournal) {
            JournalEditorSheet(mode: .create)
                .environmentObject(store)
                .presentationDetents([.medium])
        }
        .sheet(isPresented: $showAddEntry) {
            EntryEditorSheet(mode: .create(journalID: store.selectedJournal?.id))
                .environmentObject(store)
                .presentationDetents([.large])
        }
    }
}

enum AppTab {
    case home
    case logbook
    case insights
    case live
    case settings
}
