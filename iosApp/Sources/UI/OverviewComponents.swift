import SwiftUI
import shared

struct OverviewScope: View {
    @EnvironmentObject private var store: JournalStore

    var body: some View {
        if store.preferences.enabled.contains("belgrade") {
            Menu {
                if store.preferences.enabled.count > 1 {
                    Picker("City", selection: Binding(get: { store.cityScope }, set: {
                        store.cityScope = $0
                        store.modeScope = ""
                    })) {
                        Text("All cities").tag("")
                        ForEach(store.preferences.enabled, id: \.self) { Text(cityName($0)).tag($0) }
                    }
                }
                if store.scopedCity != "novi_sad" {
                    Picker("Mode", selection: $store.modeScope) {
                        Text("All modes").tag("")
                        ForEach(transitModes, id: \.self) { Text(modeName($0)).tag($0) }
                    }
                }
            } label: {
                HStack(spacing: 6) {
                    Image(systemName: "mappin")
                    VStack(alignment: .leading) {
                        Text(store.scopedCity.isEmpty ? "All cities" : cityName(store.scopedCity))
                        if !store.modeScope.isEmpty { Text(modeName(store.modeScope)) }
                    }
                    Image(systemName: "chevron.down")
                }
                .font(.caption.weight(.semibold))
                .foregroundStyle(AppTheme.text)
                .padding(.horizontal, 12).frame(minHeight: 44)
                .background(AppTheme.surface, in: RoundedRectangle(cornerRadius: 10))
                .overlay(RoundedRectangle(cornerRadius: 10).stroke(AppTheme.border))
            }
        } else {
            Label("Novi Sad", systemImage: "mappin").font(.subheadline).foregroundStyle(AppTheme.textMuted)
        }
    }
}

extension IOSJournalEntry {
    var routeHeading: String {
        if let from = boardingStation, let to = exitStation { return from.nameSnapshot + " → " + to.nameSnapshot }
        if !lineTitle.isEmpty { return lineTitle }
        if let stop = boardingStation { return stop.nameSnapshot }
        if !garageNumber.isEmpty { return "#" + garageNumber }
        return modeName(mode)
    }

    var contextCaption: String {
        [garageNumber.isEmpty ? "" : "#" + garageNumber, cityName(networkId), dateOfSighting]
            .filter { !$0.isEmpty }.joined(separator: " · ")
    }

    var clockRange: String {
        let start = String(timeOfSighting.prefix(5))
        return exitTime.isEmpty ? start : start + " – " + String(exitTime.prefix(5)) + (exitNextDay ? " +1" : "")
    }

    var durationOrKind: String {
        let duration = TravelInsights.shared.durationLabel(boarding: timeOfSighting, exit: exitTime, nextDay: exitNextDay)
        return entryKind == "ride" && !duration.isEmpty ? duration : kindLabel
    }
}

struct Commute: Identifiable {
    let entry: IOSJournalEntry
    let count: Int
    var id: String { entry.id }
    var label: String {
        [cityName(entry.networkId), modeName(entry.mode), entry.lineNumber, entry.lineTitle,
         entry.boardingStation?.label ?? "", "×\(count)"].filter { !$0.isEmpty }.joined(separator: " · ")
    }

    static func group(_ entries: [IOSJournalEntry]) -> [Commute] {
        let rides = entries.filter {
            $0.entryKind == "ride" && !$0.isOpen && !$0.lineNumber.isEmpty && $0.boardingStation != nil
        }
        let grouped = Dictionary(grouping: rides) { entry in
            [entry.networkId, entry.mode, entry.lineNumber.uppercased(), entry.routeId,
             entry.boardingStation?.routeVariantId ?? "", entry.boardingStation?.stationId ?? "",
             entry.boardingStation?.sequence.map { String($0) } ?? ""]
        }
        return grouped.values.compactMap { group in
            group.max { $0.sightingSortKey < $1.sightingSortKey }.map { Commute(entry: $0, count: group.count) }
        }.sorted {
            $0.count == $1.count ? $0.entry.sightingSortKey > $1.entry.sightingSortKey : $0.count > $1.count
        }
    }
}

