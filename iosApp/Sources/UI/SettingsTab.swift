import SwiftUI

struct SettingsTab: View {
    @EnvironmentObject private var store: JournalStore
    @State private var showCreateJournal = false

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Text("Settings")
                        .font(.system(size: 34, weight: .black, design: .rounded))
                        .foregroundStyle(.white)

                    GlassCard {
                        VStack(alignment: .leading, spacing: 12) {
                            Text("Default journal")
                                .font(.headline.bold())
                                .foregroundStyle(.white)
                            Picker("Default journal", selection: Binding(
                                get: { store.selectedJournalID ?? store.journals.first?.id ?? "" },
                                set: { store.setDefaultJournal(id: $0) }
                            )) {
                                ForEach(store.journals) { journal in
                                    Text(journal.name).tag(journal.id)
                                }
                            }
                            .pickerStyle(.menu)
                            .tint(.white)
                        }
                    }

                    GlassCard {
                        VStack(alignment: .leading, spacing: 12) {
                            Text("Custom line presets")
                                .font(.headline.bold())
                                .foregroundStyle(.white)
                            ForEach(store.lineOptions, id: \.number) { option in
                                HStack {
                                    Text(option.number)
                                        .foregroundStyle(AppTheme.accent)
                                        .fontWeight(.bold)
                                    Text(option.title)
                                        .foregroundStyle(.white)
                                }
                            }
                        }
                    }

                    GlassCard {
                        VStack(alignment: .leading, spacing: 12) {
                            Text("Bus models")
                                .font(.headline.bold())
                                .foregroundStyle(.white)
                            FlowLayout(items: store.busModels) { model in
                                Text(model)
                                    .font(.caption.bold())
                                    .foregroundStyle(.white)
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 6)
                                    .background(AppTheme.panelSoft, in: Capsule())
                            }
                        }
                    }

                    Button("Create Another Journal") { showCreateJournal = true }
                        .buttonStyle(.borderedProminent)
                        .tint(AppTheme.accent)
                }
                .padding(20)
            }
            .background(AppBackground())
        }
        .sheet(isPresented: $showCreateJournal) {
            JournalEditorSheet(mode: .create)
                .environmentObject(store)
                .presentationDetents([.medium])
        }
    }
}

struct FlowLayout<Item: Hashable, Content: View>: View {
    let items: [Item]
    let content: (Item) -> Content

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            let rows = stride(from: 0, to: items.count, by: 3).map { Array(items[$0..<min($0 + 3, items.count)]) }
            ForEach(Array(rows.enumerated()), id: \.offset) { _, row in
                HStack {
                    ForEach(row, id: \.self, content: content)
                    Spacer(minLength: 0)
                }
            }
        }
    }
}
