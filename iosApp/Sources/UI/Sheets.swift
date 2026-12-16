import SwiftUI
import shared

enum JournalEditorMode {
    case create
    case rename(journal: IOSJournal)
}

struct JournalEditorSheet: View {
    @EnvironmentObject private var store: JournalStore
    @Environment(\.dismiss) private var dismiss
    let mode: JournalEditorMode
    var onCreated: ((String) -> Void)? = nil
    var requiredCity: String? = nil
    @State private var scope = ""
    @State private var name = ""
    private var trimmedName: String { name.trimmingCharacters(in: .whitespacesAndNewlines) }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("Collection name", text: $name)
                    if case .create = mode {
                        Picker("Entries", selection: $scope) {
                            Text("Mixed cities").tag("")
                            ForEach(store.preferences.enabled.filter { requiredCity == nil || requiredCity == $0 }, id: \.self) {
                                Text(cityName($0)).tag($0)
                            }
                        }
                    }
                } footer: {
                    if trimmedName.utf16.count > 200 {
                        Text("Use up to 200 characters for the collection name.")
                    } else {
                        Text("Collections group your rides and sightings.")
                    }
                }
                .listRowBackground(AppTheme.surface)
            }
            .scrollContentBackground(.hidden)
            .background(AppBackground())
            .tint(AppTheme.primaryLight)
            .navigationTitle(modeTitle)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(actionLabel) {
                        switch mode {
                        case .create:
                            let created = store.createJournal(named: trimmedName, networkId: scope)
                            if let created, let onCreated {
                                onCreated(created)
                                return
                            }
                        case let .rename(journal):
                            store.renameJournal(id: journal.id, name: trimmedName)
                        }
                        dismiss()
                    }
                    .disabled(trimmedName.isEmpty || trimmedName.utf16.count > 200)
                }
            }
            .onAppear {
                if case let .rename(journal) = mode { name = journal.name }
            }
        }
    }

    private var modeTitle: String {
        switch mode {
        case .create: return "New collection"
        case .rename: return "Rename collection"
        }
    }

    private var actionLabel: String {
        switch mode {
        case .create: return "Create"
        case .rename: return "Save"
        }
    }
}

enum EntryEditorMode {
    case create(journalID: String?)
    case edit(journalID: String, entry: IOSJournalEntry)
}

struct EntryEditTarget: Identifiable {
    let journalID: String
    let entry: IOSJournalEntry
    var id: String { entry.id }
}

struct EntryEditorSheet: View {
    @EnvironmentObject private var store: JournalStore
    @Environment(\.dismiss) private var dismiss
    let mode: EntryEditorMode
    let closing: Bool
    let prefillExit: IOSRideStationSelection?
    @State private var keepOpen = true

    @State private var detailLevel = LogDetail.recommended
    @State private var showNumber = false
    @State private var showTrip = false
    @State private var transferOptions: [EntryEditTarget] = []
    @State private var reviewingTransfer = false
    @State private var convertingOpenRide = false
    @State private var saveError: String?
    @State private var city: String
    @State private var transportMode: String
    @State private var routeId: String
    @State private var operatorId = ""
    @State private var serviceNumber = ""
    @State private var savedVehicle = ""
    @State private var pendingChange: Change?
    @State private var destination = ""
    @State private var chooseLine = false
    @State private var addingModel = false
    @State private var newModel = ""
    @State private var modelError = ""
    @State private var creatingCollection = false
    @State private var garageNumber = ""
    private struct Change: Identifiable {
        let id = UUID()
        let city: String
        let mode: String
    }
    private var rail: Bool { transportMode == "bg_voz" }
    private var isBG: Bool { city == "belgrade" }
    private var allowedCities: [String] {
        if case let .edit(id, _) = mode, let journal = store.journals.first(where: { $0.id == id }) {
            return store.preferences.enabled.filter { journal.accepts($0) }
        }
        return store.preferences.enabled
    }
    private var destinations: [IOSJournal] { store.journals.filter { $0.accepts(city) } }
    private var fleet: IOSFleet.Record? {
        guard let catalog = store.fleets[city] else {
            return isBG ? IOSFleet.shared.match(garageNumber, transportMode, operatorId) : nil
        }
        guard let record = catalog.match(mode: transportMode, garage: garageNumber, operatorId: operatorId) else { return nil }
        return IOSFleet.Record(mode: record.mode, operatorId: record.operatorId, vehicleId: record.vehicleId,
                               model: record.model, size: record.size, aliases: record.aliases)
    }
    private var models: [String] {
        store.availableModels(city: city, mode: transportMode)
    }
    private var sizes: [String] {
        var values = store.fleets[city]?.sizes ?? ["Single", "Double"]
        if !busSize.isEmpty && !values.contains(busSize) { values.append(busSize) }
        return values
    }
    private var scopedSuggestions: [BusSuggestion] {
        suggestions.filter { $0.networkId == city && $0.mode == transportMode }
    }
    private func requestChange(_ newCity: String, _ newMode: String) {
        guard city != newCity || transportMode != newMode else { return }
        let change = Change(city: newCity, mode: newMode)
        if [garageNumber, lineNumber, lineTitle, serviceNumber, operatorId, busModel, busSize].contains(where: { !$0.isEmpty })
            || boardingStation != nil || exitStation != nil { pendingChange = change }
        else { apply(change) }
    }
    private func apply(_ change: Change) {
        let switchingCity = city != change.city
        city = change.city
        transportMode = change.mode
        savedVehicle = ""
        garageNumber = ""
        operatorId = rail ? "Srbijavoz" : ""
        chosenModel = nil
        chosenSize = nil
        lineNumber = ""
        lineTitle = ""
        routeId = ""
        serviceNumber = ""
        boardingStation = nil
        exitStation = nil
        if switchingCity || !destinations.contains(where: { $0.id == destination }) {
            destination = store.destination(city)?.id ?? ""
        }
    }
    @ViewBuilder private var contextFields: some View {
        if allowedCities.count > 1 {
            Picker("City", selection: Binding(get: { city }, set: { next in
                requestChange(next, next == "belgrade" ? store.preferences.preferredMode : "bus")
            })) {
                ForEach(allowedCities, id: \.self) { Text(cityName($0)).tag($0) }
            }
        } else {
            LabeledContent("City", value: cityName(city))
        }
        if isBG {
            Picker("Mode", selection: Binding(get: { transportMode }, set: { requestChange(city, $0) })) {
                ForEach(transitModes, id: \.self) { Text(modeName($0)).tag($0) }
            }
        }
    }
    @ViewBuilder private var extraFields: some View {
        if isBG {
            TextField(fleet?.operatorId ?? "Operator (optional)", text: Binding(get: { operatorId }, set: {
                operatorId = $0
                savedVehicle = ""
            })).accessibilityLabel("Operator")
            if rail { TextField("Train service number (optional)", text: $serviceNumber) }
        }
    }

