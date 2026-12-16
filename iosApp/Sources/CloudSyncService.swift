import Foundation
import Combine
import Security
import Network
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
        var query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: key
        ]
        let attributes: [String: Any] = [
            kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
            kSecValueData as String: Data(value.utf8)
        ]
        if SecItemUpdate(query as CFDictionary, attributes as CFDictionary) == errSecItemNotFound {
            query.merge(attributes) { _, new in new }
            SecItemAdd(query as CFDictionary, nil)
        }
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
final class IOSCloudSyncService: NSObject, ObservableObject, SyncObserver {
    static let shared = IOSCloudSyncService(bundle: .main)

    @Published private(set) var signedIn = false
    @Published private(set) var verified = false
    @Published private(set) var email = ""
    @Published private(set) var status = "Local only"
    @Published var message: String?

    let configured: Bool
    let firstDatabaseLaunch: Bool
    let catalog: TransitCatalogRepository
    let bridge: JournalSyncBridge
    private var realtimeTask: Task<Void, Never>?
    private var scheduledSync: Task<Void, Never>?
    private var reload: (() -> Void)?
    private let monitor = NWPathMonitor()
    private var monitoring = false

    private init(bundle: Bundle) {
        let url = (bundle.object(forInfoDictionaryKey: "PocketBaseURL") as? String) ?? ""
        configured = !url.isEmpty
        let defaults = UserDefaults.standard
        let existingID = defaults.string(forKey: "cloud_device_id")
        firstDatabaseLaunch = existingID == nil
        let deviceID = existingID ?? UUID().uuidString
        defaults.set(deviceID, forKey: "cloud_device_id")
        let container = IosCloudContainer(
            baseUrl: url,
            tokenStore: KeychainTokenStore(),
            deviceId: deviceID,
            deviceName: UIDevice.current.name
        )
        catalog = container.catalog
        bridge = container.bridge
        super.init()
        refreshState()
    }

    func restoreSession(onChanged: @escaping () -> Void) async {
        guard configured else { return }
        reload = onChanged
        if !monitoring {
            monitoring = true
            monitor.pathUpdateHandler = { [weak self] path in
                guard path.status == .satisfied else { return }
                Task { @MainActor in self?.scheduleSync() }
            }
            monitor.start(queue: DispatchQueue(label: "rs.buslogger.connectivity"))
        }
        // The encrypted session and local database are already loaded. A failed
        // refresh keeps this account visible until connectivity returns.
        if signedIn {
            await sync(onChanged: onChanged)
            startRealtime()
        }
    }

    func scheduleSync() {
        guard configured, signedIn else { return }
        scheduledSync?.cancel()
        scheduledSync = Task { [weak self] in
            do { try await Task.sleep(nanoseconds: 500_000_000) }
            catch { return }
            guard let self, self.signedIn else { return }
            self.scheduledSync = nil
            await self.sync { [weak self] in self?.reload?() }
            self.startRealtime()
        }
    }

    func register(email: String, password: String, displayName: String, logDetail: String) async -> Bool {
        defer { refreshState() }
        do {
            try await bridge.register(email: email, password: password, displayName: displayName, logDetail: logDetail)
            message = "Account created. Verify your email, then sign in."
            return true
        } catch {
            message = error.localizedDescription
            return false
        }
    }

    func signIn(email: String, password: String, onChanged: @escaping () -> Void) async {
        do {
            try await bridge.signIn(email: email, password: password)
            message = nil
        } catch { message = error.localizedDescription }
        refreshState()
        if signedIn {
            onChanged()
            startRealtime()
        }
    }

    func sync(onChanged: @escaping () -> Void) async {
        guard configured, bridge.isSignedIn() else { return }
        // Shared status reports offline queues and expired sessions, including errors.
        message = nil
        try? await bridge.sync()
        refreshState()
        onChanged()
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
        scheduledSync?.cancel()
        scheduledSync = nil
        realtimeTask?.cancel()
        realtimeTask = nil
        bridge.signOut()
        refreshState()
        onChanged()
    }

    func refreshState() {
        let previous = signedIn
        signedIn = bridge.isSignedIn()
        verified = bridge.isVerified()
        email = bridge.email()
        status = bridge.statusText()
        if previous && !signedIn { reload?() }
    }

    nonisolated func syncDidChange() {
        Task { @MainActor [weak self] in
            self?.refreshState()
            self?.reload?()
        }
    }

    func startRealtime() {
        guard configured, bridge.isSignedIn(), realtimeTask == nil else { return }
        realtimeTask = Task { [weak self] in
            guard let self else { return }
            do { try await self.bridge.watchRealtime(observer: self) }
            catch is CancellationError { }
            catch { if !Task.isCancelled { self.message = error.localizedDescription } }
            if !Task.isCancelled { self.realtimeTask = nil }
        }
    }
}
