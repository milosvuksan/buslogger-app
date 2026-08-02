import SwiftUI

struct HomeTab: View {
    @EnvironmentObject private var store: JournalStore
    @Binding var selection: AppTab
    @Binding var showCreateJournal: Bool
    @Binding var showAddEntry: Bool

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Text("Bus Logger")
                        .font(.system(size: 34, weight: .black, design: .rounded))
                        .foregroundStyle(.white)

                    actionRow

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

                    statGrid

                    sectionHeader("Recent Sightings", action: "Open Logbook") { selection = .logbook }

                    if store.allEntries.isEmpty {
                        emptyCard(title: "Nothing logged yet", subtitle: "Create a journal and start saving bus sightings manually.")
                    } else {
                        ForEach(store.allEntries.prefix(5)) { entry in
                            GlassCard {
                                VStack(alignment: .leading, spacing: 6) {
                                    Text(entry.garageNumber)
                                        .font(.title3.bold())
                                        .foregroundStyle(.white)
                                    Text([entry.lineNumber, entry.lineTitle].filter { !$0.isEmpty }.joined(separator: " • ").isEmpty ? "Manual entry" : [entry.lineNumber, entry.lineTitle].filter { !$0.isEmpty }.joined(separator: " • "))
                                        .foregroundStyle(AppTheme.accent)
                                    Text([entry.effectiveModel, entry.busSize, entry.dateOfSighting].filter { !$0.isEmpty }.joined(separator: " · "))
                                        .font(.footnote)
                                        .foregroundStyle(AppTheme.textDim)
                                }
                            }
                        }
                    }

                    sectionHeader("Journal Stack")
                    ForEach(store.journals) { journal in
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
                .padding(20)
            }
            .scrollContentBackground(.hidden)
            .background(AppBackground())
        }
    }

    private var actionRow: some View {
        HStack(spacing: 12) {
            Button {
                if store.journals.isEmpty { showCreateJournal = true } else { showAddEntry = true }
            } label: {
                Label(store.journals.isEmpty ? "Create Journal" : "Log Sighting", systemImage: "plus")
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderedProminent)
            .tint(AppTheme.accent)

            Button("View Insights") { selection = .insights }
                .buttonStyle(.bordered)
                .tint(.white)
                .frame(maxWidth: .infinity)
        }
    }

    private var statGrid: some View {
        LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 12) {
            statCard("Total logs", value: "\(store.homeStats.totalLogs)", note: "Across all journals", accent: AppTheme.accent)
            statCard("Unique buses", value: "\(store.homeStats.uniqueBuses)", note: "Distinct garage numbers", accent: AppTheme.mint)
            statCard("Fleet coverage", value: "\(store.homeStats.coveragePercent)%", note: "Estimated archive progress", accent: .blue)
            statCard("Top month", value: store.homeStats.busiestMonthLabel, note: "\(store.homeStats.busiestMonthCount) sightings", accent: .yellow)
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
                    .foregroundStyle(AppTheme.accent)
            }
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
}