    @ViewBuilder private var collectionField: some View {
        if case .create = mode {
            if destinations.isEmpty {
                Button("Create a collection for " + cityName(city)) { creatingCollection = true }
                    .sheet(isPresented: $creatingCollection) {
                        JournalEditorSheet(mode: .create, onCreated: { id in
                            destination = id
                            creatingCollection = false
                        }, requiredCity: city)
                    }
            } else {
                ChoiceField(title: "Collection", choices: destinations.map { .journal($0) },
                            selectedID: destination) { destination = $0 }
            }
        }
    }
    @State private var lineNumber = ""
    @State private var lineTitle = ""
    // Only the editor tracks provenance. A saved value, including Unknown,
    // stays fixed until this field is explicitly reset or the context changes.
    private struct Detail {
        enum Origin: String {
            case saved = "saved on this entry"
            case history = "from your vehicle history"
            case personal = "personal preset"
            case manual = "your selection"
            case vehicle = "fleet vehicle match"
            case catalog = "model catalog"
            case rail = "BG Voz default"
            case missing = "no suggestion"
        }
        let value: String
        let origin: Origin
    }
    @State private var chosenModel: Detail?
    @State private var chosenSize: Detail?
    @State private var suggestions: [BusSuggestion] = []
    @State private var entryKind = "ride"
    @State private var deleting = false
    @State private var seeded = false
    @State private var startedAt: Date
    @State private var sightingDate: Date
    @State private var importedDate: String?
    @State private var sightingTime: String
    @State private var exitTime = ""
    @State private var exitNextDay = false
    @State private var boardingStation: IOSRideStationSelection?
    @State private var exitStation: IOSRideStationSelection?
    private var vehicleKey: String {
        vehicleIdentity(city: city, mode: transportMode, garage: garageNumber,
                        operatorId: operatorId.isEmpty ? (fleet?.operatorId ?? "") : operatorId,
                        vehicleId: savedVehicle.isEmpty ? (fleet?.vehicleId ?? "") : savedVehicle)
    }
    private var suggestion: BusSuggestion? {
        let key = vehicleKey
        guard !key.isEmpty else { return nil }
        return scopedSuggestions.first { $0.vehicleKey == key }
    }
    private var modelDetail: Detail {
        if let chosenModel { return chosenModel }
        if let model = suggestion?.model, !model.isEmpty { return Detail(value: model, origin: .history) }
        if let fleet { return Detail(value: fleet.model, origin: .vehicle) }
        if rail {
            let model = store.fleets[city]?.models.first { $0.mode == transportMode }?.name
            return Detail(value: model ?? "RVR 412/416", origin: .rail)
        }
        return Detail(value: "", origin: .missing)
    }
    private var busModel: String { modelDetail.value }
    private var sizeDetail: Detail {
        if let chosenSize { return chosenSize }
        let model = busModel
        if let history = suggestion, !history.size.isEmpty,
           chosenModel == nil || (!model.isEmpty && history.model.caseInsensitiveCompare(model) == .orderedSame) {
            return Detail(value: history.size, origin: .history)
        }
        let provider = operatorId.isEmpty ? (fleet?.operatorId ?? "") : operatorId
        let size = store.fleets[city]?.sizeFor(mode: transportMode, model: model, operatorId: provider) ?? ""
        if !size.isEmpty { return Detail(value: size, origin: .catalog) }
        if let fleet, !fleet.size.isEmpty, fleet.model.caseInsensitiveCompare(model) == .orderedSame {
            return Detail(value: fleet.size, origin: .vehicle)
        }
        return Detail(value: "", origin: .missing)
    }
    private var busSize: String { sizeDetail.value }

