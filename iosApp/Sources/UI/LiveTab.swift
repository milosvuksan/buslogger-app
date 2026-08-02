import SwiftUI

struct LiveTab: View {
    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Text("Live Ops")
                        .font(.system(size: 34, weight: .black, design: .rounded))
                        .foregroundStyle(.white)

                    Text("Map, active buses, and station-level live operations belong here on iOS.")
                        .foregroundStyle(AppTheme.textDim)

                    GlassCard {
                        VStack(alignment: .leading, spacing: 10) {
                            Label("Map screen", systemImage: "map")
                                .foregroundStyle(.white)
                                .font(.headline.bold())
                            Text("MapLibre integration and location permissions still need a native iOS implementation.")
                                .foregroundStyle(AppTheme.textDim)
                        }
                    }

                    GlassCard {
                        VStack(alignment: .leading, spacing: 10) {
                            Label("Active buses", systemImage: "bus.doubledecker.fill")
                                .foregroundStyle(.white)
                                .font(.headline.bold())
                            Text("Route filtering, garage lookups, and station drill-down are still pending on iOS.")
                                .foregroundStyle(AppTheme.textDim)
                        }
                    }
                }
                .padding(20)
            }
            .background(AppBackground())
        }
    }
}
