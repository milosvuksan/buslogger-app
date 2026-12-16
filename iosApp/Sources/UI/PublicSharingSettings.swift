import Foundation
import SwiftUI
import shared

/// Profile visibility is independent of the cities enabled in this installation.
struct PublicSharingSettings: View {
    let account: String
    @EnvironmentObject private var cloud: IOSCloudSyncService

    private struct Profile: Codable, Equatable {
        var username = ""
        var displayName = ""
        var bio = ""
        var isPublic = false
        var publicNetworks = [String]()

        var validation: String? {
            if isPublic && username.isEmpty { return "Enter a username to share your statistics." }
            if !username.isEmpty && username.range(of: "^[a-z0-9_-]{3,30}$", options: .regularExpression) == nil {
                return "Use 3–30 lowercase letters, numbers, underscores or dashes."
            }
            if isPublic && publicNetworks.isEmpty { return "Select a city or turn off public statistics." }
            return nil
        }
    }

    @State private var original: Profile?
    @State private var draft = Profile()
    @State private var busy = false
    @State private var error: String?
    @State private var saved = false

    var body: some View {
        Panel {
            VStack(alignment: .leading, spacing: 12) {
                if original != nil {
                    controls.disabled(busy)
                }
                if busy { ProgressView() }
                if let error {
                    Text(error).font(.caption).foregroundStyle(AppTheme.warning)
                    if original == nil {
                        Button("Retry") { Task { await update(save: false) } }
                    }
                }
                if saved && original == draft {
                    Text(draft.isPublic ? "Saved. Your profile is public." : "Saved. Your profile is private.")
                        .font(.caption).foregroundStyle(AppTheme.success)
                }
            }
        }
        .task {
            if original == nil { await update(save: false) }
        }
    }

    @ViewBuilder private var controls: some View {
        Text("Everyone can see your public statistics, recent logs and leaderboard rank for the cities you share. Hiding a city on this device leaves sharing unchanged.")
            .font(.caption).foregroundStyle(AppTheme.textMuted)
        TextField("Username", text: Binding(get: { draft.username }, set: {
            draft.username = $0.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        }))
        .textInputAutocapitalization(.never)
        .autocorrectionDisabled()
        .telemetryField()
        Toggle("Public statistics", isOn: $draft.isPublic)
        if draft.isPublic {
            ForEach(transitCities, id: \.self) { city in
                Toggle("Share " + cityName(city), isOn: Binding(get: {
                    draft.publicNetworks.contains(city)
                }, set: { share in
                    draft.publicNetworks = transitCities.filter { $0 == city ? share : draft.publicNetworks.contains($0) }
                }))
            }
        }
        if let validation = draft.validation {
            Text(validation).font(.caption).foregroundStyle(AppTheme.warning)
        }
        Button("Save sharing settings") { Task { await update(save: true) } }
            .buttonStyle(PrimaryButtonStyle())
            .disabled(draft.validation != nil || draft == original)
    }

    @MainActor private func update(save: Bool) async {
        guard !busy, cloud.signedIn, cloud.verified, cloud.email == account else { return }
        busy = true
        error = nil
        saved = false
        defer { busy = false }
        do {
            let raw: String
            if save {
                guard original != nil, draft.validation == nil else { return }
                let payload = String(decoding: try JSONEncoder().encode(draft), as: UTF8.self)
                raw = try await cloud.bridge.savePublicSettingsJson(settings: payload)
            } else {
                raw = try await cloud.bridge.publicSettingsJson()
            }
            guard !Task.isCancelled, cloud.signedIn, cloud.verified, cloud.email == account else { return }
            let profile = try JSONDecoder().decode(Profile.self, from: Data(raw.utf8))
            guard profile.publicNetworks.allSatisfy({ transitCities.contains($0) }) else {
                error = "Unsupported sharing options. Check your profile on the web."
                original = nil
                return
            }
            original = profile
            draft = profile
            saved = save
        } catch {
            guard !Task.isCancelled, cloud.email == account else { return }
            cloud.refreshState()
            self.error = error.localizedDescription
        }
    }
}
