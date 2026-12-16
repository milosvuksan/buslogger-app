import Foundation
import SwiftUI

struct IOSRideStationSelection: Codable, Equatable {
    var stationId: String
    var nameSnapshot: String
    var stopCodeSnapshot: String? = nil
    var platformSnapshot: String? = nil
    var catalogVersion: String? = nil
    var routeVariantId: String? = nil
    var directionId: String? = nil
    var sequence: Int? = nil

    var label: String { [nameSnapshot, platformSnapshot, stopCodeSnapshot].compactMap { $0 }.joined(separator: " · ") }
}

extension IOSRideStationSelection {
    private enum CodingKeys: String, CodingKey {
        case stationId, nameSnapshot, stopCodeSnapshot, platformSnapshot, catalogVersion, routeVariantId, directionId, sequence
    }

    init(from decoder: Decoder) throws {
        let values = try decoder.container(keyedBy: CodingKeys.self)
        stationId = try values.decode(String.self, forKey: .stationId)
        nameSnapshot = try values.decode(String.self, forKey: .nameSnapshot)
        stopCodeSnapshot = try values.decodeIfPresent(String.self, forKey: .stopCodeSnapshot)
        platformSnapshot = try values.decodeIfPresent(String.self, forKey: .platformSnapshot)
        catalogVersion = try values.decodeIfPresent(String.self, forKey: .catalogVersion)
        routeVariantId = try values.decodeIfPresent(String.self, forKey: .routeVariantId)
        directionId = try values.decodeIfPresent(String.self, forKey: .directionId)
        sequence = try values.decodeIfPresent(Int.self, forKey: .sequence)
        let validText: (String, Int) -> Bool = { !$0.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && $0.utf16.count <= $1 }
        guard validText(stationId, 200), validText(nameSnapshot, 300),
              [stopCodeSnapshot, platformSnapshot, catalogVersion, routeVariantId, directionId].allSatisfy({ $0.map { validText($0, 200) } ?? true }),
              (routeVariantId == nil) == (sequence == nil),
              sequence.map({ $0 >= 0 && $0 <= 2147483647 && catalogVersion != nil }) ?? true,
              directionId == nil || routeVariantId != nil else {
            throw DecodingError.dataCorrupted(.init(codingPath: decoder.codingPath, debugDescription: "Invalid station selection"))
        }
    }
}

struct IOSCatalogStation: Decodable, Identifiable {
    let coordinates: [Double]?
    let id: String
    let name: String
    let searchText: String
    let stopCode: String?
    let platformLabel: String?
    let cityName: String?
    let identityPrecision: String
    var detail: String {
        let precision: String
        switch identityPrecision {
        case "scraper_name_collapsed": precision = "Coarse stop identity"
        case "approximate_point": precision = "Approximate location"
        default: precision = "Provider stop · Platform unverified"
        }
        // Keep the provider ID available when same-name stops have no posted code.
        let identifier = stopCode.map { "Code " + $0 } ?? id
        return [identifier, platformLabel, cityName, precision]
            .compactMap { $0 }.joined(separator: " · ")
    }
}

struct IOSCatalogRoute: Decodable, Identifiable {
    let id: String
    let displayNumber: String
    let name: String
    let variantIds: [String]
    let groups: [String]?
    let groupIds: [String]?
    let mode: String?
}

struct IOSCatalogOccurrence: Decodable {
    let stationId: String
    let sequence: Int
}

struct IOSCatalogVariant: Decodable, Identifiable {
    let id: String
    let directionId: String?
    let stops: [IOSCatalogOccurrence]

    // Some supplements and Novi Sad paths have approximate or reversed stop order.
    func hasProviderOrder(in network: String?, mode: String?) -> Bool {
        network == "belgrade" && mode != "bg_voz" && !stops.isEmpty &&
            stops.enumerated().allSatisfy { index, stop in
                stop.sequence == index && stop.stationId.hasPrefix("belgrade:stop:") &&
                    !stop.stationId.hasPrefix("belgrade:stop:local-")
            }
    }
}

