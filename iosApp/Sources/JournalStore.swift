import Foundation
import Combine
import shared

@MainActor
final class JournalStore: ObservableObject {
    @Published var journals: [IOSJournal] = []
    @Published var selectedJournalID: String?
    @Published var loadError: String?
    @Published var lineOptions: [IOSLineOption] = []
    @Published var busModels: [String] = []
    @Published private(set) var fleets: [String:FleetCatalog] = [:]
    @Published private(set) var refreshingFleets = Set<String>()
    @Published private(set) var fleetStatus = [String:String]()

    private func loadOfflineFleets() {
        for city in transitCities {
            if let cached = cloud.catalog.cachedFleet(networkId: city) {
                fleets[city] = cached
            } else if let url = Bundle.main.url(forResource: "fleet-" + city, withExtension: "json", subdirectory: "network"),
                      let raw = try? String(contentsOf: url, encoding: .utf8) {
                fleets[city] = cloud.catalog.bundledFleet(networkId: city, raw: raw)
            }
        }
    }

    func refreshFleet(_ city: String) async {
        guard refreshingFleets.insert(city).inserted else { return }
        defer { refreshingFleets.remove(city) }
        do {
            let catalog = try await cloud.catalog.refreshFleet(networkId: city)
            fleets[city] = catalog
            fleetStatus[city] = "Up to date"
        } catch {
            fleetStatus[city] = "Update unavailable · Using offline suggestions"
        }
    }

    func availableModels(city: String, mode: String) -> [String] {
        let personal = personalModels(city: city)
        if let catalog = fleets[city] {
            return catalog.modelNames(mode: mode, personal: personal)
        }
        if city == "belgrade" {
            return Array(Set((IOSFleet.shared.models[mode] ?? []) + personal)).sorted()
        }
        return busModels
    }

    @Published var preferences = IOSNetworkPreferences()
    @Published var cityScope = ""
    @Published var modeScope = ""
    @Published var needsCitySetup = false
    @Published var presetCity = "novi_sad"

    var activeCity: String {
        if preferences.enabled.contains(cityScope) { return cityScope }
        if preferences.enabled.contains("belgrade") && !modeScope.isEmpty && modeScope != "bus" { return "belgrade" }
        return preferences.defaultNetwork
    }
    var scopedCity: String { preferences.enabled.count == 1 ? preferences.defaultNetwork : cityScope }
    func visible(_ entry: IOSJournalEntry) -> Bool {
        preferences.enabled.contains(entry.networkId) && (scopedCity.isEmpty || entry.networkId == scopedCity)
            && (modeScope.isEmpty || entry.mode == modeScope)
    }
    var visibleJournals: [IOSJournal] {
        journals.compactMap { journal in
            guard journal.networkId.isEmpty || (preferences.enabled.contains(journal.networkId)
                && (scopedCity.isEmpty || journal.networkId == scopedCity)
                && (modeScope.isEmpty || modeScope == "bus" || journal.networkId == "belgrade")) else { return nil }
            var copy = journal
            copy.entries = journal.entries.filter(visible)
            return copy
        }
    }
    func destination(_ city: String) -> IOSJournal? {
        let options = journals.filter { $0.accepts(city) }
        return options.first { $0.id == preferences.defaults[city] }
            ?? options.first { $0.id == selectedJournalID } ?? options.first
    }
    func setLogDetail(_ value: LogDetail) {
        let old = preferences.logDetail
        preferences.logDetail = value.rawValue
        if !persistCloudSettings() { preferences.logDetail = old }
    }

