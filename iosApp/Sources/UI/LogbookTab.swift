import SwiftUI
import UniformTypeIdentifiers
import UIKit

enum LogbookSortOption: String, CaseIterable, Identifiable {
    case garageAscending = "Garage no. ↑"
    case garageDescending = "Garage no. ↓"
    case newest = "Newest ride"
    case oldest = "Oldest ride"
    case mostSightings = "Most rides"
    case fewestSightings = "Fewest rides"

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
        guard let date = ISO8601DateFormatter.entryDateFormatter.date(from: String(entry.dateOfSighting.prefix(10))),
              let start = Calendar(identifier: .iso8601).date(byAdding: .day, value: -days, to: Calendar(identifier: .iso8601).startOfDay(for: today))
        else { return false }
        return date >= start
    }
}

struct LogbookTab: View {
    @EnvironmentObject private var store: JournalStore
    @Binding var showCreateJournal: Bool
    @Binding var showAddEntry: Bool
    @State private var entryToEdit: IOSJournalEntry?
    @State private var journalToRename: IOSJournal?
    @State private var showImporter = false
    @State private var exportedFile: ExportedJournalFile?
    @State private var importMessage: String?
    @State private var importError: String?
    @State private var selectedGarageEntries: [IOSJournalEntry] = []
    @State private var showMergeSheet = false
    @State private var sortOrder: LogbookSortOption = .garageAscending
    @State private var dateFilter: LogbookDateFilter = .all
    @State private var searchText = ""
    @State private var lineFilter = ""
    @State private var modelFilter = ""
    @State private var sizeFilter = ""
    @State private var showFilters = false
    @State private var confirmDelete = false

    private var journalEntriesForSelection: [IOSJournalEntry] {
        store.selectedJournal?.entries ?? []
    }

    private var activeFilterCount: Int {
        [!lineFilter.isEmpty, !modelFilter.isEmpty, !sizeFilter.isEmpty, dateFilter != .all]
            .filter { $0 }.count
    }

    private var filteredEntries: [IOSJournalEntry] {
        let query = searchText.trimmingCharacters(in: .whitespaces).lowercased()
        return journalEntriesForSelection.filter { entry in
            let matchesSearch = query.isEmpty || [entry.garageNumber, entry.lineNumber, entry.lineTitle, entry.busModel]
                .contains { $0.lowercased().contains(query) }
            return matchesSearch
                && (lineFilter.isEmpty || entry.lineNumber == lineFilter)
                && (modelFilter.isEmpty || entry.busModel == modelFilter)
                && (sizeFilter.isEmpty || entry.busSize == sizeFilter)
                && dateFilter.includes(entry)
        }
    }

    private var groupedEntries: [(garageNumber: String, entries: [IOSJournalEntry])] {
        let groups = Dictionary(grouping: filteredEntries, by: \.garageNumber)
            .map { key, value in
                (garageNumber: key, entries: value.sorted { $0.dateOfSighting > $1.dateOfSighting })
            }
        let byGarage: ((garageNumber: String, entries: [IOSJournalEntry]), (garageNumber: String, entries: [IOSJournalEntry])) -> Bool = { lhs, rhs in
            let left = Int(lhs.garageNumber) ?? Int.max
            let right = Int(rhs.garageNumber) ?? Int.max
            return left != right ? left < right : lhs.garageNumber < rhs.garageNumber
        }
        return groups.sorted { lhs, rhs in
            switch sortOrder {
            case .garageAscending:
                return byGarage(lhs, rhs)
            case .garageDescending:
                let left = Int(lhs.garageNumber), right = Int(rhs.garageNumber)
                if (left == nil) != (right == nil) { return left != nil }
                if let left, let right, left != right { return left > right }
                return lhs.garageNumber < rhs.garageNumber
            case .newest:
                let left = lhs.entries.first?.dateOfSighting ?? "", right = rhs.entries.first?.dateOfSighting ?? ""
                return left != right ? left > right : byGarage(lhs, rhs)
            case .oldest:
                let left = lhs.entries.last?.dateOfSighting ?? "", right = rhs.entries.last?.dateOfSighting ?? ""
                return left != right ? left < right : byGarage(lhs, rhs)
            case .mostSightings:
                return lhs.entries.count != rhs.entries.count ? lhs.entries.count > rhs.entries.count : byGarage(lhs, rhs)
            case .fewestSightings:
                return lhs.entries.count != rhs.entries.count ? lhs.entries.count < rhs.entries.count : byGarage(lhs, rhs)
            }
        }
    }

