import Foundation
import Combine

@MainActor
final class JournalStore: ObservableObject {
    @Published var journals: [IOSJournal] = []
    @Published var selectedJournalID: String?
    @Published var loadError: String?
    @Published var lineOptions: [IOSLineOption] = []
    @Published var busModels: [String] = []

    private let storageKey = "ios_journals"
    private let defaultJournalKey = "ios_default_journal"
    private let lineOptionsKey = "ios_line_options"
    private let busModelsKey = "ios_bus_models"
    private var defaultLineOptions: [IOSLineOption] = []
    private var defaultBusModels: [String] = []
    private let cloud = IOSCloudSyncService.shared

    init() {
        loadReferenceData()
        load()
    }

    var selectedJournal: IOSJournal? {
        guard let selectedJournalID else { return journals.first }
        return journals.first(where: { $0.id == selectedJournalID }) ?? journals.first
    }

    var allEntries: [IOSJournalEntry] {
        journals.flatMap(\.entries)
    }

    var homeStats: IOSHomeStats {
        let entries = allEntries
        let totalLogs = entries.count
        let uniqueBuses = Set(entries.map(\.garageNumber).filter { !$0.isEmpty }).count
        let uniqueLines = Set(entries.map(\.lineNumber).filter { !$0.isEmpty }).count
        let repeatRatePercent = totalLogs == 0 ? 0 : Int((Double(max(totalLogs - uniqueBuses, 0)) / Double(totalLogs)) * 100)
        let coveragePercent = min(Int((Double(uniqueBuses) / 450.0) * 100), 100)
        let busiestMonth = entryDates(entries)
            .reduce(into: [String: Int]()) { counts, date in
                counts[monthLabel(for: date), default: 0] += 1
            }
            .max(by: { $0.value < $1.value })

        return IOSHomeStats(
            totalLogs: totalLogs,
            uniqueBuses: uniqueBuses,
            uniqueLines: uniqueLines,
            currentStreak: currentStreak(entries: entries),
            repeatRatePercent: repeatRatePercent,
            coveragePercent: coveragePercent,
            busiestMonthLabel: busiestMonth?.key ?? "No data",
            busiestMonthCount: busiestMonth?.value ?? 0
        )
    }

    var insights: IOSInsightsSummary {
        insightsSummary(for: nil)
    }

    /// Ride counts for each of the `days` days ending today, oldest first. Labels are `yyyy-MM-dd`.
    func dailyActivity(days: Int, today: Date = .now) -> [IOSInsightPoint] {
        guard days > 0 else { return [] }
        let calendar = Calendar(identifier: .iso8601)
        let formatter = ISO8601DateFormatter.entryDateFormatter
        let counts = allEntries.reduce(into: [String: Int]()) { result, entry in
            result[String(entry.dateOfSighting.prefix(10)), default: 0] += 1
        }
        let end = calendar.startOfDay(for: today)
        return (0..<days).reversed().compactMap { offset -> IOSInsightPoint? in
            guard let date = calendar.date(byAdding: .day, value: -offset, to: end) else { return nil }
            let label = formatter.string(from: date)
            return IOSInsightPoint(label: label, value: counts[label, default: 0])
        }
    }

    /// Distinct buses whose first ever ride falls within the `days` days ending today.
    func newBusCount(days: Int, today: Date = .now) -> Int {
        guard days > 0,
              let start = Calendar(identifier: .iso8601).date(byAdding: .day, value: -(days - 1), to: Calendar(identifier: .iso8601).startOfDay(for: today))
        else { return 0 }
        let formatter = ISO8601DateFormatter.entryDateFormatter
        let startLabel = formatter.string(from: start)
        let endLabel = formatter.string(from: today)
        let firstRides = allEntries
            .filter { !$0.garageNumber.isEmpty && formatter.date(from: String($0.dateOfSighting.prefix(10))) != nil }
            .reduce(into: [String: String]()) { result, entry in
                let date = String(entry.dateOfSighting.prefix(10))
                if let existing = result[entry.garageNumber], existing <= date { return }
                result[entry.garageNumber] = date
            }
        return firstRides.values.filter { $0 >= startLabel && $0 <= endLabel }.count
    }