struct LineBadge: View {
    let entry: IOSJournalEntry
    private var color: Color {
        switch entry.lineNumber.first {
        case "4": return Color(red: 0, green: 0.45, blue: 0.44)
        case "2": return Color(red: 0.43, green: 0.28, blue: 0.78)
        default: return AppTheme.primary
        }
    }
    var body: some View {
        Text(entry.lineNumber.isEmpty ? "–" : entry.lineNumber)
            .font(.subheadline.bold()).foregroundStyle(.white)
            .padding(.horizontal, 8).frame(minWidth: 32, minHeight: 32)
            .background(color, in: RoundedRectangle(cornerRadius: 8))
            .accessibilityLabel(entry.lineNumber.isEmpty ? "No line" : "Line " + entry.lineNumber)
    }
}

struct ActiveRide: View {
    let entry: IOSJournalEntry
    let edit: () -> Void
    let close: () -> Void
    let chooseExit: () -> Void

    var body: some View {
        Panel(padding: EdgeInsets()) {
            VStack(alignment: .leading, spacing: 10) {
                AdaptiveRow {
                    Label("Ride in progress", systemImage: "dot.radiowaves.left.and.right")
                        .font(.caption.bold()).foregroundStyle(AppTheme.success)
                        .padding(.vertical, 6).padding(.horizontal, 10).background(AppTheme.status, in: Capsule())
                    TimelineView(.periodic(from: .now, by: 60)) { context in
                        if let start = startTime, context.date >= start {
                            Text("\(Int(context.date.timeIntervalSince(start) / 60)) min")
                                .font(.caption.weight(.semibold)).foregroundStyle(AppTheme.textSoft)
                        }
                    }
                    Spacer(minLength: 0)
                    Button(action: edit) { Label("Edit", systemImage: "pencil").font(.subheadline).frame(minHeight: 44) }
                }
                AdaptiveRow {
                    LineBadge(entry: entry)
                    Text(entry.routeHeading).font(.headline).foregroundStyle(AppTheme.text)
                }
                Text([entry.garageNumber.isEmpty ? "" : "#" + entry.garageNumber, cityName(entry.networkId),
                      "Boarded " + String(entry.timeOfSighting.prefix(5))].filter { !$0.isEmpty && $0 != entry.routeHeading }.joined(separator: "  ·  "))
                    .font(.subheadline).foregroundStyle(AppTheme.textSoft)
                if let board = entry.boardingStation, board.nameSnapshot != entry.routeHeading {
                    Text(board.label).font(.caption).foregroundStyle(AppTheme.textMuted)
                }
                Button(action: close) { Label("Close log", systemImage: "stop.circle") }.buttonStyle(PrimaryButtonStyle())
            }
            .padding(16)
            RideDiagram(entry: entry, close: chooseExit)
        }
        .clipShape(RoundedRectangle(cornerRadius: 12))
    }

    private var startTime: Date? {
        guard let day = ISO8601DateFormatter.entryDateFormatter.date(from: entry.dateOfSighting),
              let clock = normalizedRideTime(entry.timeOfSighting) else { return nil }
        let parts = clock.split(separator: ":").compactMap { Int($0) }
        guard parts.count == 3 else { return nil }
        return Calendar.current.date(bySettingHour: parts[0], minute: parts[1], second: parts[2], of: day)
    }
}

struct WeekOverview: View {
    let activity: LogbookActivity

    var body: some View {
        let points = activity.days.map { point in
            let date = ISO8601DateFormatter.entryDateFormatter.date(from: point.label)
            return IOSInsightPoint(label: date?.formatted(.dateTime.weekday(.abbreviated)) ?? point.label,
                                   value: Int(point.value))
        }
        return Panel {
            AdaptiveRow {
                metric("Entries", String(activity.total))
                metric("Time on board", activity.duration)
            }
            .padding(.bottom, 14)
            ColumnChart(points: points)
        }
    }

    private func metric(_ label: String, _ value: String) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(value).font(.title2.bold()).monospacedDigit()
            Text(label).font(.caption).foregroundStyle(AppTheme.textMuted)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }
}