    func configure(_ cities: [String]) {
        guard !cities.isEmpty else { return }
        preferences.enabled = cities
        if !cities.contains(preferences.defaultNetwork) { preferences.defaultNetwork = cities[0] }
        presetCity = preferences.defaultNetwork
        cityScope = ""
        modeScope = ""
        persistCloudSettings()
        needsCitySetup = false
    }
    func setDestination(city: String, journalID: String) {
        preferences.defaults[city] = journalID
        if city == activeCity { selectedJournalID = journalID }
        persistCloudSettings()
    }
    func moveToBelgrade(_ original: IOSJournal, ids: Set<String>, target: String, mode: String) -> Bool {
        guard !ids.isEmpty, transitModes.contains(mode), let source = journals.firstIndex(of: original),
              let dest = journals.firstIndex(where: { $0.id == target && $0.accepts("belgrade") }),
              preferences.enabled.contains("belgrade") else {
            loadError = "The collection changed. Review your selection."
            return false
        }
        var moving = original.entries.filter { ids.contains($0.id) && $0.networkId == "novi_sad" }
        guard moving.count == ids.count, source == dest || journals[dest].entries.allSatisfy({ !ids.contains($0.id) }) else {
            loadError = "Some entries changed. Review your selection."
            return false
        }
        for i in moving.indices {
            moving[i].networkId = "belgrade"
            moving[i].boardingStation = nil
            moving[i].exitStation = nil
            moving[i].routeId = ""
            moving[i].mode = mode
            moving[i].operatorId = mode == "bg_voz" ? "Srbijavoz" : ""
            moving[i].serviceNumber = ""
            moving[i].vehicleId = ""
        }
        journals[source].entries.removeAll { ids.contains($0.id) }
        journals[dest].entries.append(contentsOf: moving)
        journals[dest].entries.sort { $0.sightingSortKey > $1.sightingSortKey }
        return persist()
    }

    private var snapshot: JournalSnapshot?
    var namespace: String? { snapshot?.namespace }

    var busSuggestions: [BusSuggestion] {
        TravelInsights.shared.suggestions(journals: snapshot?.journals ?? [])
    }

    var overviewActivity: LogbookActivity {
        TravelInsights.shared.overviewScoped(journals: snapshot?.journals ?? [], networkId: scopedCity, mode: modeScope)
    }

    func travelSummary(for journalId: String?) -> TravelSummary {
        TravelInsights.shared.summarizeScoped(journals: snapshot?.journals ?? [], journalId: journalId, networkId: scopedCity, mode: modeScope)
    }

    func classifyUnknown(in original: IOSJournal, ids: Set<String>, as kind: String) {
        guard ["ride", "sighting"].contains(kind), let index = journals.firstIndex(of: original) else {
            loadError = "This collection changed. Review it before classifying entries."
            return
        }
        journals[index].entries = original.entries.map { entry in
            guard entry.entryKind == "unknown", ids.contains(entry.id) else { return entry }
            var updated = entry
            updated.entryKind = kind
            return updated
        }
        persist()
    }
    private var defaultLineOptions: [IOSLineOption] = []
    private var defaultBusModels: [String] = []
    private let cloud = IOSCloudSyncService.shared

    init() {
        loadReferenceData()
        loadOfflineFleets()
        reloadFromCloudDatabase()
        migrateLegacyJournals()
        needsCitySetup = cloud.firstDatabaseLaunch && journals.isEmpty && !cloud.bridge.isSignedIn()
        presetCity = preferences.defaultNetwork
    }

    var selectedJournal: IOSJournal? {
        let ids = Set(visibleJournals.map(\.id))
        if let selected = journals.first(where: { $0.id == selectedJournalID && ids.contains($0.id) }) {
            return selected
        }
        return destination(activeCity) ?? journals.first { ids.contains($0.id) }
    }

    var allEntries: [IOSJournalEntry] {
        visibleJournals.flatMap(\.entries)
    }

