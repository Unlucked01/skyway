import Foundation

/// Presentation of provider fields (SerpApi sends English amenity notes). Pure, unit-tested.
enum AmenityKind: Sendable { case wifi, power, video, other }

struct AmenityChip: Hashable, Sendable {
    var kind: AmenityKind
    var label: String
}

enum FlightDisplay {
    /// Legroom and CO₂ notes are dropped: they have their own rows on the screen.
    static func amenityChips(_ amenities: [String]) -> [AmenityChip] {
        amenities.compactMap { raw in
            let text = raw.lowercased()
            if text.contains("legroom") || text.contains("carbon") || text.contains("между креслами") { return nil }
            if text.contains("wi-fi") || text.contains("wifi") {
                let label = text.contains("free") ? "Wi-Fi бесплатно" : text.contains("fee") ? "Wi-Fi платно" : "Wi-Fi"
                return AmenityChip(kind: .wifi, label: label)
            }
            if text.contains("usb") && text.contains("power") { return AmenityChip(kind: .power, label: "Розетка и USB") }
            if text.contains("usb") { return AmenityChip(kind: .power, label: "Розетка USB") }
            if text.contains("power") || text.contains("розетк") { return AmenityChip(kind: .power, label: "Розетка") }
            if text.contains("stream") { return AmenityChip(kind: .video, label: "Видео на телефон") }
            if text.contains("on-demand") || text.contains("video") { return AmenityChip(kind: .video, label: "Видео на экране") }
            if text.contains("live tv") { return AmenityChip(kind: .video, label: "ТВ на борту") }
            return AmenityChip(kind: .other, label: raw)
        }
    }

    /// "76 cm" → "76 см".
    static func legroom(_ raw: String) -> String {
        raw.replacingOccurrences(of: #"\bcm\b"#, with: "см", options: .regularExpression)
            .replacingOccurrences(of: #"\bin\b"#, with: "дюйм.", options: .regularExpression)
    }

    static func kilograms(_ carbon: CarbonEmissions) -> String? {
        carbon.thisFlightGrams.map { "\(($0 + 500) / 1000) кг" }
    }

    /// "−12% к обычному"; nil without a comparison.
    static func carbonDifference(_ carbon: CarbonEmissions) -> String? {
        guard let percent = carbon.differencePercent else { return nil }
        if percent < 0 { return "−\(-percent)% к обычному" }
        if percent > 0 { return "+\(percent)% к обычному" }
        return "как обычно"
    }
}

extension Flight {
    /// "74 см для ног"; nil without legroom.
    var legroomLabel: String? { legroom.map { "\(FlightDisplay.legroom($0)) для ног" } }

    /// "Airbus A319 · 74 см" for the trip card; nil when the provider sent neither field.
    var aircraftShortLabel: String? {
        let parts = [airplane, legroom.map(FlightDisplay.legroom)].compactMap { $0 }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }

    var sourceCaption: String {
        let origin = source == sourceSerpApi ? "Данные Google Flights." : "Источник: \(source)."
        return "\(origin) Сохраняется план поездки, билет не покупается."
    }
}
