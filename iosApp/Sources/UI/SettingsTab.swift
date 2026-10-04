import SwiftUI
import UniformTypeIdentifiers

struct SettingsTab: View {
    @EnvironmentObject private var store: JournalStore
    @State private var showCreateJournal = false
    @State private var showImporter = false
    @State private var importMessage: String?
    @State private var importError: String?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                ScreenHeader(eyebrow: "Configuration", title: "Settings")
                    .padding(.bottom, 6)

                SectionLabel(title: "Cloud sync")
                CloudSyncCard()

                if !store.journals.isEmpty {
                    SectionLabel(title: "Default collection")
                    Text("New rides go here unless you pick another collection.")
                        .font(.caption)
                        .foregroundStyle(AppTheme.textMuted)
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(store.journals) { journal in
                                Pill(
                                    text: journal.name,
                                    selected: journal.id == (store.selectedJournalID ?? store.journals.first?.id),
                                    count: journal.entries.count
                                ) {
                                    store.setDefaultJournal(id: journal.id)
                                }
                            }
                        }
                    }
                }

                SectionLabel(title: "Collections")
                HStack(spacing: 10) {
                    Button { showCreateJournal = true } label: {
                        Label("New", systemImage: "plus").frame(maxWidth: .infinity)
                    }
                    .buttonStyle(GhostButtonStyle())
                    Button { showImporter = true } label: {
                        Label("Import JSON", systemImage: "square.and.arrow.down").frame(maxWidth: .infinity)
                    }
                    .buttonStyle(GhostButtonStyle())
                }

                presetSections

                footer
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 20)
        }
        .background(AppBackground())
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

    @ViewBuilder
    private var presetSections: some View {
        SectionLabel(title: "Line presets")
        Panel(rows: true) {
            ForEach(Array(store.lineOptions.enumerated()), id: \.offset) { index, option in
                HStack(spacing: 10) {
                    Tag(text: option.number)
                    Text(option.title)
                        .font(.subheadline)
                        .foregroundStyle(AppTheme.text)
                        .lineLimit(1)
                    Spacer()
                }
                .padding(.vertical, 9)
                if index < store.lineOptions.count - 1 { Hairline() }
            }
        }

        SectionLabel(title: "Bus models")
        Panel {
            FlowLayout(items: store.busModels) { model in
                Tag(text: model, color: AppTheme.textSoft)
            }
        }
    }

    private var footer: some View {
        VStack(alignment: .leading, spacing: 12) {
            Rectangle()
                .fill(AppTheme.headerLine)
                .frame(height: 2)
            HStack {
                (Text("Lošmi").fontWeight(.heavy) + Text(" Projects"))
                    .foregroundStyle(.white)
                Spacer()
                Text("v2.0.1")
                    .font(.mono(12, .regular))
                    .foregroundStyle(AppTheme.textMuted)
                Text("·").foregroundStyle(AppTheme.textMuted)
                Link("GitHub", destination: URL(string: "https://github.com/milosvuksan/FindMyBusApp")!)
                    .font(.footnote)
                    .tint(AppTheme.primaryLight)
            }
        }
        .padding(.top, 24)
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
}

struct FlowLayout<Item: Hashable, Content: View>: View {
    let items: [Item]
    let content: (Item) -> Content

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            let rows = stride(from: 0, to: items.count, by: 4).map { Array(items[$0..<min($0 + 4, items.count)]) }
            ForEach(Array(rows.enumerated()), id: \.offset) { _, row in
                HStack {
                    ForEach(row, id: \.self, content: content)
                    Spacer(minLength: 0)
                }
            }
        }
    }
}