    private func detailSource(_ field: String, _ detail: Detail, fixed: Bool, reset: @escaping () -> Void) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(field + " · " + detail.origin.rawValue).font(.caption).foregroundStyle(AppTheme.textSoft)
            if fixed {
                Button(action: reset) {
                    Text("Reset " + field.lowercased() + " to suggestion")
                        .frame(minHeight: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.borderless)
                .accessibilityHint("Uses the latest suggestion or Unknown when none is available.")
            }
        }
    }

    private var earlierExit: Bool {
        guard let start = normalizedRideTime(sightingTime), !start.isEmpty,
              let end = normalizedRideTime(exitTime), !end.isEmpty else { return false }
        return end < start
    }

    @ViewBuilder private var durationPreview: some View {
        if let start = normalizedRideTime(sightingTime), !start.isEmpty,
           let end = normalizedRideTime(exitTime), !end.isEmpty {
            if end < start {
                Toggle("Exit next day", isOn: $exitNextDay)
            }
            if end < start && !exitNextDay {
                Text("Exit is earlier than boarding. Check the times or confirm a next-day exit to include this ride in time totals.")
                    .font(.caption)
            } else if end == start {
                Text("Boarding and exit times match. This ride won’t count toward time totals.")
                    .font(.caption)
            } else {
                let duration = TravelInsights.shared.durationLabel(boarding: start, exit: end, nextDay: end < start && exitNextDay)
                if !duration.isEmpty {
                    LabeledContent("Ride duration", value: duration)
                }
            }
        }
    }

    init(mode: EntryEditorMode, closing: Bool = false, prefillExit: IOSRideStationSelection? = nil,
         prefillLineNumber: String = "",
         prefillLineTitle: String = "", prefillStation: IOSRideStationSelection? = nil,
         prefillCity: String = "", prefillMode: String = "", prefillRoute: String = "") {
        _city = State(initialValue: prefillCity)
        _transportMode = State(initialValue: prefillMode)
        _routeId = State(initialValue: prefillRoute)
        self.mode = mode
        self.closing = closing
        self.prefillExit = prefillExit
        let capturedAt = Date.now
        _lineNumber = State(initialValue: prefillLineNumber)
        _lineTitle = State(initialValue: prefillLineTitle)
        _boardingStation = State(initialValue: prefillStation)
        _startedAt = State(initialValue: capturedAt)
        _sightingDate = State(initialValue: capturedAt)
        _sightingTime = State(initialValue: "")
    }

    private var recentVehicles: some View {
        let vehicles = scopedSuggestions
        let current = vehicleKey
        let number = garageNumber.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        let matches = vehicles.filter {
            $0.garageNumber.uppercased().hasPrefix(number) || $0.vehicleKey == current
        }
        let choices = vehicles.map { bus in
            let title = [bus.operatorId, bus.garageNumber].filter { !$0.isEmpty }.joined(separator: " ")
            let detail = [bus.model, bus.size, bus.lineNumber.isEmpty ? "" : "Line " + bus.lineNumber]
                .filter { !$0.isEmpty }.joined(separator: " · ")
            return PickerChoice(id: bus.vehicleKey, title: title, detail: detail, keywords: bus.vehicleId)
        }
        let matchingIDs = Set(matches.map { $0.vehicleKey })
        let ordered = number.isEmpty ? choices : choices.filter { matchingIDs.contains($0.id) }
            + choices.filter { !matchingIDs.contains($0.id) }
        return ChoiceField(title: "Recent vehicles", choices: ordered, selectedID: current,
                           compactChoices: true) { id in
            guard let bus = vehicles.first(where: { $0.vehicleKey == id }) else { return }
            garageNumber = bus.garageNumber
            operatorId = bus.operatorId
            savedVehicle = bus.vehicleId
        }
    }

    @ViewBuilder private var kindPicker: some View {
        Picker("Entry type", selection: $entryKind) {
            Text("Ride").tag("ride")
            Text("Sighting").tag("sighting")
            if case .edit = mode { Text("Unknown").tag("unknown") }
        }
        .adaptiveSegments()
    }

    @ViewBuilder private var numberFields: some View {
        TextField(rail ? "Train marking" : "Garage number", text: Binding(get: { garageNumber }, set: {
            garageNumber = isBG ? $0 : $0.normalizedGarageNumber
            savedVehicle = ""
        }))
            .font(.mono(17))
            .keyboardType(isBG ? .default : .numberPad)
            .autocorrectionDisabled()
        if let fleet { Text("Fleet match · " + fleet.operatorId + " · " + fleet.model).font(.caption) }
        if case .create = mode, !scopedSuggestions.isEmpty {
            recentVehicles
        }
        if let bus = suggestion, !bus.lineNumber.isEmpty, lineNumber != bus.lineNumber {
            Button("Use line " + bus.lineNumber) {
                lineNumber = bus.lineNumber
                lineTitle = bus.lineTitle
                routeId = bus.routeId
            }
        }
    }

    private var lineFields: some View {
        AdaptiveRow {
            TextField(rail ? "Corridor" : "Line number", text: Binding(get: { lineNumber }, set: { number in
                if !routeId.isEmpty || (!isBG && store.lineTitle(for: lineNumber) == lineTitle) { lineTitle = "" }
                routeId = ""
                lineNumber = number
            }))
            .textInputAutocapitalization(.characters)
            .autocorrectionDisabled()
            if isBG {
                Button { chooseLine = true } label: {
                    Text("Browse").frame(minWidth: 44, minHeight: 44)
                }
                .accessibilityLabel(rail ? "Choose a corridor" : "Choose a line")
                .sheet(isPresented: $chooseLine) {
                    BelgradeLinePicker(mode: transportMode, custom: store.preferences.lines) { line in
                        lineNumber = line.number
                        lineTitle = line.title
                        routeId = line.routeId
                    }
                }
            } else {
                Menu("Browse") {
                    ForEach(store.lineOptions, id: \.self) { option in
                        Button(option.number + " · " + option.title) {
                            lineNumber = option.number
                            lineTitle = option.title
                        }
                    }
                }
                .accessibilityLabel("Choose a line")
                .frame(minHeight: 44)
            }
        }
        .buttonStyle(.borderless)
    }

    private var modelFields: some View {
        Group {
            Picker("Make / model", selection: Binding(get: { busModel }, set: { value in
                let personal = store.personalModels(city: city).contains { $0.caseInsensitiveCompare(value) == .orderedSame }
                chosenModel = Detail(value: value, origin: personal ? .personal : .manual)
            })) {
                Text("Unknown").tag("")
                if !busModel.isEmpty && !models.contains(busModel) {
                    Text(busModel).tag(busModel)
                }
                ForEach(models, id: \.self) { model in Text(model).tag(model) }
            }
            detailSource("Model", modelDetail, fixed: chosenModel != nil) { chosenModel = nil }
            if !rail && transportMode != "tram" {
                Picker("Size", selection: Binding(get: { busSize }, set: { chosenSize = Detail(value: $0, origin: .manual) })) {
                    Text("Unknown").tag("")
                    ForEach(sizes, id: \.self) { Text($0).tag($0) }
                }
                detailSource("Size", sizeDetail, fixed: chosenSize != nil) { chosenSize = nil }
            }
        }
    }

    private var optionalFields: some View {
        Section("Entry details") {
            TextField("Line name", text: $lineTitle)
            extraFields
            Button("Add a personal model") {
                newModel = ""
                modelError = ""
                addingModel = true
            }.alert("Add model for " + cityName(city), isPresented: $addingModel) {
                TextField("Model name", text: $newModel)
                Button("Cancel", role: .cancel) {}
                Button("Add") {
                    modelError = store.addBusModel(newModel, city: city) ?? ""
                    if modelError.isEmpty {
                        chosenModel = Detail(value: newModel.trimmingCharacters(in: .whitespacesAndNewlines), origin: .personal)
                    }
                }
            } message: {
                Text("This saves a personal preset even if you cancel this entry.")
            }
            if !modelError.isEmpty { Text(modelError).font(.caption).foregroundStyle(AppTheme.warning) }
        }
        .listRowBackground(AppTheme.surface)
    }

    @ViewBuilder private var dateField: some View {
        if let importedDate {
            LabeledContent("Imported date", value: importedDate.isEmpty ? "Unknown" : importedDate)
            Button("Replace date") { self.importedDate = nil }
        } else {
            DatePicker("Date", selection: $sightingDate, displayedComponents: .date)
                .datePickerStyle(.compact)
        }
    }

    private var boardingField: some View {
        IOSStationField(
            endpoint: entryKind == "sighting" ? .sighting : .boarding,
            networkId: city, transportMode: transportMode, lineNumber: lineNumber,
            otherStation: entryKind == "sighting" ? nil : exitStation, selection: $boardingStation
        )
    }

    private var exitField: some View {
        IOSStationField(endpoint: .exit, networkId: city, transportMode: transportMode,
                        lineNumber: lineNumber, otherStation: boardingStation, selection: $exitStation)
    }

    private var canKeepOpen: Bool {
        guard entryKind == "ride", let start = normalizedRideTime(sightingTime), !start.isEmpty,
              normalizedRideTime(exitTime) == "", exitStation == nil else { return false }
        switch mode {
        case .create:
            return Calendar.current.isDate(sightingDate, inSameDayAs: startedAt)
        case let .edit(_, original):
            // Never turn a historic entry into an open ride just because its exit was blank.
            return original.isOpen
        }
    }

    @ViewBuilder private var startFields: some View {
        if canKeepOpen {
            Section {
                Toggle("Keep log open", isOn: $keepOpen)
            } footer: {
                Text(keepOpen ? "Boarded at " + sightingTime + ". Close this log when you get off."
                    : "Save this ride without an exit time or reminder.")
            }
            .listRowBackground(AppTheme.surface)
        }
        // Only mount NearbyStations after the rider asks for stops. Its task requests location.
        if case .create = mode, seeded,
           detailLevel != .minimum || showTrip || boardingStation != nil {
            Section(entryKind == "sighting" ? "Seen at" : "Boarding station") {
                if boardingStation == nil {
                    NearbyStations(networkId: city, transportMode: transportMode,
                                   lineNumber: lineNumber, selection: $boardingStation)
                }
                boardingField
            }
            .listRowBackground(AppTheme.surface)
        }
    }

    @ViewBuilder private var closingFields: some View {
        if case let .edit(_, entry) = mode, seeded {
            Section(entry.rideTitle) {
                Text(entry.sightingLabel).font(.subheadline)
                if let stop = entry.boardingStation { Text(stop.label).font(.caption) }
                rideTimeField("Exit time", value: $exitTime)
                durationPreview
                if !Calendar.current.isDateInToday(sightingDate) && !(Calendar.current.isDateInYesterday(sightingDate) && earlierExit) {
                    Text("Check the exit time. Ride durations support trips shorter than 24 hours.")
                        .font(.caption).foregroundStyle(AppTheme.warning)
                }
            }
            .listRowBackground(AppTheme.surface)
            Section("Exit station") {
                if exitStation == nil {
                    NearbyStations(networkId: city, transportMode: transportMode,
                                   lineNumber: lineNumber, selection: $exitStation)
                }
                exitField
            }
            .listRowBackground(AppTheme.surface)
        }
    }

    private var tripFields: some View {
        Section(entryKind == "sighting" ? "Time and station" : "Times and stations") {
            rideTimeField(entryKind == "ride" ? "Boarding time" : "Time seen", value: $sightingTime)
            if entryKind != "sighting" || !exitTime.isEmpty || exitStation != nil {
                rideTimeField("Exit time", value: $exitTime)
                if entryKind == "ride" { durationPreview }
            }
            if case .edit = mode { boardingField }
            if entryKind != "sighting" || exitStation != nil { exitField }
            if boardingStation != nil || exitStation != nil {
                Text("Stations are kept when you change the line. Check the selected route or use All stations for detours.").font(.caption)
            }
            if let board = boardingStation, let exit = exitStation,
               board.routeVariantId != nil, board.routeVariantId == exit.routeVariantId,
               board.catalogVersion == exit.catalogVersion,
               let start = board.sequence, let end = exit.sequence, end < start {
                Text("Exit appears before boarding in the unverified route order. Save to keep this order for a diversion or data error.").font(.caption)
            }
        }
        .listRowBackground(AppTheme.surface)
    }

    private var hasIdentifier: Bool {
        if !garageNumber.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ||
            !lineNumber.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return true }
        if case let .edit(_, entry) = mode, rail, entry.mode == "bg_voz",
           entry.garageNumber.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
           entry.lineNumber.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { return true }
        return false
    }

    private var lengthError: String? {
        if garageNumber.utf16.count > 50 { return "Use up to 50 characters for the vehicle number." }
        if operatorId.utf16.count > 200 { return "Use up to 200 characters for the operator." }
        if serviceNumber.utf16.count > 200 { return "Use up to 200 characters for the service number." }
        return IOSLineOption(number: lineNumber, title: lineTitle).lengthError
    }

    private var canSave: Bool {
        if closing { return seeded && normalizedRideTime(exitTime)?.isEmpty == false }
        return seeded && !destination.isEmpty && hasIdentifier && lengthError == nil &&
            normalizedRideTime(sightingTime) != nil && normalizedRideTime(exitTime) != nil
    }

    private var primaryFields: some View {
        Section {
            kindPicker
            if showNumber { numberFields }
            lineFields
            if !showNumber {
                Button(rail ? "Add train marking" : "Add garage number") { showNumber = true }
            }
        } header: {
            Text(detailLevel.title + " · " + cityName(city) + " · " + modeName(transportMode))
        } footer: {
            if let lengthError {
                Text(lengthError)
            } else if !hasIdentifier {
                Text(rail ? "Enter a corridor or train marking to save." : "Enter a line or garage number to save.")
            } else if destination.isEmpty {
                Text("Create a collection below to save this entry.")
            }
        }
        .listRowBackground(AppTheme.surface)
    }

    @ViewBuilder private var editorFields: some View {
        primaryFields
        Section { modelFields }
            .listRowBackground(AppTheme.surface)
        startFields
        if showTrip {
            tripFields
        } else {
            Section {
                Button { showTrip = true } label: {
                    Label(entryKind == "sighting" ? "Time and stop" : "Times and stops", systemImage: "clock")
                }
            }
            .listRowBackground(AppTheme.surface)
        }
        Section {
            contextFields
            collectionField
            if showTrip { dateField }
        }
        .listRowBackground(AppTheme.surface)
        if detailLevel != .minimum || showTrip { optionalFields }

        if case let .edit(journalID, entry) = mode {
            Section {
                let deleteLabel = entry.entryKind == "sighting" ? "Delete sighting" : "Delete entry"
                Button(deleteLabel, role: .destructive) { deleting = true }
                    .confirmationDialog(deleteLabel + "?", isPresented: $deleting, titleVisibility: .visible) {
                        Button(deleteLabel, role: .destructive) {
                            finish(store.deleteEntry(journalID: journalID, original: entry))
                        }
                    }
            }
            .listRowBackground(AppTheme.surface)
        }
    }

    var body: some View {
        NavigationStack {
            Form {
                if closing { closingFields }
                else { editorFields }
            }
            .scrollContentBackground(.hidden)
            .scrollDismissesKeyboard(.interactively)
            .background(AppBackground())
            .tint(AppTheme.primaryLight)
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button(saveLabel) {
                        reviewSave()
                    }
                    .disabled(!canSave)
                }
            }
            .alert(item: $pendingChange) { change in
                Alert(title: Text("Switch city or mode?"), message: Text("This clears vehicle, line and station details. Your date and times stay."),
                      primaryButton: .destructive(Text("Switch")) { apply(change) }, secondaryButton: .cancel())
            }
            .alert("Couldn’t save entry", isPresented: Binding(get: { saveError != nil }, set: { if !$0 { saveError = nil } })) {
                Button("OK", role: .cancel) { saveError = nil }
            } message: {
                Text(saveError ?? "")
            }
            .confirmationDialog("A ride is in progress", isPresented: $reviewingTransfer, titleVisibility: .visible) {
                ForEach(eligibleTransfers) { target in
                    Button("Transfer from " + target.entry.rideTitle + " · " + target.entry.sightingLabel) {
                        save(transferring: target)
                    }
                }
                Button(transferOptions.count == 1 ? "Keep both open" : "Keep all open") { save() }
                Button("Back", role: .cancel) {}
            } message: {
                if eligibleTransfers.count < transferOptions.count {
                    Text("Transfer is available for rides started at or before " + sightingTime + " today. Close overnight rides separately and confirm Exit next day.")
                } else {
                    Text("Transfer closes the selected ride at " + sightingTime + " without adding an exit stop.")
                }
            }
            .confirmationDialog("Change this open ride to a sighting?", isPresented: $convertingOpenRide, titleVisibility: .visible) {
                Button("Save sighting", role: .destructive) { save() }
                Button("Back", role: .cancel) {}
            } message: {
                Text("The ride will no longer appear in rides in progress or count toward time on board.")
            }
            .onAppear(perform: seedIfNeeded)
            .onChange(of: earlierExit) { earlier in
                if !earlier { exitNextDay = false }
            }
        }
    }

    private func rideTimeField(_ title: String, value: Binding<String>) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title).font(.caption).foregroundStyle(AppTheme.textMuted)
            TextField("HH:mm:ss", text: value)
                .accessibilityLabel(title)
                .accessibilityHint("Enter hours and minutes, with optional seconds.")
                .keyboardType(.numbersAndPunctuation)
                .autocorrectionDisabled()
            AdaptiveRow(spacing: 6) {
                if !value.wrappedValue.isEmpty, normalizedRideTime(value.wrappedValue) != nil {
                    DatePicker(title, selection: clockBinding(value), displayedComponents: .hourAndMinute)
                        .environment(\.timeZone, TimeZone(secondsFromGMT: 0)!)
                        .labelsHidden()
                        .datePickerStyle(.compact)
                        .fixedSize()
                }
                Button { value.wrappedValue = currentRideTime() } label: {
                    Text("Now").frame(minWidth: 44, minHeight: 44)
                }.buttonStyle(.borderless).accessibilityLabel("Set " + title.lowercased() + " to now")
                if !value.wrappedValue.isEmpty {
                    Button { value.wrappedValue = "" } label: {
                        Text("Clear").frame(minWidth: 44, minHeight: 44)
                    }.buttonStyle(.borderless).accessibilityLabel("Clear " + title.lowercased())
                }
            }
            Text(normalizedRideTime(value.wrappedValue) == nil ? "Enter HH:mm or HH:mm:ss (00:00–23:59:59)."
                : closing ? "Enter an exit time to close this log." : "Leave blank if unknown.")
                .font(.caption)
                .foregroundStyle(AppTheme.textMuted)
        }
    }

    // Map date-free clock components onto a fixed reference day, without a DST conversion.
    private func clockBinding(_ value: Binding<String>) -> Binding<Date> {
        Binding(get: {
            let fields = (normalizedRideTime(value.wrappedValue) ?? "").split(separator: ":").compactMap { Int($0) }
            let seconds = fields.count >= 2 ? fields[0] * 3600 + fields[1] * 60 : 0
            return Date(timeIntervalSinceReferenceDate: TimeInterval(seconds))
        }, set: { selected in
            var calendar = Calendar(identifier: .gregorian)
            calendar.timeZone = TimeZone(secondsFromGMT: 0)!
            value.wrappedValue = String(format: "%02d:%02d", calendar.component(.hour, from: selected), calendar.component(.minute, from: selected))
        })
    }

    private var title: String {
        if closing { return "Close log" }
        switch mode {
        case .create: return "Log entry"
        case .edit: return "Edit entry"
        }
    }

    private var saveLabel: String {
        if closing { return "Save exit" }
        switch mode {
        case .create: return keepOpen && canKeepOpen ? "Start ride" : "Save"
        case .edit: return "Save"
        }
    }

    private func seedIfNeeded() {
        guard !seeded else { return }
        seeded = true
        detailLevel = store.preferences.detailLevel
        if !closing { suggestions = store.busSuggestions }
        if case let .create(id) = mode {
            sightingTime = currentRideTime(sightingDate)
            let journal = store.journals.first { $0.id == id }
            if city.isEmpty {
                if let journal, !journal.networkId.isEmpty { city = journal.networkId }
                else { city = store.activeCity }
            }
            if transportMode.isEmpty {
                transportMode = isBG ? (store.modeScope.isEmpty ? store.preferences.preferredMode : store.modeScope) : "bus"
            }
            if rail { operatorId = "Srbijavoz" }
            if let journal, journal.accepts(city) { destination = journal.id }
            else { destination = store.destination(city)?.id ?? "" }
        }
        if case let .edit(id, entry) = mode {
            destination = id
            city = entry.networkId
            transportMode = entry.mode
            operatorId = entry.operatorId
            savedVehicle = entry.vehicleId
            serviceNumber = entry.serviceNumber
            routeId = entry.routeId
            garageNumber = entry.garageNumber
            lineNumber = entry.lineNumber
            lineTitle = entry.lineTitle
            chosenModel = Detail(value: entry.busModel, origin: .saved)
            chosenSize = Detail(value: entry.busSize, origin: .saved)
            entryKind = entry.entryKind
            // Keep legacy dates verbatim until the user explicitly selects a replacement.
            let formatter = ISO8601DateFormatter.entryDateFormatter
            let prefix = String(entry.dateOfSighting.prefix(10))
            if let day = formatter.date(from: prefix), formatter.string(from: day) == prefix {
                sightingDate = day
                if entry.dateOfSighting != prefix { importedDate = entry.dateOfSighting }
            } else {
                importedDate = entry.dateOfSighting
            }
            sightingTime = entry.timeOfSighting
            exitTime = entry.exitTime
            exitNextDay = entry.exitNextDay && earlierExit
            boardingStation = entry.boardingStation
            exitStation = entry.exitStation
            if closing {
                exitStation = prefillExit ?? entry.exitStation
                let now = Date.now
                exitTime = currentRideTime(now)
                exitNextDay = false
            }
        }
        showNumber = detailLevel != .minimum || !garageNumber.isEmpty || !savedVehicle.isEmpty
        showTrip = detailLevel == .detailed
        if case .edit = mode {
            showTrip = showTrip || detailLevel == .recommended ||
                boardingStation != nil || exitStation != nil || !exitTime.isEmpty
        }
    }

    private var eligibleTransfers: [EntryEditTarget] {
        let day = ISO8601DateFormatter.entryDateFormatter.string(from: sightingDate)
        return transferOptions.filter { $0.entry.canTransfer(on: day, at: sightingTime) }
    }

    private func reviewSave() {
        if case .create = mode, keepOpen, canKeepOpen {
            let options = store.openRides
            if !options.isEmpty {
                transferOptions = options
                reviewingTransfer = true
                return
            }
        }
        if case let .edit(_, entry) = mode, !closing, entry.isOpen, entryKind == "sighting" {
            convertingOpenRide = true
            return
        }
        save()
    }

    private func save(transferring target: EntryEditTarget? = nil) {
        guard canSave, let normalizedExit = normalizedRideTime(exitTime) else { return }
        if closing, case let .edit(journalID, original) = mode {
            var closed = original
            closed.isOpen = false
            closed.exitTime = normalizedExit
            closed.exitNextDay = earlierExit && exitNextDay
            closed.exitStation = exitStation
            finish(store.updateEntry(journalID: journalID, original: original, entry: closed))
            return
        }
        guard let timeOfSighting = normalizedRideTime(sightingTime) else { return }
        let dateOfSighting = importedDate ?? ISO8601DateFormatter.entryDateFormatter.string(from: sightingDate)
        let selected = isBG ? IOSBelgradeLines.all.first {
            $0.mode == transportMode && $0.number.caseInsensitiveCompare(lineNumber) == .orderedSame
        } : nil
        let garage = garageNumber.trimmingCharacters(in: .whitespacesAndNewlines)
        let provider = operatorId.trimmingCharacters(in: .whitespacesAndNewlines)
        var entry = IOSJournalEntry(
            networkId: city, mode: transportMode,
            operatorId: provider.isEmpty ? fleet?.operatorId ?? "" : provider,
            vehicleId: savedVehicle.isEmpty ? fleet?.vehicleId ?? "" : savedVehicle,
            routeId: routeId.isEmpty ? selected?.routeId ?? "" : routeId, serviceNumber: serviceNumber,
            garageNumber: garage, entryKind: entryKind, lineNumber: lineNumber,
            lineTitle: lineTitle.isEmpty ? selected?.title ?? "" : lineTitle,
            busModel: busModel, busSize: busSize, dateOfSighting: dateOfSighting,
            timeOfSighting: timeOfSighting, exitTime: normalizedExit, exitNextDay: earlierExit && exitNextDay,
            isOpen: keepOpen && canKeepOpen, boardingStation: boardingStation, exitStation: exitStation
        )
        let saved: Bool
        switch mode {
        case .create:
            saved = store.addEntry(to: destination, entry: entry, transferring: target)
        case let .edit(journalID, original):
            entry.id = original.id
            // Editing one field must not complete unrelated blanks from a newer
            // catalog or change the precision of an imported clock.
            if city == original.networkId && transportMode == original.mode {
                if operatorId == original.operatorId && garageNumber == original.garageNumber &&
                    savedVehicle == original.vehicleId {
                    entry.operatorId = original.operatorId
                    entry.vehicleId = original.vehicleId
                    entry.garageNumber = original.garageNumber
                }
                if lineNumber == original.lineNumber && routeId == original.routeId {
                    entry.routeId = original.routeId
                    entry.lineTitle = lineTitle
                }
            }
            if sightingTime == original.timeOfSighting { entry.timeOfSighting = sightingTime }
            if exitTime == original.exitTime { entry.exitTime = exitTime }
            saved = store.updateEntry(journalID: journalID, original: original, entry: entry)
        }
        finish(saved)
    }

    private func finish(_ saved: Bool) {
        if saved {
            dismiss()
        } else {
            saveError = store.loadError ?? "Check this entry and try again."
            store.loadError = nil
        }
    }
}


