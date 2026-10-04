import SwiftUI

private let fleetSizeEstimate = 450
private let activityDays = 30

struct HomeTab: View {
    @EnvironmentObject private var store: JournalStore
    @Binding var selection: AppTab
    @Binding var showCreateJournal: Bool
    @Binding var showAddEntry: Bool

    var body: some View {
        let stats = store.homeStats
        let entries = store.allEntries
        ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                ScreenHeader(eyebrow: "Bus Logger", title: "Overview") {
                    IconSquare(systemName: "plus", label: "Log a ride", filled: true, action: logAction)
                }
                .padding(.bottom, 6)

                if entries.isEmpty {
                    EmptyState(
                        systemImage: "bus",
                        title: store.journals.isEmpty ? "Start tracking" : "No rides yet",
                        subtitle: "Log every bus you ride — garage number, line and date. Stats about your choices build up automatically.",
                        actionTitle: store.journals.isEmpty ? "Create collection" : "Log first ride",
                        action: logAction
                    )
                } else {
                    heroPanel(stats: stats)
                    HStack(spacing: 10) {
                        MetricTile(label: "Buses", value: "\(stats.uniqueBuses)")
                        MetricTile(label: "Lines", value: "\(stats.uniqueLines)")
                        MetricTile(
                            label: "Fleet",
                            value: "\(stats.coveragePercent)%",
                            progress: Double(stats.uniqueBuses) / Double(fleetSizeEstimate)
                        )
                    }

                    Button(action: logAction) {
                        Label("Log a ride", systemImage: "plus")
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
    }

    private func logAction() {
        if store.journals.isEmpty {
            showCreateJournal = true
        } else {
            showAddEntry = true
        }
    }

    private func heroPanel(stats: IOSHomeStats) -> some View {
        let activity = store.dailyActivity(days: activityDays)
        let lastWeek = activity.suffix(7).map(\.value).reduce(0, +)
        return Panel(highlighted: true) {
            HStack(alignment: .bottom) {
                VStack(alignment: .leading, spacing: 6) {
                    Eyebrow(text: "Total rides")
                    Text("\(stats.totalLogs)")
                        .font(.mono(44, .bold))
                        .foregroundStyle(.white)
                }
                Spacer()
                VStack(alignment: .trailing, spacing: 6) {
                    Tag(text: "+\(lastWeek) / 7d", color: lastWeek > 0 ? AppTheme.accent : AppTheme.textMuted)
                    Text("\(stats.currentStreak)d streak")
                        .font(.mono(12, .regular))
                        .foregroundStyle(AppTheme.textMuted)
                }
            }
            ActivityStrip(points: activity)
                .padding(.top, 16)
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
        let recent = Array(entries.sorted { $0.dateOfSighting > $1.dateOfSighting }.prefix(6))
        return Group {
            SectionLabel(title: "Recent rides", action: "All") { selection = .logbook }
            Panel(rows: true) {
                ForEach(Array(recent.enumerated()), id: \.element.id) { index, entry in
                    RideRow(entry: entry, showDivider: index < recent.count - 1)
                }
            }
        }
    }

    @ViewBuilder
    private func collectionsSection(total: Int) -> some View {
        if store.journals.count > 1 {
            let journals = store.journals.sorted { $0.entries.count > $1.entries.count }
            SectionLabel(title: "Collections")
            Button { selection = .logbook } label: {
                Panel(rows: true) {
                    ForEach(Array(journals.enumerated()), id: \.element.id) { index, journal in
                        CollectionRow(
                            journal: journal,
                            isDefault: journal.id == store.selectedJournalID,
                            total: total,
                            showDivider: index < journals.count - 1
                        )
                    }
                }
            }
            .buttonStyle(.plain)
        }
    }

    private func topPicks(_ entries: [IOSJournalEntry]) -> [Pick] {
        func top(_ values: [String]) -> (key: String, value: Int)? {
            values.filter { !$0.isEmpty }
                .reduce(into: [String: Int]()) { $0[$1, default: 0] += 1 }
                .max { $0.value == $1.value ? $0.key > $1.key : $0.value < $1.value }
        }
        var picks: [Pick] = []
        if let line = top(entries.map(\.lineNumber)) {
            picks.append(Pick(label: "Favourite line", value: line.key, count: line.value))
        }
        if let model = top(entries.map(\.effectiveModel).filter { $0 != "Unknown" }) {
            picks.append(Pick(label: "Favourite model", value: model.key, count: model.value))
        }
        if let bus = top(entries.map(\.garageNumber)), bus.value > 1 {
            picks.append(Pick(label: "Most ridden bus", value: "#\(bus.key)", count: bus.value))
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
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(pick.label)
                        .font(.caption)
                        .foregroundStyle(AppTheme.textMuted)
                    Text(pick.value)
                        .font(.mono(16))
                        .foregroundStyle(.white)
                        .lineLimit(1)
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

/// One ride on a single line: `1043  [7A]  BMC ........ 2026-03-01`.
struct RideRow: View {
    let entry: IOSJournalEntry
    let showDivider: Bool

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 10) {
                Text(entry.garageNumber)
                    .font(.mono(16, .bold))
                    .foregroundStyle(.white)
                    .frame(minWidth: 52, alignment: .leading)
                if !entry.lineNumber.isEmpty {
                    Tag(text: entry.lineNumber)
                }
                Text(entry.effectiveModel == "Unknown" ? entry.lineTitle : entry.effectiveModel)
                    .font(.caption)
                    .foregroundStyle(AppTheme.textMuted)
                    .lineLimit(1)
                Spacer(minLength: 8)
                Text(entry.dateOfSighting)
                    .font(.mono(12, .regular))
                    .foregroundStyle(AppTheme.textSoft)
            }
            .padding(.vertical, 11)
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
            HStack(spacing: 10) {
                Circle()
                    .fill(isDefault ? AppTheme.accent : AppTheme.border)
                    .frame(width: 8, height: 8)
                Text(journal.name)
                    .font(.subheadline)
                    .foregroundStyle(AppTheme.text)
                    .lineLimit(1)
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
