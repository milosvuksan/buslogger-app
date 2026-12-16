import CoreLocation
import SwiftUI
import WebKit

struct RoutesTab: View {
    @EnvironmentObject private var store: JournalStore
    @State private var entry: MapEntry?
    @State private var loadFailed = false
    @State private var retry = 0
    @AppStorage("routes.network") private var remembered = ""
    private var city: String { store.preferences.enabled.contains(remembered) ? remembered : store.preferences.defaultNetwork }

    var body: some View {
        VStack(spacing: 0) {
            if store.preferences.enabled.count > 1 {
                Picker("Routes city", selection: Binding(get: { city }, set: { remembered = $0 })) {
                    ForEach(store.preferences.enabled, id: \.self) { Text(cityName($0)).tag($0) }
                }.adaptiveSegments().padding(.horizontal)
            }
            if let index = Bundle.main.url(forResource: city == "belgrade" ? "belgrade" : "index", withExtension: "html", subdirectory: "network"),
               !loadFailed {
                NetworkMap(index: index, mode: .routes { message in
                    entry = MapEntry(journalID: store.destination(city)?.id, city: city, message: message)
                }, onFailure: { loadFailed = true })
                .id(city + String(retry))
            } else {
                EmptyState(
                    systemImage: "map",
                    title: "Routes unavailable",
                    subtitle: "The offline network could not be loaded. You can still log a bus from Logbook.",
                    actionTitle: "Try again"
                ) {
                    retry += 1
                    loadFailed = false
                }
            }
        }
        .onChange(of: city) { _ in loadFailed = false }
        .background(AppBackground())
        .sheet(item: $entry) { request in
            MapEntrySheet(request: request)
                .environmentObject(store)
                .presentationDetents([.large])
        }
    }
}

struct StationMapRequest: Encodable {
    enum Endpoint: String, Encodable {
        case boarding, exit, sighting

        var title: String {
            switch self {
            case .boarding: return "Boarded at"
            case .exit: return "Exited at"
            case .sighting: return "Seen at"
            }
        }
    }

    let type = "picker"
    let networkId: String
    let transportMode: String
    let lineNumber: String
    let endpoint: Endpoint
    let value: IOSRideStationSelection?
    let preferredVariantId: String?
    let boardingStation: IOSRideStationSelection?
}

struct StationPickerMap: View {
    @Environment(\.dismiss) private var dismiss
    let request: StationMapRequest
    let onSelect: (IOSRideStationSelection) -> Void
    let onFailure: () -> Void

    var body: some View {
        if let index = Bundle.main.url(forResource: request.networkId == "belgrade" ? "belgrade" : "index", withExtension: "html", subdirectory: "network") {
            NetworkMap(index: index, mode: .picker(request, onSelect, { dismiss() }), onFailure: onFailure)
        } else {
            ProgressView().onAppear(perform: onFailure)
        }
    }
}

private struct MapMessage: Decodable {
    let type: String
    let networkId: String?
    let mode: String?
    let routeId: String?
    let lineNumber: String?
    let lineTitle: String?
    let boardingStation: IOSRideStationSelection?
    let station: IOSRideStationSelection?
}

private struct MapEntry: Identifiable {
    let id = UUID()
    let journalID: String?
    let city: String
    let message: MapMessage
}

private struct MapEntrySheet: View {
    let request: MapEntry
    @State private var createdID: String?

    var body: some View {
        if let journalID = request.journalID ?? createdID {
            let message = request.message
            EntryEditorSheet(
                mode: .create(journalID: journalID),
                prefillLineNumber: message.lineNumber ?? "",
                prefillLineTitle: message.lineTitle ?? "",
                prefillStation: message.boardingStation,
                prefillCity: request.city, prefillMode: message.mode ?? "bus", prefillRoute: message.routeId ?? ""
            )
        } else {
            JournalEditorSheet(mode: .create, onCreated: { createdID = $0 }, requiredCity: request.city)
        }
    }
}

@MainActor
private struct NetworkMap: UIViewRepresentable {
    enum Mode {
        case routes((MapMessage) -> Void)
        case picker(StationMapRequest, (IOSRideStationSelection) -> Void, () -> Void)
    }

    let index: URL
    let mode: Mode
    let onFailure: () -> Void

