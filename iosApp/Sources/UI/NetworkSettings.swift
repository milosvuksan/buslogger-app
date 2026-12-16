import SwiftUI
import shared

struct NetworkSettings: View {
    @EnvironmentObject private var store: JournalStore

    var body: some View {
        SectionLabel(title: "Public transport")
        Panel {
            ForEach(transitCities, id: \.self) { city in
                let active = store.preferences.enabled.contains(city)
                Toggle(cityName(city), isOn: Binding(get: { active }, set: { desired in
                    store.configure(transitCities.filter { $0 == city ? desired : store.preferences.enabled.contains($0) })
                })).disabled(active && store.preferences.enabled.count == 1)
            }
            Text("Hiding a city keeps your entries and sharing settings. Change public visibility under Public sharing.")
                .font(.caption).foregroundStyle(AppTheme.textMuted)
            if store.preferences.enabled.count > 1 {
                Picker("Default city", selection: Binding(get: { store.preferences.defaultNetwork }, set: {
                    store.preferences.defaultNetwork = $0
                    store.persistCloudSettings()
                })) {
                    ForEach(store.preferences.enabled, id: \.self) { Text(cityName($0)).tag($0) }
                }
            }
            if store.preferences.enabled.contains("belgrade") {
                Picker("Belgrade mode", selection: Binding(get: { store.preferences.preferredMode }, set: {
                    store.preferences.preferredMode = $0
                    store.persistCloudSettings()
                })) {
                    ForEach(transitModes, id: \.self) { Text(modeName($0)).tag($0) }
                }
            }
        }
        ForEach(store.preferences.enabled, id: \.self) { city in
            SectionLabel(title: cityName(city))
            Panel {
                let available = store.journals.filter { $0.accepts(city) }
                if !available.isEmpty {
                    ChoiceField(title: cityName(city) + " default collection",
                                choices: available.map { .journal($0) },
                                selectedID: store.destination(city)?.id) {
                        store.setDestination(city: city, journalID: $0)
                    }
                } else {
                    Text("Create a mixed or \(cityName(city)) collection to start logging.").font(.caption)
                }
                NetworkStatus(city: city)
            }
        }
    }
}

private struct NetworkStatus: View {
    @EnvironmentObject private var store: JournalStore
    let city: String
    @State private var status = ""
    @State private var busy = false
    private struct Metadata: Decodable { let version: String }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("Offline map and nearby stations")
            Text(status).foregroundStyle(AppTheme.textMuted)
            Button { Task { await refresh() } } label: {
                Text(busy ? "Updating…" : "Refresh station list").frame(minHeight: 44)
            }
            .accessibilityLabel("Refresh " + cityName(city) + " station list")
            .disabled(busy)
            if let fleet = store.fleets[city] {
                Text("Models and sizes · " + fleet.version)
            }
            if let state = store.fleetStatus[city] { Text(state).foregroundStyle(AppTheme.textMuted) }
            Button { Task { await store.refreshFleet(city) } } label: {
                Text(store.refreshingFleets.contains(city) ? "Checking models…" : "Refresh models and sizes")
                    .frame(minHeight: 44)
            }
            .accessibilityLabel("Refresh " + cityName(city) + " models and sizes")
            .disabled(store.refreshingFleets.contains(city))
            if city == "belgrade" {
                Text("Grad Beograd · Sekretarijat za javni prevoz · 13 Dec 2026. Adapted for search and display. Train stops vary by service.")
                AdaptiveRow {
                    Link("Urban", destination: URL(string: "https://data.gov.rs/sr/datasets/gradski-javni-prevoz-u-beogradu-gtfs/")!).frame(minWidth: 44, minHeight: 44)
                    Link("Suburban", destination: URL(string: "https://data.gov.rs/sr/datasets/prigradski-javni-prevoz-u-u-beogradu-gtfs/")!).frame(minWidth: 44, minHeight: 44)
                    Link("© OpenStreetMap contributors", destination: URL(string: "https://www.openstreetmap.org/copyright")!).frame(minHeight: 44)
                }
            }
        }.font(.caption).task(id: city) { status = version() }
    }

    @MainActor private func version() -> String {
        let repository = IOSCloudSyncService.shared.catalog
        if let raw = repository.cachedJsonFor(networkId: city),
           let data = try? JSONDecoder().decode(Metadata.self, from: Data(raw.utf8)) {
            return "Cached stations · " + data.version
        }
        let folder = city == "belgrade" ? "network/belgrade" : "network"
        if let url = Bundle.main.url(forResource: "stations", withExtension: "json", subdirectory: folder),
           let raw = try? Data(contentsOf: url), let data = try? JSONDecoder().decode(Metadata.self, from: raw) {
            return "Bundled stations · " + data.version
        }
        return "Station list unavailable"
    }

    @MainActor private func refresh() async {
        busy = true
        defer { busy = false }
        do {
            _ = try await IOSCloudSyncService.shared.catalog.refreshJsonFor(networkId: city)
            status = version()
        } catch {
            status = "Update failed. " + version()
        }
    }
}

