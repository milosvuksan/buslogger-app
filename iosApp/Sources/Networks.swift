import Foundation
import SwiftUI

let transitCities = ["novi_sad", "belgrade"]
let transitModes = ["bus", "electric_bus", "minibus", "tram", "trolleybus", "bg_voz"]
func cityName(_ city: String) -> String {
    switch city {
    case "belgrade": return "Belgrade"
    case "novi_sad": return "Novi Sad"
    default: return "Both cities"
    }
}
func modeName(_ mode: String) -> String { IOSFleet.shared.modes[mode] ?? mode }

enum LogDetail: String, CaseIterable, Identifiable {
    case minimum, recommended, detailed
    var id: String { rawValue }
    var title: String { rawValue.capitalized }
    var description: String {
        switch self {
        case .minimum: return "Line, make or model and size where applicable."
        case .recommended: return "Also show the garage number and recent vehicles."
        case .detailed: return "Include the vehicle number, boarding and exit times and stations."
        }
    }
}

struct LogDetailSelector: View {
    @Binding var selection: LogDetail

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Log details").font(.headline).accessibilityAddTraits(.isHeader)
            ForEach(LogDetail.allCases) { level in
                Button {
                    selection = level
                } label: {
                    HStack(alignment: .top, spacing: 10) {
                        Image(systemName: selection == level ? "checkmark.circle.fill" : "circle")
                            .foregroundStyle(selection == level ? AppTheme.primaryLight : AppTheme.textSoft)
                            .accessibilityHidden(true)
                        VStack(alignment: .leading, spacing: 3) {
                            Text(level.title).font(.subheadline.bold()).foregroundStyle(AppTheme.text)
                            Text(level.description).font(.caption).foregroundStyle(AppTheme.textSoft)
                        }
                    }
                    .multilineTextAlignment(.leading)
                    .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(selection == level ? .isSelected : [])
            }
            Text("Every ride starts with a boarding time and optional station suggestions. You can turn off Keep log open before saving.")
                .font(.caption).foregroundStyle(AppTheme.textMuted)
        }
        .multilineTextAlignment(.leading)
    }
}

struct IOSNetworkPreferences {
    var enabled = ["novi_sad"]
    var defaultNetwork = "novi_sad"
    var preferredMode = "bus"
    var logDetail = LogDetail.recommended.rawValue
    var detailLevel: LogDetail { LogDetail(rawValue: logDetail) ?? .recommended }
    var defaults = [String:String]()
    var lines = [IOSLineOption]()
    var models = [String]()
    private var original = [String:Any]()

    init(_ json: String = "") {
        guard let object = try? JSONSerialization.jsonObject(with: Data(json.utf8)) as? [String:Any] else { return }
        original = object
        if let choices = object["enabled"] as? [String] {
            let valid = transitCities.filter { choices.contains($0) }
            if !valid.isEmpty { enabled = valid }
        }
        let city = object["defaultNetwork"] as? String ?? ""
        defaultNetwork = enabled.contains(city) ? city : enabled[0]
        if let mode = object["preferredMode"] as? String, transitModes.contains(mode) { preferredMode = mode }
        if let raw = object["logDetail"] as? String, let level = LogDetail(rawValue: raw) { logDetail = level.rawValue }
        defaults = object["defaults"] as? [String:String] ?? [:]
        models = object["models"] as? [String] ?? []
        for row in object["lines"] as? [[String:Any]] ?? [] {
            if let n = row["number"] as? String, let title = row["title"] as? String {
                lines.append(IOSLineOption(number: n, title: title))
            }
        }
    }

    var encoded: String {
        var object = original
        object["enabled"] = enabled
        object["defaultNetwork"] = defaultNetwork
        object["preferredMode"] = preferredMode
        object["logDetail"] = logDetail
        object["defaults"] = defaults
        object["lines"] = lines.map { ["number": $0.number, "title": $0.title] }
        object["models"] = models
        guard let data = try? JSONSerialization.data(withJSONObject: object, options: .sortedKeys) else { return "" }
        return String(decoding: data, as: UTF8.self)
    }
}

struct IOSFleet: Decodable {
    struct Record: Decodable {
        let mode, operatorId, vehicleId, model, size: String
        let aliases: [String]
    }
    let modes: [String:String]
    let models: [String:[String]]
    let vehicles: [Record]

    static let shared: IOSFleet = {
        guard let url = Bundle.main.url(forResource: "fleet", withExtension: "json", subdirectory: "network"),
              let data = try? Data(contentsOf: url), let fleet = try? JSONDecoder().decode(IOSFleet.self, from: data)
        else { return IOSFleet(modes: [:], models: [:], vehicles: []) }
        return fleet
    }()

