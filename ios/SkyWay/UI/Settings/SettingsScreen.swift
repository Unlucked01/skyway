import SwiftUI

struct SettingsRoute: View {
    @State private var viewModel: SettingsViewModel
    @Environment(Router.self) private var router
    @Environment(ToastCenter.self) private var toasts
    @Environment(\.currentTab) private var tab

    init(container: AppContainer) {
        _viewModel = State(initialValue: container.settingsViewModel())
    }

    var body: some View {
        SettingsScreen(state: viewModel.state, send: viewModel.send)
            .task { await viewModel.start() }
            .task {
                for await effect in viewModel.effects {
                    switch effect {
                    case .showMessage(let text): toasts.show(text)
                    case .openAccentPicker: router.push(.accentPicker, in: tab)
                    case .navigateBack: router.pop(in: tab)
                    }
                }
            }
    }
}

/// Mockup "Настройки": inset grouped list, segmented theme, accent row, cache, about.
struct SettingsScreen: View {
    let state: SettingsState
    let send: (SettingsEvent) -> Void

    var body: some View {
        List {
            if case .content(let theme, let accent, let version) = state {
                Section {
                    Picker("Тема", selection: Binding(get: { theme }, set: { send(.themeSelected($0)) })) {
                        ForEach(ThemeMode.allCases, id: \.self) { Text($0.title).tag($0) }
                    }
                    .pickerStyle(.segmented)
                    .labelsHidden()
                    .listRowInsets(EdgeInsets(top: 8, leading: 16, bottom: 8, trailing: 16))
                    Button { send(.accentTapped) } label: {
                        HStack {
                            Text("Акцентный цвет").foregroundStyle(Palette.label)
                            Spacer()
                            AccentSwatch(accent: accent)
                            Image(systemName: "chevron.right")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(Palette.label3)
                                .padding(.leading, 4)
                        }
                        .contentShape(.rect)
                    }
                    .accessibilityValue(accent.title)
                } header: { Text("Оформление").textCase(nil) }
                .staggered(0)

                Section {
                    LabeledContent("Источник цен", value: "Google Flights")
                    Button("Очистить кэш поиска") { send(.clearCacheTapped) }
                } header: {
                    Text("Данные").textCase(nil)
                } footer: {
                    Text("Поездки и избранное останутся")
                }
                .staggered(1)

                Section {
                    LabeledContent {
                        Text(version)
                    } label: {
                        Wordmark(size: 17, weight: .semibold)
                    }
                } header: {
                    Text("О приложении").textCase(nil)
                } footer: {
                    Text("Учебный проект. Билеты не продаются.")
                }
                .staggered(2)
            }
        }
        .listStyle(.insetGrouped)
        .navigationTitle("Настройки")
        .navigationBarTitleDisplayMode(.inline)
    }
}

struct AccentSwatch: View {
    let accent: AccentChoice

    var body: some View {
        Circle()
            .fill(accent.tint)
            .frame(width: 22, height: 22)
            .padding(2)
            .background(Palette.cell, in: .circle)
            .overlay(Circle().strokeBorder(Palette.label3, lineWidth: 1))
            .accessibilityLabel(accent.title)
    }
}

/// Accent colour choice, pushed from Settings.
struct AccentPickerRoute: View {
    @State private var viewModel: SettingsViewModel

    init(container: AppContainer) {
        _viewModel = State(initialValue: container.settingsViewModel())
    }

    var body: some View {
        List {
            if case .content(_, let selected, _) = viewModel.state {
                ForEach(AccentChoice.allCases) { accent in
                    Button { viewModel.send(.accentSelected(accent)) } label: {
                        HStack(spacing: 12) {
                            Circle().fill(accent.tint).frame(width: 22, height: 22)
                            Text(accent.title).foregroundStyle(Palette.label)
                            Spacer()
                            if accent == selected { Image(systemName: "checkmark").fontWeight(.semibold).foregroundStyle(.tint) }
                        }
                        .contentShape(.rect)
                    }
                    .sensoryFeedback(.selection, trigger: selected)
                }
            }
        }
        .listStyle(.insetGrouped)
        .navigationTitle("Акцентный цвет")
        .navigationBarTitleDisplayMode(.inline)
        .task { await viewModel.start() }
    }
}

#if DEBUG
#Preview("Настройки") {
    NavigationStack { SettingsScreen(state: .content(themeMode: .system, accent: .blue, appVersion: "1.0"), send: { _ in }) }
}

#Preview("Настройки — тёмная") {
    NavigationStack { SettingsScreen(state: .content(themeMode: .dark, accent: .blue, appVersion: "1.0"), send: { _ in }) }
        .preferredColorScheme(.dark)
}
#endif
