import SwiftUI
import UIKit

struct ContentView: View {
    @EnvironmentObject private var store: JournalStore
    @State private var selection: AppTab = .home
    @State private var showCreateJournal = false
    @State private var showAddEntry = false

    init() {
        let tabBar = UITabBarAppearance()
        tabBar.configureWithOpaqueBackground()
        tabBar.backgroundColor = UIColor(AppTheme.bgDeep)
        tabBar.shadowColor = UIColor(AppTheme.borderMuted)
        let item = UITabBarItemAppearance()
        item.normal.iconColor = UIColor(AppTheme.textMuted)
        item.normal.titleTextAttributes = [.foregroundColor: UIColor(AppTheme.textMuted), .font: UIFont.systemFont(ofSize: 10, weight: .semibold)]
        item.selected.iconColor = UIColor(AppTheme.primaryLight)
        item.selected.titleTextAttributes = [.foregroundColor: UIColor(AppTheme.primaryLight), .font: UIFont.systemFont(ofSize: 10, weight: .bold)]
        tabBar.stackedLayoutAppearance = item
        tabBar.inlineLayoutAppearance = item
        tabBar.compactInlineLayoutAppearance = item
        UITabBar.appearance().standardAppearance = tabBar
        UITabBar.appearance().scrollEdgeAppearance = tabBar
    }

    var body: some View {
        ZStack {
            AppBackground()
            TabView(selection: $selection) {
                HomeTab(selection: $selection, showCreateJournal: $showCreateJournal, showAddEntry: $showAddEntry)
                    .tabItem { Label("Overview", systemImage: "square.grid.2x2") }
                    .tag(AppTab.home)

                LogbookTab(showCreateJournal: $showCreateJournal, showAddEntry: $showAddEntry)
                    .tabItem { Label("Rides", systemImage: "bus") }
                    .tag(AppTab.logbook)

                InsightsTab()
                    .tabItem { Label("Stats", systemImage: "chart.bar.xaxis") }
                    .tag(AppTab.insights)

                SettingsTab()
                    .tabItem { Label("Settings", systemImage: "gearshape") }
                    .tag(AppTab.settings)
            }
            .tint(AppTheme.primaryLight)
        }
        .preferredColorScheme(.dark)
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
    case settings
}
