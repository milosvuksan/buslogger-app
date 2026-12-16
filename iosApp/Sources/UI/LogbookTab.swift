import SwiftUI
import UniformTypeIdentifiers
import UIKit

enum LogbookSortOption: String, CaseIterable, Identifiable {
    case garageAscending = "Garage no. ↑"
    case garageDescending = "Garage no. ↓"
    case newest = "Newest entry"
    case oldest = "Oldest entry"
    case mostSightings = "Most entries"
    case fewestSightings = "Fewest entries"

    var id: String { rawValue }
}

enum LogbookDateFilter: String, CaseIterable, Identifiable {
    case all = "All time"
    case last7 = "Last 7 days"
    case last30 = "Last 30 days"
    case last90 = "Last 90 days"
    case lastYear = "Last 12 months"

    var id: String { rawValue }

    var days: Int? {
        switch self {
        case .all: return nil
        case .last7: return 7
        case .last30: return 30
        case .last90: return 90
        case .lastYear: return 365
        }
    }

    func includes(_ entry: IOSJournalEntry, today: Date = .now) -> Bool {
        guard let days else { return true }
        let formatter = ISO8601DateFormatter.entryDateFormatter
        var calendar = Calendar(identifier: .iso8601)
        calendar.timeZone = formatter.timeZone
        let end = calendar.startOfDay(for: today)
        guard let date = formatter.date(from: String(entry.dateOfSighting.prefix(10))),
              let start = calendar.date(byAdding: .day, value: -(days - 1), to: end)
        else { return false }
        return (start...end).contains(date)
    }
}

private struct ClassificationBatch: Identifiable {
    let id = UUID()
    let journal: IOSJournal
    let entryIDs: Set<String>
    let kind: String
}

/// Keep normalized labels local to the view and refresh them when a collection changes.
private final class LogbookSearch {
    private var source: [IOSJournalEntry] = []
    private var labels: [String] = []

    func filter(_ entries: [IOSJournalEntry], query: String) -> [IOSJournalEntry] {
        if query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return entries }
        let terms = stationSearchText(query).split(separator: " ")
        guard !terms.isEmpty else { return [] }
        if source != entries {
            source = entries
            labels = entries.map { entry in
                let fields = [
                    entry.garageNumber, entry.lineNumber, entry.lineTitle, entry.busModel, entry.busSize,
                    entry.dateOfSighting, entry.timeOfSighting, entry.exitTime, entry.kindLabel,
                    cityName(entry.networkId), modeName(entry.mode), entry.operatorId, entry.vehicleId, entry.serviceNumber,
                    entry.boardingStation?.label ?? "", entry.exitStation?.label ?? ""
                ]
                return stationSearchText(fields.joined(separator: " "))
            }
        }
        return entries.indices.compactMap { index in
            terms.allSatisfy { labels[index].contains($0) } ? entries[index] : nil
        }
    }
}

struct LogbookTab: View {
    @EnvironmentObject private var store: JournalStore
    @Binding var showCreateJournal: Bool
    @Binding var showAddEntry: Bool
    @State private var edit: EntryEditTarget?
    @State private var journalToRename: IOSJournal?
    @State private var showImporter = false
    @State private var exportedFile: ExportedJournalFile?
    @State private var importMessage: String?
    @State private var importError: String?
    @State private var selectedGarageEntries: [IOSJournalEntry] = []
    @State private var pendingHistoryEdit: EntryEditTarget?
    @State private var byVehicle = false
    @State private var entryOrder = LogbookSortOption.newest
    @State private var showMergeSheet = false
    @State private var sortOrder: LogbookSortOption = .garageAscending
    @State private var dateFilter: LogbookDateFilter = .all
    @State private var searchText = ""
    @State private var search = LogbookSearch()
    @State private var lineFilter = ""
    @State private var modelFilter = ""
    @State private var sizeFilter = ""
    @State private var showFilters = false
    @State private var confirmDelete = false
    @State private var confirmExport = false
    @State private var kindFilter = ""
    @State private var batch: ClassificationBatch?
    @State private var reassignment: CityReassignment?