struct IOSStationChoice: Identifiable {
    let station: IOSCatalogStation
    let selection: IOSRideStationSelection
    var id: String { "\(selection.routeVariantId ?? "all"):\(station.id):\(selection.sequence.map { String($0) } ?? "all")" }
}

struct IOSStationCatalog: Decodable {
    let networkId: String?
    let version: String
    let stations: [IOSCatalogStation]
    let routes: [IOSCatalogRoute]
    let routeVariants: [IOSCatalogVariant]

    static func decode(_ data: Data, networkId: String) throws -> IOSStationCatalog {
        let value = try JSONDecoder().decode(IOSStationCatalog.self, from: data)
        let bg = networkId == "belgrade"
        guard (value.networkId ?? "novi_sad") == networkId,
              value.stations.allSatisfy({ $0.id.hasPrefix("belgrade:") == bg }),
              value.routes.allSatisfy({ $0.id.hasPrefix("belgrade:") == bg }),
              value.routeVariants.allSatisfy({ $0.id.hasPrefix("belgrade:") == bg }),
              Set(value.routeVariants.map(\.id)).count == value.routeVariants.count,
              Set(value.stations.map(\.id)).count == value.stations.count else {
            throw DecodingError.dataCorrupted(.init(codingPath: [], debugDescription: "Invalid network catalog"))
        }
        return value
    }

    func boardingIndex(_ board: IOSRideStationSelection?, variantID: String, mode: String, line: String) -> Int? {
        let number = line.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        guard let board, board.catalogVersion == version, board.routeVariantId == variantID,
              let index = board.sequence,
              let variant = routeVariants.first(where: { $0.id == variantID }),
              variant.hasProviderOrder(in: networkId, mode: mode),
              variant.stops.indices.contains(index), index < variant.stops.count - 1,
              variant.stops[index].stationId == board.stationId, board.directionId == variant.directionId,
              routes.contains(where: {
                  $0.mode == mode && $0.variantIds.contains(variantID) &&
                      (number.isEmpty || $0.displayNumber.uppercased() == number)
              }) else { return nil }
        return index
    }

    func choices(query: String, variantID: String) -> [IOSStationChoice] {
        let byID = Dictionary(uniqueKeysWithValues: stations.map { ($0.id, $0) })
        let variant = routeVariants.first { $0.id == variantID }
        let terms = stationSearchText(query).split(separator: " ")
        let occurrences: [(IOSCatalogStation, Int?)] = variant.map { v in
            v.stops.compactMap { stop in byID[stop.stationId].map { ($0, Optional(stop.sequence)) } }
        } ?? stations.sorted { $0.name < $1.name }.map { ($0, nil) }
        return occurrences.filter { station, _ in
            if terms.allSatisfy({ station.searchText.contains($0) }) { return true }
            let text = stationSearchText("\(station.searchText) \(station.name) \(station.stopCode ?? "") \(station.id) \(station.cityName ?? "")")
            return terms.allSatisfy { text.contains($0) }
        }.map { station, sequence in
            IOSStationChoice(station: station, selection: IOSRideStationSelection(
                stationId: station.id, nameSnapshot: station.name, stopCodeSnapshot: station.stopCode,
                platformSnapshot: station.platformLabel, catalogVersion: version,
                routeVariantId: variant?.id, directionId: variant?.directionId, sequence: sequence))
        }
    }
}

private let serbianLatin: [Character:String] = {
    let cyrillic = Array("абвгдђежзијклљмнњопрстћуфхцчџш")
    let latin = ["a","b","v","g","d","dj","e","z","z","i","j","k","l","lj","m","n","nj","o","p","r","s","t","c","u","f","h","c","c","dz","s"]
    return Dictionary(uniqueKeysWithValues: zip(cyrillic, latin))
}()

