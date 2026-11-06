import Foundation
import Testing
@testable import SkyWay

@Suite("Formatting, display and routing")
struct FormattingTests {
    @Test func rublesAndCompactPrices() {
        #expect(Format.rubles(845_000) == "8\u{00A0}450 ₽")
        #expect(Format.rubles(12_345_600) == "123\u{00A0}456 ₽")
        #expect(Format.compactRubles(692_000) == "6,9к")
        #expect(Format.compactRubles(700_000) == "7к")
        #expect(Format.compactRubles(50_000) == "500")
        #expect(Format.compactRubles(123_456_700) == "1234к")
    }

    @Test func pluralsAndDays() {
        #expect(Format.flightsCount(1) == "1 рейс")
        #expect(Format.flightsCount(3) == "3 рейса")
        #expect(Format.flightsCount(6) == "6 рейсов")
        #expect(Format.flightsCount(11) == "11 рейсов")
        #expect(Format.daysUntil(14) == "через 14 дней")
        #expect(Format.daysUntil(22) == "через 22 дня")
        #expect(Format.daysUntil(1) == "завтра")
        #expect(Format.daysUntil(0) == "сегодня")
        #expect(Format.daysUntil(-1) == "прошла")
        #expect(Format.duration(75) == "1 ч 15 мин")
        #expect(Format.duration(120) == "2 ч")
        #expect(Format.duration(45) == "45 мин")
    }

    @Test func datesInAirportTimeZones() {
        let flight = Fixtures.flight
        #expect(flight.timesLabel == "10:00 – 11:30")
        #expect(flight.departureDayLabel == "чт, 19 нояб")
        #expect(Format.weekdayDayMonth(isoDate: "2026-11-20") == "пт, 20 нояб")
        #expect(flight.daysUntilDeparture(now: Instant.parse("2026-11-05T23:30:00Z")!) == 13, "already Nov 6 in Paris")
        #expect(Format.shortCity("Москва · Шереметьево") == "Москва")
    }

    @Test func amenityChipsDropDuplicatesOfOtherRows() {
        let chips = FlightDisplay.amenityChips(["Average legroom (74 cm)", "Wi-Fi for a fee", "In-seat USB outlet", "Stream media to your device", "Carbon emissions estimate: 61 kg", "Sleeper seat"])
        #expect(chips.map(\.label) == ["Wi-Fi платно", "Розетка USB", "Видео на телефон", "Sleeper seat"])
        #expect(FlightDisplay.legroom("76 cm") == "76 см")
        #expect(FlightDisplay.carbonDifference(CarbonEmissions(differencePercent: -12)) == "−12% к обычному")
        #expect(FlightDisplay.kilograms(CarbonEmissions(thisFlightGrams: 61_600)) == "62 кг")
    }

    @Test func airportMatching() {
        let airports = [
            Airport(iata: "CDG", city: "Париж", timezone: "Europe/Paris"),
            Airport(iata: "SVO", city: "Москва · Шереметьево", timezone: "Europe/Moscow"),
            Airport(iata: "PAR", city: "Непарижск", timezone: "Europe/Paris"),
        ]
        #expect(AirportMatcher.match(airports, query: "пар").map(\.iata) == ["CDG", "PAR"])
        #expect(AirportMatcher.match(airports, query: "svo").map(\.iata) == ["SVO"])
        #expect(AirportMatcher.match(airports, query: "  ").isEmpty)
    }

    @Test @MainActor func deepLinksAndQuickActionsSwitchTabs() {
        let router = Router()
        router.searchPath = [.settings]
        router.handleQuickAction(QuickAction.trips)
        #expect(router.tab == .trips)
        #expect(router.searchPath == [.settings], "a quick action never stacks onto Search")
        router.handleQuickAction(QuickAction.scan)
        #expect(router.tab == .scanner)
        #expect(router.open(URL(string: "skyway://trip/abc")!))
        #expect(router.tab == .trips)
        #expect(router.tripsPath == [.trip("abc")])
        #expect(!router.open(URL(string: "https://example.com")!))
    }

    @Test @MainActor func dateStripReplacesResultsInsteadOfStacking() {
        let router = Router()
        let first = SearchQuery(origin: "CDG", destination: "FRA", date: "2026-11-19")
        router.push(.results(first), in: .search)
        var next = first
        next.date = "2026-11-20"
        router.replaceTop(with: .results(next), in: .search)
        #expect(router.searchPath == [.results(next)])
    }

    @Test func airlineAvatarParityMatchesJavaHashCode() {
        // Java: "Air France".hashCode() = 866916337 (odd → purple), "Lufthansa" = 1573882316 (even → tint).
        #expect(AirlineAvatar.isPurple("Air France"))
        #expect(!AirlineAvatar.isPurple("Lufthansa"))
    }
}
