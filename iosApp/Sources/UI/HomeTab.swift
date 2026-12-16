import SwiftUI

private let activityDays = 30

struct HomeTab: View {
    @EnvironmentObject private var store: JournalStore
    @Binding var selection: AppTab
    @Binding var showCreateJournal: Bool
    @Binding var showAddEntry: Bool
    @State private var edit: EntryEditTarget?

    var body: some View {
        let stats = store.homeStats
        let entries = store.allEntries
        let newBuses = store.newBusCount(days: activityDays)
        ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                ScreenHeader(title: "Overview")
                    .padding(.bottom, 6)
                NetworkScope()

                if entries.isEmpty {
                    EmptyState(
                        systemImage: "bus",
                        title: store.visibleJournals.isEmpty ? "Start logging" : "No entries yet",
                        subtitle: "Log your first ride or sighting.",
                        actionTitle: store.visibleJournals.isEmpty ? "Create collection" : "Log first entry",
                        action: logAction
                    )
                } else {
                    heroPanel(stats: stats)
                    AdaptiveRow {
                        MetricTile(label: "Vehicles", value: "\(stats.uniqueBuses)")
                        MetricTile(label: "Lines", value: "\(stats.uniqueLines)")
                        MetricTile(
                            label: "New · \(activityDays)d",
                            value: "\(newBuses)",
                            valueColor: newBuses > 0 ? AppTheme.accent : .white
                        )
                    }

                    Button(action: logAction) {
                        Label("Log an entry", systemImage: "plus")
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(PrimaryButtonStyle())
                    .padding(.top, 4)

                    picksSection(entries: entries)
                    recentSection(entries: entries)
                    collectionsSection(total: entries.count)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 20)
        }
        .background(AppBackground())
        .sheet(item: $edit) { target in
            EntryEditorSheet(mode: .edit(journalID: target.journalID, entry: target.entry))
                .environmentObject(store)
                .presentationDetents([.large])
        }
    }

    private func logAction() {
        if store.visibleJournals.isEmpty {
            showCreateJournal = true
        } else {
            showAddEntry = true
        }
    }

    private func heroPanel(stats: IOSHomeStats) -> some View {
        let activity = store.dailyActivity(days: activityDays)
        let lastWeek = activity.suffix(7).map(\.value).reduce(0, +)
        return Panel(highlighted: true) {
            AdaptiveRow {
                VStack(alignment: .leading, spacing: 6) {
                    Eyebrow(text: "Total entries")
                    Text("\(stats.totalLogs)")
                        .font(.mono(44, .bold))
                        .foregroundStyle(.white)
                }
                Spacer()
                VStack(alignment: .trailing, spacing: 6) {
                    Tag(text: "+\(lastWeek) / 7d", color: lastWeek > 0 ? AppTheme.accent : AppTheme.textMuted)
                    Text("Latest streak · \(stats.currentStreak)d")
                        .font(.mono(12, .regular))
                        .foregroundStyle(AppTheme.textMuted)
                }
            }
            ActivityStrip(points: activity)
                .padding(.top, 16)
                .accessibilityElement(children: .ignore)
                .accessibilityLabel("Activity over the past 30 days")
                .accessibilityValue("\(activity.map(\.value).reduce(0, +)) entries")
            HStack {
                Text("\(activityDays)D AGO")
                Spacer()
                Text("TODAY")
            }
            .font(.mono(10, .regular))
            .foregroundStyle(AppTheme.textMuted)
            .padding(.top, 6)
        }
    }

    @ViewBuilder
    private func picksSection(entries: [IOSJournalEntry]) -> some View {
        let picks = topPicks(entries)
        if !picks.isEmpty {
            SectionLabel(title: "Your picks", action: "Stats") { selection = .insights }
            Panel(rows: true) {
                ForEach(Array(picks.enumerated()), id: \.offset) { index, pick in
                    PickRow(pick: pick, total: entries.count, showDivider: index < picks.count - 1)
                }
            }
        }
    }