func stationSearchText(_ value: String) -> String {
    let text = value.lowercased().map { serbianLatin[$0] ?? ($0 == "đ" ? "dj" : String($0)) }.joined()
        .folding(options: .diacriticInsensitive, locale: Locale(identifier: "sr_Latn"))
    return text.map { $0.isLetter || $0.isNumber ? String($0) : " " }.joined().split(separator: " ").joined(separator: " ")
}

struct IOSJournalEntry: Identifiable, Codable, Equatable {
    var id: String
    var networkId: String
    var mode: String
    var operatorId: String
    var vehicleId: String
    var routeId: String
    var serviceNumber: String
    var garageNumber: String
    var entryKind: String
    var kindLabel: String { entryKind == "ride" ? (isOpen ? "Open ride" : "Ride") : entryKind == "sighting" ? "Sighting" : "Unknown" }
    var lineNumber: String
    var lineTitle: String
    var busModel: String
    var busSize: String
    var dateOfSighting: String
    var timeOfSighting: String
    var exitTime: String
    var exitNextDay: Bool
    var isOpen: Bool
    var boardingStation: IOSRideStationSelection?
    var exitStation: IOSRideStationSelection?

    var rideTitle: String {
        let line = lineNumber.isEmpty ? "" : mode == "bg_voz" ? lineNumber : "Line " + lineNumber
        let number = garageNumber.isEmpty ? "" : "#" + garageNumber
        let transport = networkId == "belgrade" ? modeName(mode) : ""
        return [cityName(networkId), transport, line, number].filter { !$0.isEmpty }.joined(separator: " · ")
    }

    var stationSummary: String? {
        if let board = boardingStation, let exit = exitStation { return "\(board.label) → \(exit.label)" }
        if let board = boardingStation, entryKind == "sighting" { return "Seen at \(board.label)" }
        if let board = boardingStation { return "Boarded at \(board.label)" }
        if let exit = exitStation { return "Exited at \(exit.label)" }
        return nil
    }

    var sightingSortKey: String { "\(dateOfSighting) \(timeOfSighting)" }
    var exitLabel: String { "Exited \(exitTime)" + (exitNextDay ? " +1d" : "") }
    var sightingLabel: String {
        ([dateOfSighting] + [timeOfSighting.isEmpty ? nil : (entryKind == "ride" ? "Boarded " : "Seen ") + timeOfSighting, exitTime.isEmpty ? nil : exitLabel].compactMap { $0 }).joined(separator: " · ")
    }

    init(
        id: String = UUID().uuidString,
        networkId: String = "novi_sad",
        mode: String = "bus",
        operatorId: String = "",
        vehicleId: String = "",
        routeId: String = "",
        serviceNumber: String = "",
        garageNumber: String,
        entryKind: String = "unknown",
        lineNumber: String = "",
        lineTitle: String = "",
        busModel: String = "",
        busSize: String = "",
        dateOfSighting: String = ISO8601DateFormatter.entryDateFormatter.string(from: .now),
        timeOfSighting: String = "",
        exitTime: String = "",
        exitNextDay: Bool = false,
        isOpen: Bool = false,
        boardingStation: IOSRideStationSelection? = nil,
        exitStation: IOSRideStationSelection? = nil
    ) {
        self.id = id
        self.networkId = networkId
        self.mode = mode
        self.operatorId = operatorId
        self.vehicleId = vehicleId
        self.routeId = routeId
        self.serviceNumber = serviceNumber
        self.garageNumber = garageNumber
        self.entryKind = entryKind
        self.lineNumber = lineNumber
        self.lineTitle = lineTitle
        self.busModel = busModel
        self.busSize = busSize
        self.dateOfSighting = dateOfSighting
        self.timeOfSighting = timeOfSighting
        self.exitTime = exitTime
        self.exitNextDay = exitNextDay
        self.isOpen = isOpen
        self.boardingStation = boardingStation
        self.exitStation = exitStation
    }