    private var journalEntriesForSelection: [IOSJournalEntry] {
        store.selectedJournal?.entries.filter(store.visible) ?? []
    }

    private var activeFilterCount: Int {
        [!kindFilter.isEmpty, !lineFilter.isEmpty, !modelFilter.isEmpty, !sizeFilter.isEmpty, dateFilter != .all]
            .filter { $0 }.count
    }

    private var filteredEntries: [IOSJournalEntry] {
        search.filter(journalEntriesForSelection, query: searchText).filter { entry in
            (kindFilter.isEmpty || entry.entryKind == kindFilter)
                && (lineFilter.isEmpty || entry.lineNumber == lineFilter)
                && (modelFilter.isEmpty || entry.busModel == modelFilter)
                && (sizeFilter.isEmpty || entry.busSize == sizeFilter)
                && dateFilter.includes(entry)
        }
    }

    private typealias EntryGroup = (garageNumber: String, entries: [IOSJournalEntry])

    private func group(_ filteredEntries: [IOSJournalEntry]) -> [EntryGroup] {
        if !byVehicle {
            return filteredEntries.sorted { left, right in
                entryOrder == .oldest ? left.sightingSortKey < right.sightingSortKey : left.sightingSortKey > right.sightingSortKey
            }.map { (garageNumber: "entry:" + $0.id, entries: [$0]) }
        }
        let groups = Dictionary(grouping: filteredEntries.filter { !$0.vehicleKey.isEmpty }) { $0.vehicleKey }
            .map { key, value in
                (garageNumber: key, entries: value.sorted { $0.sightingSortKey > $1.sightingSortKey })
            }
        let byGarage: ((garageNumber: String, entries: [IOSJournalEntry]), (garageNumber: String, entries: [IOSJournalEntry])) -> Bool = { lhs, rhs in
            let left = Int(lhs.garageNumber) ?? Int.max
            let right = Int(rhs.garageNumber) ?? Int.max
            return left != right ? left < right : lhs.garageNumber < rhs.garageNumber
        }
        let numbered = groups.sorted { lhs, rhs in
            switch sortOrder {
            case .garageAscending:
                return byGarage(lhs, rhs)
            case .garageDescending:
                let left = Int(lhs.garageNumber), right = Int(rhs.garageNumber)
                if (left == nil) != (right == nil) { return left != nil }
                if let left, let right, left != right { return left > right }
                return lhs.garageNumber < rhs.garageNumber
            case .newest:
                let left = lhs.entries.first?.sightingSortKey ?? "", right = rhs.entries.first?.sightingSortKey ?? ""
                return left != right ? left > right : byGarage(lhs, rhs)
            case .oldest:
                let left = lhs.entries.last?.sightingSortKey ?? "", right = rhs.entries.last?.sightingSortKey ?? ""
                return left != right ? left < right : byGarage(lhs, rhs)
            case .mostSightings:
                return lhs.entries.count != rhs.entries.count ? lhs.entries.count > rhs.entries.count : byGarage(lhs, rhs)
            case .fewestSightings:
                return lhs.entries.count != rhs.entries.count ? lhs.entries.count < rhs.entries.count : byGarage(lhs, rhs)
            }
        }
        // Neither a route nor a service number identifies a vehicle. Keep
        // unnumbered entries separate, including repeated rides on one line.
        let standalone = filteredEntries.filter { $0.vehicleKey.isEmpty }.sorted {
            sortOrder == .oldest ? $0.sightingSortKey < $1.sightingSortKey : $0.sightingSortKey > $1.sightingSortKey
        }
        return numbered + standalone.map { (garageNumber: "entry:" + $0.id, entries: [$0]) }
    }

    private func distinctValues(_ keyPath: KeyPath<IOSJournalEntry, String>) -> [String] {
        Array(Set(journalEntriesForSelection.map { $0[keyPath: keyPath] }.filter { !$0.isEmpty }))
            .sorted { $0.localizedStandardCompare($1) == .orderedAscending }
    }