enum StationPickerMode: String, Identifiable {
    case map, list
    var id: String { rawValue }
}

private struct IOSStationField: View {
    let endpoint: StationMapRequest.Endpoint
    let networkId: String
    let transportMode: String
    let lineNumber: String
    let otherStation: IOSRideStationSelection?
    @Binding var selection: IOSRideStationSelection?
    @State private var showing: StationPickerMode?
    @State private var opener: StationPickerMode = .map
    @AccessibilityFocusState private var focusStation: StationPickerMode?

    private func open(_ mode: StationPickerMode) {
        opener = mode
        showing = mode
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Button { open(.map) } label: {
                Label {
                    VStack(alignment: .leading, spacing: 3) {
                        Text(endpoint.title).font(.caption).foregroundStyle(.secondary)
                        Text(selection?.label ?? "Choose on map").multilineTextAlignment(.leading)
                        if let sequence = selection?.sequence {
                            Text("Route stop \(sequence + 1)").font(.caption).foregroundStyle(.secondary)
                        }
                    }
                } icon: {
                    Image(systemName: "map")
                }.frame(minHeight: 44)
            }
            .accessibilityHint("Opens the station map.")
            .accessibilityFocused($focusStation, equals: .map)
            AdaptiveRow {
                Button { open(.list) } label: {
                    Text("Search list").frame(minHeight: 44)
                }.accessibilityLabel("Search stations for " + endpoint.title)
                    .accessibilityValue(selection?.label ?? "No station selected")
                    .accessibilityFocused($focusStation, equals: .list)
                if selection != nil {
                    Spacer()
                    Button {
                        selection = nil
                        focusStation = .map
                    } label: {
                        Text("Clear").frame(minWidth: 44, minHeight: 44)
                    }.accessibilityLabel("Clear " + endpoint.title)
                }
            }
            .font(.subheadline)
        }
        .buttonStyle(.borderless)
        .sheet(item: $showing, onDismiss: { focusStation = opener }) { initialMode in
            IOSStationPicker(
                request: StationMapRequest(
                    networkId: networkId, transportMode: transportMode, lineNumber: lineNumber, endpoint: endpoint,
                    value: selection, preferredVariantId: otherStation?.routeVariantId,
                    boardingStation: endpoint == .exit ? otherStation : nil
                ),
                initialMode: initialMode,
                onSelect: { station in
                    selection = station
                    showing = nil
                }
            )
            .presentationDetents([.large])
        }
    }
}

