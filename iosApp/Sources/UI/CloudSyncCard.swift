import SwiftUI

private struct CloudConflict: Codable, Identifiable {
    let id: String
    let entityType: String
    let title: String
    let detail: String
    let localSummary: String
    let cloudSummary: String
    let localDeleted: Bool
    let cloudDeleted: Bool
    let canDelete: Bool
}

private struct CloudVersion: Codable, Identifiable {
    let id: String
    let version: Int64
    let reason: String
    let created: String
}

struct CloudSyncCard: View {
    @EnvironmentObject private var store: JournalStore
    @EnvironmentObject private var cloud: IOSCloudSyncService
    @State private var email = ""
    @State private var password = ""
    @State private var displayName = ""
    @State private var registering = false
    @State private var registrationDetail = LogDetail.recommended
    @State private var busy = false
    @State private var conflicts: [CloudConflict] = []
    @State private var versions: [CloudVersion] = []
    @State private var showHistory = false
    @State private var pendingRestore: CloudVersion?
    @State private var confirmSignOut = false

    private var statusColor: Color {
        if !cloud.configured || !cloud.signedIn { return AppTheme.textMuted }
        return cloud.verified ? AppTheme.success : AppTheme.warning
    }

    var body: some View {
        Panel {
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 10) {
                    Circle().fill(statusColor).frame(width: 8, height: 8)
                    Text(cloud.status)
                        .font(.mono(12, .regular))
                        .foregroundStyle(AppTheme.textSoft)
                }

                if !cloud.configured {
                    Text("Set POCKETBASE_URL in the repository's root .env file, then regenerate the Xcode project.")
                        .font(.subheadline)
                        .foregroundStyle(AppTheme.warning)
                } else if !cloud.signedIn {
                    signInForm
                } else {
                    signedInControls
                }
                if busy { ProgressView().tint(AppTheme.primaryLight) }
                if let message = cloud.message {
                    Text(message)
                        .font(.caption)
                        .foregroundStyle(AppTheme.warning)
                }
            }
        }
        .task { reloadConflicts() }
        .onChange(of: cloud.email) { _ in
            password = ""
            showHistory = false
            versions = []
            reloadConflicts()
        }
        .onChange(of: cloud.status) { _ in reloadConflicts() }
        .alert("Discard unsynced changes?", isPresented: $confirmSignOut) {
            Button("Discard and sign out", role: .destructive) { signOut() }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("Signing out removes this account’s data from this device. To keep your changes, cancel and sync first.")
        }
        .sheet(isPresented: $showHistory) {
            NavigationStack {
                List(versions) { version in
                    VStack(alignment: .leading) {
                        Text("Version \(version.version) · \(version.reason)")
                        Text(version.created).font(.caption).foregroundStyle(.secondary)
                    }
                    .swipeActions {
                        Button("Restore") { pendingRestore = version }.tint(AppTheme.primary)
                    }
                }
                .navigationTitle("Version history")
                .alert(item: $pendingRestore) { version in
                    Alert(title: Text("Restore version \(version.version)?"),
                          message: Text("This affects the entire collection, including entries hidden by city or filters."),
                          primaryButton: .destructive(Text("Restore")) { Task { await restore(version) } },
                          secondaryButton: .cancel())
                }
                .toolbar { Button("Done") { showHistory = false } }
            }
        }
    }

    @ViewBuilder
    private var signInForm: some View {
        Text("Optional. Sign in to back up rides and keep them in sync across devices.")
            .font(.caption)
            .foregroundStyle(AppTheme.textMuted)
        TextField("Email", text: $email)
            .textInputAutocapitalization(.never)
            .keyboardType(.emailAddress)
            .telemetryField()
        if registering {
            TextField("Display name", text: $displayName)
                .telemetryField()
            LogDetailSelector(selection: $registrationDetail).disabled(busy)
        }
        SecureField("Password", text: $password)
            .telemetryField()
        AdaptiveRow(spacing: 10) {
            Button(registering ? "Create account" : "Sign in") {
                busy = true
                Task {
                    if registering {
                        let owner = store.namespace
                        let chosen = registrationDetail
                        if await cloud.register(email: email, password: password, displayName: displayName, logDetail: chosen.rawValue) {
                            if !cloud.signedIn && owner == store.namespace && store.preferences.detailLevel != chosen {
                                store.setLogDetail(chosen)
                            }
                            password = ""
                            registering = false
                        }
                    } else {
                        await cloud.signIn(email: email, password: password) { store.reloadFromCloudDatabase() }
                    }
                    busy = false
                }
            }
            .buttonStyle(PrimaryButtonStyle())
            .disabled(busy || email.isEmpty || password.count < 8)
            Button(registering ? "Use sign in" : "Create account") {
                if !registering { registrationDetail = store.preferences.detailLevel }
                registering.toggle()
            }
            .buttonStyle(GhostButtonStyle())
            .disabled(busy)
        }
        Button("Forgot password?") {
            Task { await cloud.requestPasswordReset(email: email) }
        }
        .font(.footnote)
        .tint(AppTheme.primaryLight)
        .disabled(email.isEmpty)
    }

    @ViewBuilder
    private var signedInControls: some View {
        Text(cloud.email)
            .font(.mono(14))
            .foregroundStyle(AppTheme.text)
        if !cloud.verified {
            Text("Verify your email before syncing.")
                .font(.subheadline)
                .foregroundStyle(AppTheme.warning)
            Button("Resend verification") { Task { await cloud.resendVerification() } }
                .font(.footnote)
                .tint(AppTheme.primaryLight)
        }
        AdaptiveRow(spacing: 10) {
            Button {
                busy = true
                Task {
                    cloud.message = nil
                    await cloud.sync { store.reloadFromCloudDatabase() }
                    reloadConflicts()
                    busy = false
                }
            } label: {
                Label(cloud.verified ? "Sync now" : "Check verification", systemImage: "arrow.triangle.2.circlepath")
            }
            .buttonStyle(PrimaryButtonStyle())
            .disabled(busy)
            Button("Sign out") {
                if cloud.bridge.hasPendingChanges() { confirmSignOut = true }
                else { signOut() }
            }
            .buttonStyle(GhostButtonStyle(color: AppTheme.danger))
            .disabled(busy)
        }
        if cloud.verified, let journal = store.selectedJournal {
            Button("Version history · " + journal.name) { Task { await loadHistory() } }
                .font(.footnote)
                .tint(AppTheme.primaryLight)
        }
        if !conflicts.isEmpty {
            Eyebrow(text: "Conflicts · \(conflicts.count)", color: AppTheme.warning)
            Text("These changes clashed with another device. Pick which version to keep.")
                .font(.caption)
                .foregroundStyle(AppTheme.textMuted)
            ForEach(conflicts) { conflict in
                VStack(alignment: .leading, spacing: 4) {
                    Text(conflict.title)
                        .font(.mono(14))
                        .foregroundStyle(AppTheme.text)
                    Text(conflict.detail)
                        .font(.caption)
                        .foregroundStyle(AppTheme.textSoft)
                    Text("This device: \(conflict.localSummary)")
                        .font(.mono(11, .regular))
                        .foregroundStyle(AppTheme.textMuted)
                    Text("Cloud: \(conflict.cloudSummary)")
                        .font(.mono(11, .regular))
                        .foregroundStyle(AppTheme.textMuted)
                    AdaptiveRow {
                        Button(conflict.localDeleted ? "Delete it" : "Keep mine") { Task { await resolve(conflict, choice: "local") } }
                        Button(conflict.cloudDeleted ? "Keep deleted" : conflict.localDeleted ? "Keep it" : "Keep cloud") { Task { await resolve(conflict, choice: "cloud") } }
                        if conflict.canDelete && !conflict.localDeleted && !conflict.cloudDeleted {
                            Button("Delete") { Task { await resolve(conflict, choice: "delete") } }
                                .buttonStyle(GhostButtonStyle(color: AppTheme.danger))
                        }
                    }
                    .buttonStyle(GhostButtonStyle())
                    .disabled(busy)
                }
                .padding(.top, 6)
            }
        }
    }

    private func signOut() {
        cloud.signOut { store.reloadFromCloudDatabase() }
        email = ""
        password = ""
        displayName = ""
        cloud.message = nil
        conflicts = []
        versions = []
    }

    private func reloadConflicts() {
        guard let data = cloud.bridge.conflictViewsJson().data(using: String.Encoding.utf8) else { return }
        conflicts = (try? JSONDecoder().decode([CloudConflict].self, from: data)) ?? []
    }

    private func loadHistory() async {
        guard let id = store.selectedJournal?.id else { return }
        do {
            let value = try await cloud.bridge.historyJson(journalId: id)
            guard store.selectedJournal?.id == id else { return }
            versions = try JSONDecoder().decode([CloudVersion].self, from: Data(value.utf8))
            showHistory = true
        } catch {
            cloud.refreshState()
            cloud.message = error.localizedDescription
        }
    }

    private func resolve(_ conflict: CloudConflict, choice: String) async {
        busy = true
        do {
            try await cloud.bridge.resolveConflict(id: conflict.id, choice: choice)
            store.reloadFromCloudDatabase()
        } catch { cloud.message = error.localizedDescription }
        reloadConflicts()
        cloud.refreshState()
        busy = false
    }

    private func restore(_ version: CloudVersion) async {
        do {
            try await cloud.bridge.restoreVersion(id: version.id)
            store.reloadFromCloudDatabase()
            showHistory = false
        } catch {
            cloud.refreshState()
            cloud.message = error.localizedDescription
        }
    }
}