    private func distinctValues(_ keyPath: KeyPath<IOSJournalEntry, String>) -> [String] {
        Array(Set(journalEntriesForSelection.map { $0[keyPath: keyPath] }.filter { !$0.isEmpty }))
            .sorted { $0.localizedStandardCompare($1) == .orderedAscending }
    }

    private func clearFilters() {
        searchText = ""
        lineFilter = ""
        modelFilter = ""
        sizeFilter = ""
        dateFilter = .all
    }

    private var hasActiveFilters: Bool {
        activeFilterCount > 0 || !searchText.trimmingCharacters(in: .whitespaces).isEmpty
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                ScreenHeader(title: "Rides") {
                    HStack(spacing: 8) {
                        actionsMenu
                        IconSquare(systemName: "plus", label: "Log a ride", filled: true) {
                            if store.journals.isEmpty { showCreateJournal = true } else { showAddEntry = true }
                        }
                    }
                }
                .padding(.bottom, 6)

                if store.journals.isEmpty {
                    EmptyState(
                        systemImage: "bus",
                        title: "No collections yet",
                        subtitle: "Rides live in collections — one for everything, or split by city, depot or season.",
                        actionTitle: "Create collection"
                    ) { showCreateJournal = true }
                    Button("Import JSON") { showImporter = true }
                        .buttonStyle(GhostButtonStyle())
                } else {
                    if store.journals.count > 1 { collectionPills }
                    searchRow
                    if showFilters { filterPanel }
                    summaryRow
                    journalEntries
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 20)
        }
        .background(AppBackground())
        .sheet(item: $entryToEdit) { entry in
            if let journal = store.journalContaining(entryID: entry.id) {
                EntryEditorSheet(mode: .edit(journalID: journal.id, entry: entry))
                    .environmentObject(store)
                    .presentationDetents([.large])
            }
        }
        .sheet(item: $journalToRename) { journal in
            JournalEditorSheet(mode: .rename(journal: journal))
                .environmentObject(store)
                .presentationDetents([.medium])
        }
        .sheet(isPresented: Binding(
            get: { !selectedGarageEntries.isEmpty },
            set: { if !$0 { selectedGarageEntries = [] } }
        )) {
            GarageEntriesSheet(entries: selectedGarageEntries) { entry in
                entryToEdit = entry
            }
            .presentationDetents([.medium, .large])
        }
        .sheet(isPresented: $showMergeSheet) {
            if let source = store.selectedJournal {
                MergeJournalSheet(source: source, targets: store.journals.filter { $0.id != source.id }) { target in
                    store.mergeJournal(id: source.id, into: target.id)
                }
                .presentationDetents([.medium, .large])
            }
        }
        .sheet(item: $exportedFile) { file in
            ShareSheet(items: [file.url])
        }
        .fileImporter(isPresented: $showImporter, allowedContentTypes: [.json]) { result in
            handleImport(result)
        }
        .confirmationDialog(
            "Delete \"\(store.selectedJournal?.name ?? "collection")\" and every ride in it?",
            isPresented: $confirmDelete,
            titleVisibility: .visible
        ) {
            Button("Delete collection", role: .destructive) {
                if let id = store.selectedJournal?.id { store.deleteJournal(id: id) }
            }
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

    private var actionsMenu: some View {
        Menu {
            Button { showCreateJournal = true } label: { Label("New collection", systemImage: "plus.rectangle.on.rectangle") }
            Button { showImporter = true } label: { Label("Import JSON", systemImage: "square.and.arrow.down") }
            if store.selectedJournal != nil {
                Button { handleExport() } label: { Label("Export JSON", systemImage: "square.and.arrow.up") }
                Button { journalToRename = store.selectedJournal } label: { Label("Rename", systemImage: "pencil") }
                Button { showMergeSheet = true } label: { Label("Merge into…", systemImage: "arrow.triangle.merge") }
                    .disabled(store.journals.count < 2)
                Button(role: .destructive) { confirmDelete = true } label: { Label("Delete collection", systemImage: "trash") }
            }
        } label: {
            Image(systemName: "ellipsis")
                .font(.system(size: 17, weight: .semibold))
                .foregroundStyle(AppTheme.textSoft)
                .frame(width: 42, height: 42)
                .background(AppTheme.surface, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).stroke(AppTheme.border, lineWidth: 1))
        }
        .accessibilityLabel("Collection actions")
    }