    private enum CodingKeys: String, CodingKey {
        case networkId, mode, operatorId, vehicleId, routeId, serviceNumber
        case id, garageNumber, entryKind, lineNumber, lineTitle, busModel, busSize, dateOfSighting, timeOfSighting, exitTime, exitNextDay, isOpen, boardingStation, exitStation
    }

    init(from decoder: Decoder) throws {
        let values = try decoder.container(keyedBy: CodingKeys.self)
        id = try values.decode(String.self, forKey: .id)
        networkId = try values.decodeIfPresent(String.self, forKey: .networkId) ?? "novi_sad"
        mode = try values.decodeIfPresent(String.self, forKey: .mode) ?? "bus"
        operatorId = try values.decodeIfPresent(String.self, forKey: .operatorId) ?? ""
        vehicleId = try values.decodeIfPresent(String.self, forKey: .vehicleId) ?? ""
        routeId = try values.decodeIfPresent(String.self, forKey: .routeId) ?? ""
        serviceNumber = try values.decodeIfPresent(String.self, forKey: .serviceNumber) ?? ""
        garageNumber = try values.decodeIfPresent(String.self, forKey: .garageNumber) ?? ""
        entryKind = try values.decodeIfPresent(String.self, forKey: .entryKind) ?? "unknown"
        guard ["unknown", "ride", "sighting"].contains(entryKind) else {
            throw DecodingError.dataCorruptedError(forKey: .entryKind, in: values, debugDescription: "Invalid entry type")
        }
        lineNumber = try values.decodeIfPresent(String.self, forKey: .lineNumber) ?? ""
        lineTitle = try values.decodeIfPresent(String.self, forKey: .lineTitle) ?? ""
        busModel = try values.decodeIfPresent(String.self, forKey: .busModel) ?? ""
        busSize = try values.decodeIfPresent(String.self, forKey: .busSize) ?? ""
        dateOfSighting = try values.decode(String.self, forKey: .dateOfSighting)
        timeOfSighting = try values.decodeIfPresent(String.self, forKey: .timeOfSighting) ?? ""
        exitTime = try values.decodeIfPresent(String.self, forKey: .exitTime) ?? ""
        exitNextDay = try values.decodeIfPresent(Bool.self, forKey: .exitNextDay) ?? false
        isOpen = try values.decodeIfPresent(Bool.self, forKey: .isOpen) ?? false
        boardingStation = try values.decodeIfPresent(IOSRideStationSelection.self, forKey: .boardingStation)
        exitStation = try values.decodeIfPresent(IOSRideStationSelection.self, forKey: .exitStation)
        if isOpen {
            isOpen = entryKind == "ride" && normalizedRideTime(timeOfSighting)?.isEmpty == false &&
                exitTime.isEmpty && exitStation == nil
        }
    }
}

struct IOSJournal: Identifiable, Codable, Equatable {
    var id: String
    var name: String
    var entries: [IOSJournalEntry]
    var networkId: String

    private enum CodingKeys: CodingKey { case id, name, entries, networkId }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        name = try c.decode(String.self, forKey: .name)
        entries = try c.decode([IOSJournalEntry].self, forKey: .entries)
        networkId = try c.decodeIfPresent(String.self, forKey: .networkId) ?? ""
    }

    func accepts(_ city: String) -> Bool { networkId.isEmpty || networkId == city }

    init(id: String = UUID().uuidString, name: String, entries: [IOSJournalEntry] = [], networkId: String = "") {
        self.networkId = networkId
        self.id = id
        self.name = name
        self.entries = entries
    }
}

struct IOSHomeStats {
    let totalLogs: Int
    let uniqueBuses: Int
    let uniqueLines: Int
    let currentStreak: Int
    let repeatRatePercent: Int
    let busiestMonthLabel: String
    let busiestMonthCount: Int
}

