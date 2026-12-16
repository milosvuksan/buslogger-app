import SwiftUI
import shared

struct RideTimeStats: View {
    @Environment(\.dynamicTypeSize) private var typeSize
    @EnvironmentObject private var store: JournalStore
    let data: TravelSummary
    let journalID: String?
    @State private var vehicle: VehicleHistory?
    @State private var selected: EntryEditTarget?
    @State private var pendingEdit: EntryEditTarget?

    private struct VehicleHistory: Identifiable {
        let id: String
        let entries: [IOSJournalEntry]
    }
    @State private var index = 3
    @State private var lines = false
    @State private var time = false
    @State private var limit = 5

    private var period: RidePeriod { data.periods[index] }
    private var rows: [RideRank] {
        if lines { return time ? period.byLineTime : period.lines }
        return time ? period.byBusTime : period.buses
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            SectionLabel(title: "Time on board")
            LazyVGrid(columns: Array(repeating: GridItem(.flexible()), count: typeSize >= .xxLarge ? 1 : 2), spacing: 10) {
                ForEach(data.periods.indices, id: \.self) { i in
                    let item = data.periods[i]
                    Button {
                        index = i
                        limit = 5
                    } label: {
                        Panel(padding: EdgeInsets(top: 12, leading: 12, bottom: 12, trailing: 12), highlighted: index == i) {
                            Eyebrow(text: item.label, color: index == i ? AppTheme.eyebrow : AppTheme.textMuted)
                            Text(item.duration)
                                .font(.mono(19, .bold)).minimumScaleFactor(0.7)
                                .foregroundStyle(index == i ? AppTheme.accent : AppTheme.text)
                                .padding(.vertical, 6)
                            caption(item.rides == 0 ? "No rides" : item.coverage)
                        }
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(index == i ? .isSelected : [])
                }
            }
            caption("Pick a period to see your ride records. Weeks start Monday. Overnight rides count on their boarding date.")
            if data.excludedDates > 0 { caption("Excluded \(data.excludedDates) with future or invalid dates.") }
            SectionLabel(title: "Ride records · " + period.label)
            records
            if period.rides > 0 { rankings }
        }
        .sheet(item: $vehicle, onDismiss: {
            selected = pendingEdit
            pendingEdit = nil
        }) { history in
            GarageEntriesSheet(entries: history.entries) { entry in
                if let journal = store.journalContaining(entryID: entry.id) {
                    pendingEdit = EntryEditTarget(journalID: journal.id, entry: entry)
                }
            }
        }
        .sheet(item: $selected) { target in
            EntryEditorSheet(mode: .edit(journalID: target.journalID, entry: target.entry))
                .environmentObject(store)
        }
    }

    private var records: some View {
        Panel {
            Text("\(period.rides) \(period.rides == 1 ? "ride" : "rides") · \(period.activeDays) active \(period.activeDays == 1 ? "day" : "days")")
                .font(.headline)
            caption("\(period.start) – \(period.end)")
            if period.rides > 0 {
                record("Most ridden line", period.topLine)
                record("Busiest month", period.busiestMonth)
                record("Busiest weekday", period.busiestWeekday)
                record("Most ridden vehicle", period.mostRidden)
                record("Most time on one vehicle", period.mostTime)
                record("Average ride", period.average, period.coverage)
                record("Median ride", period.median, period.coverage)
                record("Longest ride", period.longest, period.longestDetail)
                if period.timed < period.rides {
                    caption("Only rides with both times and a positive duration contribute to time totals.").padding(.top, 8)
                }
                if period.unconfirmed > 0 {
                    caption("Earlier exits awaiting confirmation · \(period.unconfirmed). Confirm overnight trips in the entry editor.")
                }
            } else { caption("Pick another period to see your ride records.") }
        }
    }

    private func caption(_ text: String) -> some View {
        Text(text).font(.caption).foregroundStyle(AppTheme.textMuted)
    }

    private func record(_ label: String, _ value: String, _ detail: String = "") -> some View {
        VStack(alignment: .leading, spacing: 3) {
            Hairline().padding(.vertical, 8)
            caption(label)
            Text(value).font(.mono(16, .bold))
            if !detail.isEmpty { caption(detail) }
        }
    }

    private var rankings: some View {
        let ranked = rows
        return Panel {
            Picker("Group rankings", selection: $lines) {
                Text("Vehicles").tag(false)
                Text("Lines").tag(true)
            }.adaptiveSegments().onChange(of: lines) { _ in limit = 5 }
            Picker("Sort rankings", selection: $time) {
                Text("Most rides").tag(false)
                Text("Most time").tag(true)
            }.adaptiveSegments().onChange(of: time) { _ in limit = 5 }.padding(.vertical, 8)
            if let leader = ranked.first {
                ForEach(Array(ranked.prefix(limit)), id: \.label) { row in
                    if lines {
                        rankRow(row, leader: leader)
                    } else {
                        Button {
                            let matches = store.visibleJournals.filter { journalID == nil || $0.id == journalID }
                                .flatMap(\.entries).filter { $0.vehicleKey == row.label }
                            if !matches.isEmpty { vehicle = VehicleHistory(id: row.label, entries: matches) }
                        } label: {
                            rankRow(row, leader: leader).contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityHint("View this vehicle’s rides and sightings across all dates.")
                    }
                }
            } else {
                caption("No \(time ? "timed " : "")rides with a recorded \(lines ? "line" : "garage number").")
            }
            AdaptiveRow {
                if ranked.count > limit { Button { limit += 10 } label: { Text("Show more").frame(minHeight: 44) } }
                if limit > 5 { Button { limit = 5 } label: { Text("Show top five").frame(minHeight: 44) } }
            }
        }
    }

    private func rankRow(_ row: RideRank, leader: RideRank) -> some View {
        VStack(spacing: 6) {
            AdaptiveRow(spacing: 6) {
                VStack(alignment: .leading) {
                    HStack(spacing: 5) {
                        Text((lines ? "Line " : row.label.hasPrefix("BG · ") ? "" : "#") + row.label).font(.headline)
                        if !lines { Image(systemName: "chevron.right").font(.caption).foregroundStyle(AppTheme.primaryLight) }
                    }
                    caption("\(row.timed) of \(row.rides) timed")
                }
                Spacer()
                Text("\(row.rides) \(row.rides == 1 ? "ride" : "rides")").font(.mono(14))
                    .foregroundStyle(time ? AppTheme.textSoft : AppTheme.accent)
                Text(row.duration).font(.mono(14))
                    .foregroundStyle(time ? AppTheme.accent : AppTheme.textSoft)
            }
            ProgressTrack(fraction: time ? Double(row.seconds) / Double(leader.seconds) : Double(row.rides) / Double(leader.rides))
        }.padding(.vertical, 8)
    }
}
