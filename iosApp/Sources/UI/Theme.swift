import SwiftUI

extension Color {
    init(hex: UInt32, opacity: Double = 1) {
        self.init(
            .sRGB,
            red: Double((hex >> 16) & 0xFF) / 255,
            green: Double((hex >> 8) & 0xFF) / 255,
            blue: Double(hex & 0xFF) / 255,
            opacity: opacity
        )
    }
}

/// Design tokens shared with losmi.rs: GitHub-dark surfaces, royal blue primary, teal accent.
enum AppTheme {
    static let bg = Color(hex: 0x0D1117)
    static let bgDeep = Color(hex: 0x0A0E14)
    static let surface = Color(hex: 0x161B22)
    static let surfaceAlt = Color(hex: 0x1A1F26)
    static let border = Color(hex: 0x30363D)
    static let borderMuted = Color(hex: 0x21262D)

    static let text = Color(hex: 0xE6E6E6)
    static let textSoft = Color(hex: 0xB0B8C4)
    static let textMuted = Color(hex: 0x8B949E)
    static let eyebrow = Color(hex: 0x9EB3FF)

    static let primary = Color(hex: 0x4169E1)
    static let primaryLight = Color(hex: 0x6B8AFF)
    static let accent = Color(hex: 0x19A6B3)
    static let success = Color(hex: 0x3FB950)
    static let warning = Color(hex: 0xD29922)
    static let danger = Color(hex: 0xF85149)

    static let primaryGradient = LinearGradient(colors: [primary, primaryLight], startPoint: .topLeading, endPoint: .bottomTrailing)
    static let iconGradient = LinearGradient(colors: [primary, accent], startPoint: .topLeading, endPoint: .bottomTrailing)
    static let panelGradient = LinearGradient(colors: [surface, surfaceAlt], startPoint: .topLeading, endPoint: .bottomTrailing)
    static let headerLine = LinearGradient(colors: [primary, primaryLight], startPoint: .leading, endPoint: .trailing)
}

extension Font {
    /// Tabular, monospaced numerals for counts, garage numbers and dates.
    static func mono(_ size: CGFloat, _ weight: Font.Weight = .semibold) -> Font {
        let style: Font.TextStyle
        switch size {
        case ...11: style = .caption2
        case ...12: style = .caption
        case ...13: style = .footnote
        case ...15: style = .subheadline
        case ...17: style = .body
        case ...20: style = .title3
        case ...24: style = .title2
        case ...30: style = .title
        default: style = .largeTitle
        }
        return .system(style, design: .monospaced).weight(weight)
    }
}

/// Keep controls and their state mounted when a larger type size changes the layout.
struct AdaptiveRow<Content: View>: View {
    @Environment(\.dynamicTypeSize) private var typeSize
    var spacing: CGFloat = 10
    @ViewBuilder let content: () -> Content

    var body: some View {
        let layout = typeSize >= .xxLarge
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: spacing))
            : AnyLayout(HStackLayout(spacing: spacing))
        layout { content() }
    }
}

private struct AdaptiveSegments: ViewModifier {
    @Environment(\.dynamicTypeSize) private var typeSize

    func body(content: Content) -> some View {
        if typeSize >= .xxLarge {
            content.pickerStyle(.menu).frame(minHeight: 44)
        } else {
            content.pickerStyle(.segmented).frame(minHeight: 44)
        }
    }
}

extension View {
    func adaptiveSegments() -> some View { modifier(AdaptiveSegments()) }
}

struct AppBackground: View {
    var body: some View {
        AppTheme.bg.ignoresSafeArea()
    }
}

// MARK: - Text

/// Uppercase tracked label used above sections and metrics (the site's "eyebrow").
struct Eyebrow: View {
    let text: String
    var color: Color = AppTheme.eyebrow

    var body: some View {
        Text(text.uppercased())
            .font(.caption2.bold())
            .tracking(1.2)
            .foregroundStyle(color)
            .fixedSize(horizontal: false, vertical: true)
    }
}

/// Page title with the site's blue header line underneath. The line bleeds past the screen's
/// horizontal padding (`edgeBleed`) so it spans the full display width.
struct ScreenHeader<Trailing: View>: View {
    let title: String
    var edgeBleed: CGFloat = 16
    let trailing: Trailing