struct IOSStationPicker: View {
    @Environment(\.dismiss) private var dismiss
    let request: StationMapRequest
    let onSelect: (IOSRideStationSelection) -> Void
    @State private var mode: StationPickerMode
    @State private var mapFailed = false

    init(request: StationMapRequest, initialMode: StationPickerMode, onSelect: @escaping (IOSRideStationSelection) -> Void) {
        self.request = request
        self.onSelect = onSelect
        _mode = State(initialValue: initialMode)
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                Picker("Station search", selection: $mode) {
                    Text("Map").tag(StationPickerMode.map)
                    Text("List").tag(StationPickerMode.list)
                }
                .adaptiveSegments()
                .padding(.horizontal)
                .padding(.bottom, 6)

                if mode == .map {
                    StationPickerMap(request: request, onSelect: onSelect) {
                        mapFailed = true
                        mode = .list
                    }
                } else {
                    if mapFailed {
                        Text("Map unavailable. Choose a station from the list.")
                            .font(.caption).foregroundStyle(AppTheme.warning)
                    }
                    IOSStationList(request: request, onSelect: onSelect)
                }
            }
            .navigationTitle(request.endpoint.title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
        }
    }
}

private struct IOSStationList: View {
    let request: StationMapRequest
    let onSelect: (IOSRideStationSelection) -> Void
    @State private var catalog: IOSStationCatalog?
    @State private var query = ""
    @State private var variantID = ""
    @State private var status = "Loading stations…"
    @State private var attempt = 0
    @State private var directions: [PickerChoice] = []
    @State private var lineHints: [String: [String]] = [:]