    func insightsSummary(for journalID: String?) -> IOSInsightsSummary {
        let entries = journalEntries(for: journalID)
        let totalLogs = entries.count
        let uniqueBuses = Set(entries.map(\.garageNumber).filter { !$0.isEmpty }).count
        let repeatRatePercent = totalLogs == 0 ? 0 : Int((Double(max(totalLogs - uniqueBuses, 0)) / Double(totalLogs)) * 100)
        let singleBuses = entries.filter { $0.busSize.caseInsensitiveCompare("Single") == .orderedSame }.count
        let doubleBuses = entries.filter { $0.busSize.caseInsensitiveCompare("Double") == .orderedSame }.count

        let topLines = rankedPoints(
            from: entries.compactMap { $0.lineNumber.isEmpty ? nil : $0.lineNumber },
            limit: 6,
            sortByCountOnly: true
        )
        let topModels = rankedPoints(
            from: entries.map(\.effectiveModel).filter { !$0.isEmpty },
            limit: 6,
            sortByCountOnly: true
        )
        let garageRanges = rankedPoints(
            from: entries.map { garageRange(for: $0.garageNumber) },
            limit: nil,
            sortByCountOnly: false
        )
        .sorted { garageRangeOrder($0.label) < garageRangeOrder($1.label) }

        let dates = entryDates(entries).sorted()
        let weekdayCounts = dates.reduce(into: [String: Int]()) { counts, date in
            counts[weekdayLabel(for: date), default: 0] += 1
        }
        let weekdayOrder = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"]
        let weekdayActivity = weekdayOrder.map { IOSInsightPoint(label: $0, value: weekdayCounts[$0, default: 0]) }

        let monthlyActivity = dates.reduce(into: [String: Int]()) { counts, date in
            counts[monthLabel(for: date), default: 0] += 1
        }
        .map { IOSInsightPoint(label: $0.key, value: $0.value) }
        .sorted { $0.label < $1.label }

        let longestGapDays = zip(dates, dates.dropFirst())
            .map { Calendar(identifier: .iso8601).dateComponents([.day], from: $0.0, to: $0.1).day ?? 0 }
            .max() ?? 0
        let busiestMonth = monthlyActivity.max(by: { $0.value < $1.value })

        return IOSInsightsSummary(
            totalLogs: totalLogs,
            uniqueBuses: uniqueBuses,
            currentStreak: currentStreak(entries: entries),
            repeatRatePercent: repeatRatePercent,
            singleBuses: singleBuses,
            doubleBuses: doubleBuses,
            topLineLabel: topLines.first?.label ?? "No route data",
            topLineCount: topLines.first?.value ?? 0,
            topModelLabel: topModels.first?.label ?? "Unknown",
            topModelCount: topModels.first?.value ?? 0,
            busiestMonthLabel: busiestMonth?.label ?? "No data",
            busiestMonthCount: busiestMonth?.value ?? 0,
            longestGapDays: longestGapDays,
            topLines: topLines,
            topModels: topModels,
            garageRanges: garageRanges,
            weekdayActivity: weekdayActivity,
            monthlyActivity: monthlyActivity
        )
    }

    func load() {
        if let synced = decodeCloudJournals(), !synced.isEmpty {
            journals = synced
        } else if let data = UserDefaults.standard.data(forKey: storageKey),
           let decoded = try? JSONDecoder().decode([IOSJournal].self, from: data),
           !decoded.isEmpty {
            journals = decoded
            if decoded != bundledSampleJournals() {
                persistToCloudDatabase(queueChanges: false)
            }
        } else {
            loadSample()
        }
        selectedJournalID = UserDefaults.standard.string(forKey: defaultJournalKey) ?? journals.first?.id
    }