    init(title: String, edgeBleed: CGFloat = 16, @ViewBuilder trailing: () -> Trailing) {
        self.title = title
        self.edgeBleed = edgeBleed
        self.trailing = trailing()
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            AdaptiveRow {
                Text(title)
                    .font(.title.bold())
                    .accessibilityAddTraits(.isHeader)
                    .foregroundStyle(.white)
                Spacer()
                trailing
            }
            .frame(minHeight: 42)
            Rectangle()
                .fill(AppTheme.headerLine)
                .frame(height: 3)
                .padding(.horizontal, -edgeBleed)
        }
    }
}

extension ScreenHeader where Trailing == EmptyView {
    init(title: String, edgeBleed: CGFloat = 16) {
        self.init(title: title, edgeBleed: edgeBleed) { EmptyView() }
    }
}

/// `RECENT RIDES ──────────── ALL →`
struct SectionLabel: View {
    let title: String
    var action: String? = nil
    var handler: (() -> Void)? = nil

    var body: some View {
        HStack(spacing: 10) {
            Eyebrow(text: title, color: AppTheme.textMuted)
                .layoutPriority(1)
                .accessibilityAddTraits(.isHeader)
            Rectangle()
                .fill(AppTheme.borderMuted)
                .frame(height: 1)
            if let action, let handler {
                Button(action: handler) {
                    Eyebrow(text: action + " →", color: AppTheme.primaryLight)
                        .frame(minWidth: 44, minHeight: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .layoutPriority(1)
                .accessibilityLabel(action + ", " + title)
            }
        }
        .padding(.top, 8)
    }
}

struct Hairline: View {
    var body: some View {
        Rectangle()
            .fill(AppTheme.borderMuted)
            .frame(height: 1)
    }
}

/// Small mono tag such as a line number.
struct Tag: View {
    let text: String
    var color: Color = AppTheme.primaryLight

    var body: some View {
        Text(text)
            .font(.mono(12))
            .foregroundStyle(color)
            .fixedSize(horizontal: false, vertical: true)
            .padding(.horizontal, 7)
            .padding(.vertical, 2)
            .background(color.opacity(0.12), in: RoundedRectangle(cornerRadius: 6, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 6, style: .continuous)
                    .stroke(color.opacity(0.3), lineWidth: 1)
            )
    }
}

// MARK: - Containers

struct Panel<Content: View>: View {
    var padding: EdgeInsets = EdgeInsets(top: 16, leading: 16, bottom: 16, trailing: 16)
    var highlighted: Bool = false
    let content: Content

    init(padding: EdgeInsets = EdgeInsets(top: 16, leading: 16, bottom: 16, trailing: 16), highlighted: Bool = false, @ViewBuilder content: () -> Content) {
        self.padding = padding
        self.highlighted = highlighted
        self.content = content()
    }

    /// Rows separated by hairlines want less vertical padding.
    init(rows: Bool, @ViewBuilder content: () -> Content) {
        self.init(padding: EdgeInsets(top: 4, leading: 16, bottom: 4, trailing: 16), content: content)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            content
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(padding)
        .background(AppTheme.panelGradient, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .stroke(highlighted ? AppTheme.primary.opacity(0.6) : Color.white.opacity(0.08), lineWidth: 1)
        )
    }
}

/// A KPI: eyebrow label, large mono value and an optional caption or progress track.
struct MetricTile: View {
    let label: String
    let value: String
    var caption: String? = nil
    var valueColor: Color = .white
    var progress: Double? = nil

    var body: some View {
        Panel(padding: EdgeInsets(top: 14, leading: 14, bottom: 14, trailing: 14)) {
            Eyebrow(text: label, color: AppTheme.textMuted)
            Text(value)
                .font(.mono(24))
                .foregroundStyle(valueColor)
                .lineLimit(1)
                .minimumScaleFactor(0.6)
                .padding(.top, 8)
            if let progress {
                ProgressTrack(fraction: progress)
                    .padding(.top, 8)
            }
            if let caption {
                Text(caption)
                    .font(.caption)
                    .foregroundStyle(AppTheme.textMuted)
                    .padding(.top, 4)
            }
        }
        .accessibilityElement(children: .combine)
    }
}

struct ProgressTrack: View {
    let fraction: Double
    var colors: [Color] = [AppTheme.primary, AppTheme.primaryLight]
    var height: CGFloat = 4

    var body: some View {
        GeometryReader { proxy in
            ZStack(alignment: .leading) {
                Capsule().fill(AppTheme.borderMuted)
                Capsule()
                    .fill(LinearGradient(colors: colors, startPoint: .leading, endPoint: .trailing))
                    .frame(width: proxy.size.width * CGFloat(min(max(fraction, 0), 1)))
            }
        }
        .frame(height: height)
        .accessibilityHidden(true)
    }
}

// MARK: - Charts

/// Ranked "share of choices" row: `01  Line 7a  12  34%` above a bar.
struct ShareRow: View {
    let rank: Int
    let label: String
    let value: Int
    let total: Int
    let maxValue: Int
    var color: Color = AppTheme.primary

    private var percent: Int { total > 0 ? value * 100 / total : 0 }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            AdaptiveRow(spacing: 6) {
                Text(String(format: "%02d", rank))
                    .font(.mono(12, .medium))
                    .foregroundStyle(AppTheme.textMuted)
                Text(label)
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(AppTheme.text)
                Spacer(minLength: 8)
                Text("\(value)")
                    .font(.mono(13))
                    .foregroundStyle(.white)
                Text("\(percent)%")
                    .font(.mono(12, .regular))
                    .foregroundStyle(AppTheme.textMuted)
            }
            ProgressTrack(
                fraction: maxValue > 0 ? Double(value) / Double(maxValue) : 0,
                colors: [color, color.opacity(0.55)]
            )
            .padding(.leading, 28)
        }
        .padding(.vertical, 6)
        .accessibilityElement(children: .combine)
    }
}