    private func clearFilters() {
        searchText = ""
        kindFilter = ""
        lineFilter = ""
        modelFilter = ""
        sizeFilter = ""
        dateFilter = .all
    }

    private var hasActiveFilters: Bool {
        activeFilterCount > 0 || !searchText.trimmingCharacters(in: .whitespaces).isEmpty
    }

    var body: some View {
        let matches = filteredEntries
        let groups = group(matches)
        ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                ScreenHeader(title: "Logbook") {
                    HStack(spacing: 8) {
                        actionsMenu(matches)
                    }
                }
                .padding(.bottom, 6)
                NetworkScope()

                if store.visibleJournals.isEmpty {
                    EmptyState(
                        systemImage: "bus",
                        title: "No collections yet",
                        subtitle: "Use one collection or split entries by city, depot or season.",
                        actionTitle: "Create collection"
                    ) { showCreateJournal = true }
                    Button("Import JSON") { showImporter = true }
                        .buttonStyle(GhostButtonStyle())
                } else {
                    if store.visibleJournals.count > 1 { collectionPills }
                    if !journalEntriesForSelection.isEmpty {
                        Picker("Logbook view", selection: $byVehicle) {
                            Text("Entries").tag(false)
                            Text("By vehicle").tag(true)
                        }.adaptiveSegments()
                        Picker("Entry type", selection: $kindFilter) {
                            Text("All").tag("")
                            Text("Rides").tag("ride")
                            Text("Sightings").tag("sighting")
                            Text("Unclassified").tag("unknown")
                        }.adaptiveSegments()
                    }
                    searchRow
                    if showFilters { filterPanel }
                    summaryRow(entries: matches.count, buses: Set(matches.map(\.vehicleKey).filter { !$0.isEmpty }).count)
                    classifyMenu(matches)
                    journalEntries(groups)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 20)
        }
        .background(AppBackground())
        .scrollDismissesKeyboard(.interactively)
        .onChange(of: store.cityScope) { _ in clearFilters() }
        .onChange(of: store.modeScope) { _ in clearFilters() }
        .onChange(of: store.selectedJournal?.id) { _ in clearFilters() }
        .sheet(item: $edit) { target in
            EntryEditorSheet(mode: .edit(journalID: target.journalID, entry: target.entry))
                .environmentObject(store)
                .presentationDetents([.large])
        }
        .sheet(item: $reassignment) { data in
            ReassignmentSheet(request: data).environmentObject(store)
        }
        .sheet(item: $journalToRename) { journal in
            JournalEditorSheet(mode: .rename(journal: journal))
                .environmentObject(store)
                .presentationDetents([.medium])
        }
        .sheet(isPresented: Binding(
            get: { !selectedGarageEntries.isEmpty },
            set: { if !$0 { selectedGarageEntries = [] } }
        ), onDismiss: {
            if let target = pendingHistoryEdit {
                pendingHistoryEdit = nil
                edit = target
            }
        }) {
            GarageEntriesSheet(entries: selectedGarageEntries) { entry in
                if let journal = store.selectedJournal, journal.entries.contains(entry) {
                    pendingHistoryEdit = EntryEditTarget(journalID: journal.id, entry: entry)
                } else {
                    store.loadError = "This entry is no longer available."
                }
            }
            .presentationDetents([.medium, .large])
        }
        .sheet(isPresented: $showMergeSheet) {
            if let source = store.selectedJournal {
                MergeJournalSheet(source: source, targets: mergeTargets(source)) { target in
                    store.mergeJournal(id: source.id, into: target.id)
                }
                .presentationDetents([.medium, .large])
            }
        }
        .confirmationDialog("Export the full collection, including entries hidden by city and filters?",
                            isPresented: $confirmExport, titleVisibility: .visible) {
            Button("Export JSON") { handleExport() }
        }
        .sheet(item: $exportedFile) { file in
            ShareSheet(items: [file.url])
        }
        .fileImporter(isPresented: $showImporter, allowedContentTypes: [.json]) { result in
            handleImport(result)
        }
        .confirmationDialog(
            "Delete \"\(store.selectedJournal?.name ?? "collection")\" and every entry in it?",
            isPresented: $confirmDelete,
            titleVisibility: .visible
        ) {
            Button("Delete collection", role: .destructive) {
                if let id = store.selectedJournal?.id { store.deleteJournal(id: id) }
            }
        }
        .alert(item: $batch) { value in
            Alert(
                title: Text("Mark as " + value.kind + "s?"),
                message: Text("This changes \(value.entryIDs.count) unclassified entries matching your current filters in “\(value.journal.name)”. Other entries stay unchanged."),
                primaryButton: .default(Text("Confirm")) {
                    store.classifyUnknown(in: value.journal, ids: value.entryIDs, as: value.kind)
                    kindFilter = value.kind
                },
                secondaryButton: .cancel()
            )
        }
        .alert("Import complete", isPresented: Binding(
            get: { importMessage != nil },
            set: { if !$0 { importMessage = nil } }
        )) {
            Button("OK", role: .cancel) { importMessage = nil }
        } message: {
            Text(importMessage ?? "")
        }
        .alert("Import failed", isPresented: Binding(
            get: { importError != nil },
            set: { if !$0 { importError = nil } }
        )) {
            Button("OK", role: .cancel) { importError = nil }
        } message: {
            Text(importError ?? "")
        }
    }

    private func mergeTargets(_ source: IOSJournal) -> [IOSJournal] {
        let offered = Set(store.visibleJournals.map(\.id))
        return store.journals.filter { $0.id != source.id && offered.contains($0.id) }
    }

    @ViewBuilder private func classifyMenu(_ matches: [IOSJournalEntry]) -> some View {
        let ids = Set(matches.filter { $0.entryKind == "unknown" }.map(\.id))
        if !ids.isEmpty, let journal = store.selectedJournal {
            Menu {
                ForEach(["ride", "sighting"], id: \.self) { kind in
                    Button("Mark as \(kind)s (\(ids.count))") {
                        batch = ClassificationBatch(journal: journal, entryIDs: ids, kind: kind)
                    }
                }
            } label: {
                AdaptiveRow {
                    Text("\(ids.count) unclassified").foregroundStyle(AppTheme.textMuted)
                    Spacer(minLength: 0)
                    Label("Classify entries", systemImage: "chevron.down")
                }
                .font(.subheadline)
                .frame(minHeight: 44)
            }
        }
    }

    private func actionsMenu(_ filteredEntries: [IOSJournalEntry]) -> some View {
        Menu {
            Button { showCreateJournal = true } label: { Label("New collection", systemImage: "plus.rectangle.on.rectangle") }
            Button { showImporter = true } label: { Label("Import JSON", systemImage: "square.and.arrow.down") }
            if let journal = store.selectedJournal {
                if store.preferences.enabled.contains("belgrade") && filteredEntries.contains(where: { $0.networkId == "novi_sad" }) {
                    Button("Reassign entries to Belgrade…") {
                        reassignment = CityReassignment(journal: journal, entries: filteredEntries.filter { $0.networkId == "novi_sad" })
                    }
                }
                Button { confirmExport = true } label: { Label("Export JSON", systemImage: "square.and.arrow.up") }
                Button { journalToRename = store.selectedJournal } label: { Label("Rename", systemImage: "pencil") }
                Button { showMergeSheet = true } label: { Label("Merge into…", systemImage: "arrow.triangle.merge") }
                    .disabled(mergeTargets(journal).isEmpty || journal.entries.contains { !store.preferences.enabled.contains($0.networkId) })
                Button(role: .destructive) { confirmDelete = true } label: { Label("Delete collection", systemImage: "trash") }
                    .disabled(journal.entries.contains { !store.preferences.enabled.contains($0.networkId) })
            }
        } label: {
            Image(systemName: "ellipsis")
                .font(.system(size: 17, weight: .semibold))
                .foregroundStyle(AppTheme.textSoft)
                .frame(width: 44, height: 44)
                .background(AppTheme.surface, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).stroke(AppTheme.border, lineWidth: 1))
        }
        .accessibilityLabel("Collection actions")
    }

    private var collectionPills: some View {
        ChoiceField(title: "Collection",
                    choices: store.visibleJournals.map { .journal($0, showCount: true) },
                    selectedID: store.selectedJournal?.id, compactChoices: true) { id in
            store.setDefaultJournal(id: id)
        }
    }

    private var searchRow: some View {
        HStack(spacing: 8) {
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass")
                    .foregroundStyle(AppTheme.textMuted)
                TextField("Vehicle, line, model or station", text: $searchText)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                if !searchText.isEmpty {
                    Button { searchText = "" } label: {
                        Image(systemName: "xmark.circle.fill").foregroundStyle(AppTheme.textMuted)
                            .frame(width: 44, height: 44).contentShape(Rectangle())
                    }
                    .accessibilityLabel("Clear search")
                }
            }
            .telemetryField()
            IconSquare(
                systemName: "line.3.horizontal.decrease",
                label: showFilters ? "Hide filters" : "Show filters",
                filled: showFilters,
                badge: activeFilterCount
            ) {
                withAnimation(.easeOut(duration: 0.2)) { showFilters.toggle() }
            }
        }
    }

    private var filterPanel: some View {
        Panel(rows: true) {
            if byVehicle {
                filterPicker("Sort", selection: $sortOrder, options: LogbookSortOption.allCases) { $0.rawValue }
            } else {
                filterPicker("Sort", selection: $entryOrder, options: [.newest, .oldest]) { $0.rawValue }
            }
            Hairline()
            filterPicker("Range", selection: $dateFilter, options: LogbookDateFilter.allCases) { $0.rawValue }
            Hairline()
            valuePicker("Line", selection: $lineFilter, values: distinctValues(\.lineNumber))
            Hairline()
            valuePicker("Model", selection: $modelFilter, values: distinctValues(\.busModel))
            Hairline()
            valuePicker("Size", selection: $sizeFilter, values: distinctValues(\.busSize))
        }
    }

    private func filterPicker<Option: Hashable>(
        _ title: String,
        selection: Binding<Option>,
        options: [Option],
        label: @escaping (Option) -> String
    ) -> some View {
        AdaptiveRow {
            Eyebrow(text: title, color: AppTheme.textMuted)
                .fixedSize()
            Spacer(minLength: 8)
            Picker(title, selection: selection) {
                ForEach(options, id: \.self) { option in
                    Text(label(option)).lineLimit(1).tag(option)
                }
            }
            .pickerStyle(.menu)
            .tint(AppTheme.text)
            .frame(minHeight: 44)
        }
        .padding(.vertical, 2)
    }

    private func valuePicker(_ title: String, selection: Binding<String>, values: [String]) -> some View {
        filterPicker(title, selection: selection, options: [""] + values) { $0.isEmpty ? "Any" : $0 }
    }

    private func summaryRow(entries: Int, buses: Int) -> some View {
        HStack {
            Eyebrow(text: "\(entries) entries · \(buses) vehicles", color: AppTheme.textMuted)
            Spacer()
            if hasActiveFilters {
                Button(action: clearFilters) {
                    Eyebrow(text: "Clear ×", color: AppTheme.primaryLight).frame(minWidth: 44, minHeight: 44)
                }
                .buttonStyle(.plain)
            }
        }
        .padding(.top, 4)
    }

    private func journalEntries(_ groupedEntries: [EntryGroup]) -> some View {
        Group {
            if groupedEntries.isEmpty && !journalEntriesForSelection.isEmpty {
                EmptyState(
                    systemImage: "line.3.horizontal.decrease",
                    title: "Nothing matches",
                    subtitle: "Try a broader search or clear the line, model, size or date filters.",
                    actionTitle: "Clear filters",
                    action: clearFilters
                )
            } else if groupedEntries.isEmpty {
                EmptyState(
                    systemImage: "bus",
                    title: "No entries in \(store.selectedJournal?.name ?? "this collection")",
                    subtitle: "Log a line or a vehicle number. You can add more details later.",
                    actionTitle: "Log first entry"
                ) { showAddEntry = true }
            } else {
                LazyVStack(spacing: 8) {
                    ForEach(groupedEntries, id: \.garageNumber) { group in
                        if let entry = group.entries.first, !byVehicle || entry.vehicleKey.isEmpty {
                            Button {
                                if let id = store.selectedJournal?.id {
                                    edit = EntryEditTarget(journalID: id, entry: entry)
                                }
                            } label: {
                                LogEntryRow(entry: entry)
                            }
                            .buttonStyle(.plain)
                            .accessibilityHint("Edit this entry.")
                        } else {
                            Button { selectedGarageEntries = group.entries } label: {
                                BusCard(garageNumber: group.garageNumber, entries: group.entries)
                            }
                            .buttonStyle(.plain)
                            .accessibilityHint("Opens the entries for this vehicle.")
                        }
                    }
                }
            }
        }
    }

    private func handleImport(_ result: Result<URL, Error>) {
        do {
            let url = try result.get()
            let granted = url.startAccessingSecurityScopedResource()
            defer {
                if granted {
                    url.stopAccessingSecurityScopedResource()
                }
            }

            let data = try Data(contentsOf: url)
            let json = String(decoding: data, as: UTF8.self)
            let imported = try store.importJournals(from: json)
            if let selectedID = imported.selectedJournalID {
                store.setDefaultJournal(id: selectedID)
            }
            importMessage = imported.importedCount == 1
                ? "Imported 1 collection from JSON."
                : "Imported \(imported.importedCount) collections from JSON."
        } catch {
            importError = error.localizedDescription
        }
    }

    private func handleExport() {
        do {
            guard let journalID = store.selectedJournal?.id else { return }
            exportedFile = try store.exportJournalFile(journalID: journalID)
        } catch {
            importError = error.localizedDescription
        }
    }
}