    private func recentSection(entries: [IOSJournalEntry]) -> some View {
        let recent = Array(entries.sorted { $0.sightingSortKey > $1.sightingSortKey }.prefix(6))
        return Group {
            SectionLabel(title: "Recent entries", action: "All") { selection = .logbook }
            Panel(rows: true) {
                ForEach(Array(recent.enumerated()), id: \.element.id) { index, entry in
                    Button {
                        if let journal = store.journalContaining(entryID: entry.id) {
                            edit = EntryEditTarget(journalID: journal.id, entry: entry)
                        }
                    } label: {
                        RideRow(entry: entry, showDivider: index < recent.count - 1)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityHint("Edit entry")
                }
            }
        }
    }

    @ViewBuilder
    private func collectionsSection(total: Int) -> some View {
        if store.visibleJournals.count > 1 {
            let journals = store.visibleJournals.sorted { $0.entries.count > $1.entries.count }
            SectionLabel(title: "Collections")
            Panel(rows: true) {
                ForEach(Array(journals.enumerated()), id: \.element.id) { index, journal in
                    Button {
                        store.setDefaultJournal(id: journal.id)
                        selection = .logbook
                    } label: {
                        CollectionRow(
                            journal: journal,
                            isDefault: journal.id == store.selectedJournal?.id,
                            total: total,
                            showDivider: index < journals.count - 1
                        ).frame(minHeight: 44).contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(journal.name)
                    .accessibilityValue("\(journal.entries.count) entries")
                    .accessibilityAddTraits(journal.id == store.selectedJournal?.id ? .isSelected : [])
                    .accessibilityHint("Open in Logbook.")
                }
            }
        }
    }

    private func topPicks(_ entries: [IOSJournalEntry]) -> [Pick] {
        func top(_ values: [String]) -> (key: String, value: Int)? {
            values.filter { !$0.isEmpty }
                .reduce(into: [String: Int]()) { $0[$1, default: 0] += 1 }
                .max { $0.value == $1.value ? $0.key > $1.key : $0.value < $1.value }
        }
        var picks: [Pick] = []
        if let line = top(entries.map(\.lineKey)) {
            picks.append(Pick(label: "Favourite line", value: line.key, count: line.value))
        }
        if let model = top(entries.map(\.effectiveModel).filter { $0 != "Unknown" }) {
            picks.append(Pick(label: "Favourite model", value: model.key, count: model.value))
        }
        if let bus = top(entries.map(\.vehicleKey)), bus.value > 1 {
            picks.append(Pick(label: "Most logged vehicle", value: "#\(bus.key)", count: bus.value))
        }
        return picks
    }
}

private struct Pick {
    let label: String
    let value: String
    let count: Int
}

private struct PickRow: View {
    let pick: Pick
    let total: Int
    let showDivider: Bool

    var body: some View {
        VStack(spacing: 0) {
            AdaptiveRow(spacing: 6) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(pick.label)
                        .font(.caption)
                        .foregroundStyle(AppTheme.textMuted)
                    Text(pick.value)
                        .font(.mono(16))
                        .foregroundStyle(.white)
                    }
                Spacer()
                VStack(alignment: .trailing, spacing: 2) {
                    Text("\(pick.count)×")
                        .font(.mono(14))
                        .foregroundStyle(.white)
                    Text("\(pick.count * 100 / max(total, 1))%")
                        .font(.mono(11, .regular))
                        .foregroundStyle(AppTheme.textMuted)
                }
            }
            .padding(.vertical, 10)
            if showDivider { Hairline() }
        }
    }
}

/// Keep the time and vehicle independently readable on narrow screens.
struct RideRow: View {
    let entry: IOSJournalEntry
    let showDivider: Bool

    var body: some View {
        VStack(spacing: 0) {
            AdaptiveRow(spacing: 6) {
                VStack(alignment: .leading, spacing: 4) {
                    Text(entry.displayNumber).font(.mono(16, .bold)).foregroundStyle(.white)
                    if !entry.lineNumber.isEmpty {
                        Tag(text: entry.lineNumber).accessibilityLabel("Line " + entry.lineNumber)
                    }
                    Text(entry.effectiveModel == "Unknown" ? entry.lineTitle : entry.effectiveModel)
                        .font(.caption).foregroundStyle(AppTheme.textMuted)
                }
                .multilineTextAlignment(.leading)
                Spacer(minLength: 4)
                VStack(alignment: .trailing, spacing: 2) {
                    if entry.networkId == "belgrade" { Text("BG · " + modeName(entry.mode)).font(.caption2) }
                    Label(entry.kindLabel, systemImage: "pencil")
                        .font(.caption2).foregroundStyle(AppTheme.primaryLight)
                    Text(entry.dateOfSighting)
                        .font(.mono(12))
                        .foregroundStyle(AppTheme.textSoft)
                    if !entry.timeOfSighting.isEmpty {
                        Text((entry.entryKind == "ride" ? "Boarded " : "Seen ") + entry.timeOfSighting)
                            .font(.mono(11))
                            .foregroundStyle(AppTheme.textMuted)
                    }
                    if !entry.exitTime.isEmpty {
                        Text(entry.exitLabel)
                            .font(.mono(11))
                            .foregroundStyle(AppTheme.textMuted)
                    }
                }
            }
            .padding(.vertical, 11)
            if let summary = entry.stationSummary {
                Text(summary).font(.caption).foregroundStyle(AppTheme.textMuted).frame(maxWidth: .infinity, alignment: .leading).padding(.bottom, 8)
            }
            if showDivider { Hairline() }
        }
    }
}

private struct CollectionRow: View {
    let journal: IOSJournal
    let isDefault: Bool
    let total: Int
    let showDivider: Bool

    var body: some View {
        VStack(spacing: 0) {
            AdaptiveRow(spacing: 6) {
                Circle()
                    .fill(isDefault ? AppTheme.accent : AppTheme.border)
                    .frame(width: 8, height: 8)
                    .accessibilityHidden(true)
                Text(journal.name)
                    .font(.subheadline)
                    .foregroundStyle(AppTheme.text)
                Spacer()
                Text("\(journal.entries.count)")
                    .font(.mono(13))
                    .foregroundStyle(.white)
                Text("\(journal.entries.count * 100 / max(total, 1))%")
                    .font(.mono(11, .regular))
                    .foregroundStyle(AppTheme.textMuted)
            }
            .padding(.vertical, 11)
            if showDivider { Hairline() }
        }
    }
}
