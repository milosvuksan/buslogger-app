import Foundation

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
    let topLineLabel: String
    let topLineCount: Int
    let topModelLabel: String
    let topModelCount: Int
    let busiestMonthLabel: String
    let busiestMonthCount: Int
    let topLines: [(String, Int)]
    let topModels: [(String, Int)]
    let monthlyActivity: [(String, Int)]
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