    var homeStats: IOSHomeStats {
        let entries = allEntries
        let totalLogs = entries.count
        let uniqueBuses = Set(entries.map(\.vehicleKey).filter { !$0.isEmpty }).count
        let uniqueLines = Set(entries.map(\.lineKey).filter { !$0.isEmpty }).count
        let identified = entries.filter { !$0.vehicleKey.isEmpty }.count
        let repeatRatePercent = identified == 0 ? 0 : 100 * (identified - uniqueBuses) / identified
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
            busiestMonthLabel: busiestMonth?.key ?? "No data",
            busiestMonthCount: busiestMonth?.value ?? 0
        )
    }

    var insights: IOSInsightsSummary {
        insightsSummary(for: nil)
    }

    /// Entry counts for each of the `days` days ending today, oldest first. Labels are `yyyy-MM-dd`.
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
                if let existing = result[entry.vehicleKey], existing <= date { return }
                result[entry.vehicleKey] = date
            }
        return firstRides.values.filter { $0 >= startLabel && $0 <= endLabel }.count
    }

    func insightsSummary(for journalID: String?) -> IOSInsightsSummary {
        let entries = journalEntries(for: journalID)
        let totalLogs = entries.count
        let uniqueBuses = Set(entries.map(\.vehicleKey).filter { !$0.isEmpty }).count
        let identified = entries.filter { !$0.vehicleKey.isEmpty }.count
        let repeatRatePercent = identified == 0 ? 0 : 100 * (identified - uniqueBuses) / identified
        let sizes = entries.filter { $0.mode != "tram" && $0.mode != "bg_voz" }
            .map { $0.busSize.trimmingCharacters(in: .whitespacesAndNewlines) }
            .map { $0.isEmpty ? "Unknown" : $0 }

        let topLines = rankedPoints(
            from: entries.compactMap { $0.lineNumber.isEmpty ? nil : $0.lineKey },
            limit: 6,
            sortByCountOnly: true
        )
        let topModels = rankedPoints(
            from: entries.map(\.effectiveModel).filter { !$0.isEmpty },
            limit: 6,
            sortByCountOnly: true
        )
        let garageRanges = rankedPoints(
            from: entries.filter { !$0.vehicleKey.isEmpty }.map { entry in
                entry.networkId == "novi_sad" ? garageRange(for: entry.garageNumber) : "BG · " + modeName(entry.mode)
            },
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
            sizeCounts: rankedPoints(from: sizes, limit: nil, sortByCountOnly: true),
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

    // Only pre-database installs have unscoped journals that can be identified as guest data.
    // Later releases also wrote signed-in rides here, so never use this key as a fallback.
    private func migrateLegacyJournals() {
        let defaults = UserDefaults.standard
        guard cloud.firstDatabaseLaunch, !cloud.bridge.isSignedIn(), snapshot != nil, journals.isEmpty,
              let data = defaults.data(forKey: "ios_journals"),
              let legacy = try? JSONDecoder().decode([IOSJournal].self, from: data),
              !legacy.isEmpty, legacy != bundledSampleJournals() else { return }
        journals = legacy
        selectedJournalID = defaults.string(forKey: "ios_default_journal") ?? journals.first?.id
        if let data = defaults.data(forKey: "ios_line_options"),
           let lines = try? JSONDecoder().decode([IOSLineOption].self, from: data), !lines.isEmpty {
            lineOptions = lines
        }
        if let models = defaults.stringArray(forKey: "ios_bus_models"), !models.isEmpty {
            busModels = models
        }
        persist()
    }

    func lineTitle(for lineNumber: String) -> String? {
        lineOptions.first(where: { $0.number.caseInsensitiveCompare(lineNumber) == .orderedSame })?.title
    }

    @discardableResult
    func createJournal(named name: String, networkId: String = "") -> String? {
        let journal = IOSJournal(name: name, networkId: networkId)
        journals.append(journal)
        selectedJournalID = journal.id
        return persist() ? journal.id : nil
    }

    func renameJournal(id: String, name: String) {
        guard let index = journals.firstIndex(where: { $0.id == id }) else { return }
        journals[index].name = name
        persist()
    }

    func deleteJournal(id: String) {
        preferences.defaults = preferences.defaults.filter { $0.value != id }
        journals.removeAll { $0.id == id }
        if selectedJournalID == id { selectedJournalID = journals.first?.id }
        persist()
    }

    /// Moves every entry of `sourceID` into `targetID` (skipping ids already there) and removes the source journal.
    func mergeJournal(id sourceID: String, into targetID: String) {
        guard sourceID != targetID,
              let source = journals.first(where: { $0.id == sourceID }),
              let targetIndex = journals.firstIndex(where: { $0.id == targetID }) else { return }
        if source.networkId != journals[targetIndex].networkId {
            journals[targetIndex].networkId = ""
        }
        for city in transitCities where preferences.defaults[city] == sourceID {
            preferences.defaults[city] = journals[targetIndex].accepts(city) ? targetID : nil
        }
        let existingIDs = Set(journals[targetIndex].entries.map(\.id))
        journals[targetIndex].entries.append(contentsOf: source.entries.filter { !existingIDs.contains($0.id) })
        journals[targetIndex].entries.sort { $0.sightingSortKey > $1.sightingSortKey }
        journals.removeAll { $0.id == sourceID }
        if selectedJournalID == sourceID || selectedJournalID == nil { selectedJournalID = targetID }
        persist()
    }

    func setDefaultJournal(id: String) {
        selectedJournalID = id
        persistCloudSettings()
    }

    var openRides: [EntryEditTarget] {
        journals.flatMap { journal in
            journal.entries.compactMap { entry -> EntryEditTarget? in
                guard entry.isOpen, entry.entryKind == "ride", entry.exitTime.isEmpty,
                      entry.exitStation == nil, preferences.enabled.contains(entry.networkId) else { return nil }
                return EntryEditTarget(journalID: journal.id, entry: entry)
            }
        }.sorted { $0.entry.sightingSortKey > $1.entry.sightingSortKey }
    }

    func addEntry(to journalID: String?, entry: IOSJournalEntry, transferring target: EntryEditTarget? = nil) -> Bool {
        guard let id = journalID ?? selectedJournal?.id,
              preferences.enabled.contains(entry.networkId),
              let index = journals.firstIndex(where: { $0.id == id && $0.accepts(entry.networkId) }) else {
            loadError = "This collection is no longer available. Ride was not saved."
            return false
        }
        if let target {
            // Commit both legs through the same revision-checked journal snapshot.
            let previous = target.entry
            guard entry.isOpen, previous.isOpen, previous.entryKind == "ride",
                  preferences.enabled.contains(previous.networkId),
                  let source = journals.firstIndex(where: { $0.id == target.journalID }),
                  let row = journals[source].entries.firstIndex(of: previous) else {
                loadError = "That ride changed. Go back and review your open rides."
                return false
            }
            guard entry.entryKind == "ride",
                  previous.canTransfer(on: entry.dateOfSighting, at: entry.timeOfSighting) else {
                loadError = "Transfers require a later or equal time on the same day. Close overnight rides separately and confirm Exit next day."
                return false
            }
            journals[source].entries[row].exitTime = entry.timeOfSighting
            journals[source].entries[row].exitNextDay = false
            journals[source].entries[row].isOpen = false
        }
        // Entries without a clock share a date. Keep a new one before older
        // entries with the same date without inventing a boarding time.
        journals[index].entries.insert(entry, at: 0)
        journals[index].entries.sort { $0.sightingSortKey > $1.sightingSortKey }
        return persist()
    }

    func updateEntry(journalID: String, original: IOSJournalEntry, entry: IOSJournalEntry) -> Bool {
        guard let journalIndex = journals.firstIndex(where: { $0.id == journalID }),
              preferences.enabled.contains(entry.networkId), journals[journalIndex].accepts(entry.networkId),
              let entryIndex = journals[journalIndex].entries.firstIndex(of: original) else {
            loadError = "This ride changed. Reopen it to review the latest version."
            return false
        }
        journals[journalIndex].entries[entryIndex] = entry
        journals[journalIndex].entries.sort { $0.sightingSortKey > $1.sightingSortKey }
        return persist()
    }

    @Published var deletedEntry: EntryEditTarget?

    func deleteEntry(journalID: String, original: IOSJournalEntry) -> Bool {
        guard let journalIndex = journals.firstIndex(where: { $0.id == journalID }),
              let entryIndex = journals[journalIndex].entries.firstIndex(of: original) else {
            loadError = "This entry changed. Reopen it to review the latest version."
            return false
        }
        journals[journalIndex].entries.remove(at: entryIndex)
        guard persist() else { return false }
        deletedEntry = EntryEditTarget(journalID: journalID, entry: original)
        return true
    }

    func undoDeletion(_ target: EntryEditTarget) {
        guard deletedEntry?.id == target.id else { return }
        deletedEntry = nil
        guard journalContaining(entryID: target.id) == nil else { return }
        // Sync may already have recorded the deletion of the previous ID.
        var restored = target.entry
        restored.id = UUID().uuidString
        _ = addEntry(to: target.journalID, entry: restored)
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
        guard persist() else {
            let message = loadError ?? "Could not save imported collections."
            loadError = nil
            throw NSError(domain: "BusLogger", code: 1, userInfo: [NSLocalizedDescriptionKey: message])
        }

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

    @discardableResult
    private func persist() -> Bool {
        guard let snapshot else {
            loadError = "Could not load your collections. Changes were not saved."
            reloadFromCloudDatabase()
            return false
        }
        do {
            let data = try JSONEncoder().encode(journals)
            try cloud.bridge.saveJournalsJson(original: snapshot, value: String(decoding: data, as: UTF8.self))
            cloud.scheduleSync()
        } catch {
            reloadFromCloudDatabase()
            loadError = "Changes were not saved. " + error.localizedDescription
            return false
        }
        persistCloudSettings()
        reloadFromCloudDatabase()
        return true
    }

    func reloadFromCloudDatabase() {
        let current = cloud.bridge.journalSnapshot()
        let data = Data(current.toJson().utf8)
        guard let decoded = try? JSONDecoder().decode([IOSJournal].self, from: data) else {
            snapshot = nil
            deletedEntry = nil
            journals = []
            selectedJournalID = nil
            lineOptions = defaultLineOptions
            busModels = defaultBusModels
            loadError = "Could not load your collections."
            return
        }
        let changedAccount = snapshot?.namespace != current.namespace
        if changedAccount { deletedEntry = nil }
        snapshot = current
        journals = decoded
        let settings = try? JSONDecoder().decode(SyncedPresets.self, from: Data(cloud.bridge.loadSettingsJson().utf8))
        preferences = IOSNetworkPreferences(settings?.networkPreferences ?? "")
        if changedAccount || !preferences.enabled.contains(presetCity) { presetCity = preferences.defaultNetwork }
        if changedAccount || (!preferences.enabled.contains(cityScope) && !cityScope.isEmpty) || !preferences.enabled.contains("belgrade") {
            cityScope = ""
            modeScope = ""
        }
        selectedJournalID = journals.first { $0.id == settings?.defaultJournalId }?.id ?? journals.first?.id
        let lines = settings?.lineOptions ?? []
        let models = settings?.busModels ?? []
        lineOptions = lines.isEmpty ? defaultLineOptions : lines
        busModels = models.isEmpty ? defaultBusModels : models
    }

    private func bundledSampleJournals() -> [IOSJournal] {
        guard let url = Bundle.main.url(forResource: "sample_journals", withExtension: "json"),
              let data = try? Data(contentsOf: url) else { return [] }
        return (try? JSONDecoder().decode([IOSJournal].self, from: data)) ?? []
    }

    @discardableResult
    func persistCloudSettings() -> Bool {
        let lines = lineOptions.map { ["number": $0.number, "title": $0.title] }
        let object: [String: Any] = [
            "defaultJournalId": selectedJournalID ?? "",
            "lineOptions": lines,
            "busModels": busModels,
            "networkPreferences": preferences.encoded
        ]
        guard JSONSerialization.isValidJSONObject(object),
              let data = try? JSONSerialization.data(withJSONObject: object),
              let value = String(data: data, encoding: String.Encoding.utf8),
              let snapshot else {
            loadError = "Could not save settings."
            return false
        }
        do {
            try cloud.bridge.saveSettingsJson(original: snapshot, value: value)
            cloud.scheduleSync()
            return true
        } catch {
            loadError = "Could not save settings. " + error.localizedDescription
            return false
        }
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
    }

    // MARK: - Custom lines and models

    /// Lines the user added on top of the bundled list (same rule as Android: full list minus defaults).
    var customLineOptions: [IOSLineOption] {
        presetCity == "belgrade" ? preferences.lines : lineOptions.filter { !defaultLineOptions.contains($0) }
    }

    func personalModels(city: String) -> [String] {
        city == "belgrade" ? preferences.models : busModels.filter { !defaultBusModels.contains($0) }
    }

    var customBusModels: [String] { personalModels(city: presetCity) }

    /// Adds a line preset. Returns an error message instead of adding when the input is invalid.
    func addLineOption(number: String, title: String) -> String? {
        let number = number.trimmingCharacters(in: .whitespacesAndNewlines)
        let title = title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !number.isEmpty, !title.isEmpty else { return "Both number and name are required." }
        let line = IOSLineOption(number: number, title: title)
        if let error = line.lengthError { return error }
        let options = presetCity == "belgrade" ? preferences.lines : lineOptions
        let exists = options.contains {
            $0.number.caseInsensitiveCompare(number) == .orderedSame && $0.title.caseInsensitiveCompare(title) == .orderedSame
        }
        guard !exists else { return "This line already exists." }
        if presetCity == "belgrade" { preferences.lines.append(line) } else { lineOptions.append(line) }
        persistCloudSettings()
        return nil
    }

    func removeLineOption(_ option: IOSLineOption) {
        if presetCity == "belgrade" { preferences.lines.removeAll { $0 == option } } else { lineOptions.removeAll { $0 == option } }
        persistCloudSettings()
    }

    /// Adds a bus model. Returns an error message instead of adding when the input is invalid.
    func addBusModel(_ name: String, city: String? = nil) -> String? {
        let city = city ?? presetCity
        guard preferences.enabled.contains(city) else { return "Enable this city first." }
        let name = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !name.isEmpty else { return "Model name is required." }
        guard name.utf16.count <= 200 else { return "Use a shorter model name." }
        let personal = city == "belgrade" ? preferences.models : busModels
        let choices = personal + (fleets[city]?.models.map { $0.name } ?? [])
        guard !choices.contains(where: { $0.caseInsensitiveCompare(name) == .orderedSame }) else {
            return "This model already exists."
        }
        if city == "belgrade" { preferences.models.append(name) } else { busModels.append(name) }
        persistCloudSettings()
        return nil
    }

    struct RemovedModel: Identifiable {
        let id = UUID()
        let namespace: String
        let city: String
        let name: String
        let index: Int
    }

    func removeBusModel(_ name: String) -> RemovedModel? {
        let city = presetCity
        let source = city == "belgrade" ? preferences.models : busModels
        guard let namespace, customBusModels.contains(name), let index = source.firstIndex(of: name) else { return nil }
        if city == "belgrade" { preferences.models.removeAll { $0 == name } } else { busModels.removeAll { $0 == name } }
        guard persistCloudSettings() else {
            reloadFromCloudDatabase()
            return nil
        }
        return RemovedModel(namespace: namespace, city: city, name: name, index: index)
    }

    func restoreBusModel(_ removed: RemovedModel) {
        guard namespace == removed.namespace else { return }
        // Sync may already have restored the name, added a different preset, or
        // updated the public directory. Merge into the current personal list.
        var values = removed.city == "belgrade" ? preferences.models : busModels
        guard !values.contains(where: { $0.caseInsensitiveCompare(removed.name) == .orderedSame }) else { return }
        values.insert(removed.name, at: min(removed.index, values.count))
        if removed.city == "belgrade" { preferences.models = values } else { busModels = values }
        if !persistCloudSettings() { reloadFromCloudDatabase() }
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
            return visibleJournals.first(where: { $0.id == journalID })?.entries ?? []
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
    let defaultJournalId: String?
    let networkPreferences: String?
    let lineOptions: [IOSLineOption]?
    let busModels: [String]?
}
