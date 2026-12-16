import SwiftUI
import shared

struct InsightsTab: View {
    @EnvironmentObject private var store: JournalStore
    @State private var selectedScope = "all"

    private var summary: IOSInsightsSummary {
        store.insightsSummary(for: selectedScope == "all" ? nil : selectedScope)
    }

    private var scopedEntriesAreEmpty: Bool {
        selectedScope == "all"
            ? store.allEntries.isEmpty
            : (store.visibleJournals.first(where: { $0.id == selectedScope })?.entries.isEmpty ?? true)
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                ScreenHeader(title: "Stats") { OverviewScope() }
                    .padding(.bottom, 6)

                if store.visibleJournals.count > 1 {
                    scopePicker
                        .padding(.bottom, 6)
                }

                if store.visibleJournals.isEmpty {
                    EmptyState(
                        systemImage: "chart.bar.xaxis",
                        title: "No data yet",
                        subtitle: "Log a ride to see your stats."
                    )
                } else if scopedEntriesAreEmpty {
                    EmptyState(
                        systemImage: "chart.bar.xaxis",
                        title: "No entries in this collection",
                        subtitle: "Pick another collection or log an entry to see its breakdown."
                    )
                } else {
                    StatsContent(summary: summary, travel: store.travelSummary(for: selectedScope == "all" ? nil : selectedScope),
                                 journalID: selectedScope == "all" ? nil : selectedScope)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 20)
        }
        .background(AppBackground())
        .onChange(of: store.visibleJournals.map(\.id)) { ids in
            if !ids.contains(selectedScope) { selectedScope = "all" }
        }
    }

    private var scopePicker: some View {
        let all = PickerChoice(id: "all", title: "All", count: store.allEntries.count)
        return ChoiceField(title: "Collections",
                           choices: [all] + store.visibleJournals.map { .journal($0, showCount: true) },
                           selectedID: selectedScope, compactChoices: true) { selectedScope = $0 }
    }
}

