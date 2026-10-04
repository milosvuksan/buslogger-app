import SwiftUI

struct InsightsTab: View {
    @EnvironmentObject private var store: JournalStore
    @State private var selectedScope = "all"

    private var summary: IOSInsightsSummary {
        store.insightsSummary(for: selectedScope == "all" ? nil : selectedScope)
    }

    private var scopedEntriesAreEmpty: Bool {
        selectedScope == "all"
            ? store.allEntries.isEmpty
            : (store.journals.first(where: { $0.id == selectedScope })?.entries.isEmpty ?? true)
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 10) {
                ScreenHeader(eyebrow: "Analytics", title: "Stats")
                    .padding(.bottom, 6)

                if store.journals.count > 1 {
                    scopePicker
                        .padding(.bottom, 6)
                }

                if store.journals.isEmpty {
                    EmptyState(
                        systemImage: "chart.bar.xaxis",
                        title: "No data yet",
                        subtitle: "Log a few rides and this page turns them into stats about the buses and lines you pick."
                    )
                } else if scopedEntriesAreEmpty {
                    EmptyState(
                        systemImage: "chart.bar.xaxis",
                        title: "No rides in this collection",
                        subtitle: "Pick another collection or log a ride to see its breakdown."
                    )
                } else {
                    StatsContent(summary: summary)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 20)
        }
        .background(AppBackground())
    }

    private var scopePicker: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                Pill(text: "All", selected: selectedScope == "all", count: store.allEntries.count) {
                    selectedScope = "all"
                }
                ForEach(store.journals) { journal in
                    Pill(text: journal.name, selected: selectedScope == journal.id, count: journal.entries.count) {
                        selectedScope = journal.id
                    }
                }
            }
        }
    }
}

private struct StatsContent: View {
    let summary: IOSInsightsSummary

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            kpiGrid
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
                SectionLabel(title: "Fleet ranges")
                Panel { rankedRows(summary.garageRanges, color: AppTheme.primaryLight) }
            }
            SectionLabel(title: "Records")
            Panel(rows: true) {
                KeyValueRow(key: "Busiest month", value: summary.busiestMonthLabel, note: "\(summary.busiestMonthCount) rides")
                KeyValueRow(key: "Top model", value: summary.topModelLabel, note: "\(summary.topModelCount) rides")
                KeyValueRow(key: "Longest break", value: "\(summary.longestGapDays) days", note: "between two ride dates", showDivider: false)
            }
        }
    }

    private var kpiGrid: some View {
        VStack(spacing: 10) {
            HStack(spacing: 10) {
                MetricTile(label: "Rides", value: "\(summary.totalLogs)", caption: "logged")
                MetricTile(label: "Buses", value: "\(summary.uniqueBuses)", caption: "distinct garage no.")
            }
            HStack(spacing: 10) {
                MetricTile(
                    label: "Repeat rate",
                    value: "\(summary.repeatRatePercent)%",
                    progress: Double(summary.repeatRatePercent) / 100
                )
                MetricTile(
                    label: "Streak",
                    value: "\(summary.currentStreak)d",
                    caption: "consecutive days",
                    valueColor: summary.currentStreak > 1 ? AppTheme.accent : .white
                )
            }
        }
    }

    @ViewBuilder
    private var linesSection: some View {
        if !summary.topLines.isEmpty {
            SectionLabel(title: "Line choices")
            Panel {
                HStack(alignment: .center) {
                    VStack(alignment: .leading, spacing: 6) {
                        Eyebrow(text: "Most ridden", color: AppTheme.textMuted)
                        Text("Line \(summary.topLineLabel)")
                            .font(.mono(22, .bold))
                            .foregroundStyle(.white)
                    }
                    Spacer()
                    Tag(text: "\(summary.topLineCount * 100 / max(summary.totalLogs, 1))% of rides")
                }
                .padding(.bottom, 10)
                rankedRows(summary.topLines, color: AppTheme.primary, prefix: "Line ")
            }
        }
    }

    @ViewBuilder
    private var sizeSection: some View {
        if summary.singleBuses + summary.doubleBuses > 0 {
            let unknown = max(summary.totalLogs - summary.singleBuses - summary.doubleBuses, 0)
            SectionLabel(title: "Bus size")
            Panel {
                SegmentedBar(segments: [
                    Segment(label: "Single", value: summary.singleBuses, color: AppTheme.primary),
                    Segment(label: "Double", value: summary.doubleBuses, color: AppTheme.accent),
                    Segment(label: "Unknown", value: unknown, color: AppTheme.border)
                ])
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

    private func rankedRows(_ points: [IOSInsightPoint], color: Color, prefix: String = "") -> some View {
        let maxValue = points.map(\.value).max() ?? 0
        return ForEach(Array(points.enumerated()), id: \.offset) { index, point in
            ShareRow(
                rank: index + 1,
                label: prefix + point.label,
                value: point.value,
                total: summary.totalLogs,
                maxValue: maxValue,
                color: color
            )
        }
    }
}