struct CityReassignment: Identifiable {
    let id = UUID()
    let journal: IOSJournal
    let entries: [IOSJournalEntry]
}

struct ReassignmentSheet: View {
    @EnvironmentObject private var store: JournalStore
    @Environment(\.dismiss) private var dismiss
    let request: CityReassignment
    @State private var selected = Set<String>()
    @State private var target = ""
    @State private var mode = "bus"
    @State private var confirm = false

    private var targets: [IOSJournal] { store.journals.filter { $0.accepts("belgrade") } }
    private var selectedEntries: [IOSJournalEntry] { request.entries.filter { selected.contains($0.id) } }
    private var stationCount: Int { selectedEntries.filter { $0.boardingStation != nil || $0.exitStation != nil }.count }

    var body: some View {
        NavigationStack {
            List {
                Section("Belgrade destination") {
                    if targets.isEmpty { Text("Create a mixed or Belgrade collection first.") }
                    else {
                        ChoiceField(title: "Collection", choices: targets.map { .journal($0) },
                                    selectedID: target) { target = $0 }
                    }
                    Picker("Mode", selection: $mode) {
                        ForEach(transitModes, id: \.self) { Text(modeName($0)).tag($0) }
                    }
                    Text("Dates, times, garage numbers, line text and models stay. Operator and vehicle links, route IDs and Novi Sad stops are cleared.")
                    Text("\(selected.count) selected · \(stationCount) with stations")
                }
                Section("From " + request.journal.name) {
                    Button(selected.count == request.entries.count ? "Clear selection" : "Select all shown") {
                        selected = selected.count == request.entries.count ? [] : Set(request.entries.map(\.id))
                    }
                    ForEach(request.entries) { entry in
                        Button {
                            if !selected.insert(entry.id).inserted { selected.remove(entry.id) }
                        } label: {
                            HStack {
                                Image(systemName: selected.contains(entry.id) ? "checkmark.circle.fill" : "circle")
                                    .accessibilityHidden(true)
                                VStack(alignment: .leading) {
                                    Text([entry.displayNumber, entry.lineNumber, entry.sightingLabel].filter { !$0.isEmpty }.joined(separator: " · "))
                                    if let stops = entry.stationSummary { Text(stops).font(.caption) }
                                }
                            }
                            .frame(minHeight: 44)
                        }
                        .accessibilityAddTraits(selected.contains(entry.id) ? .isSelected : [])
                    }
                }
            }
            .navigationTitle("Reassign to Belgrade")
            .navigationBarTitleDisplayMode(.inline)
            .onAppear {
                guard target.isEmpty else { return }
                target = request.journal.accepts("belgrade") ? request.journal.id : store.destination("belgrade")?.id ?? ""
            }
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Review") { confirm = true }.disabled(selected.isEmpty || target.isEmpty)
                }
            }
            .confirmationDialog("Move \(selected.count) entries to \(targets.first { $0.id == target }?.name ?? "") and clear stops from \(stationCount)?",
                                isPresented: $confirm, titleVisibility: .visible) {
                Button("Reassign to Belgrade", role: .destructive) {
                    if store.moveToBelgrade(request.journal, ids: selected, target: target, mode: mode) { dismiss() }
                }
            }
        }
    }
}
