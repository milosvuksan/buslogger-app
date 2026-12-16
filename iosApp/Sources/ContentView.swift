import SwiftUI
import UIKit

struct ContentView: View {
    @EnvironmentObject private var store: JournalStore
    @State private var selection: AppTab = .home
    @State private var showCreateJournal = false
    @State private var showAddEntry = false
    @State private var closing: EntryEditTarget?

    @AppStorage("appearance.dark") private var dark = true

    var body: some View {
        ZStack {
            AppBackground()
            TabView(selection: $selection) {
                HomeTab(selection: $selection, showCreateJournal: $showCreateJournal, showAddEntry: $showAddEntry)
                    .toolbar(.hidden, for: .tabBar)
                    .tabItem { Label("Overview", systemImage: "square.grid.2x2") }
                    .tag(AppTab.home)

                LogbookTab(showCreateJournal: $showCreateJournal, showAddEntry: $showAddEntry)
                    .toolbar(.hidden, for: .tabBar)
                    .tabItem { Label("Logbook", systemImage: "bus") }
                    .tag(AppTab.logbook)

                RoutesTab()
                    .toolbar(.hidden, for: .tabBar)
                    .tabItem { Label("Routes", systemImage: "map") }
                    .tag(AppTab.routes)

                InsightsTab()
                    .toolbar(.hidden, for: .tabBar)
                    .tabItem { Label("Stats", systemImage: "chart.bar.xaxis") }
                    .tag(AppTab.insights)

                SettingsTab()
                    .toolbar(.hidden, for: .tabBar)
                    .tabItem { Label("Settings", systemImage: "gearshape") }
                    .tag(AppTab.settings)
            }
            .safeAreaInset(edge: .top, spacing: 0) {
                VStack(spacing: 0) {
                    AppMasthead(selection: $selection, dark: $dark)
                    if selection != .home { OpenLogBar { closing = $0 } }
                }
            }
            .safeAreaInset(edge: .bottom, spacing: 0) {
                VStack(spacing: 0) {
                    if let removed = store.deletedEntry { undoBar(removed) }
                    JournalNavigation(selection: $selection) {
                        if store.visibleJournals.isEmpty { showCreateJournal = true }
                        else { showAddEntry = true }
                    }
                }
            }
            .tint(AppTheme.primaryLight)
        }
        .id(store.namespace)
        .onChange(of: store.namespace) { _ in
            showCreateJournal = false
            showAddEntry = false
            closing = nil
        }
        .preferredColorScheme(dark ? .dark : .light)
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

    private func undoBar(_ removed: EntryEditTarget) -> some View {
        let kind = removed.entry.entryKind
        let message = kind == "sighting" ? "Sighting deleted" : kind == "ride" ? "Ride deleted" : "Entry deleted"
        return HStack {
            Text(message)
            Spacer()
            Button { store.undoDeletion(removed) } label: {
                Text("Undo").frame(minWidth: 44, minHeight: 44)
            }
        }
        .padding(.horizontal, 16)
        .background(AppTheme.surface)
        .task(id: removed.id) {
            let extended = UIAccessibility.isVoiceOverRunning || UIAccessibility.isSwitchControlRunning
            UIAccessibility.post(notification: .announcement, argument: message + ". Undo available.")
            do { try await Task.sleep(nanoseconds: extended ? 25_000_000_000 : 8_000_000_000) }
            catch { return }
            if store.deletedEntry?.id == removed.id { store.deletedEntry = nil }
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

    var body: some View {
        let logs = store.openRides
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

private struct AppMasthead: View {
    @EnvironmentObject private var cloud: IOSCloudSyncService
    @Binding var selection: AppTab
    @Binding var dark: Bool

    var body: some View {
        HStack(spacing: 0) {
            Button { selection = .home } label: {
                (Text("Bus").foregroundColor(AppTheme.text) + Text("Logger").foregroundColor(AppTheme.primaryLight))
                    .font(.title3.bold()).lineLimit(1).minimumScaleFactor(0.7).frame(minHeight: 44)
            }
            .accessibilityLabel("BusLogger, Overview")
            Spacer(minLength: 4)
            Button { dark.toggle() } label: {
                Image(systemName: dark ? "sun.max" : "moon").frame(width: 44, height: 44)
            }
            .accessibilityLabel(dark ? "Switch to light mode" : "Switch to dark mode")
            Button { selection = .settings } label: {
                Image(systemName: "gearshape").frame(width: 44, height: 44)
            }
            .accessibilityLabel("Settings")
            .accessibilityAddTraits(selection == .settings ? .isSelected : [])
            if cloud.signedIn {
                Button { selection = .settings } label: {
                    Text(String(cloud.email.prefix(1)).uppercased())
                        .font(.subheadline.bold()).foregroundStyle(AppTheme.primaryLight)
                        .frame(width: 34, height: 34).background(AppTheme.surfaceAlt, in: Circle())
                        .frame(width: 44, height: 44)
                }.accessibilityLabel("Account settings")
            }
        }
        .buttonStyle(.plain)
        .foregroundStyle(AppTheme.textMuted)
        .padding(.leading, 16).padding(.trailing, 8).padding(.vertical, 6)
        .background(AppTheme.surface)
        .overlay(alignment: .bottom) { Hairline() }
    }
}

private struct JournalNavigation: View {
    @Environment(\.dynamicTypeSize) private var typeSize
    @Binding var selection: AppTab
    let add: () -> Void

    var body: some View {
        HStack(spacing: 0) {
            destination(.home, "Overview", "square.grid.2x2")
            destination(.logbook, "Logbook", "book")
            Button(action: add) {
                Image(systemName: "plus")
                    .font(.system(size: 21, weight: .medium)).foregroundStyle(.white)
                    .frame(width: 48, height: 48)
                    .background(AppTheme.primary, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            }
            .accessibilityLabel("Log entry")
            destination(.routes, "Routes", "map")
            destination(.insights, "Stats", "chart.bar")
        }
        .buttonStyle(.plain)
        .padding(.vertical, 6).padding(.horizontal, 4)
        .background(AppTheme.surface)
        .overlay(alignment: .top) { Hairline() }
    }

    private func destination(_ tab: AppTab, _ title: String, _ icon: String) -> some View {
        Button { selection = tab } label: {
            VStack(spacing: 4) {
                Image(systemName: icon).font(.system(size: 19, weight: selection == tab ? .bold : .regular))
                if !typeSize.isAccessibilitySize {
                    Text(title).font(.caption2.weight(.semibold)).lineLimit(1).minimumScaleFactor(0.75)
                }
            }
            .foregroundStyle(selection == tab ? AppTheme.primaryLight : AppTheme.textMuted)
            .frame(maxWidth: .infinity, minHeight: 48)
            .contentShape(Rectangle())
        }
        .accessibilityLabel(title)
        .accessibilityAddTraits(selection == tab ? .isSelected : [])
    }
}
