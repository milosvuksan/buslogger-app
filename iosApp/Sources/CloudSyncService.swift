import Foundation
import Combine
import Security
import UIKit
import shared

final class KeychainTokenStore: NSObject, SecureTokenStore {
    private let service = "com.losmi.findmybus.pocketbase"

    func read(key: String) -> String? {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: key,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne
        ]
        var result: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess,
              let data = result as? Data else { return nil }
        return String(data: data, encoding: String.Encoding.utf8)
    }

    func write(key: String, value: String) {
        remove(key: key)
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: key,
            kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
            kSecValueData as String: Data(value.utf8)
        ]
        SecItemAdd(query as CFDictionary, nil)
    }

    func remove(key: String) {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: key
        ]
        SecItemDelete(query as CFDictionary)
    }
}

@MainActor
final class IOSCloudSyncService: ObservableObject {
    static let shared = IOSCloudSyncService()

    @Published private(set) var signedIn = false
    @Published private(set) var verified = false
    @Published private(set) var email = ""
    @Published private(set) var status = "Local only"
    @Published var message: String?
    @Published var mergePreview: MergePreview?

    let configured: Bool
    let bridge: JournalSyncBridge
    private var realtimeTask: Task<Void, Never>?

    private init() {
        let url = (Bundle.main.object(forInfoDictionaryKey: "PocketBaseURL") as? String) ?? ""
        configured = !url.isEmpty
        let defaults = UserDefaults.standard
        let deviceID = defaults.string(forKey: "cloud_device_id") ?? UUID().uuidString
        defaults.set(deviceID, forKey: "cloud_device_id")
        let container = IosCloudContainer(
            baseUrl: url,
            tokenStore: KeychainTokenStore(),
            deviceId: deviceID,
            deviceName: UIDevice.current.name
        )
        bridge = container.bridge
        refreshState()
    }

    func restoreSession(onChanged: @escaping () -> Void) async {
        guard configured else { return }
        do {
            if (try await bridge.restoreSession()).boolValue {
                try await bridge.sync()
                startRealtime()
                onChanged()
            }
        } catch { message = error.localizedDescription }
        refreshState()
    }

    func register(email: String, password: String, displayName: String) async {
        do {
            try await bridge.register(email: email, password: password, displayName: displayName)
            message = "Account created. Verify your email, then sign in."
        } catch { message = error.localizedDescription }
        refreshState()
    }

    func signIn(email: String, password: String, onChanged: @escaping () -> Void) async {
        do {
            mergePreview = try await bridge.signIn(email: email, password: password)
            startRealtime()
            onChanged()
        } catch { message = error.localizedDescription }
        refreshState()
    }

    func mergeGuest(onChanged: @escaping () -> Void) async {
        bridge.mergeGuestData()
        mergePreview = nil
        await sync(onChanged: onChanged)
    }

    func dismissMerge() { mergePreview = nil }

    func sync(onChanged: @escaping () -> Void) async {
        do {
            try await bridge.sync()
            onChanged()
        } catch { message = error.localizedDescription }
        refreshState()
    }

    func resendVerification() async {
        do { try await bridge.requestVerification(email: email); message = "Verification email requested." }
        catch { message = error.localizedDescription }
    }

    func requestPasswordReset(email: String) async {
        do { try await bridge.requestPasswordReset(email: email); message = "Password reset email requested." }
        catch { message = error.localizedDescription }
    }

    func signOut(onChanged: @escaping () -> Void) {
        realtimeTask?.cancel()
        realtimeTask = nil
        bridge.signOut()
        refreshState()
        onChanged()
    }

    func refreshState() {
        signedIn = bridge.isSignedIn().boolValue
        verified = bridge.isVerified().boolValue
        email = bridge.email()
        status = bridge.statusText()
    }

    func startRealtime() {
        guard configured, bridge.isSignedIn().boolValue, realtimeTask == nil else { return }
        realtimeTask = Task { [weak self] in
            do { try await self?.bridge.watchRealtime() }
            catch is CancellationError { }
            catch { self?.message = error.localizedDescription }
            self?.realtimeTask = nil
        }
    }
}
