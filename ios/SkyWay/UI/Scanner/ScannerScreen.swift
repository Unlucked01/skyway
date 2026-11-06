import PhotosUI
import SwiftUI

struct ScannerRoute: View {
    let container: AppContainer
    @State private var viewModel: ScannerViewModel
    @State private var camera: CameraAccess = .notDetermined
    @State private var showPicker = false
    @State private var pickedItem: PhotosPickerItem?
    @State private var found = 0
    @Environment(Router.self) private var router
    @Environment(ToastCenter.self) private var toasts

    init(container: AppContainer) {
        self.container = container
        _viewModel = State(initialValue: container.scannerViewModel())
    }

    var body: some View {
        ScannerScreen(
            state: viewModel.state,
            camera: camera,
            send: viewModel.send,
            onAllowCamera: requestCamera,
            onOpenSettings: CameraAccess.openSettings,
            onPickImage: {
                viewModel.send(.imagePickerOpened)
                showPicker = true
            }
        ) {
            if camera == .authorized {
                DataScannerView(
                    isScanning: viewModel.state.isScanning,
                    onCode: { viewModel.send(.codeDetected($0)) },
                    onError: { viewModel.send(.cameraFailed($0)) }
                )
            }
        }
        .photosPicker(isPresented: $showPicker, selection: $pickedItem, matching: .images)
        .onChange(of: showPicker) { _, isShown in
            // Closed without a choice: let the ViewModel resume the camera.
            if !isShown && pickedItem == nil { viewModel.send(.imagePicked(nil)) }
        }
        .onChange(of: pickedItem) { _, item in
            guard let item else { return }
            pickedItem = nil
            Task {
                let data = try? await item.loadTransferable(type: Data.self)
                // Let the picker finish dismissing: presenting the result sheet mid-dismissal loses its background.
                try? await Task.sleep(for: .milliseconds(600))
                viewModel.send(.imagePicked(data))
            }
        }
        .sensoryFeedback(.success, trigger: found)
        .onAppear {
            camera = CameraAccess.current
            // With permission the camera starts by itself, like Android's auto-start.
            if camera == .authorized && viewModel.state.preview == nil { viewModel.send(.startScanning) }
            #if DEBUG
            // `-scanFile <path>`: feeds an image file through the same event as the photo picker.
            let arguments = ProcessInfo.processInfo.arguments
            if let index = arguments.firstIndex(of: "-scanFile"), index + 1 < arguments.count {
                viewModel.send(.imagePicked(FileManager.default.contents(atPath: arguments[index + 1])))
            }
            #endif
        }
        .onDisappear { viewModel.send(.stopScanning) }
        .task {
            for await effect in viewModel.effects {
                switch effect {
                case .openTrip(let id):
                    router.tripsPath = [.trip(id)]
                    router.select(.trips)
                case .showMessage(let text): toasts.show(text)
                case .codeFound: found += 1
                case .requestNotificationPermission:
                    if await !container.requestNotificationPermission() {
                        toasts.show("Без уведомлений напоминаний о вылете не будет. Их можно включить в настройках iOS")
                    }
                }
            }
        }
    }

    private func requestCamera() {
        Task {
            camera = await CameraAccess.request()
            if camera == .authorized { viewModel.send(.startScanning) }
        }
    }
}