/// Reuse both offline snapshots and project actual stop coordinates. A line with
/// multiple possible directions needs a chosen variant before drawing a path.
private actor DiagramCatalog {
    static let shared = DiagramCatalog()
    private var catalogs: [String: IOSStationCatalog] = [:]

    func points(for entry: IOSJournalEntry) -> [CGPoint] {
        let city = entry.networkId
        let folder = city == "belgrade" ? "network/belgrade" : "network"
        if catalogs[city] == nil,
           let url = Bundle.main.url(forResource: "stations", withExtension: "json", subdirectory: folder),
           let data = try? Data(contentsOf: url) {
            catalogs[city] = try? IOSStationCatalog.decode(data, networkId: city)
        }
        guard let catalog = catalogs[city] else { return [] }
        let number = entry.lineNumber.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        guard !number.isEmpty else { return [] }
        let routes = catalog.routes.filter {
            ($0.mode ?? "bus") == entry.mode &&
                ($0.displayNumber.uppercased() == number || ($0.groups ?? []).contains(number))
        }
        let variantIDs = routes.flatMap(\.variantIds)
        let chosen = entry.boardingStation?.routeVariantId ?? (variantIDs.count == 1 ? variantIDs.first : nil)
        guard let id = chosen, variantIDs.contains(id),
              let variant = catalog.routeVariants.first(where: { $0.id == id }) else { return [] }
        let coordinates = Dictionary(uniqueKeysWithValues: catalog.stations.map { ($0.id, $0.coordinates ?? []) })
        let points = variant.stops.compactMap { stop -> CGPoint? in
            guard let xy = coordinates[stop.stationId], xy.count == 2 else { return nil }
            return CGPoint(x: xy[0] * 0.71, y: -xy[1])
        }
        guard points.count == variant.stops.count, points.count > 1 else { return [] }
        let minX = points.map(\.x).min() ?? 0
        let minY = points.map(\.y).min() ?? 0
        let dx = max((points.map(\.x).max() ?? 0) - minX, 0.00001)
        let dy = max((points.map(\.y).max() ?? 0) - minY, 0.00001)
        let scale = max(dx, dy)
        return points.map { CGPoint(x: ($0.x - minX - dx / 2) / scale, y: ($0.y - minY - dy / 2) / scale) }
    }
}

private struct RideDiagram: View {
    let entry: IOSJournalEntry
    let close: () -> Void
    @State private var points: [CGPoint] = []

    var body: some View {
        Group {
            if !points.isEmpty {
                Button(action: close) {
                    VStack(alignment: .leading) {
                        Canvas { context, size in
                            let spreadX = max((points.map(\.x).max() ?? 0) - (points.map(\.x).min() ?? 0), 0.01)
                            let spreadY = max((points.map(\.y).max() ?? 0) - (points.map(\.y).min() ?? 0), 0.01)
                            let scale = min((size.width - 12) / spreadX, (size.height - 12) / spreadY)
                            let projected = points.map {
                                CGPoint(x: size.width / 2 + $0.x * scale, y: size.height / 2 + $0.y * scale)
                            }
                            var path = Path()
                            path.addLines(projected)
                            context.stroke(path, with: .color(AppTheme.primaryLight),
                                           style: StrokeStyle(lineWidth: 3, lineCap: .round, lineJoin: .round))
                            for (index, point) in projected.enumerated() {
                                let radius: CGFloat = index == 0 || index == projected.count - 1 ? 5 : 2.5
                                let marker = Path(ellipseIn: CGRect(x: point.x - radius, y: point.y - radius,
                                                                    width: radius * 2, height: radius * 2))
                                context.fill(marker, with: .color(AppTheme.surface))
                                context.stroke(marker, with: .color(AppTheme.primaryLight), lineWidth: 1.5)
                            }
                        }
                        .frame(height: 88)
                        Label("Choose exit", systemImage: "mappin").font(.caption.bold())
                            .foregroundStyle(AppTheme.text).padding(8)
                            .background(AppTheme.surface, in: RoundedRectangle(cornerRadius: 8))
                    }
                    .padding(.horizontal, 18).padding(.vertical, 12)
                    .background(AppTheme.surfaceAlt)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Line " + entry.lineNumber + " stop diagram. Choose exit")
            } else { Color.clear.frame(height: 0) }
        }
        .task(id: entry) {
            points = []
            let result = await DiagramCatalog.shared.points(for: entry)
            if !Task.isCancelled { points = result }
        }
    }
}
