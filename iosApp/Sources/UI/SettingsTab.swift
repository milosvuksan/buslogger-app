import SwiftUI
import UIKit
import UniformTypeIdentifiers

struct SettingsTab: View {
    @EnvironmentObject private var store: JournalStore
    @EnvironmentObject private var cloud: IOSCloudSyncService
    @AppStorage("appearance.dark") private var dark = true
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
    @State private var removedModel: JournalStore.RemovedModel?

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                ScreenHeader(title: "Settings")
                    .padding(.bottom, 6)

                Panel {
                    Toggle("Dark mode", isOn: $dark).tint(AppTheme.primary)
                }

                Panel {
                    LogDetailSelector(selection: Binding(get: { store.preferences.detailLevel }, set: {
                        store.setLogDetail($0)
                    }))
                }

                SectionLabel(title: "Cloud sync")
                CloudSyncCard()

                if cloud.signedIn && cloud.verified {
                    SectionLabel(title: "Public sharing")
                    PublicSharingSettings(account: cloud.email).id(cloud.email)
                }

                NetworkSettings()

                SectionLabel(title: "Collections")
                AdaptiveRow {
                    Button { showCreateJournal = true } label: {
                        Label("New", systemImage: "plus").frame(maxWidth: .infinity)
                    }
                    .buttonStyle(GhostButtonStyle())
                    Button { showImporter = true } label: {
                        Label("Import JSON", systemImage: "square.and.arrow.down").frame(maxWidth: .infinity)
                    }
                    .buttonStyle(GhostButtonStyle())
                }

                if store.preferences.enabled.count > 1 {
                    SectionLabel(title: "Custom presets")
                    Picker("Edit presets for", selection: $store.presetCity) {
                        ForEach(store.preferences.enabled, id: \.self) { Text(cityName($0)).tag($0) }
                    }.adaptiveSegments()
                }
                presetSections

                footer
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 20)
        }
        .safeAreaInset(edge: .bottom, spacing: 0) {
            if let removed = removedModel, removed.namespace == store.namespace {
                undoRemoval(removed)
            }
        }
        .onChange(of: store.namespace) { _ in removedModel = nil }
        .onDisappear { removedModel = nil }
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
        let line = IOSLineOption(number: newLineNumber.trimmingCharacters(in: .whitespacesAndNewlines),
                                 title: newLineTitle.trimmingCharacters(in: .whitespacesAndNewlines))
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
                .disabled(line.lengthError != nil)
        } message: {
            Text(line.lengthError ?? "It will show up in the line picker when you log a ride.")
        }

        SectionLabel(title: "Personal models", action: "Add") {
            newModel = ""
            showAddModel = true
        }
        Panel(rows: true) {
            if store.customBusModels.isEmpty {
                emptyRow("Add a model missing from the catalog. It will appear in your own picker for this city.")
            } else {
                ForEach(Array(store.customBusModels.enumerated()), id: \.element) { index, model in
                    presetRow(title: model, showDivider: index < store.customBusModels.count - 1, leading: nil) {
                        removedModel = store.removeBusModel(model)
                    }
                }
            }
        }
        .alert("Add model for " + cityName(store.presetCity), isPresented: $showAddModel) {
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

    private func undoRemoval(_ removed: JournalStore.RemovedModel) -> some View {
        let city = cityName(removed.city)
        let summary = "\(city) · Removed \(removed.name)"
        return HStack(spacing: 12) {
            Text(summary)
                .font(.subheadline)
                .lineLimit(3)
                .accessibilityLabel(summary)
            Spacer(minLength: 0)
            Button {
                guard removedModel?.id == removed.id else { return }
                removedModel = nil
                store.restoreBusModel(removed)
            } label: {
                Text("Undo").frame(minWidth: 44, minHeight: 44)
            }
            .fixedSize()
            .accessibilityLabel("Undo removal of \(removed.name) from \(city)")
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 8)
        .background(AppTheme.surface)
        .task(id: removed.id) {
            let extended = UIAccessibility.isVoiceOverRunning || UIAccessibility.isSwitchControlRunning
            UIAccessibility.post(notification: .announcement, argument: summary + ". Undo available.")
            do { try await Task.sleep(nanoseconds: extended ? 25_000_000_000 : 8_000_000_000) }
            catch { return }
            if removedModel?.id == removed.id { removedModel = nil }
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
                    .fixedSize(horizontal: false, vertical: true)
                Spacer()
                Button(action: onDelete) {
                    Image(systemName: "trash")
                        .font(.footnote)
                        .foregroundStyle(AppTheme.textMuted)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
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
                Link("GitHub", destination: URL(string: "https://github.com/milosvuksan/buslogger-app")!)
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
                    .foregroundStyle(AppTheme.text)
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