struct IOSInsightsSummary {
    let totalLogs: Int
    let uniqueBuses: Int
    let currentStreak: Int
    let repeatRatePercent: Int
    let sizeCounts: [IOSInsightPoint]
    let topLineLabel: String
    let topLineCount: Int
    let topModelLabel: String
    let topModelCount: Int
    let busiestMonthLabel: String
    let busiestMonthCount: Int
    let longestGapDays: Int
    let topLines: [IOSInsightPoint]
    let topModels: [IOSInsightPoint]
    let garageRanges: [IOSInsightPoint]
    let weekdayActivity: [IOSInsightPoint]
    let monthlyActivity: [IOSInsightPoint]
}

struct IOSInsightPoint: Identifiable, Equatable {
    let label: String
    let value: Int

    var id: String { label }
}

struct IOSImportResult {
    let importedCount: Int
    let selectedJournalID: String?
}

struct ExportedJournalFile: Identifiable {
    let url: URL

    var id: URL { url }
}

struct IOSLineOption: Codable, Hashable {
    let number: String
    let title: String

    // PocketBase hook limits are measured in JavaScript UTF-16 code units.
    var lengthError: String? {
        if number.utf16.count > 50 { return "Use up to 50 characters for the line or corridor." }
        if title.utf16.count > 300 { return "Use up to 300 characters for the line name." }
        return nil
    }
}

private struct IOSLineOptionRepository: Codable {
    let lines: [IOSLineOption]
}

private struct IOSBusModelRepository: Codable {
    let models: [String]
}

enum JournalImportError: LocalizedError {
    case unsupportedJSON

    var errorDescription: String? {
        switch self {
        case .unsupportedJSON:
            return "The selected file is not a supported collection export."
        }
    }
}

extension ISO8601DateFormatter {
    static let entryDateFormatter: DateFormatter = {
        let formatter = DateFormatter()
        formatter.calendar = Calendar(identifier: .iso8601)
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.dateFormat = "yyyy-MM-dd"
        return formatter
    }()
}

extension String {
    var normalizedGarageNumber: String {
        filter(\.isNumber)
    }
}

extension IOSJournalEntry {
    var effectiveModel: String {
        if !busModel.isEmpty { return busModel }
        if networkId == "belgrade" { return fleetRecord?.model ?? "Unknown" }
        let garage = Int(garageNumber.normalizedGarageNumber) ?? -1
        switch garage {
        case 700...899: return "Neobus"
        case 900...948: return "Irisbus"
        case 949...990: return "Ikarbus"
        case 991...997: return "Feniksbus"
        case 998...1039: return "Mercedes"
        case 1040...1089: return "BMC"
        case 1090...1099: return "Solaris"
        case 1100...1114: return "Hess"
        case 1115...1132: return "Solaris"
        case 1133...1140: return "Ikarbus"
        default: return "Unknown"
        }
    }
}

extension IOSJournalEntry {
    var logoAssetName: String {
        if networkId == "belgrade" { return mode }
        switch Int(garageNumber.normalizedGarageNumber) ?? -1 {
        case 700...810: return "neobus"
        case 811...815: return "volvo"
        case 816...899: return "neobus"
        case 900...948: return "irisbus"
        case 949...990: return "ikarbus"
        case 991...997: return "feniksbus"
        case 998...1039: return "mercedes"
        case 1040...1089: return "bmc"
        case 1090...1099: return "solaris"
        case 1100...1114: return "hess"
        case 1115...1132: return "solaris"
        case 1133...1140: return "ikarbus"
        default: return "gspns"
        }
    }
}

extension Bundle {
    func loadLineOptions() -> [IOSLineOption] {
        guard let url = url(forResource: "line_options", withExtension: "json"),
              let data = try? Data(contentsOf: url),
              let decoded = try? JSONDecoder().decode(IOSLineOptionRepository.self, from: data) else {
            return []
        }
        return decoded.lines
    }

