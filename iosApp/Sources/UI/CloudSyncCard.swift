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
    @State private var busy = false
    @State private var conflicts: [CloudConflict] = []
    @State private var versions: [CloudVersion] = []
    @State private var showHistory = false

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
        .sheet(isPresented: $showHistory) {
            NavigationStack {
                List(versions) { version in
                    VStack(alignment: .leading) {
                        Text("Version \(version.version) · \(version.reason)")
                        Text(version.created).font(.caption).foregroundStyle(.secondary)
                    }
                    .swipeActions {
                        Button("Restore") { Task { await restore(version) } }.tint(AppTheme.primary)
                    }
                }
                .navigationTitle("Version history")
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
        }
        SecureField("Password", text: $password)
            .telemetryField()
        HStack(spacing: 10) {
            Button(registering ? "Create account" : "Sign in") {
                busy = true
                Task {
                    if registering {
                        await cloud.register(email: email, password: password, displayName: displayName)
                    } else {
                        await cloud.signIn(email: email, password: password) { store.reloadFromCloudDatabase() }
                    }
                    busy = false
                }
            }
            .buttonStyle(PrimaryButtonStyle())
            .disabled(busy || email.isEmpty || password.count < 8)
            Button(registering ? "Use sign in" : "Create account") { registering.toggle() }
                .buttonStyle(GhostButtonStyle())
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
            .foregroundStyle(.white)
        if !cloud.verified {
            Text("Verify your email before syncing.")
                .font(.subheadline)
                .foregroundStyle(AppTheme.warning)
            Button("Resend verification") { Task { await cloud.resendVerification() } }
                .font(.footnote)
                .tint(AppTheme.primaryLight)
        }
        HStack(spacing: 10) {
            Button {
                busy = true
                Task {
                    await cloud.sync { store.reloadFromCloudDatabase() }
                    reloadConflicts()
                    busy = false
                }
            } label: {
                Label("Sync now", systemImage: "arrow.triangle.2.circlepath")
            }
            .buttonStyle(PrimaryButtonStyle())
            .disabled(!cloud.verified || busy)
            Button("Sign out") {
                cloud.signOut { store.reloadFromCloudDatabase() }
            }
            .buttonStyle(GhostButtonStyle(color: AppTheme.danger))
        }
        if store.selectedJournalID != nil {
            Button("Version history") { Task { await loadHistory() } }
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
                        .foregroundStyle(.white)
                    Text(conflict.detail)
                        .font(.caption)
                        .foregroundStyle(AppTheme.textSoft)
                    Text("This device: \(conflict.localSummary)")
                        .font(.mono(11, .regular))
                        .foregroundStyle(AppTheme.textMuted)
                    Text("Cloud: \(conflict.cloudSummary)")
                        .font(.mono(11, .regular))
                        .foregroundStyle(AppTheme.textMuted)
                    HStack {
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

    private func reloadConflicts() {
        guard let data = cloud.bridge.conflictViewsJson().data(using: String.Encoding.utf8) else { return }
        conflicts = (try? JSONDecoder().decode([CloudConflict].self, from: data)) ?? []
    }

    private func loadHistory() async {
        guard let id = store.selectedJournalID else { return }
        do {
            let value = try await cloud.bridge.historyJson(journalId: id)
            versions = try JSONDecoder().decode([CloudVersion].self, from: Data(value.utf8))
            showHistory = true
        } catch { cloud.message = error.localizedDescription }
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
        } catch { cloud.message = error.localizedDescription }
    }
}