private struct StatsContent: View {
    let summary: IOSInsightsSummary
    let travel: TravelSummary
    let journalID: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            if travel.rides > 0 {
                RideTimeStats(data: travel, journalID: journalID)
            } else {
                SectionLabel(title: "Time on board")
                Panel {
                    Text("Mark trips as rides in Logbook. Add boarding and exit times to see weekly, monthly and yearly totals.")
                        .font(.caption).foregroundStyle(AppTheme.textMuted)
                }
            }
            SectionLabel(title: "All logbook entries")
            kpiGrid
            PrivateTravelStats(data: travel)
            linesSection
            if !summary.topModels.isEmpty {
                SectionLabel(title: "Model choices")
                Panel { rankedRows(summary.topModels, color: AppTheme.accent) }
            }
            sizeSection
            if summary.weekdayActivity.contains(where: { $0.value > 0 }) {
                SectionLabel(title: "Weekly rhythm")
                Panel { ColumnChart(points: summary.weekdayActivity) }
            }
            monthlySection
            if !summary.garageRanges.isEmpty {
                SectionLabel(title: "Fleet ranges and modes")
                Panel { rankedRows(summary.garageRanges, color: AppTheme.primaryLight) }
            }
            SectionLabel(title: "Records")
            Panel(rows: true) {
                KeyValueRow(key: "Busiest month", value: summary.busiestMonthLabel, note: "\(summary.busiestMonthCount) entries")
                KeyValueRow(key: "Top model", value: summary.topModelLabel, note: "\(summary.topModelCount) entries")
                KeyValueRow(key: "Longest break", value: "\(summary.longestGapDays) days", note: "between two entry dates", showDivider: false)
            }
        }
    }

    private var kpiGrid: some View {
        VStack(spacing: 10) {
            AdaptiveRow {
                MetricTile(label: "Entries", value: "\(summary.totalLogs)", caption: "logged")
                MetricTile(label: "Vehicles", value: "\(summary.uniqueBuses)", caption: "identified vehicles")
            }
            AdaptiveRow {
                MetricTile(
                    label: "Repeat rate",
                    value: "\(summary.repeatRatePercent)%",
                    progress: Double(summary.repeatRatePercent) / 100
                )
                MetricTile(
                    label: "Latest streak",
                    value: "\(summary.currentStreak)d",
                    caption: "consecutive days",
                    valueColor: summary.currentStreak > 1 ? AppTheme.accent : AppTheme.text
                )
            }
        }
    }

    @ViewBuilder
    private var linesSection: some View {
        if !summary.topLines.isEmpty {
            SectionLabel(title: "Line choices")
            Panel {
                AdaptiveRow {
                    VStack(alignment: .leading, spacing: 6) {
                        Eyebrow(text: "Most logged", color: AppTheme.textMuted)
                        Text("Line \(summary.topLineLabel)")
                            .font(.mono(22, .bold))
                            .foregroundStyle(AppTheme.text)
                    }
                    Spacer()
                    Tag(text: "\(summary.topLineCount * 100 / max(summary.totalLogs, 1))% of entries")
                }
                .padding(.bottom, 10)
                rankedRows(summary.topLines, color: AppTheme.primary, prefix: "Line ")
            }
        }
    }

    @ViewBuilder
    private var sizeSection: some View {
        if summary.sizeCounts.contains(where: { $0.label != "Unknown" }) {
            SectionLabel(title: "Vehicle size")
            Panel {
                rankedRows(summary.sizeCounts, color: AppTheme.primary, total: summary.sizeCounts.reduce(0) { $0 + $1.value })
            }
        }
    }

    @ViewBuilder
    private var monthlySection: some View {
        if !summary.monthlyActivity.isEmpty {
            let months = summary.monthlyActivity.suffix(12).map { IOSInsightPoint(label: shortMonthLabel($0.label), value: $0.value) }
            SectionLabel(title: "Monthly volume")
            Panel {
                ColumnChart(points: months)
                Text("Dashed line = average · \(months.count) most recent active months")
                    .font(.caption)
                    .foregroundStyle(AppTheme.textMuted)
                    .padding(.top, 8)
            }
        }
    }

    private func rankedRows(_ points: [IOSInsightPoint], color: Color, prefix: String = "", total: Int? = nil) -> some View {
        let maxValue = points.map(\.value).max() ?? 0
        return ForEach(Array(points.enumerated()), id: \.offset) { index, point in
            ShareRow(
                rank: index + 1,
                label: prefix + point.label,
                value: point.value,
                total: total ?? summary.totalLogs,
                maxValue: maxValue,
                color: color
            )
        }
    }
}