    private func updateRoutes(chooseInitial: Bool) {
        guard let catalog else { return }
        let number = request.lineNumber.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        let routes = catalog.routes.filter { ($0.mode ?? "bus") == request.transportMode }
        // Match exact codes first. Only Novi Sad uses directional suffixes on the base line.
        let exact = routes.filter { $0.displayNumber.uppercased() == number }
        var matches = exact
        if request.networkId == "novi_sad", exact.isEmpty, !number.isEmpty {
            matches = routes.filter { route in
                let groups = route.groups ?? (route.groupIds ?? []).map {
                    $0.replacingOccurrences(of: "jgsp:group:", with: "").trimmingCharacters(in: CharacterSet(charactersIn: ".*"))
                }
                return groups.contains { $0.uppercased() == number }
            }
            if matches.isEmpty && number.allSatisfy({ $0.isNumber }) {
                matches = routes.filter { String($0.displayNumber.prefix { $0.isNumber }) == number }
            }
        }
        let preferred = Set(matches.flatMap(\.variantIds))
        let variants = Dictionary(uniqueKeysWithValues: catalog.routeVariants.map { ($0.id, $0) })
        let names = Dictionary(uniqueKeysWithValues: catalog.stations.map { ($0.id, $0.name) })
        var options = [PickerChoice(id: "", title: "All stations")]
        if !number.isEmpty {
            options.insert(PickerChoice(id: "line", title: "On line " + number), at: 0)
        }
        var hints = [String: [String]]()
        let matchingRoutes = Set(matches.map(\.id))
        for route in matches + routes.filter({ !matchingRoutes.contains($0.id) }) {
            for (index, id) in route.variantIds.enumerated() {
                guard let variant = variants[id], !variant.stops.isEmpty else { continue }
                var detail = route.name
                if variant.hasProviderOrder(in: catalog.networkId, mode: route.mode),
                   let first = variant.stops.first, let last = variant.stops.last,
                   let from = names[first.stationId], let to = names[last.stationId], from != to {
                    detail = from + " → " + to
                }
                let suffix = route.variantIds.count > 1 ? " · Direction \(index + 1)" : ""
                options.append(PickerChoice(id: id, title: route.displayNumber + suffix,
                                            detail: detail, keywords: stationSearchText(detail)))
                if preferred.contains(id) {
                    let context = route.displayNumber + " · " + detail
                    for stop in variant.stops where hints[stop.stationId]?.contains(context) != true {
                        hints[stop.stationId, default: []].append(context)
                    }
                }
            }
        }
        directions = options
        lineHints = hints
        let ids = Set(options.map(\.id))
        if !ids.contains(variantID) { variantID = "" }
        guard chooseInitial else { return }
        if let saved = request.value?.routeVariantId, ids.contains(saved),
           number.isEmpty || preferred.contains(saved) {
            variantID = saved
        } else if let other = request.preferredVariantId, ids.contains(other),
                  number.isEmpty || preferred.contains(other) {
            variantID = other
        } else if request.value == nil, exact.count == 1, preferred.count == 1,
                  let only = preferred.first, ids.contains(only) {
            variantID = only
        } else if !number.isEmpty {
            variantID = "line"
        }
    }