/// Vertical bar chart with a dashed average guide; the peak bar is highlighted.
struct ColumnChart: View {
    @Environment(\.dynamicTypeSize) private var typeSize
    let points: [IOSInsightPoint]
    var height: CGFloat = 110

    private var maxValue: Int { max(points.map(\.value).max() ?? 0, 1) }
    private var peakIndex: Int? { points.firstIndex { $0.value == maxValue } }
    private var average: Double {
        points.isEmpty ? 0 : Double(points.map(\.value).reduce(0, +)) / Double(points.count)
    }

    var body: some View {
        if typeSize >= .xxLarge {
            ForEach(Array(points.enumerated()), id: \.offset) { _, point in
                KeyValueRow(key: point.label, value: "\(point.value)")
            }
        } else {
            chart.accessibilityRepresentation {
                ForEach(Array(points.enumerated()), id: \.offset) { _, point in
                    Text("\(point.label), \(point.value) entries")
                }
            }
        }
    }

    private var chart: some View {
        VStack(spacing: 6) {
            HStack(spacing: 0) {
                ForEach(Array(points.enumerated()), id: \.offset) { index, point in
                    Text(point.value > 0 ? "\(point.value)" : " ")
                        .font(.mono(10, .medium))
                        .foregroundStyle(index == peakIndex ? Color.white : AppTheme.textMuted)
                        .frame(maxWidth: .infinity)
                }
            }
            GeometryReader { proxy in
                ZStack(alignment: .topLeading) {
                    HStack(alignment: .bottom, spacing: 0) {
                        ForEach(Array(points.enumerated()), id: \.offset) { index, point in
                            bar(for: point, isPeak: index == peakIndex, height: proxy.size.height)
                        }
                    }
                    averageLine(in: proxy.size)
                }
            }
            .frame(height: height)
            HStack(spacing: 0) {
                ForEach(Array(points.enumerated()), id: \.offset) { _, point in
                    Text(point.label)
                        .font(.mono(10, .regular))
                        .foregroundStyle(AppTheme.textMuted)
                        .lineLimit(1)
                        .minimumScaleFactor(0.7)
                        .frame(maxWidth: .infinity)
                }
            }
        }
    }

    private func bar(for point: IOSInsightPoint, isPeak: Bool, height: CGFloat) -> some View {
        let fill = isPeak
            ? LinearGradient(colors: [AppTheme.primaryLight, AppTheme.primary], startPoint: .top, endPoint: .bottom)
            : LinearGradient(colors: [AppTheme.primary.opacity(0.75), AppTheme.primary.opacity(0.35)], startPoint: .top, endPoint: .bottom)
        let barHeight = height * CGFloat(point.value) / CGFloat(maxValue)
        return ZStack(alignment: .bottom) {
            RoundedRectangle(cornerRadius: 3, style: .continuous)
                .fill(AppTheme.borderMuted)
            RoundedRectangle(cornerRadius: 3, style: .continuous)
                .fill(fill)
                .frame(height: barHeight)
        }
        .frame(maxWidth: 28)
        .padding(.horizontal, 3)
        .frame(maxWidth: .infinity)
    }