    func match(_ number: String, _ mode: String, _ operatorId: String) -> Record? {
        let value = number.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        let provider = operatorId.trimmingCharacters(in: .whitespacesAndNewlines)
        return vehicles.first {
            $0.mode == mode && (provider.isEmpty || $0.operatorId.caseInsensitiveCompare(provider) == .orderedSame)
            && ($0.vehicleId == value || $0.aliases.contains(value))
        }
    }
}

struct IOSBelgradeLines: Decodable {
    struct Line: Decodable, Identifiable {
        let number, title, routeId, mode: String
        var id: String { routeId }
    }
    let lines: [Line]
    static let all: [Line] = {
        guard let url = Bundle.main.url(forResource: "lines", withExtension: "json", subdirectory: "network/belgrade"),
              let data = try? Data(contentsOf: url),
              let list = try? JSONDecoder().decode(IOSBelgradeLines.self, from: data) else { return [] }
        return list.lines
    }()
}

/// Mirrors the shared JournalEntry.vehicleKey, including known garage aliases.
func vehicleIdentity(city: String, mode: String, garage: String, operatorId: String, vehicleId: String) -> String {
    let number = garage.trimmingCharacters(in: .whitespacesAndNewlines)
    guard city == "belgrade", !number.isEmpty else { return number }
    let record = IOSFleet.shared.match(number, mode, operatorId)
    let identity = vehicleId.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        ? (record?.vehicleId ?? number.uppercased()) : vehicleId
    let provider = record?.operatorId ?? operatorId.trimmingCharacters(in: .whitespacesAndNewlines)
    return ["BG", modeName(mode), provider, identity].filter { !$0.isEmpty }.joined(separator: " · ")
}

extension IOSJournalEntry {
    var fleetRecord: IOSFleet.Record? {
        networkId == "belgrade" ? IOSFleet.shared.match(garageNumber, mode, operatorId) : nil
    }
    var vehicleKey: String {
        vehicleIdentity(city: networkId, mode: mode, garage: garageNumber, operatorId: operatorId, vehicleId: vehicleId)
    }
    var lineKey: String {
        let line = lineNumber.trimmingCharacters(in: .whitespacesAndNewlines)
        guard networkId == "belgrade", !line.isEmpty else { return line }
        return "BG · \(modeName(mode)) · \(line.uppercased())"
    }
    var displayNumber: String {
        if !garageNumber.isEmpty { return garageNumber }
        return serviceNumber.isEmpty ? modeName(mode) : "Train \(serviceNumber)"
    }
}

struct NetworkScope: View {
    @EnvironmentObject private var store: JournalStore

    var body: some View {
        if store.preferences.enabled.contains("belgrade") {
            ViewThatFits(in: .horizontal) {
                HStack {
                    cityControl
                    modeControl
                }.fixedSize(horizontal: true, vertical: false)
                VStack(alignment: .leading, spacing: 2) {
                    cityControl
                    modeControl
                }
            }
            .onChange(of: store.cityScope) { _ in store.modeScope = "" }
        }
    }

    @ViewBuilder private var cityControl: some View {
        if store.preferences.enabled.count > 1 {
            Picker("City", selection: $store.cityScope) {
                Text("All").tag("")
                ForEach(store.preferences.enabled, id: \.self) { Text(cityName($0)).tag($0) }
            }.adaptiveSegments()
        } else {
            Text(cityName(store.activeCity)).font(.subheadline)
        }
    }

    @ViewBuilder private var modeControl: some View {
        if store.cityScope != "novi_sad" {
            Picker("Mode", selection: $store.modeScope) {
                Text("All modes").tag("")
                ForEach(transitModes, id: \.self) { Text(modeName($0)).tag($0) }
            }.pickerStyle(.menu).frame(minHeight: 44)
        }
    }
}

struct CitySetup: View {
    @EnvironmentObject private var store: JournalStore
    @State private var choice = "novi_sad"
    @State private var level = LogDetail.recommended
    var body: some View {
        GeometryReader { bounds in
            ScrollView {
                VStack(spacing: 18) {
                    Image(systemName: "map").font(.largeTitle).foregroundStyle(AppTheme.primaryLight).accessibilityHidden(true)
                    Text("Where do you travel?").font(.title.bold()).accessibilityAddTraits(.isHeader)
                    Text("You can change your cities in Settings. Both maps work offline.")
                    Picker("Cities", selection: $choice) {
                        Text("Novi Sad").tag("novi_sad")
                        Text("Belgrade").tag("belgrade")
                        Text("Both").tag("")
                    }.adaptiveSegments()
                    Panel { LogDetailSelector(selection: $level) }
                    Button("Continue") {
                        store.preferences.logDetail = level.rawValue
                        store.configure(choice.isEmpty ? transitCities : [choice])
                    }.buttonStyle(PrimaryButtonStyle())
                }
                .multilineTextAlignment(.center)
                .padding(28)
                .frame(maxWidth: .infinity, minHeight: bounds.size.height)
            }
        }
        .background(AppBackground())
        .interactiveDismissDisabled()
    }
}
