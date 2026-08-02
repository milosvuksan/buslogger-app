import SwiftUI

struct LogbookTab: View {
    @EnvironmentObject private var store: JournalStore
    @Binding var showCreateJournal: Bool
    @Binding var showAddEntry: Bool
    @State private var entryToEdit: IOSJournalEntry?
    @State private var journalToRename: IOSJournal?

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
                                Button("Create Journal") { showCreateJournal = true }
                                    .buttonStyle(.borderedProminent)
                                    .tint(AppTheme.accent)
                            }
                        }
                    } else {
                        pickerCard
                        actionBar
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
    }

    private var pickerCard: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 12) {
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
        HStack(spacing: 12) {
            Button("Add Entry") { showAddEntry = true }
                .buttonStyle(.borderedProminent)
                .tint(AppTheme.accent)
            Button("Rename Journal") {
                journalToRename = store.selectedJournal
            }
            .buttonStyle(.bordered)
            .tint(.white)
            Button(role: .destructive) {
                if let id = store.selectedJournal?.id { store.deleteJournal(id: id) }
            } label: {
                Text("Delete")
            }
            .buttonStyle(.bordered)
        }
    }

    private var journalEntries: some View {
        VStack(alignment: .leading, spacing: 12) {
            ForEach(store.selectedJournal?.entries ?? []) { entry in
                Button {
                    entryToEdit = entry
                } label: {
                    GlassCard {
                        HStack(alignment: .top) {
                            VStack(alignment: .leading, spacing: 6) {
                                Text(entry.garageNumber)
                                    .font(.headline.bold())
                                    .foregroundStyle(.white)
                                Text([entry.lineNumber, entry.lineTitle].filter { !$0.isEmpty }.joined(separator: " • "))
                                    .foregroundStyle(AppTheme.accent)
                                Text([entry.effectiveModel, entry.busSize, entry.dateOfSighting].filter { !$0.isEmpty }.joined(separator: " · "))
                                    .font(.footnote)
                                    .foregroundStyle(AppTheme.textDim)
                            }
                            Spacer()
                            Image(systemName: "square.and.pencil")
                                .foregroundStyle(AppTheme.textDim)
                        }
                    }
                }
                .buttonStyle(.plain)
            }
        }
    }
}