private struct MergeJournalSheet: View {
    let source: IOSJournal
    let targets: [IOSJournal]
    let onMerge: (IOSJournal) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var targetID: String?

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Text("Move all \(source.entries.count) entries from \"\(source.name)\" into the collection below, then remove \"\(source.name)\". This includes filtered entries. If the city restrictions differ, the result will be mixed. Duplicate entries are skipped.")
                        .foregroundStyle(AppTheme.textMuted)
                        .listRowBackground(Color.clear)
                }
                Section("Merge into") {
                    ChoiceField(title: "Destination", choices: targets.map { .journal($0, showCount: true) },
                                selectedID: targetID) { targetID = $0 }
                }
            }
            .scrollContentBackground(.hidden)
            .background(AppBackground())
            .navigationTitle("Merge collection")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Merge") {
                        if let target = targets.first(where: { $0.id == targetID }) { onMerge(target) }
                        dismiss()
                    }
                    .disabled(targetID == nil)
                }
            }
            .onAppear { targetID = targetID ?? targets.first?.id }
        }
    }
}

/// A line-only entry can be opened directly without inventing a vehicle.
private struct LogEntryRow: View {
    let entry: IOSJournalEntry

    var body: some View {
        let line = entry.lineNumber.isEmpty ? "" : (entry.mode == "bg_voz" ? "Corridor " : "Line ") + entry.lineNumber
        let vehicle = entry.garageNumber.isEmpty ? "" : "#" + entry.garageNumber
        let service = entry.serviceNumber.isEmpty ? "" : "Train " + entry.serviceNumber
        let heading = [line, vehicle, service].filter { !$0.isEmpty }.joined(separator: " · ")
        let details = [entry.operatorId, entry.busModel, entry.busSize].filter { !$0.isEmpty }.joined(separator: " · ")
        return Panel(padding: EdgeInsets(top: 12, leading: 14, bottom: 12, trailing: 14)) {
            VStack(alignment: .leading, spacing: 5) {
                HStack {
                    Text(heading.isEmpty ? modeName(entry.mode) : heading).font(.headline)
                    Spacer(minLength: 4)
                    Image(systemName: "pencil").foregroundStyle(AppTheme.primaryLight).accessibilityHidden(true)
                }
                Text([entry.kindLabel, cityName(entry.networkId), modeName(entry.mode)].joined(separator: " · "))
                    .font(.caption).foregroundStyle(AppTheme.eyebrow)
                if !entry.lineTitle.isEmpty { Text(entry.lineTitle).font(.subheadline) }
                if !details.isEmpty { Text(details).font(.caption).foregroundStyle(AppTheme.textSoft) }
                if let stations = entry.stationSummary { Text(stations).font(.caption) }
                Text(entry.sightingLabel).font(.mono(12)).foregroundStyle(AppTheme.textSoft)
            }
            .multilineTextAlignment(.leading)
            .frame(minHeight: 44)
        }
    }
}

