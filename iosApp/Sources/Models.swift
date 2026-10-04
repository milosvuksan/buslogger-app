import Foundation
import SwiftUI

struct IOSJournalEntry: Identifiable, Codable, Equatable {
    var id: String
    var garageNumber: String
    var lineNumber: String
    var lineTitle: String
    var busModel: String
    var busSize: String
    var dateOfSighting: String

    init(
        id: String = UUID().uuidString,
        garageNumber: String,
        lineNumber: String = "",
        lineTitle: String = "",
        busModel: String = "",
        busSize: String = "",
        dateOfSighting: String = ISO8601DateFormatter.entryDateFormatter.string(from: .now)
    ) {
        self.id = id
        self.garageNumber = garageNumber
        self.lineNumber = lineNumber
        self.lineTitle = lineTitle
        self.busModel = busModel
        self.busSize = busSize
        self.dateOfSighting = dateOfSighting
    }
}

struct IOSJournal: Identifiable, Codable, Equatable {
    var id: String
    var name: String
    var entries: [IOSJournalEntry]

    init(id: String = UUID().uuidString, name: String, entries: [IOSJournalEntry] = []) {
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
    let coveragePercent: Int
    let busiestMonthLabel: String
    let busiestMonthCount: Int
}

struct IOSInsightsSummary {
    let totalLogs: Int
    let uniqueBuses: Int
    let currentStreak: Int
    let repeatRatePercent: Int
    let singleBuses: Int
    let doubleBuses: Int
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
            if let image = Bundle.main.logoImage(named: assetName) {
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
        IOSJournal(
            id: UUID().uuidString,
            name: name,
            entries: entries.map {
                IOSJournalEntry(
                    id: UUID().uuidString,
                    garageNumber: $0.garageNumber,
                    lineNumber: $0.lineNumber,
                    lineTitle: $0.lineTitle,
                    busModel: $0.busModel,
                    busSize: $0.busSize,
                    dateOfSighting: $0.dateOfSighting
                )
            }
        )
    }
}
