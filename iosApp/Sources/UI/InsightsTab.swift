import SwiftUI

struct InsightsTab: View {
    @EnvironmentObject private var store: JournalStore

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Text("Insights")
                        .font(.system(size: 34, weight: .black, design: .rounded))
                        .foregroundStyle(.white)

                    Text("Fleet patterns, route concentration, and logging cadence from your saved journals.")
                        .foregroundStyle(AppTheme.textDim)

                    HStack(spacing: 12) {
                        stat("Unique buses", "\(store.insights.uniqueBuses)")
                        stat("Total logs", "\(store.insights.totalLogs)")
                    }
                    HStack(spacing: 12) {
                        stat("Current streak", "\(store.insights.currentStreak)")
                        stat("Repeat rate", "\(store.insights.repeatRatePercent)%")
                    }

                    GlassCard {
                        VStack(alignment: .leading, spacing: 10) {
                            Text("Highlights")
                                .font(.headline.bold())
                                .foregroundStyle(.white)
                            line("Top route", value: store.insights.topLineLabel, note: "\(store.insights.topLineCount) sightings")
                            line("Top model", value: store.insights.topModelLabel, note: "\(store.insights.topModelCount) sightings")
                            line("Busiest month", value: store.insights.busiestMonthLabel, note: "\(store.insights.busiestMonthCount) sightings")
                        }
                    }

                    ranked(title: "Most logged routes", rows: store.insights.topLines)
                    ranked(title: "Most logged models", rows: store.insights.topModels)
                    ranked(title: "Monthly cadence", rows: store.insights.monthlyActivity)
                }
                .padding(20)
            }
            .background(AppBackground())
        }
    }

    private func stat(_ title: String, _ value: String) -> some View {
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
    }

    private func line(_ title: String, value: String, note: String) -> some View {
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

    private func ranked(title: String, rows: [(String, Int)]) -> some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 12) {
                Text(title)
                    .font(.headline.bold())
                    .foregroundStyle(.white)
                ForEach(Array(rows.enumerated()), id: \.offset) { index, row in
                    VStack(alignment: .leading, spacing: 6) {
                        HStack {
                            Text(row.0)
                                .foregroundStyle(.white)
                            Spacer()
                            Text("\(row.1)")
                                .foregroundStyle(AppTheme.accent)
                                .fontWeight(.bold)
                        }
                        GeometryReader { proxy in
                            Capsule()
                                .fill(AppTheme.panelSoft)
                                .overlay(alignment: .leading) {
                                    Capsule()
                                        .fill(index.isMultiple(of: 2) ? AppTheme.accent : AppTheme.mint)
                                        .frame(width: max(20, proxy.size.width * CGFloat(row.1) / CGFloat(max(rows.first?.1 ?? 1, 1))))
                                }
                        }
                        .frame(height: 10)
                    }
                }
            }
        }
    }
}
