import SwiftUI
import shared

private let activityDays = 30

struct HomeTab: View {
    @EnvironmentObject private var store: JournalStore
    @Binding var selection: AppTab
    @Binding var showCreateJournal: Bool
    @Binding var showAddEntry: Bool
    @State private var edit: EntryEditTarget?
    @State private var closing: EntryEditTarget?
    @State private var choosingExit: EntryEditTarget?
    @State private var pendingClose: EntryEditTarget?
    @State private var chosenExit: IOSRideStationSelection?
    @State private var repeatRide: IOSJournalEntry?
    @State private var showCommutes = false

    var body: some View {
        let stats = store.homeStats
        let activity = store.overviewActivity
        let entries = store.allEntries
        let newBuses = store.newBusCount(days: activityDays)
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                ScreenHeader(title: "Overview") { OverviewScope() }
                ForEach(store.openRides) { target in
                    ActiveRide(entry: target.entry, edit: { edit = target }, close: {
                        chosenExit = nil
                        closing = target
                    }, chooseExit: {
                        chosenExit = nil
                        choosingExit = target
                    })
                }

                if entries.isEmpty {
                    EmptyState(
                        systemImage: "bus",
                        title: store.visibleJournals.isEmpty ? "Start logging" : "No entries yet",
                        subtitle: "Log your first ride or sighting.",
                        actionTitle: store.visibleJournals.isEmpty ? "Create collection" : "Log first entry",
                        action: logAction
                    )
                } else {
                    commutePicker(entries)
                    recentSection(entries: entries)
                    SectionLabel(title: "Last 7 days", action: "Stats") { selection = .insights }
                    WeekOverview(activity: activity)
                    if !activity.topLines.isEmpty {
                        SectionLabel(title: "Top lines · All time")
                        Panel(rows: true) {
                            ForEach(Array(activity.topLines.enumerated()), id: \.offset) { index, line in
                                PickRow(pick: Pick(label: "Line", value: line.label, count: Int(line.value)),
                                        total: entries.count, showDivider: index < activity.topLines.count - 1)
                            }
                        }
                    }
                    SectionLabel(title: "All entries")
                    heroPanel(stats: stats)
                    AdaptiveRow {
                        MetricTile(label: "Vehicles", value: "\(stats.uniqueBuses)")
                        MetricTile(label: "Lines", value: "\(stats.uniqueLines)")
                        MetricTile(
                            label: "New · \(activityDays)d",
                            value: "\(newBuses)",
                            valueColor: newBuses > 0 ? AppTheme.accent : AppTheme.text
                        )
                    }

                    picksSection(entries: entries)
                    collectionsSection(total: entries.count)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 20)
        }
        .background(AppBackground())
        .sheet(item: $choosingExit, onDismiss: {
            closing = pendingClose
            pendingClose = nil
        }) { target in
            let entry = target.entry
            IOSStationPicker(request: StationMapRequest(
                networkId: entry.networkId, transportMode: entry.mode, lineNumber: entry.lineNumber,
                endpoint: .exit, value: nil, preferredVariantId: entry.boardingStation?.routeVariantId,
                boardingStation: entry.boardingStation
            ), initialMode: .map) { station in
                chosenExit = station
                pendingClose = target
                choosingExit = nil
            }
        }
        .sheet(item: $closing) { target in
            EntryEditorSheet(mode: .edit(journalID: target.journalID, entry: target.entry),
                             closing: true, prefillExit: chosenExit)
                .environmentObject(store)
        }
        .sheet(item: $repeatRide) { entry in
            EntryEditorSheet(mode: .create(journalID: store.journalContaining(entryID: entry.id)?.id ?? store.destination(entry.networkId)?.id),
                             prefillLineNumber: entry.lineNumber, prefillLineTitle: entry.lineTitle,
                             prefillStation: entry.boardingStation, prefillCity: entry.networkId,
                             prefillMode: entry.mode, prefillRoute: entry.routeId)
                .environmentObject(store)
        }
        .sheet(item: $edit) { target in
            EntryEditorSheet(mode: .edit(journalID: target.journalID, entry: target.entry))
                .environmentObject(store)
                .presentationDetents([.large])
        }
    }

    @ViewBuilder private func commutePicker(_ entries: [IOSJournalEntry]) -> some View {
        let options = Commute.group(entries)
        if !options.isEmpty {
            Button { showCommutes = true } label: {
                HStack {
                    Label("Repeat commute", systemImage: "arrow.counterclockwise")
                        .font(.subheadline.weight(.semibold))
                    Spacer(minLength: 4)
                    ViewThatFits(in: .horizontal) {
                        HStack(spacing: 5) {
                            ForEach(options.prefix(3)) { option in LineBadge(entry: option.entry) }
                        }.fixedSize()
                        EmptyView()
                    }
                    Image(systemName: "chevron.right").font(.caption)
                }
                .foregroundStyle(AppTheme.eyebrow)
                .padding(.horizontal, 14).frame(minHeight: 56)
                .background(AppTheme.surfaceAlt, in: RoundedRectangle(cornerRadius: 12))
            }
            .buttonStyle(.plain)
            .confirmationDialog("Repeat commute", isPresented: $showCommutes, titleVisibility: .visible) {
                ForEach(options) { option in
                    Button(option.label) { repeatRide = option.entry }
                }
                Button("Cancel", role: .cancel) {}
            } message: {
                Text("Start now with the same line and boarding stop. The vehicle and exit stay blank.")
            }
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
                        .foregroundStyle(AppTheme.text)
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
        let recent = Array(entries.filter { !$0.isOpen }.sorted { $0.sightingSortKey > $1.sightingSortKey }.prefix(6))
        return Group {
            if !recent.isEmpty {
                Panel(rows: true) {
                    SectionLabel(title: "Recent entries", action: "View all") { selection = .logbook }
                    Hairline()
                    recentRows(recent)
                }
            }
        }
    }

    private func recentRows(_ recent: [IOSJournalEntry]) -> some View {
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
                        .foregroundStyle(AppTheme.text)
                    }
                Spacer()
                VStack(alignment: .trailing, spacing: 2) {
                    Text("\(pick.count)×")
                        .font(.mono(14))
                        .foregroundStyle(AppTheme.text)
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

struct RideRow: View {
    let entry: IOSJournalEntry
    let showDivider: Bool

    var body: some View {
        VStack(spacing: 0) {
            AdaptiveRow(spacing: 10) {
                LineBadge(entry: entry)
                VStack(alignment: .leading, spacing: 3) {
                    Text(entry.routeHeading).font(.subheadline.weight(.semibold)).foregroundStyle(AppTheme.text)
                    Text(entry.contextCaption).font(.caption).foregroundStyle(AppTheme.textMuted)
                }
                Spacer(minLength: 0)
                VStack(alignment: .trailing, spacing: 3) {
                    if !entry.timeOfSighting.isEmpty {
                        Text(entry.clockRange).font(.caption.weight(.semibold)).monospacedDigit()
                    }
                    Text(entry.durationOrKind).font(.caption).foregroundStyle(AppTheme.textMuted)
                }
            }.padding(.vertical, 14)
            if showDivider { Hairline() }
        }
        .multilineTextAlignment(.leading)
        .accessibilityElement(children: .combine)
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
                    .foregroundStyle(AppTheme.text)
                Text("\(journal.entries.count * 100 / max(total, 1))%")
                    .font(.mono(11, .regular))
                    .foregroundStyle(AppTheme.textMuted)
            }
            .padding(.vertical, 11)
            if showDivider { Hairline() }
        }
    }
}