    private func rows(_ choices: [IOSStationChoice]) -> some View {
        ForEach(choices) { choice in
            Button { onSelect(choice.selection) } label: {
                VStack(alignment: .leading, spacing: 3) {
                    Text(choice.station.name)
                    if variantID == "line", let contexts = lineHints[choice.station.id] {
                        Text(contexts.joined(separator: "\n")).font(.caption)
                    }
                    let visit = choice.selection.sequence.map { "Route stop \($0 + 1)" }
                    Text([visit, choice.station.detail].compactMap { $0 }.joined(separator: " · "))
                        .font(.caption).foregroundStyle(.secondary)
                }
                .multilineTextAlignment(.leading)
                .frame(minHeight: 44)
            }
        }
    }

    @ViewBuilder private func results(_ catalog: IOSStationCatalog) -> some View {
        let all = catalog.choices(query: query, variantID: variantID)
        let choices = variantID == "line" ? all.filter { lineHints[$0.station.id] != nil } : all
        if choices.isEmpty {
            Text("No matching stations. Try All stations.")
        } else if let start = catalog.boardingIndex(request.boardingStation, variantID: variantID,
                                                    mode: request.transportMode, line: request.lineNumber) {
            let later = choices.filter { ($0.selection.sequence ?? -1) > start }
            let earlier = choices.filter { ($0.selection.sequence ?? -1) <= start }
            if !later.isEmpty { Section("After boarding") { rows(later) } }
            if !earlier.isEmpty { Section("Boarding and earlier stops") { rows(earlier) } }
        } else {
            rows(choices)
        }
    }

