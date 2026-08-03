import SwiftUI

struct HomeTab: View {
    @EnvironmentObject private var store: JournalStore
    @Binding var selection: AppTab
    @Binding var showCreateJournal: Bool
    @Binding var showAddEntry: Bool

    private var topLines: [IOSInsightPoint] {
        Array(store.insights.topLines.prefix(4))
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    Text("Bus Logger")
                        .font(.system(size: 34, weight: .black, design: .rounded))
                        .foregroundStyle(.white)

                    actionRow
                    overviewCard

                    sectionHeader("Snapshot", action: store.allEntries.isEmpty ? nil : "Insights") {
                        selection = .insights
                    }
                    statGrid

                    sectionHeader("Momentum", action: store.allEntries.isEmpty ? nil : "Logbook") {
                        selection = .logbook
                    }
                    momentumCard

                    sectionHeader("Route Focus", action: topLines.isEmpty ? nil : "Insights") {
                        selection = .insights
                    }
                    routeFocusSection

                    sectionHeader("Recent Sightings", action: "Open Logbook") {
                        selection = .logbook
                    }
                    recentSightingsSection

                    sectionHeader("Journal Stack")
                    journalStackSection
                }
                .padding(20)
            }
            .scrollContentBackground(.hidden)
            .background(AppBackground())
            .safeAreaInset(edge: .bottom) {
                bottomCTA
            }
        }
    }

    private var actionRow: some View {
        HStack(spacing: 12) {
            Button("View Insights") {
                selection = .insights
            }
            .buttonStyle(.borderedProminent)
            .tint(AppTheme.panelSoft)
            .frame(maxWidth: .infinity)

            Button(store.journals.isEmpty ? "Create Journal" : "Open Logbook") {
                selection = .logbook
            }
            .buttonStyle(.bordered)
            .tint(.white)
            .frame(maxWidth: .infinity)
        }
    }

    private var bottomCTA: some View {
        VStack(spacing: 0) {
            Divider()
                .overlay(Color.white.opacity(0.08))
            Button {
                if store.journals.isEmpty {
                    showCreateJournal = true
                } else {
                    showAddEntry = true
                }
            } label: {
                HStack(spacing: 12) {
                    Image(systemName: store.journals.isEmpty ? "square.and.pencil" : "plus.circle.fill")
                        .font(.title3.bold())
                    VStack(alignment: .leading, spacing: 2) {
                        Text(store.journals.isEmpty ? "Create Journal" : "Log Sighting")
                            .font(.headline.bold())
                        Text(store.journals.isEmpty ? "Start your first collection" : "Add a new bus sighting right away")
                            .font(.caption)
                            .foregroundStyle(Color.black.opacity(0.72))
                    }
                    Spacer()
                    Image(systemName: "arrow.right")
                        .font(.headline.bold())
                }
                .foregroundStyle(Color.black.opacity(0.84))
                .padding(.horizontal, 18)
                .padding(.vertical, 16)
                .background(AppTheme.accent, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
                .padding(.horizontal, 16)
                .padding(.top, 10)
                .padding(.bottom, 10)
            }
            .buttonStyle(.plain)
            .background(.ultraThinMaterial)
        }
    }

    private var overviewCard: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 8) {
                Text("Overview")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(AppTheme.textDim)
                Text("\(store.homeStats.currentStreak) day streak")
                    .font(.title.bold())
                    .foregroundStyle(.white)
                Text("Coverage sits at \(store.homeStats.coveragePercent)% with \(store.homeStats.uniqueBuses) unique buses logged and \(store.homeStats.repeatRatePercent)% repeat activity.")
                    .foregroundStyle(AppTheme.textDim)
            }
        }
    }

    private var statGrid: some View {
        VStack(spacing: 12) {
            HStack(spacing: 12) {
                statCard("Total logs", value: "\(store.homeStats.totalLogs)", note: "Across all journals", accent: AppTheme.accent)
                statCard("Unique buses", value: "\(store.homeStats.uniqueBuses)", note: "Distinct garage numbers", accent: AppTheme.mint)
            }
            HStack(spacing: 12) {
                statCard("Fleet coverage", value: "\(store.homeStats.coveragePercent)%", note: "Estimated archive progress", accent: .blue)
                statCard("Top month", value: store.homeStats.busiestMonthLabel, note: "\(store.homeStats.busiestMonthCount) sightings", accent: .yellow)
            }
        }
    }

    private var momentumCard: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 14) {
                momentumRow("Current streak", value: "\(store.homeStats.currentStreak) day\(store.homeStats.currentStreak == 1 ? "" : "s")", note: "Keep logging on consecutive dates")
                momentumRow("Repeat rate", value: "\(store.homeStats.repeatRatePercent)%", note: "How often sightings revisit a logged bus")
                momentumRow("Line coverage", value: "\(store.homeStats.uniqueLines)", note: "Distinct routes documented")
            }
        }
    }

    private var routeFocusSection: some View {
        Group {
            if topLines.isEmpty {
                emptyCard(title: "No route data yet", subtitle: "Add line numbers when logging sightings to unlock route trends.")
            } else {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 10) {
                        ForEach(topLines) { point in
                            GlassCard {
                                VStack(alignment: .leading, spacing: 6) {
                                    Text(point.label)
                                        .font(.title2.bold())
                                        .foregroundStyle(.white)
                                    Text("\(point.value) logs")
                                        .foregroundStyle(AppTheme.accentSoft)
                                        .font(.headline.weight(.bold))
                                    Text("Most-seen route")
                                        .foregroundStyle(AppTheme.textDim)
                                        .font(.footnote)
                                }
                                .frame(width: 132, alignment: .leading)
                            }
                            .frame(width: 164)
                        }
                    }
                }
            }
        }
    }

    private var recentSightingsSection: some View {
        Group {
            if store.allEntries.isEmpty {
                emptyCard(title: "Nothing logged yet", subtitle: "Create a journal and start saving bus sightings manually.")
            } else {
                VStack(spacing: 10) {
                    ForEach(store.allEntries.sorted { $0.dateOfSighting > $1.dateOfSighting }.prefix(5)) { entry in
                        GlassCard {
                            HStack(alignment: .top, spacing: 12) {
                                BusLogoView(assetName: entry.logoAssetName, size: 52)
                                VStack(alignment: .leading, spacing: 6) {
                                    Text(entry.garageNumber)
                                        .font(.title3.bold())
                                        .foregroundStyle(.white)
                                    Text(entryLine(entry))
                                        .foregroundStyle(AppTheme.accent)
                                    Text([entry.effectiveModel, entry.busSize, entry.dateOfSighting].filter { !$0.isEmpty }.joined(separator: " · "))
                                        .font(.footnote)
                                        .foregroundStyle(AppTheme.textDim)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private var journalStackSection: some View {
        Group {
            if store.journals.isEmpty {
                emptyCard(title: "No journals", subtitle: "Create your first journal to separate school lines, depots, or special finds.")
            } else {
                VStack(spacing: 10) {
                    ForEach(store.journals.sorted { $0.entries.count > $1.entries.count }) { journal in
                        GlassCard {
                            HStack(alignment: .top) {
                                VStack(alignment: .leading, spacing: 6) {
                                    Text(journal.name)
                                        .font(.headline.bold())
                                        .foregroundStyle(.white)
                                    Text("\(journal.entries.count) logs")
                                        .font(.footnote)
                                        .foregroundStyle(AppTheme.textDim)
                                }
                                Spacer()
                                if journal.id == store.selectedJournalID {
                                    Text("Default")
                                        .font(.caption.bold())
                                        .padding(.horizontal, 10)
                                        .padding(.vertical, 6)
                                        .background(AppTheme.accent.opacity(0.18), in: Capsule())
                                        .foregroundStyle(AppTheme.accent)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private func statCard(_ title: String, value: String, note: String, accent: Color) -> some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 6) {
                Text(value)
                    .font(.title2.bold())
                    .foregroundStyle(accent)
                Text(title)
                    .font(.subheadline.bold())
                    .foregroundStyle(.white)
                Text(note)
                    .font(.caption)
                    .foregroundStyle(AppTheme.textDim)
            }
        }
        .frame(maxWidth: .infinity)
    }

    private func sectionHeader(_ title: String, action: String? = nil, handler: (() -> Void)? = nil) -> some View {
        HStack {
            Text(title)
                .font(.title3.bold())
                .foregroundStyle(.white)
            Spacer()
            if let action, let handler {
                Button(action, action: handler)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(AppTheme.accentSoft)
            }
        }
    }

    private func momentumRow(_ title: String, value: String, note: String) -> some View {
        HStack(alignment: .top) {
            VStack(alignment: .leading, spacing: 4) {
                Text(title)
                    .foregroundStyle(AppTheme.textDim)
                    .font(.subheadline)
                Text(note)
                    .foregroundStyle(.white)
                    .font(.footnote)
            }
            Spacer()
            Text(value)
                .foregroundStyle(AppTheme.accent)
                .font(.headline.bold())
        }
    }

    private func emptyCard(title: String, subtitle: String) -> some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 6) {
                Text(title)
                    .font(.headline.bold())
                    .foregroundStyle(.white)
                Text(subtitle)
                    .foregroundStyle(AppTheme.textDim)
            }
        }
    }

    private func entryLine(_ entry: IOSJournalEntry) -> String {
        let line = [entry.lineNumber, entry.lineTitle].filter { !$0.isEmpty }.joined(separator: " • ")
        return line.isEmpty ? "Manual entry" : line
    }
}
