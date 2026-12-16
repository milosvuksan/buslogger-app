import SwiftUI
import shared

struct RideTimeStats: View {
    @Environment(\.dynamicTypeSize) private var typeSize
    let data: TravelSummary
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
    }

    private var records: some View {
        Panel {
            Text("\(period.rides) \(period.rides == 1 ? "ride" : "rides") · \(period.activeDays) active \(period.activeDays == 1 ? "day" : "days")")
                .font(.headline)
            caption("\(period.start) – \(period.end)")
            if period.rides > 0 {
                record("Most ridden vehicle", period.mostRidden)
                record("Most time on one vehicle", period.mostTime)
                record("Average ride", period.average, period.coverage)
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
                    rankRow(row, leader: leader)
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
                    Text((lines ? "Line " : "#") + row.label).font(.headline)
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