    func loadBusModels() -> [String] {
        guard let url = url(forResource: "bus_models", withExtension: "json"),
              let data = try? Data(contentsOf: url),
              let decoded = try? JSONDecoder().decode(IOSBusModelRepository.self, from: data) else {
            return []
        }
        return decoded.models
    }
}

struct BusLogoView: View {
    let assetName: String
    var size: CGFloat = 48

    var body: some View {
        Group {
            if transitModes.contains(assetName) {
                Image(systemName: ["tram", "bg_voz"].contains(assetName) ? "tram.fill" : "bus.fill")
                    .foregroundStyle(AppTheme.primary)
            } else if let image = Bundle.main.logoImage(named: assetName) {
                Image(uiImage: image)
                    .resizable()
                    .scaledToFit()
            } else {
                RoundedRectangle(cornerRadius: size * 0.2, style: .continuous)
                    .fill(AppTheme.surfaceAlt)
                    .overlay {
                        Image(systemName: "bus.fill")
                            .foregroundStyle(AppTheme.textMuted)
                    }
            }
        }
        .frame(width: size, height: size)
        .clipShape(RoundedRectangle(cornerRadius: size * 0.2, style: .continuous))
    }
}

private extension Bundle {
    func logoImage(named name: String) -> UIImage? {
        if let image = UIImage(named: name) {
            return image
        }
        if let pngPath = path(forResource: name, ofType: "png", inDirectory: "Logos") {
            return UIImage(contentsOfFile: pngPath)
        }
        if let jpgPath = path(forResource: name, ofType: "jpg", inDirectory: "Logos") {
            return UIImage(contentsOfFile: jpgPath)
        }
        if let pngPath = path(forResource: name, ofType: "png") {
            return UIImage(contentsOfFile: pngPath)
        }
        if let jpgPath = path(forResource: name, ofType: "jpg") {
            return UIImage(contentsOfFile: jpgPath)
        }
        guard let resourceURL else { return nil }
        let candidates = ["\(name).png", "\(name).jpg", "\(name).jpeg", name]
        if let match = FileManager.default.enumerator(at: resourceURL, includingPropertiesForKeys: nil)?
            .compactMap({ $0 as? URL })
            .first(where: { url in
                candidates.contains(url.lastPathComponent.lowercased())
            }) {
            return UIImage(contentsOfFile: match.path)
        }
        return nil
    }
}

extension IOSJournal {
    func rekeyed() -> IOSJournal {
        var result = self
        result.id = UUID().uuidString
        for i in result.entries.indices { result.entries[i].id = UUID().uuidString }
        return result
    }
}

extension IOSJournalEntry {
    /// Overnight rides must be closed separately with explicit next-day confirmation.
    func canTransfer(on day: String, at time: String) -> Bool {
        guard entryKind == "ride", isOpen, exitTime.isEmpty, exitStation == nil,
              dateOfSighting == day, let start = normalizedRideTime(timeOfSighting), !start.isEmpty,
              let end = normalizedRideTime(time), !end.isEmpty else { return false }
        return end >= start
    }
}

/// Matches the shared HH:mm[:ss] input contract without locale-dependent parsing.
func normalizedRideTime(_ value: String) -> String? {
    let time = value.trimmingCharacters(in: .whitespacesAndNewlines)
    if time.isEmpty { return "" }
    guard time.range(of: #"^[0-9]{2}:[0-9]{2}(:[0-9]{2})?$"#, options: .regularExpression) != nil else { return nil }
    let parts = time.split(separator: ":").compactMap { Int($0) }
    guard parts[0] < 24, parts[1] < 60, parts.count == 2 || parts[2] < 60 else { return nil }
    return parts.count == 2 ? time + ":00" : time
}

func currentRideTime(_ date: Date = .now) -> String {
    let formatter = DateFormatter()
    formatter.locale = Locale(identifier: "en_US_POSIX")
    formatter.dateFormat = "HH:mm:ss"
    return formatter.string(from: date)
}