private struct PrivateTravelStats: View {
    @Environment(\.dynamicTypeSize) private var typeSize
    let data: TravelSummary
    @State private var exact = false
    @State private var allStops = false
    private let days = ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"]

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            SectionLabel(title: "Your travel · All time")
            Panel {
                Text(data.rides == 1 ? "1 ride" : "\(data.rides) rides")
                if data.sightings + data.unknown > 0 {
                    Text("Excluded from ride totals · \(data.sightings + data.unknown)")
                        .font(.caption).foregroundStyle(AppTheme.textMuted)
                }
                if data.unknown > 0 {
                    Text("Only rides count below. In Logbook, filter the entries you want to update and choose Mark as rides.")
                        .font(.caption).foregroundStyle(AppTheme.textMuted).padding(.top, 8)
                }
            }
            if data.rides > 0 {
                SectionLabel(title: "Boarding hours")
                Panel {
                    VStack(alignment: .leading, spacing: 8) {
                        if !data.peakHours.isEmpty {
                            Text("Peak · " + data.peakHours).font(.mono(16, .bold)).foregroundStyle(AppTheme.primaryLight)
                        }
                        Text("\(data.timed) timed · \(data.rides - data.timed) unknown · local time")
                            .font(.caption).foregroundStyle(AppTheme.textMuted)
                        if data.missingDate > 0 {
                            Text("\(data.missingDate) timed rides have no valid date.").font(.caption)
                        }
                        if data.maxCell > 0 && typeSize < .xxLarge {
                            heatmap.accessibilityElement(children: .ignore)
                                .accessibilityLabel("Boarding activity by weekday and hour")
                                .accessibilityHint("Expand Hourly counts to review each hour.")
                        }
                        if data.timed > 0 {
                            DisclosureGroup("Hourly counts", isExpanded: $exact) {
                                ForEach(0..<24, id: \.self) { hour in
                                    hourRow(hour)
                                }
                            }
                        }
                    }
                }
                SectionLabel(title: "Most visited stations")
                stationList
                if !data.stationPairs.isEmpty {
                    SectionLabel(title: "Frequent stop pairs")
                    Panel(rows: true) {
                        ForEach(Array(data.stationPairs.prefix(5).enumerated()), id: \.offset) { index, pair in
                            KeyValueRow(key: pair.label, value: "\(pair.rides) " + (pair.rides == 1 ? "ride" : "rides"),
                                        showDivider: index < min(5, data.stationPairs.count) - 1)
                        }
                    }
                }
            }
        }
    }

    private var heatmap: some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(spacing: 0) {
                Color.clear.frame(width: 36, height: 1)
                ForEach(0..<6, id: \.self) { column in
                    Text(String(format: "%02d", column * 4))
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
            }
            ForEach(0..<7, id: \.self) { day in
                HStack(spacing: 2) {
                    Text(days[day]).frame(width: 34, alignment: .leading)
                    ForEach(0..<24, id: \.self) { hour in
                        let count = data.count(weekday: Int32(day), hour: Int32(hour))
                        let opacity = 0.25 + 0.75 * Double(count) / Double(max(1, data.maxCell))
                        RoundedRectangle(cornerRadius: 2)
                            .fill(count == 0 ? AppTheme.borderMuted : AppTheme.accent.opacity(opacity))
                            .frame(height: 17)
                            .accessibilityLabel("\(days[day]) \(hour):00, \(count) rides")
                    }
                }
            }
            Text("Brighter cells mean more rides · max \(data.maxCell)")
                .font(.caption).padding(.top, 6)
        }
        .font(.mono(11))
        .foregroundStyle(AppTheme.textMuted)
    }

    private func hourRow(_ hour: Int) -> some View {
        let counts = days.enumerated().compactMap { day, name -> String? in
            let count = data.count(weekday: Int32(day), hour: Int32(hour))
            return count > 0 ? "\(name) \(count)" : nil
        }
        return VStack(alignment: .leading, spacing: 2) {
            Text(String(format: "%02d:00", hour) + " · \(data.hourlyTotal(hour: Int32(hour)))").font(.mono(13))
            if !counts.isEmpty {
                Text(counts.joined(separator: " · ")).font(.caption).foregroundStyle(AppTheme.textMuted)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var stationList: some View {
        Panel {
            Text("\(data.withStations) rides with stations · \(data.rides - data.withStations) unknown")
            Text("\(data.boarded) boarding · \(data.exited) exit · each stop counted once per ride")
                .font(.caption).foregroundStyle(AppTheme.textMuted)
            ForEach(Array(data.stations.prefix(allStops ? data.stations.count : 5)), id: \.stationId) { station in
                HStack(alignment: .top) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(station.label)
                        Text("\(station.stationId) · \(station.boardings) on · \(station.exits) off")
                            .font(.caption).foregroundStyle(AppTheme.textMuted)
                    }
                    Spacer()
                    Text("\(station.visits)").font(.mono(16, .bold)).foregroundStyle(AppTheme.accent)
                }.padding(.top, 12)
            }
            if data.stations.count > 5 {
                Button { allStops.toggle() } label: {
                    Text(allStops ? "Show top five" : "Show all \(data.stations.count) stations")
                        .frame(minHeight: 44)
                }.padding(.top, 10)
            }
        }
    }
}
