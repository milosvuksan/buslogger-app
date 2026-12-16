import SwiftUI
import UIKit

struct ContentView: View {
    @EnvironmentObject private var store: JournalStore
    @State private var selection: AppTab = .home
    @State private var showCreateJournal = false
    @State private var showAddEntry = false
    @State private var closing: EntryEditTarget?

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
                    .tabItem { Label("Logbook", systemImage: "bus") }
                    .tag(AppTab.logbook)

                RoutesTab()
                    .tabItem { Label("Routes", systemImage: "map") }
                    .tag(AppTab.routes)

                InsightsTab()
                    .tabItem { Label("Stats", systemImage: "chart.bar.xaxis") }
                    .tag(AppTab.insights)

                SettingsTab()
                    .tabItem { Label("Settings", systemImage: "gearshape") }
                    .tag(AppTab.settings)
            }
            .safeAreaInset(edge: .top, spacing: 0) {
                OpenLogBar { closing = $0 }
            }
            .tint(AppTheme.primaryLight)
        }
        .id(store.namespace)
        .onChange(of: store.namespace) { _ in
            showCreateJournal = false
            showAddEntry = false
            closing = nil
        }
        .preferredColorScheme(.dark)
        .alert("Collection error", isPresented: Binding(
            get: { store.loadError != nil },
            set: { if !$0 { store.loadError = nil } }
        )) {
            Button("OK", role: .cancel) { store.loadError = nil }
        } message: {
            Text(store.loadError ?? "")
        }
        .fullScreenCover(isPresented: $store.needsCitySetup) { CitySetup().environmentObject(store) }
        .sheet(item: $closing) { target in
            EntryEditorSheet(mode: .edit(journalID: target.journalID, entry: target.entry), closing: true)
                .environmentObject(store)
                .presentationDetents([.large])
        }
        .sheet(isPresented: $showCreateJournal) {
            JournalEditorSheet(mode: .create)
                .environmentObject(store)
                .presentationDetents([.medium])
        }
        .sheet(isPresented: $showAddEntry) {
            let current = store.selectedJournal
            let useCurrent = selection == .logbook && (store.modeScope.isEmpty || store.modeScope == "bus" || current?.accepts("belgrade") == true)
            EntryEditorSheet(mode: .create(journalID: useCurrent ? current?.id : store.destination(store.activeCity)?.id))
                .environmentObject(store)
                .presentationDetents([.large])
        }
    }
}

enum AppTab {
    case home
    case logbook
    case routes
    case insights
    case settings
}

/// Keep open rides accessible on every tab, independently of temporary logbook filters.
private struct OpenLogBar: View {
    @EnvironmentObject private var store: JournalStore
    let close: (EntryEditTarget) -> Void

    private var targets: [EntryEditTarget] {
        store.journals.flatMap { journal in
            journal.entries.compactMap { entry -> EntryEditTarget? in
                guard entry.isOpen, entry.entryKind == "ride", entry.exitTime.isEmpty,
                      entry.exitStation == nil, store.preferences.enabled.contains(entry.networkId) else { return nil }
                return EntryEditTarget(journalID: journal.id, entry: entry)
            }
        }.sorted { $0.entry.sightingSortKey > $1.entry.sightingSortKey }
    }

    var body: some View {
        let logs = targets
        if let latest = logs.first {
            AdaptiveRow(spacing: 6) {
                VStack(alignment: .leading, spacing: 3) {
                    Eyebrow(text: logs.count == 1 ? "Open log" : "\(logs.count) open logs")
                    Text(latest.entry.rideTitle + " · " + latest.entry.timeOfSighting)
                        .font(.subheadline.bold()).lineLimit(2)
                }
                Spacer(minLength: 0)
                if logs.count == 1 {
                    Button("Close log") { close(latest) }
                        .buttonStyle(.borderedProminent)
                } else {
                    Menu("Close log") {
                        ForEach(logs) { target in
                            let name = store.journals.first { $0.id == target.journalID }?.name ?? ""
                            Button([name, target.entry.rideTitle, target.entry.sightingLabel]
                                .filter { !$0.isEmpty }.joined(separator: " · ")) { close(target) }
                        }
                    }
                    .buttonStyle(.bordered)
                }
            }
            .padding(.horizontal)
            .padding(.vertical, 6)
            .background(AppTheme.surface)
        }
    }
}