    private func averageLine(in size: CGSize) -> some View {
        let y = size.height * (1 - CGFloat(average) / CGFloat(maxValue))
        return Path { path in
            path.move(to: CGPoint(x: 0, y: y))
            path.addLine(to: CGPoint(x: size.width, y: y))
        }
        .stroke(AppTheme.accent, style: StrokeStyle(lineWidth: 1, dash: [3, 3]))
    }
}

/// Thin daily-activity strip (one tick per day); empty days render as a faint baseline.
struct ActivityStrip: View {
    let points: [IOSInsightPoint]
    var height: CGFloat = 44

    private var maxValue: Int { max(points.map(\.value).max() ?? 0, 1) }

    var body: some View {
        GeometryReader { proxy in
            HStack(alignment: .bottom, spacing: 2) {
                ForEach(Array(points.enumerated()), id: \.offset) { _, point in
                    tick(for: point, height: proxy.size.height)
                }
            }
        }
        .frame(height: height)
    }

    @ViewBuilder
    private func tick(for point: IOSInsightPoint, height: CGFloat) -> some View {
        if point.value == 0 {
            RoundedRectangle(cornerRadius: 1)
                .fill(AppTheme.border)
                .frame(maxWidth: .infinity)
                .frame(height: 2)
        } else {
            RoundedRectangle(cornerRadius: 1.5)
                .fill(LinearGradient(colors: [AppTheme.accent, AppTheme.primary], startPoint: .top, endPoint: .bottom))
                .frame(maxWidth: .infinity)
                .frame(height: max(4, height * CGFloat(point.value) / CGFloat(maxValue)))
        }
    }
}

struct Segment: Identifiable {
    let label: String
    let value: Int
    let color: Color
    var id: String { label }
}

/// Single stacked bar plus a compact legend.
struct SegmentedBar: View {
    let segments: [Segment]

    private var visible: [Segment] { segments.filter { $0.value > 0 } }
    private var total: Int { max(segments.map(\.value).reduce(0, +), 1) }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            GeometryReader { proxy in
                HStack(spacing: 2) {
                    ForEach(visible) { segment in
                        Rectangle()
                            .fill(segment.color)
                            .frame(width: segmentWidth(segment, totalWidth: proxy.size.width))
                    }
                }
            }
            .frame(height: 10)
            .clipShape(Capsule())
            HStack(spacing: 16) {
                ForEach(visible) { segment in
                    HStack(spacing: 6) {
                        Circle().fill(segment.color).frame(width: 8, height: 8)
                        Text(segment.label)
                            .font(.caption)
                            .foregroundStyle(AppTheme.textSoft)
                        Text("\(segment.value * 100 / total)%")
                            .font(.mono(12))
                            .foregroundStyle(.white)
                    }
                }
            }
        }
    }

    private func segmentWidth(_ segment: Segment, totalWidth: CGFloat) -> CGFloat {
        let gaps = CGFloat(max(visible.count - 1, 0)) * 2
        return max(0, (totalWidth - gaps) * CGFloat(segment.value) / CGFloat(total))
    }
}

struct KeyValueRow: View {
    let key: String
    let value: String
    var note: String? = nil
    var showDivider: Bool = true

    var body: some View {
        VStack(spacing: 0) {
            AdaptiveRow(spacing: 6) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(key)
                        .font(.subheadline)
                        .foregroundStyle(AppTheme.textSoft)
                    if let note {
                        Text(note)
                            .font(.caption)
                            .foregroundStyle(AppTheme.textMuted)
                    }
                }
                Spacer()
                Text(value)
                    .font(.mono(14))
                    .foregroundStyle(.white)
            }
            .padding(.vertical, 10)
            .accessibilityElement(children: .combine)
            if showDivider { Hairline() }
        }
    }
}

// MARK: - Controls

