import Foundation

/// Russian labels shared by all screens. Pure functions, unit-tested; same rules as Android `Formatting.kt`.
enum Format {
    // Fixed abbreviations, as on Android: system locale data differs between OS versions.
    static let shortMonths = ["янв", "фев", "мар", "апр", "мая", "июн", "июл", "авг", "сен", "окт", "нояб", "дек"]
    static let shortWeekdays = ["пн", "вт", "ср", "чт", "пт", "сб", "вс"]

    /// "8 450 ₽" with a non-breaking group separator.
    static func rubles(_ priceMinor: Int64) -> String {
        grouped(priceMinor / 100) + " ₽"
    }

    static func grouped(_ value: Int64) -> String {
        let digits = String(abs(value))
        var out = ""
        for (index, char) in digits.enumerated() {
            if index > 0 && (digits.count - index) % 3 == 0 { out.append("\u{00A0}") }
            out.append(char)
        }
        return (value < 0 ? "−" : "") + out
    }

    /// "6,9к" for the date strip; whole rubles below a thousand.
    static func compactRubles(_ priceMinor: Int64) -> String {
        let rub = priceMinor / 100
        if rub < 1_000 { return String(rub) }
        let tenths = (rub + 50) / 100
        return tenths >= 1_000 || tenths % 10 == 0 ? "\(tenths / 10)к" : "\(tenths / 10),\(tenths % 10)к"
    }

    static func duration(_ minutes: Int) -> String {
        let h = minutes / 60, m = minutes % 60
        if h == 0 { return "\(m) мин" }
        if m == 0 { return "\(h) ч" }
        return "\(h) ч \(m) мин"
    }

    static func zone(_ identifier: String) -> TimeZone? { TimeZone(identifier: identifier) }

    /// Calendar parts of a UTC instant in a zone.
    static func parts(_ utc: String, zone identifier: String) -> DateComponents? {
        guard let date = Instant.parse(utc), let zone = zone(identifier) else { return nil }
        return LocalDay.calendar(in: zone).dateComponents([.year, .month, .day, .hour, .minute, .weekday], from: date)
    }

    /// "10:05" in the given time zone.
    static func clock(_ utc: String, zone: String) -> String {
        guard let p = parts(utc, zone: zone) else { return utc }
        return String(format: "%02d:%02d", p.hour!, p.minute!)
    }

    /// "20 нояб"
    static func dayMonth(_ p: DateComponents) -> String { "\(p.day!) \(shortMonths[p.month! - 1])" }

    /// "пт, 20 нояб"
    static func weekdayDayMonth(_ p: DateComponents) -> String {
        // Calendar weekday: 1 = Sunday.
        let index = (p.weekday! + 5) % 7
        return "\(shortWeekdays[index]), \(dayMonth(p))"
    }

    static func dayParts(_ isoDate: String) -> DateComponents? {
        guard let date = LocalDay.parse(isoDate) else { return nil }
        return LocalDay.calendar(in: .gmt).dateComponents([.year, .month, .day, .weekday], from: date)
    }

    static func weekdayDayMonth(isoDate: String) -> String { dayParts(isoDate).map(weekdayDayMonth) ?? isoDate }
    static func dayMonth(isoDate: String) -> String { dayParts(isoDate).map(dayMonth) ?? isoDate }
    static func weekday(isoDate: String) -> String {
        dayParts(isoDate).map { shortWeekdays[($0.weekday! + 5) % 7] } ?? ""
    }

    /// "10:05" / "20 нояб" style labels in the device time zone, for "обновлено в" captions.
    static func deviceClock(_ utc: String) -> String { clock(utc, zone: TimeZone.current.identifier) }
    static func deviceDayMonth(_ utc: String) -> String {
        parts(utc, zone: TimeZone.current.identifier).map(dayMonth) ?? utc
    }

    static func plural(_ n: Int, _ one: String, _ few: String, _ many: String) -> String {
        let mod100 = n % 100, mod10 = n % 10
        if (11...14).contains(mod100) { return many }
        if mod10 == 1 { return one }
        if (2...4).contains(mod10) { return few }
        return many
    }

    static func flightsCount(_ n: Int) -> String { "\(n) \(plural(n, "рейс", "рейса", "рейсов"))" }

    /// "через 14 дней", "завтра", "сегодня"; past trips read "прошла".
    static func daysUntil(_ days: Int) -> String {
        switch days {
        case ..<0: "прошла"
        case 0: "сегодня"
        case 1: "завтра"
        default: "через \(days) \(plural(days, "день", "дня", "дней"))"
        }
    }

    /// "Москва · Шереметьево" → "Москва": the airport part is redundant next to the IATA code.
    static func shortCity(_ city: String) -> String {
        city.components(separatedBy: " · ").first ?? city
    }
}

extension Airport {
    var shortCity: String { Format.shortCity(city) }
    /// "Шереметьево" for "Москва · Шереметьево", otherwise nil.
    var airportName: String? {
        let parts = city.components(separatedBy: " · ")
        return parts.count > 1 ? parts.dropFirst().joined(separator: " · ") : nil
    }
}

extension Flight {
    var priceLabel: String { Format.rubles(priceMinor) }
    var durationLabel: String { Format.duration(durationMinutes) }
    var routeLabel: String { "\(origin.shortCity) → \(destination.shortCity)" }
    var departureClock: String { Format.clock(departureUtc, zone: origin.timezone) }
    var arrivalClock: String { Format.clock(arrivalUtc, zone: destination.timezone) }
    /// "07:10 – 08:25", each time local to its airport.
    var timesLabel: String { "\(departureClock) – \(arrivalClock)" }
    /// Two-letter airline designator, used as a tonal avatar.
    var airlineCode: String { String(flightNumber.prefix(2)).uppercased() }

    var departureParts: DateComponents? { Format.parts(departureUtc, zone: origin.timezone) }
    var arrivalParts: DateComponents? { Format.parts(arrivalUtc, zone: destination.timezone) }

    /// "пт, 20 нояб" in the origin time zone.
    var departureDayLabel: String { departureParts.map(Format.weekdayDayMonth) ?? departureUtc }
    var arrivalDayLabel: String { arrivalParts.map(Format.weekdayDayMonth) ?? arrivalUtc }

    /// Calendar days from today to departure, both in the departure airport's time zone.
    func daysUntilDeparture(now: Date) -> Int? {
        guard let zone = Format.zone(origin.timezone), let departure = Instant.parse(departureUtc) else { return nil }
        let today = LocalDay.format(now, in: zone)
        let day = LocalDay.format(departure, in: zone)
        return LocalDay.daysBetween(today, day)
    }
}