    var body: some View {
        List {
            if !directions.isEmpty {
                ChoiceField(title: "Route and direction", choices: directions, selectedID: variantID) { variantID = $0 }
            }
            Text(request.networkId == "belgrade" ? "Choose a direction to see stop order. Some stops are approximate."
                : "Platform matches and route order are unverified. Choose a route for stop occurrences.").font(.caption)
            if !status.isEmpty {
                Text(status).font(.caption)
                Button("Refresh stations") { attempt += 1 }
            }
            if let catalog { results(catalog) }
        }
        .searchable(text: $query, prompt: "Search name or code")
        .task(id: attempt) { await load() }
    }

    @MainActor private func load() async {
        status = "Loading stations…"
        let repository = IOSCloudSyncService.shared.catalog
        if let raw = repository.cachedJsonFor(networkId: request.networkId), let data = raw.data(using: .utf8) {
            catalog = try? IOSStationCatalog.decode(data, networkId: request.networkId)
        }
        if catalog == nil,
           let url = Bundle.main.url(forResource: "stations", withExtension: "json", subdirectory: request.networkId == "belgrade" ? "network/belgrade" : "network"),
           let data = try? Data(contentsOf: url) {
            catalog = try? IOSStationCatalog.decode(data, networkId: request.networkId)
        }
        updateRoutes(chooseInitial: attempt == 0)
        do {
            let raw = try await repository.refreshJsonFor(networkId: request.networkId)
            guard !Task.isCancelled else { return }
            let initial = catalog == nil
            catalog = try IOSStationCatalog.decode(Data(raw.utf8), networkId: request.networkId)
            updateRoutes(chooseInitial: initial)
            status = ""
        } catch {
            guard !Task.isCancelled else { return }
            status = catalog == nil ? "Stations unavailable. You can still save your entry." : "Using offline stations."
        }
    }
}

private struct BelgradeLinePicker: View {
    @Environment(\.dismiss) private var dismiss
    let mode: String
    let custom: [IOSLineOption]
    let select: (IOSBelgradeLines.Line) -> Void
    @State private var query = ""

    var body: some View {
        let all = IOSBelgradeLines.all.filter { $0.mode == mode }
        let needle = stationSearchText(query)
        let matches = all.filter { needle.isEmpty || stationSearchText($0.number + " " + $0.title).contains(needle) }
        NavigationStack {
            List {
                ForEach(custom, id: \.self) { line in
                    Button(line.number + " · " + line.title) {
                        select(.init(number: line.number, title: line.title, routeId: "", mode: mode))
                        dismiss()
                    }
                }
                ForEach(matches) { line in
                    Button(line.number + " · " + line.title) { select(line); dismiss() }
                }
            }
            .navigationTitle(modeName(mode))
            .searchable(text: $query, prompt: "Number or destination")
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
        }
    }
}
