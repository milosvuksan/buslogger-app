import SwiftUI

enum JournalEditorMode {
    case create
    case rename(journal: IOSJournal)
}

struct JournalEditorSheet: View {
    @EnvironmentObject private var store: JournalStore
    @Environment(\.dismiss) private var dismiss
    let mode: JournalEditorMode
    @State private var name = ""

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("Collection name", text: $name)
                } footer: {
                    Text("Rides are grouped into collections. Most people only need one.")
                }
                .listRowBackground(AppTheme.surface)
            }
            .scrollContentBackground(.hidden)
            .background(AppBackground())
            .tint(AppTheme.primaryLight)
            .navigationTitle(modeTitle)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(actionLabel) {
                        switch mode {
                        case .create:
                            store.createJournal(named: name.trimmingCharacters(in: .whitespacesAndNewlines))
                        case let .rename(journal):
                            store.renameJournal(id: journal.id, name: name.trimmingCharacters(in: .whitespacesAndNewlines))
                        }
                        dismiss()
                    }
                    .disabled(name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
            .onAppear {
                if case let .rename(journal) = mode { name = journal.name }
            }
        }
    }

    private var modeTitle: String {
        switch mode {
        case .create: return "New collection"
        case .rename: return "Rename collection"
        }
    }

    private var actionLabel: String {
        switch mode {
        case .create: return "Create"
        case .rename: return "Save"
        }
    }
}

enum EntryEditorMode {
    case create(journalID: String?)
    case edit(journalID: String, entry: IOSJournalEntry)
}

struct EntryEditorSheet: View {
    @EnvironmentObject private var store: JournalStore
    @Environment(\.dismiss) private var dismiss
    let mode: EntryEditorMode

    @State private var garageNumber = ""
    @State private var lineNumber = ""
    @State private var lineTitle = ""
    @State private var busModel = ""
    @State private var busSize = ""
    @State private var sightingDate = Date.now
    @State private var selectedLineOption = ""

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("Garage number", text: $garageNumber)
                        .font(.mono(17))
                        .keyboardType(.numberPad)
                    Picker("Line", selection: $selectedLineOption) {
                        Text("Custom / Unknown").tag("")
                        ForEach(store.lineOptions, id: \.self) { option in
                            Text("\(option.number) - \(option.title)").tag(option.number)
                        }
                    }
                    .onChange(of: selectedLineOption, perform: { newValue in
                        guard !newValue.isEmpty else { return }
                        lineNumber = newValue
                        lineTitle = store.lineTitle(for: newValue) ?? lineTitle
                    })

                    TextField("Line number", text: $lineNumber)
                    TextField("Line name", text: $lineTitle)
                    Picker("Model", selection: $busModel) {
                        Text("Unknown").tag("")
                        ForEach(store.busModels, id: \.self) { model in
                            Text(model).tag(model)
                        }
                    }
                    Picker("Size", selection: $busSize) {
                        Text("Unknown").tag("")
                        Text("Single").tag("Single")
                        Text("Double").tag("Double")
                    }
                    DatePicker("Date", selection: $sightingDate, displayedComponents: .date)
                        .datePickerStyle(.graphical)
                }
                .listRowBackground(AppTheme.surface)

                if case let .edit(journalID, entry) = mode {
                    Section {
                        Button("Delete ride", role: .destructive) {
                            store.deleteEntry(journalID: journalID, entryID: entry.id)
                            dismiss()
                        }
                    }
                    .listRowBackground(AppTheme.surface)
                }
            }
            .scrollContentBackground(.hidden)
            .background(AppBackground())
            .tint(AppTheme.primaryLight)
            .navigationTitle(title)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(saveLabel) {
                        save()
                    }
                    .disabled(garageNumber.normalizedGarageNumber.isEmpty)
                }
            }
            .onAppear(perform: seedIfNeeded)
        }
    }

    private var title: String {
        switch mode {
        case .create: return "Log ride"
        case .edit: return "Edit ride"
        }
    }

    private var saveLabel: String {
        switch mode {
        case .create: return "Add"
        case .edit: return "Save"
        }
    }

    private func seedIfNeeded() {
        guard garageNumber.isEmpty else { return }
        if case let .edit(_, entry) = mode {
            garageNumber = entry.garageNumber
            lineNumber = entry.lineNumber
            lineTitle = entry.lineTitle
            busModel = entry.busModel
            busSize = entry.busSize
            sightingDate = ISO8601DateFormatter.entryDateFormatter.date(from: entry.dateOfSighting) ?? .now
            selectedLineOption = store.lineTitle(for: entry.lineNumber) == nil ? "" : entry.lineNumber
        }
    }

    private func save() {
        let dateOfSighting = ISO8601DateFormatter.entryDateFormatter.string(from: sightingDate)
        switch mode {
        case let .create(journalID):
            let entry = IOSJournalEntry(
                garageNumber: garageNumber.normalizedGarageNumber,
                lineNumber: lineNumber,
                lineTitle: lineTitle,
                busModel: busModel,
                busSize: busSize,
                dateOfSighting: dateOfSighting
            )
            store.addEntry(to: journalID, entry: entry)
        case let .edit(journalID, original):
            let updated = IOSJournalEntry(
                id: original.id,
                garageNumber: garageNumber.normalizedGarageNumber,
                lineNumber: lineNumber,
                lineTitle: lineTitle,
                busModel: busModel,
                busSize: busSize,
                dateOfSighting: dateOfSighting
            )
            store.updateEntry(journalID: journalID, entry: updated)
        }
        dismiss()
    }
}