/// Mockup "Сканер": camera frame, photo import, "Найдена поездка" sheet.
/// `cameraContent` is a slot so previews and the Simulator can run without a camera.
struct ScannerScreen<Camera: View>: View {
    let state: ScannerState
    let camera: CameraAccess
    let send: (ScannerEvent) -> Void
    var onAllowCamera: () -> Void = {}
    var onOpenSettings: () -> Void = {}
    var onPickImage: () -> Void = {}
    @ViewBuilder let cameraContent: () -> Camera

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                Text("QR-код поездки SkyWay — с экрана друга или из картинки")
                    .font(.subheadline)
                    .foregroundStyle(Palette.label2)
                    .padding(EdgeInsets(top: 0, leading: 16, bottom: 14, trailing: 16))
                cameraBox
                Button(action: onPickImage) {
                    Label("Выбрать изображение", systemImage: "photo")
                }
                .buttonStyle(.tonal)
                .disabled(state.isBusy)
                .padding(EdgeInsets(top: 14, leading: 16, bottom: 0, trailing: 16))
                if let error = state.error {
                    Label(error, systemImage: "exclamationmark.circle")
                        .font(.footnote)
                        .foregroundStyle(Palette.redInk)
                        .padding(EdgeInsets(top: 10, leading: 20, bottom: 0, trailing: 16))
                        .transition(.opacity)
                }
            }
            .animation(.emphasized(), value: state.error)
        }
        .background(Palette.background)
        .navigationTitle("Сканер")
        .navigationBarTitleDisplayMode(.large)
        .sheet(item: Binding(get: { state.preview }, set: { if $0 == nil { send(.dismissPreview) } })) { trip in
            FoundTripSheet(trip: trip, isBusy: state.isBusy, send: send)
        }
    }

    private var cameraBox: some View {
        ZStack {
            RadialGradient(
                colors: [Color(hex: 0x2B3240), Color(hex: 0x151820), Color(hex: 0x0E1015)],
                center: UnitPoint(x: 0.5, y: 0.42), startRadius: 0, endRadius: 300
            )
            cameraContent()
            ScanFrame(isScanning: state.isScanning, isLocked: state.preview != nil)
            if state.preview != nil {
                Image(systemName: "qrcode")
                    .font(.system(size: 110, weight: .ultraLight))
                    .foregroundStyle(.white.opacity(0.92))
                    .transition(.scale(scale: 1.15).combined(with: .opacity))
            }
            if state.isScanning {
                HStack(spacing: 6) {
                    Circle().fill(Palette.green).frame(width: 7, height: 7)
                    Text("Камера активна").font(.system(size: 12))
                }
                .foregroundStyle(.white)
                .padding(.horizontal, 10)
                .frame(height: 26)
                .background(.black.opacity(0.5), in: .capsule)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                .padding(14)
            }
            if state.preview == nil && !state.isScanning { cameraMessage }
            if state.isBusy && state.preview == nil { ProgressView().tint(.white) }
        }
        .frame(height: 340)
        .clipShape(.rect(cornerRadius: 20))
        .padding(.horizontal, 16)
        .animation(.emphasized(), value: state.preview?.tripId)
        .accessibilityElement(children: .contain)
    }

    @ViewBuilder
    private var cameraMessage: some View {
        let (icon, text, button, action): (String, String, String?, () -> Void) = switch camera {
        case .unsupported:
            ("camera.badge.ellipsis", "Камера недоступна на этом устройстве. Выберите изображение с QR-кодом.", nil, {})
        case .notDetermined:
            ("camera", "Камера нужна только для сканирования QR SkyWay. Снимки не сохраняются и никуда не отправляются.", "Разрешить камеру", onAllowCamera)
        case .denied:
            ("camera.badge.ellipsis", "Разрешение камеры нужно только для сканирования. Можно выбрать изображение.", "Открыть настройки", onOpenSettings)
        case .authorized:
            ("pause.circle", "Камера на паузе", "Сканировать", { send(.startScanning) })
        }
        VStack(spacing: 12) {
            Image(systemName: icon).font(.system(size: 30))
            Text(text)
                .font(.subheadline)
                .multilineTextAlignment(.center)
            if let button {
                Button(button, action: action)
                    .buttonStyle(.borderedProminent)
                    .tint(Color(hex: 0x3B6FC2))
            }
        }
        .foregroundStyle(.white)
        .padding(.horizontal, 36)
        .background {
            // Keeps the text readable over the frame corners.
            RoundedRectangle(cornerRadius: 16).fill(Color(hex: 0x151820).opacity(0.85)).padding(-14)
        }
    }
}

/// 220 pt frame with rounded corners: breathes and runs a scan line while scanning,
/// shrinks and turns green when a code is locked (mockup keyframes `breathe`, `scan`, `lock`).
private struct ScanFrame: View {
    let isScanning: Bool
    let isLocked: Bool
    @State private var breathe = false
    @State private var sweep = false

    var body: some View {
        ZStack {
            Corners()
                .stroke(isLocked ? Palette.green : .white, style: StrokeStyle(lineWidth: 4, lineCap: .round))
            if isScanning {
                Capsule()
                    .fill(Color(hex: 0x8DB5F5))
                    .frame(height: 2)
                    .shadow(color: Color(hex: 0x8DB5F5).opacity(0.6), radius: 7)
                    .padding(.horizontal, 10)
                    .frame(maxHeight: .infinity, alignment: sweep ? .bottom : .top)
                    .padding(.vertical, 18)
            }
        }
        .frame(width: 220, height: 220)
        .scaleEffect(isLocked ? 0.74 : (breathe && isScanning ? 1.04 : 1))
        .animation(.emphasized(), value: isLocked)
        .onAppear {
            withAnimation(.easeInOut(duration: 1.2).repeatForever(autoreverses: true)) {
                breathe = true
                sweep = true
            }
        }
        .accessibilityHidden(true)
    }
}