/// One bus in the ride list: logo, garage number, lines ridden, model and ride count.
private struct BusCard: View {
    let garageNumber: String
    let entries: [IOSJournalEntry]

    private var latest: IOSJournalEntry? { entries.first }
    private var lines: [String] {
        var seen = Set<String>()
        return entries.map(\.lineNumber).filter { !$0.isEmpty && seen.insert($0).inserted }
    }

    var body: some View {
        let routes = lines
        let number = latest?.displayNumber ?? garageNumber
        let model = [latest?.effectiveModel ?? "", latest?.busSize ?? ""].filter { !$0.isEmpty }.joined(separator: " · ")
        return Panel(padding: EdgeInsets(top: 12, leading: 14, bottom: 12, trailing: 14)) {
            HStack(alignment: .top, spacing: 10) {
                LogoTile(assetName: latest?.logoAssetName ?? "gspns", size: 40)
                VStack(alignment: .leading, spacing: 4) {
                    HStack {
                        Text(number).font(.mono(17, .bold)).foregroundStyle(AppTheme.text)
                        Spacer(minLength: 4)
                        Text("\(entries.count)×")
                            .font(.mono(16, .bold))
                            .foregroundStyle(entries.count > 1 ? AppTheme.accent : AppTheme.text)
                            .accessibilityLabel("\(entries.count) " + (entries.count == 1 ? "entry" : "entries"))
                    }
                    if let latest, latest.networkId == "belgrade" {
                        Text(["Belgrade", modeName(latest.mode), latest.operatorId].filter { !$0.isEmpty }.joined(separator: " · "))
                            .font(.caption).foregroundStyle(AppTheme.primaryLight)
                    }
                    if !routes.isEmpty {
                        let more = routes.count > 3 ? " +\(routes.count - 3)" : ""
                        Text("Lines " + routes.prefix(3).joined(separator: ", ") + more)
                            .font(.caption).foregroundStyle(AppTheme.eyebrow)
                    }
                    if !model.isEmpty { Text(model).font(.caption).foregroundStyle(AppTheme.textSoft) }
                    Text(latest?.sightingLabel ?? "").font(.mono(11, .regular)).foregroundStyle(AppTheme.textMuted)
                }.multilineTextAlignment(.leading)
            }
        }
    }
}

