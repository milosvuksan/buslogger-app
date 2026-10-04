import SwiftUI
import UniformTypeIdentifiers

struct SettingsTab: View {
    @EnvironmentObject private var store: JournalStore
    @State private var showCreateJournal = false
    @State private var showImporter = false
    @State private var importMessage: String?
    @State private var importError: String?
    @State private var showAddLine = false
    @State private var showAddModel = false
    @State private var newLineNumber = ""
    @State private var newLineTitle = ""
    @State private var newModel = ""
    @State private var presetError: String?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                ScreenHeader(title: "Settings")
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
        SectionLabel(title: "Custom lines", action: "Add") {
            newLineNumber = ""
            newLineTitle = ""
            showAddLine = true
        }
        Panel(rows: true) {
            if store.customLineOptions.isEmpty {
                emptyRow("No custom lines — add one if a route is missing from the list.")
            } else {
                ForEach(Array(store.customLineOptions.enumerated()), id: \.element) { index, option in
                    presetRow(title: option.title, showDivider: index < store.customLineOptions.count - 1, leading: option.number) {
                        store.removeLineOption(option)
                    }
                }
            }
        }
        .alert("Add line", isPresented: $showAddLine) {
            TextField("Line number", text: $newLineNumber)
                .textInputAutocapitalization(.characters)
            TextField("Line name", text: $newLineTitle)
            Button("Cancel", role: .cancel) {}
            Button("Add") { presetError = store.addLineOption(number: newLineNumber, title: newLineTitle) }
        } message: {
            Text("It will show up in the line picker when you log a ride.")
        }

        SectionLabel(title: "Custom models", action: "Add") {
            newModel = ""
            showAddModel = true
        }
        Panel(rows: true) {
            if store.customBusModels.isEmpty {
                emptyRow("No custom models — add one if a bus type is missing.")
            } else {
                ForEach(Array(store.customBusModels.enumerated()), id: \.element) { index, model in
                    presetRow(title: model, showDivider: index < store.customBusModels.count - 1, leading: nil) {
                        store.removeBusModel(model)
                    }
                }
            }
        }
        .alert("Add model", isPresented: $showAddModel) {
            TextField("Model name", text: $newModel)
            Button("Cancel", role: .cancel) {}
            Button("Add") { presetError = store.addBusModel(newModel) }
        } message: {
            Text("It will show up in the model picker when you log a ride.")
        }
        .alert("Couldn't add", isPresented: Binding(
            get: { presetError != nil },
            set: { if !$0 { presetError = nil } }
        )) {
            Button("OK", role: .cancel) { presetError = nil }
        } message: {
            Text(presetError ?? "")
        }
    }

    private func presetRow(title: String, showDivider: Bool, leading: String?, onDelete: @escaping () -> Void) -> some View {
        VStack(spacing: 0) {
            HStack(spacing: 10) {
                if let leading {
                    Tag(text: leading)
                }
                Text(title)
                    .font(.subheadline)
                    .foregroundStyle(AppTheme.text)
                    .lineLimit(1)
                Spacer()
                Button(action: onDelete) {
                    Image(systemName: "trash")
                        .font(.footnote)
                        .foregroundStyle(AppTheme.textMuted)
                        .frame(width: 36, height: 36)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Delete \(title)")
            }
            .padding(.vertical, 2)
            if showDivider { Hairline() }
        }
    }

    private func emptyRow(_ text: String) -> some View {
        Text(text)
            .font(.caption)
            .foregroundStyle(AppTheme.textMuted)
            .padding(.vertical, 12)
    }

    private var appVersion: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "3.0.0"
    }

    private var footer: some View {
        VStack(spacing: 0) {
            Hairline()
                .padding(.bottom, 32)
            ProjectMark()
            HStack(spacing: 6) {
                Text("v\(appVersion)")
                    .font(.mono(12, .regular))
                    .foregroundStyle(AppTheme.textMuted)
                Text("·").foregroundStyle(AppTheme.textMuted)
                Link("GitHub", destination: URL(string: "https://github.com/milosvuksan/FindMyBusApp")!)
                    .font(.footnote)
                    .tint(AppTheme.primaryLight)
            }
            .padding(.top, 20)
            Text("© 2026 Miloš Vuksan")
                .font(.footnote)
                .foregroundStyle(AppTheme.textMuted)
                .padding(.top, 8)
        }
        .frame(maxWidth: .infinity)
        .padding(.top, 36)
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

/// The "a Lošmi Project" mark from the losmi.rs presentations footer.
private struct ProjectMark: View {
    var body: some View {
        Link(destination: URL(string: "https://losmi.rs")!) {
            VStack(alignment: .leading, spacing: 4) {
                Text("a")
                    .font(.title3)
                    .foregroundStyle(AppTheme.textMuted)
                (Text("Lošmi").fontWeight(.bold) + Text(" Project").fontWeight(.regular))
                    .font(.system(size: 28))
                    .foregroundStyle(.white)
                    .lineLimit(1)
                    .fixedSize()
                    .padding(.bottom, 14.5)
                    .overlay(alignment: .bottom) {
                        Rectangle()
                            .fill(LinearGradient(colors: [AppTheme.primary, AppTheme.primary.opacity(0)], startPoint: .leading, endPoint: .trailing))
                            .frame(height: 4.5)
                    }
            }
        }
        .buttonStyle(.plain)
    }
}