struct Pill: View {
    let text: String
    let selected: Bool
    var count: Int? = nil
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 6) {
                Text(text)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(selected ? Color.white : AppTheme.textSoft)
                    .lineLimit(1)
                if let count {
                    Text("\(count)")
                        .font(.mono(12))
                        .foregroundStyle(selected ? AppTheme.eyebrow : AppTheme.textMuted)
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 8)
            .frame(minHeight: 44)
            .contentShape(Rectangle())
            .background(selected ? AppTheme.primary.opacity(0.16) : AppTheme.surface, in: Capsule())
            .overlay(Capsule().stroke(selected ? AppTheme.primary.opacity(0.7) : AppTheme.border, lineWidth: 1))
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

struct PrimaryButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        PrimaryButtonBody(configuration: configuration)
    }

    private struct PrimaryButtonBody: View {
        let configuration: ButtonStyleConfiguration
        @Environment(\.isEnabled) private var isEnabled

        var body: some View {
            configuration.label
                .font(.subheadline.bold())
                .foregroundStyle(.white)
                .padding(.horizontal, 18)
                .padding(.vertical, 13)
                .frame(minHeight: 48)
                .background(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .fill(isEnabled ? AnyShapeStyle(AppTheme.primaryGradient) : AnyShapeStyle(AppTheme.border))
                )
                .opacity(configuration.isPressed ? 0.85 : 1)
        }
    }
}

struct GhostButtonStyle: ButtonStyle {
    var color: Color = AppTheme.primaryLight

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.subheadline.weight(.semibold))
            .foregroundStyle(color)
            .padding(.horizontal, 16)
            .padding(.vertical, 11)
            .frame(minHeight: 44)
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .stroke(color.opacity(0.6), lineWidth: 1)
            )
            .opacity(configuration.isPressed ? 0.7 : 1)
    }
}

/// Square bordered icon button used in headers.
struct IconSquare: View {
    let systemName: String
    let label: String
    var filled: Bool = false
    var badge: Int = 0
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: systemName)
                .font(.system(size: 17, weight: .semibold))
                .foregroundStyle(filled ? Color.white : AppTheme.textSoft)
                .frame(width: 44, height: 44)
                .background(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .fill(filled ? AnyShapeStyle(AppTheme.primaryGradient) : AnyShapeStyle(AppTheme.surface))
                )
                .overlay(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .stroke(filled ? Color.clear : AppTheme.border, lineWidth: 1)
                )
                .overlay(alignment: .topTrailing) {
                    if badge > 0 {
                        Text("\(badge)")
                            .font(.system(size: 10, weight: .bold, design: .monospaced))
                            .foregroundStyle(.white)
                            .frame(width: 16, height: 16)
                            .background(AppTheme.accent, in: Circle())
                            .offset(x: -2, y: 2)
                    }
                }
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
        .accessibilityValue(badge > 0 ? "\(badge) active" : "")
    }
}

/// Gradient icon tile, like the site's `.card-icon`.
struct IconTile: View {
    let systemName: String
    var size: CGFloat = 40

    var body: some View {
        Image(systemName: systemName)
            .font(.system(size: size * 0.45, weight: .semibold))
            .foregroundStyle(.white)
            .frame(width: size, height: size)
            .background(AppTheme.iconGradient, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
    }
}

struct EmptyState: View {
    let systemImage: String
    let title: String
    let subtitle: String
    var actionTitle: String? = nil
    var action: (() -> Void)? = nil

    var body: some View {
        Panel(padding: EdgeInsets(top: 24, leading: 24, bottom: 24, trailing: 24)) {
            IconTile(systemName: systemImage)
            Text(title)
                .font(.headline.bold())
                .foregroundStyle(.white)
                .padding(.top, 14)
            Text(subtitle)
                .font(.subheadline)
                .foregroundStyle(AppTheme.textMuted)
                .padding(.top, 4)
            if let actionTitle, let action {
                Button(actionTitle, action: action)
                    .buttonStyle(PrimaryButtonStyle())
                    .padding(.top, 16)
            }
        }
    }
}

/// Bordered dark field used for search and forms outside of `Form`.
struct TelemetryFieldModifier: ViewModifier {
    func body(content: Content) -> some View {
        content
            .foregroundStyle(AppTheme.text)
            .padding(.horizontal, 12)
            .padding(.vertical, 11)
            .background(AppTheme.bg, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .stroke(AppTheme.border, lineWidth: 1)
            )
    }
}

extension View {
    func telemetryField() -> some View {
        modifier(TelemetryFieldModifier())
    }
}

/// `2026-03` → `Mar`.
func shortMonthLabel(_ label: String) -> String {
    let names = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]
    guard let month = Int(label.split(separator: "-").last ?? ""), (1...12).contains(month) else { return label }
    return names[month - 1]
}
