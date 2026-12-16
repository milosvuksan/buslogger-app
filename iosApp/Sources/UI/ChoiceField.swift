import SwiftUI

struct PickerChoice: Identifiable {
    let id: String
    let title: String
    var detail = ""
    var count: Int? = nil
    var keywords = ""

    static func journal(_ journal: IOSJournal, showCount: Bool = false) -> Self {
        Self(id: journal.id, title: journal.name, detail: journal.networkId.isEmpty ? "Mixed collection" : cityName(journal.networkId),
             count: showCount ? journal.entries.count : nil)
    }

    var subtitle: String {
        let amount = count.map { "\($0) " + ($0 == 1 ? "entry" : "entries") } ?? ""
        return [detail, amount].filter { !$0.isEmpty }.joined(separator: " · ")
    }
}

/// Keep all short choices in view. If they cannot fit, show the selected
/// value in full and open a searchable list with the same stable identifiers.
struct ChoiceField: View {
    let title: String
    let choices: [PickerChoice]
    let selectedID: String?
    var compactChoices = false
    let select: (String) -> Void

    @Environment(\.dynamicTypeSize) private var typeSize
    @Environment(\.accessibilityVoiceOverEnabled) private var voiceOver
    @State private var showing = false
    @AccessibilityFocusState private var returnFocus: Bool
    private var selected: PickerChoice? { choices.first { $0.id == selectedID } }
    private var canShowPills: Bool {
        guard compactChoices, choices.count <= 4, !typeSize.isAccessibilitySize, !voiceOver else { return false }
        // Pills omit the city. Keep the subtitle visible for repeated names.
        return Set(choices.map { $0.title.lowercased() }).count == choices.count
    }

    var body: some View {
        Group {
            if canShowPills {
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 8) {
                        ForEach(choices) { choice in
                            Pill(text: choice.title, selected: choice.id == selectedID, count: choice.count) {
                                select(choice.id)
                            }
                            .accessibilityLabel(title + ", " + choice.title)
                            .accessibilityValue(choice.subtitle)
                        }
                    }.fixedSize(horizontal: true, vertical: false)
                    openList
                }
            } else {
                openList
            }
        }
        .sheet(isPresented: $showing, onDismiss: {
            returnFocus = true
        }) {
            ChoiceList(title: title, choices: choices, selectedID: selectedID) { id in
                select(id)
                showing = false
            }
        }
    }

    private var openList: some View {
        Button { showing = true } label: {
            HStack(spacing: 10) {
                VStack(alignment: .leading, spacing: 3) {
                    Text(title).font(.caption).foregroundStyle(AppTheme.textSoft)
                    Text(selected?.title ?? "Search \(choices.count) choices")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(AppTheme.text)
                        .fixedSize(horizontal: false, vertical: true)
                    if let subtitle = selected?.subtitle, !subtitle.isEmpty {
                        Text(subtitle)
                            .font(.caption).foregroundStyle(AppTheme.textSoft)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }
                .multilineTextAlignment(.leading)
                Spacer(minLength: 0)
                Image(systemName: "magnifyingglass").accessibilityHidden(true)
            }
            .padding(.vertical, 6)
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.borderless)
        .accessibilityLabel(title)
        .accessibilityValue([selected?.title, selected?.subtitle].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: ", "))
        .accessibilityHint("Opens a searchable list with \(choices.count) choices.")
        .accessibilityFocused($returnFocus)
    }
}

private struct ChoiceList: View {
    let title: String
    let choices: [PickerChoice]
    let selectedID: String?
    let select: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var query = ""
    @AccessibilityFocusState private var focusedID: String?

    private var matches: [PickerChoice] {
        let terms = query.split(whereSeparator: { $0.isWhitespace })
        guard !terms.isEmpty else { return choices }
        return choices.filter { choice in
            let text = [choice.title, choice.subtitle, choice.keywords].joined(separator: " ")
            return terms.allSatisfy { text.localizedStandardContains(String($0)) }
        }
    }

    var body: some View {
        let results = matches
        NavigationStack {
            ScrollViewReader { reader in
                List {
                    if results.isEmpty {
                        Text("No matches. Try a shorter search.").foregroundStyle(.secondary)
                    }
                    ForEach(results) { choice in
                        Button {
                            select(choice.id)
                        } label: {
                            HStack {
                                VStack(alignment: .leading, spacing: 3) {
                                    Text(choice.title).foregroundStyle(AppTheme.text)
                                    if !choice.subtitle.isEmpty {
                                        Text(choice.subtitle).font(.caption).foregroundStyle(AppTheme.textSoft)
                                    }
                                }
                                .fixedSize(horizontal: false, vertical: true)
                                .multilineTextAlignment(.leading)
                                Spacer(minLength: 4)
                                if choice.id == selectedID {
                                    Image(systemName: "checkmark").accessibilityHidden(true)
                                }
                            }
                            .frame(minHeight: 44)
                            .contentShape(Rectangle())
                        }
                        .id(choice.id)
                        .accessibilityAddTraits(choice.id == selectedID ? .isSelected : [])
                        .accessibilityFocused($focusedID, equals: choice.id)
                    }
                }
                .task {
                    guard let selectedID, results.contains(where: { $0.id == selectedID }) else { return }
                    reader.scrollTo(selectedID, anchor: .center)
                    await Task.yield()
                    if !Task.isCancelled && query.isEmpty { focusedID = selectedID }
                }
                .onChange(of: query) { value in
                    if value.isEmpty, let selectedID { reader.scrollTo(selectedID, anchor: .center) }
                    else if let first = results.first { reader.scrollTo(first.id, anchor: .top) }
                }
            }
            .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: "Search")
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            }
        }
    }
}