    private var collectionPills: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(store.journals) { journal in
                    Pill(text: journal.name, selected: journal.id == store.selectedJournal?.id, count: journal.entries.count) {
                        store.setDefaultJournal(id: journal.id)
                    }
                }
            }
        }
    }

    private var searchRow: some View {
        HStack(spacing: 8) {
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass")
                    .foregroundStyle(AppTheme.textMuted)
                TextField("Garage no., line or model", text: $searchText)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
            }
            .telemetryField()
            IconSquare(
                systemName: "line.3.horizontal.decrease",
                label: "Filters",
                filled: showFilters,
                badge: activeFilterCount
            ) {
                withAnimation(.easeOut(duration: 0.2)) { showFilters.toggle() }
            }
        }
    }

    private var filterPanel: some View {
        Panel(rows: true) {
            filterPicker("Sort", selection: $sortOrder, options: LogbookSortOption.allCases) { $0.rawValue }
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
        HStack {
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
            .lineLimit(1)
        }
        .padding(.vertical, 2)
    }

    private func valuePicker(_ title: String, selection: Binding<String>, values: [String]) -> some View {
        filterPicker(title, selection: selection, options: [""] + values) { $0.isEmpty ? "Any" : $0 }
    }

    private var summaryRow: some View {
        HStack {
            Eyebrow(text: "\(filteredEntries.count) rides · \(groupedEntries.count) buses", color: AppTheme.textMuted)
            Spacer()
            if hasActiveFilters {
                Button(action: clearFilters) {
                    Eyebrow(text: "Clear ×", color: AppTheme.primaryLight)
                }
                .buttonStyle(.plain)
            }
        }
        .padding(.top, 4)
    }

    private var journalEntries: some View {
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
                    title: "No rides in \(store.selectedJournal?.name ?? "this collection")",
                    subtitle: "Every ride you log shows up here, grouped by bus.",
                    actionTitle: "Log first ride"
                ) { showAddEntry = true }
            } else {
                LazyVStack(spacing: 8) {
                    ForEach(groupedEntries, id: \.garageNumber) { group in
                        Button {
                            selectedGarageEntries = group.entries
                        } label: {
                            BusCard(garageNumber: group.garageNumber, entries: group.entries)
                        }
                        .buttonStyle(.plain)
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
                    Text("Move all \(source.entries.count) rides from \"\(source.name)\" into the collection below, then remove \"\(source.name)\". Duplicate rides are skipped.")
                        .foregroundStyle(AppTheme.textMuted)
                        .listRowBackground(Color.clear)
                }
                Section("Merge into") {
                    ForEach(targets) { journal in
                        Button {
                            targetID = journal.id
                        } label: {
                            HStack {
                                Text(journal.name).foregroundStyle(.white)
                                Text("\(journal.entries.count)").foregroundStyle(AppTheme.textMuted)
                                Spacer()
                                if targetID == journal.id {
                                    Image(systemName: "checkmark").foregroundStyle(AppTheme.primaryLight)
                                }
                            }
                        }
                        .listRowBackground(Color.clear)
                    }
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
        Panel(padding: EdgeInsets(top: 12, leading: 14, bottom: 12, trailing: 14)) {
            HStack(spacing: 12) {
                LogoTile(assetName: latest?.logoAssetName ?? "gspns", size: 40)
                VStack(alignment: .leading, spacing: 3) {
                    HStack(spacing: 6) {
                        Text(garageNumber)
                            .font(.mono(17, .bold))
                            .foregroundStyle(.white)
                        ForEach(lines.prefix(3), id: \.self) { line in
                            Tag(text: line)
                        }
                        if lines.count > 3 {
                            Text("+\(lines.count - 3)")
                                .font(.mono(11, .regular))
                                .foregroundStyle(AppTheme.textMuted)
                        }
                    }
                    Text([latest?.effectiveModel ?? "", latest?.busSize ?? ""].filter { !$0.isEmpty }.joined(separator: " · "))
                        .font(.caption)
                        .foregroundStyle(AppTheme.textMuted)
                        .lineLimit(1)
                }
                Spacer(minLength: 8)
                VStack(alignment: .trailing, spacing: 2) {
                    Text("\(entries.count)×")
                        .font(.mono(16, .bold))
                        .foregroundStyle(entries.count > 1 ? AppTheme.accent : AppTheme.text)
                    Text(latest?.dateOfSighting ?? "")
                        .font(.mono(11, .regular))
                        .foregroundStyle(AppTheme.textMuted)
                }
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
            .frame(width: size, height: size)
            .background(Color.white.opacity(0.92), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
    }
}

private struct GarageEntriesSheet: View {
    let entries: [IOSJournalEntry]
    let onEdit: (IOSJournalEntry) -> Void
    @Environment(\.dismiss) private var dismiss

    private var sorted: [IOSJournalEntry] { entries.sorted { $0.dateOfSighting > $1.dateOfSighting } }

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
                        HStack(spacing: 14) {
                            LogoTile(assetName: latest?.logoAssetName ?? "gspns", size: 52)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(latest?.effectiveModel ?? "Unknown model")
                                    .font(.headline.bold())
                                    .foregroundStyle(.white)
                                Text((latest?.busSize ?? "").isEmpty ? "Size not set" : (latest?.busSize ?? ""))
                                    .font(.caption)
                                    .foregroundStyle(AppTheme.textMuted)
                            }
                            Spacer()
                            VStack(alignment: .trailing, spacing: 2) {
                                Text("\(entries.count)")
                                    .font(.mono(28, .bold))
                                    .foregroundStyle(.white)
                                Eyebrow(text: entries.count == 1 ? "ride" : "rides", color: AppTheme.textMuted)
                            }
                        }
                        .padding(.bottom, 12)
                        Hairline()
                        KeyValueRow(key: "First ride", value: sorted.last?.dateOfSighting ?? "—")
                        KeyValueRow(key: "Last ride", value: latest?.dateOfSighting ?? "—", showDivider: !lineCounts.isEmpty)
                        if !lineCounts.isEmpty {
                            Eyebrow(text: "Lines on this bus", color: AppTheme.textMuted)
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

                    SectionLabel(title: "Ride history")
                    Panel(rows: true) {
                        ForEach(Array(sorted.enumerated()), id: \.element.id) { index, entry in
                            Button {
                                dismiss()
                                onEdit(entry)
                            } label: {
                                historyRow(entry)
                            }
                            .buttonStyle(.plain)
                            if index < sorted.count - 1 { Hairline() }
                        }
                    }
                }
                .padding(16)
            }
            .background(AppBackground())
            .navigationTitle("#\(entries.first?.garageNumber ?? "")")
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
        HStack(spacing: 10) {
            Text(entry.dateOfSighting)
                .font(.mono(13))
                .foregroundStyle(AppTheme.text)
            if !entry.lineNumber.isEmpty {
                Tag(text: entry.lineNumber)
            }
            Text(entry.lineTitle)
                .font(.caption)
                .foregroundStyle(AppTheme.textMuted)
                .lineLimit(1)
            Spacer()
            Image(systemName: "pencil")
                .font(.footnote)
                .foregroundStyle(AppTheme.textMuted)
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
