import CoreLocation
import SwiftUI
import shared

/// A single foreground fix. Neither the map nor the editor starts a location stream.
@MainActor
final class StationLocation: NSObject, CLLocationManagerDelegate {
    private var manager: CLLocationManager?
    private var waitingForPermission = false
    private var completion: ((CLLocationCoordinate2D?) -> Void)?

    func request(accuracy: CLLocationAccuracy, completion: @escaping (CLLocationCoordinate2D?) -> Void) {
        guard manager == nil else { return }
        let manager = CLLocationManager()
        self.manager = manager
        self.completion = completion
        manager.delegate = self
        manager.desiredAccuracy = accuracy
        if manager.authorizationStatus == .notDetermined {
            waitingForPermission = true
            manager.requestWhenInUseAuthorization()
        } else {
            requestPosition(manager)
        }
    }

    func cancel() {
        manager?.delegate = nil
        manager?.stopUpdatingLocation()
        manager = nil
        waitingForPermission = false
        completion = nil
    }

    private func requestPosition(_ manager: CLLocationManager) {
        switch manager.authorizationStatus {
        case .authorizedAlways, .authorizedWhenInUse:
            manager.requestLocation()
        default:
            finish(nil)
        }
    }

    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        guard manager === self.manager, waitingForPermission, manager.authorizationStatus != .notDetermined else { return }
        waitingForPermission = false
        requestPosition(manager)
    }

    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard manager === self.manager else { return }
        guard let fix = locations.last, fix.horizontalAccuracy >= 0, CLLocationCoordinate2DIsValid(fix.coordinate),
              abs(fix.timestamp.timeIntervalSinceNow) < 120 else {
            finish(nil)
            return
        }
        finish(fix.coordinate)
    }

    func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        if manager === self.manager { finish(nil) }
    }

    private func finish(_ point: CLLocationCoordinate2D?) {
        let callback = completion
        cancel()
        callback?(point)
    }
}

@MainActor
struct NearbyStations: View {
    let networkId: String
    let transportMode: String
    let lineNumber: String
    @Binding var selection: IOSRideStationSelection?
    @State private var location = StationLocation()
    @State private var point: CLLocationCoordinate2D?
    @State private var unavailable = false
    @State private var catalog: TransitCatalog?
    @State private var catalogFailed = false
    private struct Query: Equatable {
        let city: String
        let mode: String
        let line: String
        let latitude: Double
        let longitude: Double
    }
    @State private var result: (query: Query, matches: [NearbyStation])?

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            AdaptiveRow {
                let line = lineNumber.trimmingCharacters(in: .whitespacesAndNewlines)
                Text(line.isEmpty ? "Closest stations" : "Closest stations · " + line)
                    .font(.subheadline.bold())
                Spacer()
                Button { locate() } label: {
                    Image(systemName: "location").frame(minWidth: 44, minHeight: 44)
                }
                .accessibilityLabel("Refresh nearby stations")
                .disabled(point == nil && !unavailable)
            }
            if unavailable || catalogFailed {
                Text("Nearby stations unavailable. Search the list or choose on the map.")
                    .font(.caption).foregroundStyle(AppTheme.textSoft)
            } else if let catalog, catalog.networkId == networkId, let point {
                let query = Query(city: networkId, mode: transportMode, line: lineNumber,
                                  latitude: point.latitude, longitude: point.longitude)
                suggestions(catalog, query)
            } else {
                ProgressView("Finding nearby stations…").font(.caption)
            }
        }
        .buttonStyle(.borderless)
        .onAppear { if point == nil && !unavailable { locate() } }
        .onDisappear { location.cancel() }
        .task(id: networkId) { await load(networkId) }
    }

    // Ranking thousands of stops must not block typing or show results from a previous line.
    private func suggestions(_ catalog: TransitCatalog, _ query: Query) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            if let result, result.query == query {
                if result.matches.isEmpty {
                    Text("No matching stops. Check the line or search the full list.")
                        .font(.caption).foregroundStyle(AppTheme.textSoft)
                } else {
                    ForEach(result.matches, id: \.selection.stationId) { match in
                        stationButton(match)
                    }
                }
            } else {
                ProgressView("Finding nearby stations…").font(.caption)
            }
        }
        .task(id: query) {
            guard result?.query != query else { return }
            let matches = await Task.detached(priority: .userInitiated) {
                catalog.nearestStations(latitude: query.latitude, longitude: query.longitude,
                                        mode: query.mode, line: query.line, limit: 5)
            }.value
            guard !Task.isCancelled else { return }
            result = (query, matches)
        }
    }

    private func stationButton(_ match: NearbyStation) -> some View {
        let stop = match.selection
        let meters = Int(match.distanceMeters)
        let distance = meters < 1000 ? "\(meters) m" : String(format: "%.1f km", Double(meters) / 1000)
        let lines = match.lines.prefix(5).joined(separator: ", ") +
            (match.lines.count > 5 ? " +\(match.lines.count - 5)" : "")
        let detail = [distance, stop.stopCodeSnapshot, stop.platformSnapshot, lines.isEmpty ? nil : lines]
            .compactMap { $0 }.joined(separator: " · ")
        return Button {
            selection = IOSRideStationSelection(
                stationId: stop.stationId, nameSnapshot: stop.nameSnapshot, stopCodeSnapshot: stop.stopCodeSnapshot,
                platformSnapshot: stop.platformSnapshot, catalogVersion: stop.catalogVersion,
                routeVariantId: stop.routeVariantId, directionId: stop.directionId, sequence: stop.sequence?.intValue
            )
        } label: {
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(stop.nameSnapshot).foregroundStyle(AppTheme.text)
                    Text(detail).font(.caption).foregroundStyle(AppTheme.textSoft)
                }
                Spacer()
            }
            .multilineTextAlignment(.leading)
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
    }

    private func locate() {
        point = nil
        unavailable = false
        location.request(accuracy: kCLLocationAccuracyNearestTenMeters) { fix in
            point = fix
            unavailable = fix == nil
        }
    }

    // Use the same versioned offline snapshot as the map, including platform coordinates.
    private func load(_ city: String) async {
        if catalog?.networkId == city { return }
        catalog = nil
        catalogFailed = false
        let repository = IOSCloudSyncService.shared.catalog
        let loaded = await Task.detached(priority: .userInitiated) { () -> TransitCatalog? in
            let folder = city == "belgrade" ? "network/belgrade" : "network"
            guard let url = Bundle.main.url(forResource: "stations", withExtension: "json", subdirectory: folder),
                  let raw = try? String(contentsOf: url, encoding: .utf8) else { return nil }
            return repository.bundledFor(networkId: city, raw: raw)
        }.value
        guard !Task.isCancelled else { return }
        catalog = loaded
        catalogFailed = loaded == nil
    }
}