    func loadSample() {
        guard let url = Bundle.main.url(forResource: "sample_journals", withExtension: "json") else {
            loadError = "Missing sample_journals.json"
            return
        }
        do {
            let data = try Data(contentsOf: url)
            journals = try JSONDecoder().decode([IOSJournal].self, from: data)
            selectedJournalID = journals.first?.id
            loadError = nil
        } catch {
            loadError = error.localizedDescription
        }
    }

    func lineTitle(for lineNumber: String) -> String? {
        lineOptions.first(where: { $0.number.caseInsensitiveCompare(lineNumber) == .orderedSame })?.title
    }

    func createJournal(named name: String) {
        let journal = IOSJournal(name: name)
        journals.append(journal)
        if selectedJournalID == nil { selectedJournalID = journal.id }
        persist()
    }

    func renameJournal(id: String, name: String) {
        guard let index = journals.firstIndex(where: { $0.id == id }) else { return }
        journals[index].name = name
        persist()
    }

    func deleteJournal(id: String) {
        journals.removeAll { $0.id == id }
        if selectedJournalID == id { selectedJournalID = journals.first?.id }
        persist()
    }

    /// Moves every entry of `sourceID` into `targetID` (skipping ids already there) and removes the source journal.
    func mergeJournal(id sourceID: String, into targetID: String) {
        guard sourceID != targetID,
              let source = journals.first(where: { $0.id == sourceID }),
              let targetIndex = journals.firstIndex(where: { $0.id == targetID }) else { return }
        let existingIDs = Set(journals[targetIndex].entries.map(\.id))
        journals[targetIndex].entries.append(contentsOf: source.entries.filter { !existingIDs.contains($0.id) })
        journals[targetIndex].entries.sort { $0.dateOfSighting > $1.dateOfSighting }
        journals.removeAll { $0.id == sourceID }
        if selectedJournalID == sourceID || selectedJournalID == nil { selectedJournalID = targetID }
        persist()
    }

    func setDefaultJournal(id: String) {
        selectedJournalID = id
        UserDefaults.standard.set(id, forKey: defaultJournalKey)
        persistCloudSettings()
    }

    func addEntry(to journalID: String?, entry: IOSJournalEntry) {
        guard let id = journalID ?? selectedJournal?.id,
              let index = journals.firstIndex(where: { $0.id == id }) else { return }
        journals[index].entries.append(entry)
        journals[index].entries.sort { $0.dateOfSighting > $1.dateOfSighting }
        persist()
    }

    func updateEntry(journalID: String, entry: IOSJournalEntry) {
        guard let journalIndex = journals.firstIndex(where: { $0.id == journalID }),
              let entryIndex = journals[journalIndex].entries.firstIndex(where: { $0.id == entry.id }) else { return }
        journals[journalIndex].entries[entryIndex] = entry
        journals[journalIndex].entries.sort { $0.dateOfSighting > $1.dateOfSighting }
        persist()
    }

    func deleteEntry(journalID: String, entryID: String) {
        guard let journalIndex = journals.firstIndex(where: { $0.id == journalID }) else { return }
        journals[journalIndex].entries.removeAll { $0.id == entryID }
        persist()
    }

    func journalContaining(entryID: String) -> IOSJournal? {
        journals.first(where: { journal in journal.entries.contains(where: { $0.id == entryID }) })
    }

    func importJournals(from jsonString: String) throws -> IOSImportResult {
        let imported = try decodeImportedJournals(from: jsonString).map { $0.rekeyed() }
        guard !imported.isEmpty else {
            throw JournalImportError.unsupportedJSON
        }

        journals.append(contentsOf: imported)
        selectedJournalID = imported.last?.id ?? selectedJournalID
        persist()

        return IOSImportResult(
            importedCount: imported.count,
            selectedJournalID: imported.last?.id
        )
    }

