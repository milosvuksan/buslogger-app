import SwiftUI
import UniformTypeIdentifiers
import UIKit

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

    private var groupedEntries: [(garageNumber: String, entries: [IOSJournalEntry])] {
        let entries = store.selectedJournal?.entries ?? []
        return Dictionary(grouping: entries, by: \.garageNumber)
            .map { key, value in
                (garageNumber: key, entries: value.sorted { $0.dateOfSighting > $1.dateOfSighting })
            }
            .sorted { lhs, rhs in
                (Int(lhs.garageNumber) ?? Int.max) < (Int(rhs.garageNumber) ?? Int.max)
            }
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Text("Logbook")
                        .font(.system(size: 34, weight: .black, design: .rounded))
                        .foregroundStyle(.white)

                    Text("Manual sightings, grouped by collection and ready to edit.")
                        .foregroundStyle(AppTheme.textDim)

                    if store.journals.isEmpty {
                        GlassCard {
                            VStack(alignment: .leading, spacing: 8) {
                                Text("No journals")
                                    .font(.headline.bold())
                                    .foregroundStyle(.white)
                                Text("Create your first journal to separate school lines, depots, or special finds.")
                                    .foregroundStyle(AppTheme.textDim)
                                HStack(spacing: 12) {
                                    Button("Create Journal") { showCreateJournal = true }
                                        .buttonStyle(.borderedProminent)
                                        .tint(AppTheme.accent)
                                    Button("Import JSON") { showImporter = true }
                                        .buttonStyle(.bordered)
                                        .tint(.white)
                                }
                            }
                        }
                    } else {
                        pickerCard
                        actionBar
                        summaryCard
                        journalEntries
                    }
                }
                .padding(20)
            }
            .background(AppBackground())
        }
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
        .sheet(item: $exportedFile) { file in
            ShareSheet(items: [file.url])
        }
        .fileImporter(isPresented: $showImporter, allowedContentTypes: [.json]) { result in
            handleImport(result)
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

    private var pickerCard: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 12) {
                Text("Journal")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(AppTheme.textDim)

                Picker("Journal", selection: Binding(
                    get: { store.selectedJournalID ?? store.journals.first?.id ?? "" },
                    set: { store.setDefaultJournal(id: $0) }
                )) {
                    ForEach(store.journals) { journal in
                        Text(journal.name).tag(journal.id)
                    }
                }
                .pickerStyle(.menu)
                .tint(.white)

                if let selected = store.selectedJournal {
                    HStack {
                        Text("Default journal")
                            .foregroundStyle(AppTheme.textDim)
                        Spacer()
                        Text(selected.name)
                            .foregroundStyle(.white)
                            .fontWeight(.semibold)
                    }
                }
            }
        }
    }

    private var actionBar: some View {
        VStack(spacing: 12) {
            HStack(spacing: 12) {
                Button("Add Entry") { showAddEntry = true }
                    .buttonStyle(.borderedProminent)
                    .tint(AppTheme.accent)

                Button("Export JSON") { handleExport() }
                    .buttonStyle(.bordered)
                    .tint(.white)
            }

            HStack(spacing: 12) {
                Button("Rename Journal") {
                    journalToRename = store.selectedJournal
                }
                .buttonStyle(.bordered)
                .tint(.white)

                Button("Import JSON") { showImporter = true }
                    .buttonStyle(.bordered)
                    .tint(.white)

                Button(role: .destructive) {
                    if let id = store.selectedJournal?.id { store.deleteJournal(id: id) }
                } label: {
                    Text("Delete Journal")
                }
                .buttonStyle(.bordered)
            }
        }
    }

    private var summaryCard: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 6) {
                Text("\(store.selectedJournal?.entries.count ?? 0) sightings across \(groupedEntries.count) buses")
                    .font(.headline.bold())
                    .foregroundStyle(.white)
                Text("Tap a fleet card to inspect every saved sighting for that garage number.")
                    .foregroundStyle(AppTheme.textDim)
            }
        }
    }

    private var journalEntries: some View {
        Group {
            if groupedEntries.isEmpty {
                GlassCard {
                    VStack(alignment: .leading, spacing: 8) {
                        Text("This journal is empty")
                            .font(.headline.bold())
                            .foregroundStyle(.white)
                        Text("Start logging sightings to build a clean archive of buses, routes, and dates.")
                            .foregroundStyle(AppTheme.textDim)
                        Button("Add first entry") { showAddEntry = true }
                            .buttonStyle(.borderedProminent)
                            .tint(AppTheme.accent)
                    }
                }
            } else {
                VStack(alignment: .leading, spacing: 12) {
                    ForEach(groupedEntries, id: \.garageNumber) { group in
                        Button {
                            selectedGarageEntries = group.entries
                        } label: {
                            GlassCard {
                                HStack(alignment: .top) {
                                    BusLogoView(assetName: group.entries.first?.logoAssetName ?? "gspns", size: 52)
                                    VStack(alignment: .leading, spacing: 6) {
                                        Text(group.garageNumber)
                                            .font(.title3.bold())
                                            .foregroundStyle(.white)
                                        Text("\(group.entries.count) sighting\(group.entries.count == 1 ? "" : "s")")
                                            .foregroundStyle(AppTheme.accent)
                                        Text(entrySubtitle(group.entries.first))
                                            .font(.footnote)
                                            .foregroundStyle(AppTheme.textDim)
                                    }
                                    Spacer()
                                    Image(systemName: "chevron.right")
                                        .foregroundStyle(AppTheme.textDim)
                                }
                            }
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }

    private func entrySubtitle(_ entry: IOSJournalEntry?) -> String {
        guard let entry else { return "No data" }
        return [entry.lineNumber, entry.lineTitle, entry.dateOfSighting]
            .filter { !$0.isEmpty }
            .joined(separator: " · ")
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
                ? "Imported 1 journal from JSON."
                : "Imported \(imported.importedCount) journals from JSON."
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

private struct GarageEntriesSheet: View {
    let entries: [IOSJournalEntry]
    let onEdit: (IOSJournalEntry) -> Void
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            List {
                ForEach(entries) { entry in
                    Button {
                        dismiss()
                        onEdit(entry)
                    } label: {
                        HStack(alignment: .top, spacing: 12) {
                            BusLogoView(assetName: entry.logoAssetName, size: 40)
                            VStack(alignment: .leading, spacing: 6) {
                                Text([entry.lineNumber, entry.lineTitle].filter { !$0.isEmpty }.joined(separator: " • ").ifEmpty("Manual entry"))
                                    .foregroundStyle(.white)
                                Text([entry.effectiveModel, entry.busSize, entry.dateOfSighting].filter { !$0.isEmpty }.joined(separator: " · "))
                                    .font(.footnote)
                                    .foregroundStyle(AppTheme.textDim)
                            }
                        }
                    }
                    .listRowBackground(Color.clear)
                }
            }
            .scrollContentBackground(.hidden)
            .background(AppBackground())
            .navigationTitle(entries.first?.garageNumber ?? "Sightings")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Close") { dismiss() }
                }
            }
        }
    }
}

private extension String {
    func ifEmpty(_ fallback: String) -> String {
        isEmpty ? fallback : self
    }
}

private struct ShareSheet: UIViewControllerRepresentable {
    let items: [Any]

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }

    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}
