import SwiftUI

/// Mockup "Выбор аэропорта": `.searchable` list in a sheet, "Совпадения" with the typed part
/// highlighted, "Недавние", and the whole reference list when nothing is typed.
struct AirportPickerSheet: View {
    let field: AirportField
    let airports: [Airport]
    let recent: [Airport]
    let onSelect: (String) -> Void

    @State private var query = ""
    @Environment(\.dismiss) private var dismiss
    @Environment(\.accent) private var accent

    private var matches: [Airport] { AirportMatcher.match(airports, query: query) }
    private var isSearching: Bool { !query.trimmingCharacters(in: .whitespaces).isEmpty }

    var body: some View {
        NavigationStack {
            List {
                if isSearching {
                    if !matches.isEmpty {
                        Section {
                            ForEach(Array(matches.enumerated()), id: \.element.iata) { index, airport in
                                matchRow(airport).staggered(index)
                            }
                        } header: { header("Совпадения") }
                    }
                } else {
                    if !recent.isEmpty {
                        Section {
                            ForEach(Array(recent.enumerated()), id: \.element.iata) { index, airport in
                                recentRow(airport).staggered(index)
                            }
                        } header: { header("Недавние") }
                    }
                    Section {
                        ForEach(airports) { airport in matchRow(airport) }
                    } header: { header("Все аэропорты") }
                }
            }
            .listStyle(.insetGrouped)
            .overlay {
                if isSearching && matches.isEmpty {
                    ContentUnavailableView("Такого аэропорта нет в справочнике", systemImage: "airplane.circle", description: Text("Проверьте название города или код IATA"))
                }
            }
            .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always), prompt: "Город или код аэропорта")
            .navigationTitle(field.title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Отмена") { dismiss() }
                }
            }
        }
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
    }

    private func header(_ text: String) -> some View {
        Text(text).textCase(nil)
    }

    private func matchRow(_ airport: Airport) -> some View {
        Button { select(airport) } label: {
            HStack(spacing: 12) {
                Text(airport.iata)
                    .font(.system(size: 13, weight: .semibold))
                    .kerning(0.3)
                    .foregroundStyle(accent.ink)
                    .frame(width: 44, height: 28)
                    .background(accent.fill, in: .rect(cornerRadius: 7))
                VStack(alignment: .leading, spacing: 0) {
                    Text(highlighted(airport.shortCity))
                    Text(airport.airportName ?? "Аэропорт \(airport.iata)")
                        .font(.subheadline)
                        .foregroundStyle(Palette.label2)
                }
                Spacer(minLength: 0)
            }
            .foregroundStyle(Palette.label)
            .frame(minHeight: 42)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(airport.city), \(airport.iata)")
    }

    private func recentRow(_ airport: Airport) -> some View {
        Button { select(airport) } label: {
            HStack(spacing: 12) {
                Image(systemName: "clock")
                    .font(.system(size: 20))
                    .foregroundStyle(Palette.label2)
                    .frame(width: 44)
                VStack(alignment: .leading, spacing: 0) {
                    Text(airport.shortCity)
                    Text(airport.airportName ?? "Аэропорт \(airport.iata)")
                        .font(.subheadline)
                        .foregroundStyle(Palette.label2)
                }
                Spacer(minLength: 0)
                Text(airport.iata).monospacedDigit().foregroundStyle(Palette.label2)
            }
            .foregroundStyle(Palette.label)
            .frame(minHeight: 42)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(airport.city), \(airport.iata)")
    }

    /// Typed part in semibold ("**Пар**иж").
    private func highlighted(_ text: String) -> AttributedString {
        var result = AttributedString(text)
        let needle = query.trimmingCharacters(in: .whitespaces)
        if !needle.isEmpty, let range = result.range(of: needle, options: .caseInsensitive) {
            result[range].font = .body.weight(.semibold)
        }
        return result
    }

    private func select(_ airport: Airport) {
        onSelect(airport.iata)
        dismiss()
    }
}

#if DEBUG
#Preview("Выбор аэропорта") {
    Text("Поиск").sheet(isPresented: .constant(true)) {
        AirportPickerSheet(field: .origin, airports: PreviewData.airports, recent: [PreviewData.svo, PreviewData.ist], onSelect: { _ in })
    }
}
#endif