    func exportJournalFile(journalID: String) throws -> ExportedJournalFile {
        guard let journal = journals.first(where: { $0.id == journalID }) else {
            throw CocoaError(.fileNoSuchFile)
        }

        let encoder = JSONEncoder()
        encoder.outputFormatting = [.prettyPrinted, .sortedKeys]
        let data = try encoder.encode(journal)
        let safeName = journal.name
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "[^A-Za-z0-9_-]+", with: "_", options: .regularExpression)
        let fileName = "journal_\(safeName.isEmpty ? "export" : safeName).json"
        let url = FileManager.default.temporaryDirectory.appendingPathComponent(fileName)
        try data.write(to: url, options: .atomic)
        return ExportedJournalFile(url: url)
    }

    private func persist() {
        if let data = try? JSONEncoder().encode(journals) {
            UserDefaults.standard.set(data, forKey: storageKey)
        }
        UserDefaults.standard.set(selectedJournalID, forKey: defaultJournalKey)
        persistToCloudDatabase(queueChanges: true)
        persistCloudSettings()
    }

    func reloadFromCloudDatabase() {
        if let synced = decodeCloudJournals() {
            journals = synced
            selectedJournalID = UserDefaults.standard.string(forKey: defaultJournalKey) ?? journals.first?.id
        }
        loadSavedPresets()
    }

    private func decodeCloudJournals() -> [IOSJournal]? {
        let value = cloud.bridge.loadJournalsJson()
        guard let data = value.data(using: String.Encoding.utf8) else { return nil }
        return try? JSONDecoder().decode([IOSJournal].self, from: data)
    }

    private func persistToCloudDatabase(queueChanges: Bool) {
        guard let data = try? JSONEncoder().encode(journals),
              let value = String(data: data, encoding: String.Encoding.utf8) else { return }
        try? cloud.bridge.saveJournalsJson(value: value, queueChanges: queueChanges)
    }

    private func bundledSampleJournals() -> [IOSJournal] {
        guard let url = Bundle.main.url(forResource: "sample_journals", withExtension: "json"),
              let data = try? Data(contentsOf: url) else { return [] }
        return (try? JSONDecoder().decode([IOSJournal].self, from: data)) ?? []
    }

    private func persistCloudSettings() {
        let lines = lineOptions.map { ["number": $0.number, "title": $0.title] }
        let object: [String: Any] = [
            "defaultJournalId": selectedJournalID ?? "",
            "lineOptions": lines,
            "busModels": busModels
        ]
        guard JSONSerialization.isValidJSONObject(object),
              let data = try? JSONSerialization.data(withJSONObject: object),
              let value = String(data: data, encoding: String.Encoding.utf8) else { return }
        try? cloud.bridge.saveSettingsJson(value: value, queueChanges: cloud.signedIn)
    }

    private func loadReferenceData() {
        let bundle = Bundle.main
        lineOptions = bundle.loadLineOptions()
        busModels = bundle.loadBusModels()

        if lineOptions.isEmpty {
            lineOptions = [
                IOSLineOption(number: "1", title: "KLISA-CENTAR-LIMAN I"),
                IOSLineOption(number: "2", title: "CENTAR-NOVO NASELJE"),
                IOSLineOption(number: "3", title: "PETROVARADIN-CENTAR-DETELINARA"),
                IOSLineOption(number: "4", title: "LIMAN IV-CENTAR-Z.STANICA"),
                IOSLineOption(number: "5", title: "TEMERINSKI PUT-CENTAR-AVIJATICAR.NASELJE"),
                IOSLineOption(number: "5N", title: "Z.STANICA-NAJLON-TEM.PUT"),
                IOSLineOption(number: "6", title: "PODBARA-CENTAR-ADICE"),
                IOSLineOption(number: "7A", title: "N.NASELJE-Z.STAN-F.PIJACA-LIMAN4-N.NASELJE"),
                IOSLineOption(number: "7B", title: "N.NASELJE-LIMAN4-F.PIJACA-Z.STAN-N.NASELJE"),
                IOSLineOption(number: "8", title: "NOVO NASELJE-CENTAR-LIMAN I"),
                IOSLineOption(number: "9", title: "NOVO NASELJE-LIMAN-PETROVARADIN"),
                IOSLineOption(number: "10", title: "CENTAR-INDUST.ZONA JUG"),
                IOSLineOption(number: "11A", title: "Z.STANICA-BOLNICA-LIMAN-Z.STANICA"),
                IOSLineOption(number: "11B", title: "Z.STANICA-LIMAN-BOLNICA-Z.STANICA"),
                IOSLineOption(number: "12", title: "CENTAR-TELEP"),
                IOSLineOption(number: "13", title: "DETELINARA-LIMAN-UNIVERZITET"),
                IOSLineOption(number: "14", title: "CENTAR-SAJLOVO-VETERNIK"),
                IOSLineOption(number: "15", title: "CENTAR-INDUSTR.ZONA SEVER"),
                IOSLineOption(number: "17", title: "BIG TC-CENTAR"),
                IOSLineOption(number: "18A", title: "N.NASELJE-DETELINARA-CENTAR-LIMAN-N.NASELJE"),
                IOSLineOption(number: "18B", title: "N.NASELJE-LIMAN-CENTAR-DETELINARA-N.NASELJE"),
                IOSLineOption(number: "19", title: "Z.STANICA-RTV-MISELUK(BOLNICA)"),
                IOSLineOption(number: "21", title: "Z.STANICA-SANGAJ"),
                IOSLineOption(number: "22", title: "Z.STANICA-KAC"),
                IOSLineOption(number: "23", title: "Z.STANICA-BUDISAVA"),
                IOSLineOption(number: "24", title: "Z.STANICA-KOVILJ"),
                IOSLineOption(number: "30", title: "Z.STANICA-PEJICEVI SALASI"),
                IOSLineOption(number: "32", title: "Z.STANICA-TEMERIN"),
                IOSLineOption(number: "33", title: "Z.STANICA-GOSPODINCI"),
                IOSLineOption(number: "35", title: "Z.STANICA-CENEJ"),
                IOSLineOption(number: "41", title: "Z.STANICA-RUMENKA"),
                IOSLineOption(number: "42", title: "Z.STANICA-KISAC"),
                IOSLineOption(number: "43", title: "Z.STANICA-STEPANOVICEVO"),
                IOSLineOption(number: "52", title: "Z.STANICA-VETERNIK"),
                IOSLineOption(number: "53", title: "Z.STANICA-FUTOG STARI"),
                IOSLineOption(number: "54", title: "Z.STANICA-FUTOG GRMECKA"),
                IOSLineOption(number: "55", title: "Z.STANICA-FUTOG BRACE BOSNJAK"),
                IOSLineOption(number: "56", title: "Z.STANICA-BEGEC"),
                IOSLineOption(number: "61", title: "Z.STANICA-SR.KARLOVCI VINOGRADARSKA"),
                IOSLineOption(number: "62", title: "Z.STANICA-SR.KARLOVCI DUDARA"),
                IOSLineOption(number: "63", title: "Z.STANICA-CORTANOVCI"),
                IOSLineOption(number: "64", title: "Z.STANICA-BUKOVAC"),
                IOSLineOption(number: "68", title: "Z.STANICA-SR.KAMENICA-VOJINOVO"),
                IOSLineOption(number: "69", title: "Z.STANICA-SR.KAMENICA-CARDAK"),
                IOSLineOption(number: "71", title: "Z.STANICA-SR.KAMENICA-BOCKE"),
                IOSLineOption(number: "72", title: "Z.STANICA-SR.KAMENICA-PARAGOVO"),
                IOSLineOption(number: "73", title: "Z.STANICA-SR.KAMENICA-MOSINA VILA"),
                IOSLineOption(number: "74", title: "Z.STANICA-SR.KAMENICA-POPOVICA"),
                IOSLineOption(number: "76", title: "Z.STANICA-STARI LEDINCI"),
                IOSLineOption(number: "77", title: "Z.STANICA-STARI RAKOVAC"),
                IOSLineOption(number: "78", title: "Z.STANICA-BEOCIN SELO"),
                IOSLineOption(number: "79", title: "Z.STANICA-CEREVIC"),
                IOSLineOption(number: "80", title: "Z.STANICA-BEOCIN (B.A.S.)"),
                IOSLineOption(number: "84", title: "Z.STANICA-LUG"),
                IOSLineOption(number: "86", title: "Z.STANICA-VRDNIK"),
                IOSLineOption(number: "ZSP-USP", title: "PETROVARADIN-CENTAR")
            ]
        }

        if busModels.isEmpty {
            busModels = ["Neobus", "BMC", "Mercedes", "Ikarbus", "Solaris", "Irisbus", "Hess", "Feniksbus"]
        }

        defaultLineOptions = lineOptions
        defaultBusModels = busModels
        loadSavedPresets()
    }

    // MARK: - Custom lines and models

    /// Lines the user added on top of the bundled list (same rule as Android: full list minus defaults).
    var customLineOptions: [IOSLineOption] {
        lineOptions.filter { !defaultLineOptions.contains($0) }
    }

    var customBusModels: [String] {
        busModels.filter { !defaultBusModels.contains($0) }
    }

    /// Adds a line preset. Returns an error message instead of adding when the input is invalid.
    func addLineOption(number: String, title: String) -> String? {
        let number = number.trimmingCharacters(in: .whitespacesAndNewlines)
        let title = title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !number.isEmpty, !title.isEmpty else { return "Both number and name are required." }
        let exists = lineOptions.contains {
            $0.number.caseInsensitiveCompare(number) == .orderedSame && $0.title.caseInsensitiveCompare(title) == .orderedSame
        }
        guard !exists else { return "This line already exists." }
        lineOptions.append(IOSLineOption(number: number, title: title))
        persistPresets()
        return nil
    }

    func removeLineOption(_ option: IOSLineOption) {
        lineOptions.removeAll { $0 == option }
        persistPresets()
    }

    /// Adds a bus model. Returns an error message instead of adding when the input is invalid.
    func addBusModel(_ name: String) -> String? {
        let name = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !name.isEmpty else { return "Model name is required." }
        guard !busModels.contains(where: { $0.caseInsensitiveCompare(name) == .orderedSame }) else {
            return "This model already exists."
        }
        busModels.append(name)
        persistPresets()
        return nil
    }

    func removeBusModel(_ name: String) {
        busModels.removeAll { $0 == name }
        persistPresets()
    }

    /// Prefers the synced settings (shared with Android through cloud sync), then this device's copy.
    private func loadSavedPresets() {
        if let data = cloud.bridge.loadSettingsJson().data(using: String.Encoding.utf8),
           let synced = try? JSONDecoder().decode(SyncedPresets.self, from: data) {
            if let lines = synced.lineOptions, !lines.isEmpty { lineOptions = lines }
            if let models = synced.busModels, !models.isEmpty { busModels = models }
            if synced.lineOptions?.isEmpty == false || synced.busModels?.isEmpty == false { return }
        }
        let defaults = UserDefaults.standard
        if let data = defaults.data(forKey: lineOptionsKey),
           let lines = try? JSONDecoder().decode([IOSLineOption].self, from: data), !lines.isEmpty {
            lineOptions = lines
        }
        if let models = defaults.stringArray(forKey: busModelsKey), !models.isEmpty {
            busModels = models
        }
    }

    private func persistPresets() {
        if let data = try? JSONEncoder().encode(lineOptions) {
            UserDefaults.standard.set(data, forKey: lineOptionsKey)
        }
        UserDefaults.standard.set(busModels, forKey: busModelsKey)
        persistCloudSettings()
    }

    private func currentStreak<S: Sequence>(entries: S) -> Int where S.Element == IOSJournalEntry {
        let uniqueDates = Array(Set(Array(entries).compactMap { ISO8601DateFormatter.entryDateFormatter.date(from: $0.dateOfSighting) }))
            .sorted(by: >)
        guard !uniqueDates.isEmpty else { return 0 }

        var streak = 1
        let calendar = Calendar(identifier: .iso8601)
        for index in 0..<(uniqueDates.count - 1) {
            let current = uniqueDates[index]
            let next = uniqueDates[index + 1]
            if calendar.dateComponents([.day], from: next, to: current).day == 1 {
                streak += 1
            } else {
                break
            }
        }
        return streak
    }

    private func journalEntries(for journalID: String?) -> [IOSJournalEntry] {
        if let journalID {
            return journals.first(where: { $0.id == journalID })?.entries ?? []
        }
        return allEntries
    }

    private func decodeImportedJournals(from jsonString: String) throws -> [IOSJournal] {
        let data = Data(jsonString.utf8)
        let decoder = JSONDecoder()
        if let journals = try? decoder.decode([IOSJournal].self, from: data) {
            return journals
        }
        if let journal = try? decoder.decode(IOSJournal.self, from: data) {
            return [journal]
        }
        throw JournalImportError.unsupportedJSON
    }

    private func rankedPoints(from labels: [String], limit: Int?, sortByCountOnly: Bool) -> [IOSInsightPoint] {
        let counts = labels.reduce(into: [String: Int]()) { result, label in
            result[label, default: 0] += 1
        }

        let sorted = counts
            .map { IOSInsightPoint(label: $0.key, value: $0.value) }
            .sorted {
                if $0.value == $1.value {
                    return $0.label < $1.label
                }
                return sortByCountOnly ? $0.value > $1.value : $0.label < $1.label
            }

        if let limit {
            return Array(sorted.prefix(limit))
        }
        return sorted
    }

    private func entryDates(_ entries: [IOSJournalEntry]) -> [Date] {
        entries.compactMap { ISO8601DateFormatter.entryDateFormatter.date(from: $0.dateOfSighting) }
    }

    private func monthLabel(for date: Date) -> String {
        let components = Calendar(identifier: .iso8601).dateComponents([.year, .month], from: date)
        let year = components.year ?? 0
        let month = components.month ?? 0
        return "\(year)-" + String(format: "%02d", month)
    }

    private func weekdayLabel(for date: Date) -> String {
        switch Calendar(identifier: .iso8601).component(.weekday, from: date) {
        case 2: return "Mon"
        case 3: return "Tue"
        case 4: return "Wed"
        case 5: return "Thu"
        case 6: return "Fri"
        case 7: return "Sat"
        default: return "Sun"
        }
    }

    private func garageRange(for garageNumber: String) -> String {
        switch Int(garageNumber.normalizedGarageNumber) ?? -1 {
        case 700...799: return "7xx"
        case 800...899: return "8xx"
        case 900...999: return "9xx"
        case 1000...1099: return "10xx"
        case 1100...1199: return "11xx"
        default: return "Other"
        }
    }

    private func garageRangeOrder(_ range: String) -> Int {
        switch range {
        case "7xx": return 1
        case "8xx": return 2
        case "9xx": return 3
        case "10xx": return 4
        case "11xx": return 5
        default: return 6
        }
    }
}

/// Line and model lists inside the synced settings JSON (see `JournalSyncBridge.loadSettingsJson`).
private struct SyncedPresets: Decodable {
    let lineOptions: [IOSLineOption]?
    let busModels: [String]?
}