/// Bus logo on a light tile so dark logos stay legible on the dark theme.
private struct LogoTile: View {
    let assetName: String
    let size: CGFloat

    var body: some View {
        BusLogoView(assetName: assetName, size: size - 10)
            .accessibilityHidden(true)
            .frame(width: size, height: size)
            .background(Color.white.opacity(0.92), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
    }
}

struct GarageEntriesSheet: View {
    let entries: [IOSJournalEntry]
    let onEdit: (IOSJournalEntry) -> Void
    @Environment(\.dismiss) private var dismiss

    private var sorted: [IOSJournalEntry] { entries.sorted { $0.sightingSortKey > $1.sightingSortKey } }

    private var lineCounts: [(line: String, count: Int)] {
        entries.map(\.lineNumber).filter { !$0.isEmpty }
            .reduce(into: [String: Int]()) { $0[$1, default: 0] += 1 }
            .map { (line: $0.key, count: $0.value) }
            .sorted { $0.count == $1.count ? $0.line < $1.line : $0.count > $1.count }
    }

    var body: some View {
        let latest = sorted.first
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 10) {
                    Panel(highlighted: true) {
                        AdaptiveRow {
                            LogoTile(assetName: latest?.logoAssetName ?? "gspns", size: 52)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(latest?.effectiveModel ?? "Unknown model")
                                    .font(.headline.bold())
                                    .foregroundStyle(AppTheme.text)
                                Text((latest?.busSize ?? "").isEmpty ? "Size not set" : (latest?.busSize ?? ""))
                                    .font(.caption)
                                    .foregroundStyle(AppTheme.textMuted)
                            }
                            Spacer()
                            VStack(alignment: .trailing, spacing: 2) {
                                Text("\(entries.count)")
                                    .font(.mono(28, .bold))
                                    .foregroundStyle(AppTheme.text)
                                Eyebrow(text: entries.count == 1 ? "entry" : "entries", color: AppTheme.textMuted)
                            }
                        }
                        .padding(.bottom, 12)
                        Hairline()
                        KeyValueRow(key: "First entry", value: sorted.last?.sightingLabel ?? "—")
                        KeyValueRow(key: "Last entry", value: latest?.sightingLabel ?? "—", showDivider: !lineCounts.isEmpty)
                        if !lineCounts.isEmpty {
                            Eyebrow(text: "Lines on this vehicle", color: AppTheme.textMuted)
                                .padding(.top, 10)
                            ScrollView(.horizontal, showsIndicators: false) {
                                HStack(spacing: 6) {
                                    ForEach(lineCounts, id: \.line) { item in
                                        Tag(text: "\(item.line) · \(item.count)")
                                    }
                                }
                            }
                            .padding(.top, 8)
                        }
                    }

