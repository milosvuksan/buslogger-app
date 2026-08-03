import SwiftUI

struct InsightsTab: View {
    @EnvironmentObject private var store: JournalStore
    @State private var selectedScope = "all"

    private var summary: IOSInsightsSummary {
        store.insightsSummary(for: selectedScope == "all" ? nil : selectedScope)
    }

    private var hasJournals: Bool {
        !store.journals.isEmpty
    }

    private var scopedEntriesAreEmpty: Bool {
        selectedScope == "all"
            ? store.allEntries.isEmpty
            : (store.journals.first(where: { $0.id == selectedScope })?.entries.isEmpty ?? true)
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    Text("Insights")
                        .font(.system(size: 34, weight: .black, design: .rounded))
                        .foregroundStyle(.white)

                    Text("Fleet patterns, route concentration, and logging cadence from your saved journals.")
                        .foregroundStyle(AppTheme.textDim)

                    scopePicker

                    if !hasJournals {
                        emptyPanel(
                            title: "No journals available",
                            subtitle: "Create a journal and log a few sightings to unlock logger statistics."
                        )
                    } else if scopedEntriesAreEmpty {
                        emptyPanel(
                            title: "No sightings in this scope",
                            subtitle: "Add entries to see trends for routes, models, months, and repeat sightings."
                        )
                    } else {
                        summaryCards
                        highlightsCard
                        sizeMixCard

                        if !summary.topLines.isEmpty {
                            rankedCard(title: "Most logged routes", rows: summary.topLines)
                        }
                        if !summary.topModels.isEmpty {
                            rankedCard(title: "Most logged models", rows: summary.topModels)
                        }
                        if !summary.garageRanges.isEmpty {
                            rankedCard(title: "Garage number ranges", rows: summary.garageRanges)
                        }
                        if summary.weekdayActivity.contains(where: { $0.value > 0 }) {
                            rankedCard(title: "Activity by weekday", rows: summary.weekdayActivity)
                        }
                        if !summary.monthlyActivity.isEmpty {
                            rankedCard(title: "Monthly cadence", rows: summary.monthlyActivity)
                        }
                    }
                }
                .padding(20)
            }
            .background(AppBackground())
        }
    }

    private var scopePicker: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 12) {
                Text("Scope")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(AppTheme.textDim)
                Picker("Scope", selection: $selectedScope) {
                    Text("All journals").tag("all")
                    ForEach(store.journals) { journal in
                        Text(journal.name).tag(journal.id)
                    }
                }
                .pickerStyle(.menu)
                .tint(.white)
            }
        }
    }

    private var summaryCards: some View {
        VStack(spacing: 12) {
            HStack(spacing: 12) {
                metricCard(title: "Unique buses", value: "\(summary.uniqueBuses)")
                metricCard(title: "Total logs", value: "\(summary.totalLogs)")
            }
            HStack(spacing: 12) {
                metricCard(title: "Current streak", value: "\(summary.currentStreak)")
                metricCard(title: "Repeat rate", value: "\(summary.repeatRatePercent)%")
            }
        }
    }

    private var highlightsCard: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 12) {
                Text("Highlights")
                    .font(.headline.bold())
                    .foregroundStyle(.white)
                insightLine("Top route", value: summary.topLineLabel, note: "\(summary.topLineCount) sightings")
                insightLine("Top model", value: summary.topModelLabel, note: "\(summary.topModelCount) sightings")
                insightLine("Busiest month", value: summary.busiestMonthLabel, note: "\(summary.busiestMonthCount) sightings")
                insightLine("Longest break", value: "\(summary.longestGapDays) days", note: "Largest gap between logged dates")
            }
        }
    }

    private var sizeMixCard: some View {
        let unknownCount = max(summary.totalLogs - summary.singleBuses - summary.doubleBuses, 0)
        let rows = [
            ("Single", summary.singleBuses, AppTheme.accent),
            ("Double", summary.doubleBuses, AppTheme.mint),
            ("Unknown", unknownCount, Color.blue)
        ].filter { $0.1 > 0 }

        return GlassCard {
            VStack(alignment: .leading, spacing: 12) {
                Text("Bus size mix")
                    .font(.headline.bold())
                    .foregroundStyle(.white)
                ForEach(Array(rows.enumerated()), id: \.offset) { _, row in
                    chartRow(label: row.0, value: row.1, total: max(summary.totalLogs, 1), color: row.2)
                }
            }
        }
    }

    private func metricCard(title: String, value: String) -> some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 6) {
                Text(value)
                    .font(.title2.bold())
                    .foregroundStyle(AppTheme.accent)
                Text(title)
                    .font(.caption.bold())
                    .foregroundStyle(.white)
            }
        }
        .frame(maxWidth: .infinity)
    }

    private func rankedCard(title: String, rows: [IOSInsightPoint]) -> some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 12) {
                Text(title)
                    .font(.headline.bold())
                    .foregroundStyle(.white)
                ForEach(Array(rows.enumerated()), id: \.offset) { index, row in
                    chartRow(
                        label: row.label,
                        value: row.value,
                        total: max(rows.first?.value ?? 1, 1),
                        color: index.isMultiple(of: 2) ? AppTheme.accent : AppTheme.mint
                    )
                }
            }
        }
    }

    private func chartRow(label: String, value: Int, total: Int, color: Color) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text(label)
                    .foregroundStyle(.white)
                Spacer()
                Text("\(value)")
                    .foregroundStyle(color)
                    .fontWeight(.bold)
            }
            GeometryReader { proxy in
                Capsule()
                    .fill(AppTheme.panelSoft)
                    .overlay(alignment: .leading) {
                        Capsule()
                            .fill(color)
                            .frame(width: max(20, proxy.size.width * CGFloat(value) / CGFloat(max(total, 1))))
                    }
            }
            .frame(height: 10)
        }
    }

    private func insightLine(_ title: String, value: String, note: String) -> some View {
        HStack {
            VStack(alignment: .leading, spacing: 2) {
                Text(title)
                    .font(.caption)
                    .foregroundStyle(AppTheme.textDim)
                Text(note)
                    .font(.footnote)
                    .foregroundStyle(.white)
            }
            Spacer()
            Text(value)
                .foregroundStyle(AppTheme.accent)
                .font(.subheadline.bold())
        }
    }

    private func emptyPanel(title: String, subtitle: String) -> some View {
        GlassCard {
            VStack(alignment: .center, spacing: 8) {
                Text(title)
                    .font(.headline.bold())
                    .foregroundStyle(.white)
                Text(subtitle)
                    .foregroundStyle(AppTheme.textDim)
                    .multilineTextAlignment(.center)
            }
            .frame(maxWidth: .infinity)
        }
    }
}
