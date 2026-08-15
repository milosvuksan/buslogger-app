import SwiftUI

private struct CloudConflict: Codable, Identifiable {
    let id: String
    let entityType: String
    let entityId: String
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

    var body: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 12) {
                Text("Cloud sync").font(.headline.bold()).foregroundStyle(.white)
                Text(cloud.status).font(.caption).foregroundStyle(AppTheme.textDim)

                if !cloud.configured {
                    Text("Set POCKETBASE_URL in the repository's root .env file, then regenerate the Xcode project.")
                        .foregroundStyle(.orange)
                } else if !cloud.signedIn {
                    TextField("Email", text: $email).textInputAutocapitalization(.never).keyboardType(.emailAddress)
                        .textFieldStyle(.roundedBorder)
                    if registering { TextField("Display name", text: $displayName).textFieldStyle(.roundedBorder) }
                    SecureField("Password", text: $password).textFieldStyle(.roundedBorder)
                    HStack {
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
                        .buttonStyle(.borderedProminent).tint(AppTheme.accent)
                        .disabled(busy || email.isEmpty || password.count < 8)
                        Button(registering ? "Use sign in" : "Create account") { registering.toggle() }
                            .buttonStyle(.bordered)
                    }
                    Button("Forgot password?") {
                        Task { await cloud.requestPasswordReset(email: email) }
                    }.disabled(email.isEmpty)
                } else {
                    Text(cloud.email).foregroundStyle(.white)
                    if !cloud.verified {
                        Text("Verify your email before syncing.").foregroundStyle(.orange)
                        Button("Resend verification") { Task { await cloud.resendVerification() } }
                    }
                    HStack {
                        Button("Sync now") {
                            busy = true
                            Task {
                                await cloud.sync { store.reloadFromCloudDatabase() }
                                reloadConflicts()
                                busy = false
                            }
                        }.buttonStyle(.borderedProminent).tint(AppTheme.accent).disabled(!cloud.verified || busy)
                        Button("Sign out", role: .destructive) {
                            cloud.signOut { store.reloadFromCloudDatabase() }
                        }.buttonStyle(.bordered)
                    }
                    if store.selectedJournalID != nil {
                        Button("Version history") { Task { await loadHistory() } }
                    }
                    if !conflicts.isEmpty {
                        Text("Conflicts").font(.subheadline.bold()).foregroundStyle(.white)
                        ForEach(conflicts) { conflict in
                            VStack(alignment: .leading) {
                                Text("\(conflict.entityType): \(conflict.entityId)").foregroundStyle(.white)
                                HStack {
                                    Button("Keep mine") { Task { await resolve(conflict, choice: "local") } }
                                    Button("Keep cloud") { Task { await resolve(conflict, choice: "cloud") } }
                                }.buttonStyle(.bordered)
                            }
                        }
                    }
                }
                if busy { ProgressView().tint(.white) }
                if let message = cloud.message { Text(message).font(.caption).foregroundStyle(.orange) }
            }
        }
        .task { reloadConflicts() }
        .alert("Merge local journals?", isPresented: Binding(
            get: { cloud.mergePreview != nil },
            set: { if !$0 { cloud.dismissMerge() } }
        )) {
            Button("Merge") { Task { await cloud.mergeGuest { store.reloadFromCloudDatabase() } } }
            Button("Cloud only", role: .cancel) { cloud.dismissMerge() }
        } message: {
            if let preview = cloud.mergePreview {
                Text("This device has \(preview.localJournals) local journal(s); the account has \(preview.cloudJournals).")
            }
        }
        .sheet(isPresented: $showHistory) {
            NavigationStack {
                List(versions) { version in
                    VStack(alignment: .leading) {
                        Text("Version \(version.version) · \(version.reason)")
                        Text(version.created).font(.caption).foregroundStyle(.secondary)
                    }
                    .swipeActions {
                        Button("Restore") { Task { await restore(version) } }.tint(AppTheme.accent)
                    }
                }
                .navigationTitle("Version history")
                .toolbar { Button("Done") { showHistory = false } }
            }
        }
    }

    private func reloadConflicts() {
        guard let data = cloud.bridge.conflictsJson().data(using: String.Encoding.utf8) else { return }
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
        do {
            try await cloud.bridge.resolveConflict(id: conflict.id, choice: choice)
            store.reloadFromCloudDatabase()
            reloadConflicts()
        } catch { cloud.message = error.localizedDescription }
    }

    private func restore(_ version: CloudVersion) async {
        do {
            try await cloud.bridge.restoreVersion(id: version.id)
            store.reloadFromCloudDatabase()
            showHistory = false
        } catch { cloud.message = error.localizedDescription }
    }
}
