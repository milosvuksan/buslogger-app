import SwiftUI
import UniformTypeIdentifiers

struct SettingsTab: View {
    @EnvironmentObject private var store: JournalStore
    @State private var showCreateJournal = false
    @State private var showImporter = false
    @State private var importMessage: String?
    @State private var importError: String?

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Text("Settings")
                        .font(.system(size: 34, weight: .black, design: .rounded))
                        .foregroundStyle(.white)

                    CloudSyncCard()

                    GlassCard {
                        VStack(alignment: .leading, spacing: 12) {
                            Text("Default journal")
                                .font(.headline.bold())
                                .foregroundStyle(.white)
                            Picker("Default journal", selection: Binding(
                                get: { store.selectedJournalID ?? store.journals.first?.id ?? "" },
                                set: { store.setDefaultJournal(id: $0) }
                            )) {
                                ForEach(store.journals) { journal in
                                    Text(journal.name).tag(journal.id)
                                }
                            }
                            .pickerStyle(.menu)
                            .tint(.white)
                        }
                    }

                    GlassCard {
                        VStack(alignment: .leading, spacing: 12) {
                            Text("Journal management")
                                .font(.headline.bold())
                                .foregroundStyle(.white)
                            Text("Create a fresh journal or import a JSON export from another device.")
                                .foregroundStyle(AppTheme.textDim)
                            HStack(spacing: 12) {
                                Button("Create Another Journal") { showCreateJournal = true }
                                    .buttonStyle(.borderedProminent)
                                    .tint(AppTheme.accent)
                                Button("Import JSON") { showImporter = true }
                                    .buttonStyle(.bordered)
                                    .tint(.white)
                            }
                        }
                    }

                    GlassCard {
                        VStack(alignment: .leading, spacing: 12) {
                            Text("Custom line presets")
                                .font(.headline.bold())
                                .foregroundStyle(.white)
                            ForEach(store.lineOptions, id: \.self) { option in
                                HStack {
                                    Text(option.number)
                                        .foregroundStyle(AppTheme.accent)
                                        .fontWeight(.bold)
                                    Text(option.title)
                                        .foregroundStyle(.white)
                                }
                            }
                        }
                    }

                    GlassCard {
                        VStack(alignment: .leading, spacing: 12) {
                            Text("Bus models")
                                .font(.headline.bold())
                                .foregroundStyle(.white)
                            FlowLayout(items: store.busModels) { model in
                                Text(model)
                                    .font(.caption.bold())
                                    .foregroundStyle(.white)
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 6)
                                    .background(AppTheme.panelSoft, in: Capsule())
                            }
                        }
                    }
                }
                .padding(20)
            }
            .background(AppBackground())
        }
        .sheet(isPresented: $showCreateJournal) {
            JournalEditorSheet(mode: .create)
                .environmentObject(store)
                .presentationDetents([.medium])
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
}

struct FlowLayout<Item: Hashable, Content: View>: View {
    let items: [Item]
    let content: (Item) -> Content

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            let rows = stride(from: 0, to: items.count, by: 3).map { Array(items[$0..<min($0 + 3, items.count)]) }
            ForEach(Array(rows.enumerated()), id: \.offset) { _, row in
                HStack {
                    ForEach(row, id: \.self, content: content)
                    Spacer(minLength: 0)
                }
            }
        }
    }
}