                    SectionLabel(title: "Entry history")
                    Panel(rows: true) {
                        ForEach(Array(sorted.enumerated()), id: \.element.id) { index, entry in
                            Button {
                                dismiss()
                                onEdit(entry)
                            } label: {
                                historyRow(entry)
                            }
                            .buttonStyle(.plain)
                            .accessibilityHint("Edit this entry.")
                            if index < sorted.count - 1 { Hairline() }
                        }
                    }
                }
                .padding(16)
            }
            .background(AppBackground())
            .navigationTitle("#\(entries.first?.displayNumber ?? "")")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close") { dismiss() }
                        .tint(AppTheme.primaryLight)
                }
            }
        }
    }

    private func historyRow(_ entry: IOSJournalEntry) -> some View {
        VStack(alignment: .leading, spacing: 6) {
        AdaptiveRow(spacing: 5) {
            VStack(alignment: .leading, spacing: 2) {
                Text(entry.kindLabel).font(.caption2).foregroundStyle(AppTheme.primaryLight)
                Text(entry.dateOfSighting)
                    .font(.mono(13))
                    .foregroundStyle(AppTheme.text)
                if !entry.timeOfSighting.isEmpty {
                    Text((entry.entryKind == "ride" ? "Boarded " : "Seen ") + entry.timeOfSighting)
                        .font(.mono(11))
                        .foregroundStyle(AppTheme.textMuted)
                }
                if !entry.exitTime.isEmpty {
                    Text(entry.exitLabel)
                        .font(.mono(11))
                        .foregroundStyle(AppTheme.textMuted)
                }
            }
            if !entry.lineNumber.isEmpty {
                Tag(text: entry.lineNumber)
            }
            Text(entry.lineTitle)
                .font(.caption)
                .foregroundStyle(AppTheme.textMuted)
            Spacer()
            Image(systemName: "pencil")
                .accessibilityHidden(true)
                .font(.footnote)
                .foregroundStyle(AppTheme.textMuted)
        }
        if !entry.serviceNumber.isEmpty { Text("Train " + entry.serviceNumber).font(.caption) }
        if let summary = entry.stationSummary { Text(summary).font(.caption).foregroundStyle(AppTheme.textMuted) }
        }
        .padding(.vertical, 12)
        .contentShape(Rectangle())
    }
}

private struct ShareSheet: UIViewControllerRepresentable {
    let items: [Any]

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }

    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}
