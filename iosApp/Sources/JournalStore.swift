import Foundation

@MainActor
final class JournalStore: ObservableObject {
    @Published var journals: [IOSJournal] = []
    @Published var selectedJournalID: String?
    @Published var loadError: String?
    @Published var lineOptions: [(number: String, title: String)] = [
        ("4", "Centar - Liman"),
        ("7A", "Detelinara - Centar"),
        ("11A", "Grbavica - Klisa"),
        ("13", "Centar - Telep")
    ]
    @Published var busModels: [String] = ["Mercedes", "Solaris", "BMC", "Neobus", "Ikarbus", "Irisbus", "Hess"]

    private let storageKey = "ios_journals"
    private let defaultJournalKey = "ios_default_journal"

    init() {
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
        let entries = allEntries.sorted { $0.dateOfSighting > $1.dateOfSighting }
        let uniqueBuses = Set(entries.map { $0.garageNumber.normalizedGarageNumber }.filter { !$0.isEmpty }).count
        let uniqueLines = Set(entries.map(\.lineNumber).filter { !$0.isEmpty }).count
        let topMonth = Dictionary(grouping: entries, by: { String($0.dateOfSighting.prefix(7)) })
            .mapValues(\.count)
            .sorted { $0.value > $1.value }
            .first
        return IOSHomeStats(
            totalLogs: entries.count,
            uniqueBuses: uniqueBuses,
            uniqueLines: uniqueLines,
            currentStreak: currentStreak(entries: entries),
            repeatRatePercent: entries.isEmpty ? 0 : Int((Double(max(entries.count - uniqueBuses, 0)) / Double(entries.count)) * 100),
            coveragePercent: min(Int((Double(uniqueBuses) / 450.0) * 100), 100),
            busiestMonthLabel: topMonth?.key ?? "No data",
            busiestMonthCount: topMonth?.value ?? 0
        )
    }

    var insights: IOSInsightsSummary {
        let entries = allEntries.sorted { $0.dateOfSighting < $1.dateOfSighting }
        let total = entries.count
        let uniqueBuses = Set(entries.map { $0.garageNumber.normalizedGarageNumber }.filter { !$0.isEmpty }).count
        let topLines = Dictionary(grouping: entries.filter { !$0.lineNumber.isEmpty }, by: \.lineNumber)
            .mapValues(\.count)
            .sorted { $0.value > $1.value }
            .map { ($0.key, $0.value) }
        let topModels = Dictionary(grouping: entries, by: { $0.effectiveModel })
            .mapValues(\.count)
            .sorted { $0.value > $1.value }
            .map { ($0.key, $0.value) }
        let monthly = Dictionary(grouping: entries, by: { String($0.dateOfSighting.prefix(7)) })
            .mapValues(\.count)
            .sorted { $0.key < $1.key }
            .map { ($0.key, $0.value) }

        return IOSInsightsSummary(
            totalLogs: total,
            uniqueBuses: uniqueBuses,
            currentStreak: currentStreak(entries: entries.reversed()),
            repeatRatePercent: total == 0 ? 0 : Int((Double(max(total - uniqueBuses, 0)) / Double(total)) * 100),
            topLineLabel: topLines.first?.0 ?? "No route data",
            topLineCount: topLines.first?.1 ?? 0,
            topModelLabel: topModels.first?.0 ?? "Unknown",
            topModelCount: topModels.first?.1 ?? 0,
            busiestMonthLabel: monthly.max(by: { $0.1 < $1.1 })?.0 ?? "No data",
            busiestMonthCount: monthly.max(by: { $0.1 < $1.1 })?.1 ?? 0,
            topLines: Array(topLines.prefix(6)),
            topModels: Array(topModels.prefix(6)),
            monthlyActivity: monthly
        )
    }

    func load() {
        if let data = UserDefaults.standard.data(forKey: storageKey),
           let decoded = try? JSONDecoder().decode([IOSJournal].self, from: data),
           !decoded.isEmpty {
            journals = decoded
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
            persist()
            loadError = nil
        } catch {
            loadError = error.localizedDescription
        }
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

    func setDefaultJournal(id: String) {
        selectedJournalID = id
        UserDefaults.standard.set(id, forKey: defaultJournalKey)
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

    private func persist() {
        if let data = try? JSONEncoder().encode(journals) {
            UserDefaults.standard.set(data, forKey: storageKey)
        }
        UserDefaults.standard.set(selectedJournalID, forKey: defaultJournalKey)
    }

    private func currentStreak<S: Sequence>(entries: S) -> Int where S.Element == IOSJournalEntry {
        let uniqueDates = Array(Set(entries.compactMap { ISO8601DateFormatter.entryDateFormatter.date(from: $0.dateOfSighting) }))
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
}
