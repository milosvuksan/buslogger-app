import SwiftUI

enum AppTheme {
    static let bgTop = Color(red: 0.03, green: 0.07, blue: 0.12)
    static let bgBottom = Color(red: 0.06, green: 0.11, blue: 0.18)
    static let panel = Color.white.opacity(0.08)
    static let panelSoft = Color.white.opacity(0.05)
    static let accent = Color(red: 1.0, green: 0.54, blue: 0.24)
    static let accentSoft = Color(red: 1.0, green: 0.69, blue: 0.40)
    static let mint = Color(red: 0.37, green: 0.84, blue: 0.66)
    static let textDim = Color.white.opacity(0.68)
}

struct AppBackground: View {
    var body: some View {
        LinearGradient(colors: [AppTheme.bgTop, AppTheme.bgBottom], startPoint: .topLeading, endPoint: .bottomTrailing)
            .ignoresSafeArea()
    }
}

struct GlassCard<Content: View>: View {
    let content: Content

    init(@ViewBuilder content: () -> Content) {
        self.content = content()
    }

    var body: some View {
        content
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(16)
            .background(AppTheme.panel, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
    }
}