/// Four 40 pt corner brackets with an 18 pt radius.
private struct Corners: Shape {
    func path(in rect: CGRect) -> Path {
        let length: CGFloat = 40, radius: CGFloat = 18
        var path = Path()
        for (corner, xDir, yDir) in [
            (CGPoint(x: rect.minX, y: rect.minY), 1.0, 1.0),
            (CGPoint(x: rect.maxX, y: rect.minY), -1.0, 1.0),
            (CGPoint(x: rect.minX, y: rect.maxY), 1.0, -1.0),
            (CGPoint(x: rect.maxX, y: rect.maxY), -1.0, -1.0),
        ] {
            path.move(to: CGPoint(x: corner.x, y: corner.y + yDir * length))
            path.addLine(to: CGPoint(x: corner.x, y: corner.y + yDir * radius))
            path.addQuadCurve(to: CGPoint(x: corner.x + xDir * radius, y: corner.y), control: corner)
            path.addLine(to: CGPoint(x: corner.x + xDir * length, y: corner.y))
        }
        return path
    }
}

/// "Найдена поездка": what the QR holds, nothing is saved until "Добавить в поездки".
struct FoundTripSheet: View {
    let trip: SavedTrip
    let isBusy: Bool
    let send: (ScannerEvent) -> Void
    @Environment(\.accent) private var accent

    var body: some View {
        let flight = trip.flight
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 10) {
                Image(systemName: "checkmark.circle.fill")
                    .font(.system(size: 30))
                    .foregroundStyle(.white, Palette.green)
                VStack(alignment: .leading, spacing: 0) {
                    Text("Найдена поездка").font(.system(size: 22, weight: .bold))
                    Text("QR SkyWay · формат v\(TripCodec.version)").font(.footnote).foregroundStyle(Palette.label2)
                }
                Spacer()
                Button { send(.dismissPreview) } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 12, weight: .bold))
                        .foregroundStyle(Palette.label2)
                        .frame(width: 30, height: 30)
                        .background(Palette.fill, in: .circle)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Закрыть")
            }

            VStack(alignment: .leading, spacing: 10) {
                RouteTimes(flight: flight, timeSize: 22, subFont: .footnote)
                Text("\(flight.departureDayLabel) · \(flight.airline) \(flight.flightNumber) · прямой")
                    .font(.footnote)
            }
            .padding(EdgeInsets(top: 14, leading: 16, bottom: 14, trailing: 16))
            .background(accent.fill, in: .rect(cornerRadius: 14))
            .padding(.top, 16)

            HStack {
                Text("Цена при сохранении")
                Spacer()
                Text(flight.priceLabel).fontWeight(.semibold).monospacedDigit()
            }
            .frame(minHeight: 48)
            .overlay(alignment: .bottom) { Rectangle().fill(Palette.separator).frame(height: 0.5) }
            .padding(.top, 6)

            Label("Данные из QR не сверяются с источником цен", systemImage: "exclamationmark.triangle")
                .font(.footnote)
                .foregroundStyle(Palette.label2)
                .labelStyle(WarningLabelStyle())
                .padding(.top, 10)

            Button { send(.importTapped) } label: {
                Label("Добавить в поездки", systemImage: "plus")
            }
            .buttonStyle(.filled)
            .disabled(isBusy)
            .padding(.top, 16)

            Button("Сканировать ещё") { send(.dismissPreview) }
                .frame(maxWidth: .infinity, minHeight: 44)
                .padding(.top, 6)
        }
        .padding(EdgeInsets(top: 24, leading: 16, bottom: 8, trailing: 16))
        .presentationDetents([.height(480), .large])
        .presentationDragIndicator(.visible)
        .presentationCornerRadius(16)
        .presentationBackground(Palette.cell)
    }
}

private struct WarningLabelStyle: LabelStyle {
    func makeBody(configuration: Configuration) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 6) {
            configuration.icon.foregroundStyle(Palette.warning)
            configuration.title
        }
    }
}

#if DEBUG
#Preview("Сканер — найдена поездка") {
    NavigationStack {
        ScannerScreen(state: ScannerState(preview: PreviewData.importedTrip), camera: .authorized, send: { _ in }) { EmptyView() }
    }
}

#Preview("Сканер — без разрешения") {
    NavigationStack {
        ScannerScreen(state: ScannerState(), camera: .denied, send: { _ in }) { EmptyView() }
    }
}

#Preview("Сканер — идёт сканирование, тёмная") {
    NavigationStack {
        ScannerScreen(state: ScannerState(isScanning: true), camera: .authorized, send: { _ in }) { EmptyView() }
    }
    .preferredColorScheme(.dark)
}
#endif