    func makeCoordinator() -> Coordinator { Coordinator(parent: self) }

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.websiteDataStore = .nonPersistent()
        config.userContentController.add(context.coordinator, name: "busMap")
        let view = WKWebView(frame: .zero, configuration: config)
        view.isOpaque = false
        view.backgroundColor = .clear
        view.navigationDelegate = context.coordinator
        context.coordinator.webView = view
        view.loadFileURL(index, allowingReadAccessTo: index.deletingLastPathComponent())
        return view
    }

    func updateUIView(_ view: WKWebView, context: Context) {
        context.coordinator.parent = self
    }

    static func dismantleUIView(_ view: WKWebView, coordinator: Coordinator) {
        view.configuration.userContentController.removeScriptMessageHandler(forName: "busMap")
        view.navigationDelegate = nil
        view.stopLoading()
        coordinator.stop()
    }

    @MainActor
    final class Coordinator: NSObject, WKNavigationDelegate, WKScriptMessageHandler {
        var parent: NetworkMap
        weak var webView: WKWebView?
        private let location = StationLocation()

        init(parent: NetworkMap) { self.parent = parent }

        func stop() {
            location.cancel()
            webView = nil
        }

        private func isMap(_ url: URL?) -> Bool {
            guard let url, url.isFileURL else { return false }
            return url.resolvingSymlinksInPath().path == parent.index.resolvingSymlinksInPath().path
        }

        func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction,
                     decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
            decisionHandler(action.targetFrame?.isMainFrame == true && isMap(action.request.url) ? .allow : .cancel)
        }

        func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
            parent.onFailure()
        }

        func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
            parent.onFailure()
        }

        func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
            parent.onFailure()
        }

        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            webView.evaluateJavaScript("typeof window.receiveBusMap === 'function'") { [weak self] result, _ in
                guard let self, self.webView != nil else { return }
                guard result as? Bool == true else {
                    self.parent.onFailure()
                    return
                }
                if case let .picker(request, _, _) = self.parent.mode {
                    guard let data = try? JSONEncoder().encode(request),
                          let payload = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
                        self.parent.onFailure()
                        return
                    }
                    self.send(payload)
                }
            }
        }

        func userContentController(_ userContentController: WKUserContentController, didReceive message: WKScriptMessage) {
            guard let webView, message.name == "busMap", message.webView === webView, message.frameInfo.isMainFrame,
                  isMap(message.frameInfo.request.url), JSONSerialization.isValidJSONObject(message.body),
                  let data = try? JSONSerialization.data(withJSONObject: message.body),
                  let request = try? JSONDecoder().decode(MapMessage.self, from: data) else { return }
            let city = parent.index.lastPathComponent == "belgrade.html" ? "belgrade" : "novi_sad"
            let bg = city == "belgrade"
            guard request.networkId == nil || request.networkId == city else { return }
            if let route = request.routeId, !route.isEmpty, route.hasPrefix("belgrade:") != bg { return }
            if let mode = request.mode, !transitModes.contains(mode) || (!bg && mode != "bus") { return }
            for station in [request.station, request.boardingStation].compactMap({ $0 }) {
                guard station.stationId.hasPrefix("belgrade:") == bg else { return }
                if let variant = station.routeVariantId, variant.hasPrefix("belgrade:") != bg { return }
            }
            switch request.type {
            case "locate":
                locate()
            case "log":
                guard case let .routes(onLog) = parent.mode, request.boardingStation != nil else { return }
                onLog(request)
            case "station":
                guard case let .picker(_, onSelect, _) = parent.mode, let station = request.station else { return }
                onSelect(station)
            case "cancel":
                guard case let .picker(_, _, cancel) = parent.mode else { return }
                cancel()
            default:
                break
            }
        }

        private func send(_ message: [String: Any]) {
            guard let webView, isMap(webView.url) else { return }
            // Pass data as structured arguments, including provider-supplied names.
            webView.callAsyncJavaScript("window.receiveBusMap(message)", arguments: ["message": message],
                                        in: nil, in: .page) { [weak self] result in
                guard let self, self.webView != nil, case .failure = result else { return }
                self.parent.onFailure()
            }
        }

        private func locate() {
            let accuracy: CLLocationAccuracy
            if case .picker = parent.mode {
                accuracy = kCLLocationAccuracyNearestTenMeters
            } else {
                accuracy = kCLLocationAccuracyHundredMeters
            }
            location.request(accuracy: accuracy) { [weak self] point in
                guard let point else {
                    self?.send(["type": "location"])
                    return
                }
                self?.send(["type": "location", "point": [point.longitude, point.latitude]])
            }
        }
    }
}
