import WidgetKit
import SwiftUI

private let appGroup = "group.com.jmcomiccu"
private let summaryKey = "shelf_widget_summary"

struct ShelfSummary {
    let updated: Int
    let total: Int
    let lines: [(String, Int)]
    let checkedAt: Double

    static let preview = ShelfSummary(
        updated: 2,
        total: 6,
        lines: [("Example Album", 2), ("Another Album", 1)],
        checkedAt: Date().timeIntervalSince1970 * 1000.0
    )
}

private func loadSummary() -> ShelfSummary? {
    let defaults = UserDefaults(suiteName: appGroup) ?? UserDefaults.standard
    guard let raw = defaults.string(forKey: summaryKey),
          let data = raw.data(using: .utf8),
          let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
    else { return nil }
    let updated = (object["updated"] as? NSNumber)?.intValue ?? 0
    let total = (object["total"] as? NSNumber)?.intValue ?? 0
    let checkedAt = (object["checkedAt"] as? NSNumber)?.doubleValue ?? 0
    var lines: [(String, Int)] = []
    if let rawLines = object["lines"] as? [[Any]] {
        for pair in rawLines.prefix(3) {
            if pair.count >= 2, let title = pair[0] as? String, let count = pair[1] as? NSNumber {
                lines.append((title, count.intValue))
            }
        }
    }
    return ShelfSummary(updated: updated, total: total, lines: lines, checkedAt: checkedAt)
}

private func localized(_ key: String) -> String {
    let language = Locale.preferredLanguages.first ?? "en"
    let code: String
    if language.hasPrefix("zh") { code = "zh" } else if language.hasPrefix("ru") { code = "ru" } else { code = "en" }
    switch (code, key) {
    case ("zh", "widget_name"): return "书架更新"
    case ("zh", "widget_description"): return "书架里有新章节的作品"
    case ("zh", "widget_empty"): return "书架是空的"
    case ("zh", "widget_no_updates"): return "暂无新章节"
    case ("zh", "widget_updates"): return "%d 部作品有更新"
    case ("zh", "widget_checked"): return "%@ 检查"
    case ("zh", "widget_open_hint"): return "打开应用即可检查更新"
    case ("ru", "widget_name"): return "Обновления полки"
    case ("ru", "widget_description"): return "Альбомы с полки, у которых вышли новые главы"
    case ("ru", "widget_empty"): return "Полка пуста"
    case ("ru", "widget_no_updates"): return "Новых глав нет"
    case ("ru", "widget_updates"): return "Обновлено альбомов: %d"
    case ("ru", "widget_checked"): return "Проверено %@"
    case ("ru", "widget_open_hint"): return "Откройте приложение для проверки обновлений"
    case (_, "widget_name"): return "Bookshelf updates"
    case (_, "widget_description"): return "Albums on your bookshelf with new chapters"
    case (_, "widget_empty"): return "Bookshelf is empty"
    case (_, "widget_no_updates"): return "No new chapters"
    default: return "Open the app to check for updates"
    }
}

private func localizedFormat(_ key: String, _ value: Int) -> String {
    localized(key).replacingOccurrences(of: "%d", with: "\(value)")
}

private func localizedFormat(_ key: String, _ value: String) -> String {
    localized(key).replacingOccurrences(of: "%@", with: value).replacingOccurrences(of: "%s", with: value)
}

private func relativeTime(_ millis: Double) -> String {
    let date = Date(timeIntervalSince1970: millis / 1000.0)
    let formatter = RelativeDateTimeFormatter()
    formatter.unitsStyle = .short
    return formatter.localizedString(for: date, relativeTo: Date())
}

struct ShelfEntry: TimelineEntry {
    let date: Date
    let summary: ShelfSummary?
}

struct Provider: TimelineProvider {
    func placeholder(in context: Context) -> ShelfEntry {
        ShelfEntry(date: Date(), summary: .preview)
    }

    func getSnapshot(in context: Context, completion: @escaping (ShelfEntry) -> ()) {
        completion(ShelfEntry(date: Date(), summary: loadSummary() ?? .preview))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<ShelfEntry>) -> ()) {
        let entry = ShelfEntry(date: Date(), summary: loadSummary())
        let refresh = Calendar.current.date(byAdding: .minute, value: 30, to: Date()) ?? Date().addingTimeInterval(1800)
        completion(Timeline(entries: [entry], policy: .after(refresh)))
    }
}

struct ShelfWidgetView: View {
    let entry: ShelfEntry

    private var accent: Color { Color(red: 0.96, green: 0.48, blue: 0.04) }

    var body: some View {
        let summary = entry.summary
        VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .firstTextBaseline) {
                Text(localized("widget_name"))
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(.secondary)
                Spacer()
                Text("\(summary?.updated ?? 0)")
                    .font(.system(size: 26, weight: .bold, design: .rounded))
                    .foregroundStyle(accent)
            }
            Text(headline(summary))
                .font(.system(size: 14, weight: .medium))
                .lineLimit(1)
            if let summary = summary, !summary.lines.isEmpty {
                VStack(alignment: .leading, spacing: 3) {
                    ForEach(Array(summary.lines.prefix(3).enumerated()), id: \.offset) { _, line in
                        HStack(spacing: 4) {
                            Text("+\(line.1)")
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundStyle(accent)
                            Text(line.0)
                                .font(.system(size: 12))
                                .lineLimit(1)
                        }
                    }
                }
            } else {
                Spacer(minLength: 0)
            }
            Spacer(minLength: 0)
            Text(footer(summary))
                .font(.system(size: 10))
                .foregroundStyle(.secondary)
                .lineLimit(2)
        }
        .padding(14)
    }

    private func headline(_ summary: ShelfSummary?) -> String {
        guard let summary = summary else { return localized("widget_open_hint") }
        if summary.total == 0 { return localized("widget_empty") }
        if summary.updated == 0 { return localized("widget_no_updates") }
        return localizedFormat("widget_updates", summary.updated)
    }

    private func footer(_ summary: ShelfSummary?) -> String {
        guard let summary = summary, summary.checkedAt > 0 else { return localized("widget_open_hint") }
        return localizedFormat("widget_checked", relativeTime(summary.checkedAt))
    }
}

@main
struct JMComicCuWidget: Widget {
    let kind: String = "ShelfWidget"

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: kind, provider: Provider()) { entry in
            if #available(iOS 17.0, *) {
                ShelfWidgetView(entry: entry)
                    .containerBackground(for: .widget) { Color(.systemBackground) }
            } else {
                ShelfWidgetView(entry: entry)
                    .background(Color(.systemBackground))
            }
        }
        .configurationDisplayName(localized("widget_name"))
        .description(localized("widget_description"))
        .supportedFamilies([.systemSmall, .systemMedium])
    }
}
