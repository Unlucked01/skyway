import Foundation

/// Strict UTC timestamps in the wire form `2026-11-19T09:00:00Z` (what Kotlin's `Instant.toString()` writes).
enum Instant {
    private static let utc = TimeZone(identifier: "UTC")!

    private static var calendar: Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = utc
        return calendar
    }

    /// Parses only the exact `yyyy-MM-ddTHH:mm:ssZ` shape and rejects impossible dates.
    static func parse(_ text: String) -> Date? {
        let digits = Array(text.utf8)
        guard digits.count == 20,
              digits[4] == UInt8(ascii: "-"), digits[7] == UInt8(ascii: "-"), digits[10] == UInt8(ascii: "T"),
              digits[13] == UInt8(ascii: ":"), digits[16] == UInt8(ascii: ":"), digits[19] == UInt8(ascii: "Z")
        else { return nil }
        func number(_ range: Range<Int>) -> Int? {
            var value = 0
            for index in range {
                let byte = digits[index]
                guard byte >= UInt8(ascii: "0"), byte <= UInt8(ascii: "9") else { return nil }
                value = value * 10 + Int(byte - UInt8(ascii: "0"))
            }
            return value
        }
        guard let year = number(0..<4), let month = number(5..<7), let day = number(8..<10),
              let hour = number(11..<13), let minute = number(14..<16), let second = number(17..<19),
              hour < 24, minute < 60, second < 60
        else { return nil }
        let components = DateComponents(year: year, month: month, day: day, hour: hour, minute: minute, second: second)
        guard let date = calendar.date(from: components), format(date) == text else { return nil }
        return date
    }

    static func format(_ date: Date) -> String {
        let parts = calendar.dateComponents([.year, .month, .day, .hour, .minute, .second], from: date)
        return String(
            format: "%04d-%02d-%02dT%02d:%02d:%02dZ",
            parts.year!, parts.month!, parts.day!, parts.hour!, parts.minute!, parts.second!
        )
    }

    /// Truncates to whole seconds, like `Instant.truncatedTo(SECONDS)`.
    static func stamp(_ date: Date) -> String {
        format(Date(timeIntervalSince1970: floor(date.timeIntervalSince1970)))
    }
}

/// Calendar dates `yyyy-MM-dd` (the search date) in a given time zone.
enum LocalDay {
    static func calendar(in zone: TimeZone) -> Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = zone
        return calendar
    }

    static func parse(_ text: String, in zone: TimeZone = .gmt) -> Date? {
        let parts = text.split(separator: "-")
        guard text.count == 10, parts.count == 3,
              let year = Int(parts[0]), let month = Int(parts[1]), let day = Int(parts[2])
        else { return nil }
        let cal = calendar(in: zone)
        guard let date = cal.date(from: DateComponents(year: year, month: month, day: day)),
              format(date, in: zone) == text
        else { return nil }
        return date
    }

    static func format(_ date: Date, in zone: TimeZone = .gmt) -> String {
        let parts = calendar(in: zone).dateComponents([.year, .month, .day], from: date)
        return String(format: "%04d-%02d-%02d", parts.year!, parts.month!, parts.day!)
    }

    static func adding(days: Int, to text: String) -> String? {
        guard let date = parse(text) else { return nil }
        return calendar(in: .gmt).date(byAdding: .day, value: days, to: date).map { format($0) }
    }

    /// Whole days from `from` to `to`, both `yyyy-MM-dd`.
    static func daysBetween(_ from: String, _ to: String) -> Int? {
        guard let start = parse(from), let end = parse(to) else { return nil }
        return calendar(in: .gmt).dateComponents([.day], from: start, to: end).day
    }

    static func today(in zone: TimeZone, now: Date) -> String { format(now, in: zone) }
}
