import SwiftUI
import UIKit
import AVFoundation
import GameController
import Darwin

func discover(_ host: String) -> String {
    var ip = in_addr()
    guard inet_pton(AF_INET, host.isEmpty ? "255.255.255.255" : host, &ip) == 1 else { return "IPv4 không hợp lệ" }
    let fd = socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP)
    guard fd >= 0 else { return "Không mở được UDP" }
    defer { close(fd) }
    var yes: Int32 = 1
    setsockopt(fd, SOL_SOCKET, SO_BROADCAST, &yes, 4)
    var address = sockaddr_in()
    address.sin_len = UInt8(MemoryLayout<sockaddr_in>.size)
    address.sin_family = sa_family_t(AF_INET)
    address.sin_addr = ip
    for version: Int32 in [0,1] {
        address.sin_port = UInt16(hgh_port(version)).bigEndian
        let data = hgh_search(version)!
        let count = withUnsafePointer(to: &address) { ptr in
            ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) {
                sendto(fd, data, strlen(data), 0, $0, socklen_t(MemoryLayout<sockaddr_in>.size))
            }
        }
        if count < 0 { return "Không gửi được UDP. Kiểm tra quyền LAN và nhập IPv4." }
    }
    var item = pollfd(fd: fd, events: Int16(POLLIN), revents: 0)
    let until = ProcessInfo.processInfo.systemUptime + 2.2
    var found = Set<String>()
    while ProcessInfo.processInfo.systemUptime < until {
        guard poll(&item, 1, 200) > 0 else { continue }
        var buf = [CChar](repeating: 0, count: 2049)
        var size = socklen_t(MemoryLayout<sockaddr_in>.size)
        let n = withUnsafeMutablePointer(to: &address) { ptr in
            ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) {
                recvfrom(fd, &buf, 2048, 0, $0, &size)
            }
        }
        if n <= 0 { break }
        let code = hgh_status(buf)
        if code != 0 {
            found.insert(String(cString: inet_ntoa(address.sin_addr)) + (code == 620 ? " · Đang nghỉ" : " · Đang bật"))
        }
    }
    return found.isEmpty ? "Không tìm thấy máy. Thử nhập IPv4." : found.sorted().joined(separator: "\n")
}

@MainActor final class DisplayPolicy: NSObject, UIApplicationDelegate {
    private static var allowed: UIInterfaceOrientationMask = .portrait

    func application(_ application: UIApplication,
                     supportedInterfaceOrientationsFor window: UIWindow?) -> UIInterfaceOrientationMask {
        Self.allowed
    }

    static func apply(landscape: Bool) {
        let target: UIInterfaceOrientationMask = landscape ? .landscape : .portrait
        guard allowed != target else { return }
        allowed = target
        for case let scene as UIWindowScene in UIApplication.shared.connectedScenes
            where scene.activationState == .foregroundActive || scene.activationState == .foregroundInactive {
            for window in scene.windows where window.isKeyWindow {
                var controller = window.rootViewController
                while let current = controller {
                    current.setNeedsUpdateOfSupportedInterfaceOrientations()
                    controller = current.presentedViewController
                }
            }
            scene.requestGeometryUpdate(.iOS(interfaceOrientations: target))
        }
    }
}

struct GameOrientation: View {
    @Binding var landscape: Bool
    var body: some View {
        Picker("Khi chơi", selection: $landscape) {
            Text("Chơi dọc").tag(false)
            Text("Chơi ngang").tag(true)
        }.pickerStyle(.segmented)
    }
}

struct GameRotationButton: View {
    @Binding var landscape: Bool
    var body: some View {
        Button {
            landscape.toggle()
            DisplayPolicy.apply(landscape: landscape)
        } label: {
            Image(systemName: "arrow.triangle.2.circlepath").frame(minWidth: 28, minHeight: 30)
        }
        .accessibilityLabel(landscape ? "Chuyển sang dọc" : "Chuyển sang ngang")
        .accessibilityIdentifier("rotateGameplay")
    }
}

@main struct HGH: App {
    @UIApplicationDelegateAdaptor(DisplayPolicy.self) private var displayPolicy
    var body: some Scene { WindowGroup { Home() } }
}
struct Home: View {
    @Environment(\.horizontalSizeClass) private var sizeClass
    @State private var showPlay = false
    @State private var showXbox = false
    @State private var showTranslation = false
    @State private var ip = ""
    @State private var result = "Chưa dò máy"
    @State private var busy = false
    @State private var speaker = AVSpeechSynthesizer()
    private let mint = Color(red: 0.45, green: 0.96, blue: 0.85)
    private let lilac = Color(red: 0.77, green: 0.72, blue: 1)

    private func heading(_ title: String, color: Color) -> some View {
        Text(title).font(.caption2.bold()).tracking(1.1).foregroundStyle(color)
    }

    private var network: some View {
        VStack(alignment: .leading, spacing: 10) {
            heading("CONSOLE TRANSLATOR  &  REMOTE AI", color: mint)
            Text("Tìm PlayStation").font(.title.bold())
            Text("Kết nối điện thoại và máy chơi game cùng mạng Wi-Fi.")
                .font(.subheadline).foregroundStyle(.secondary)
            TextField("IPv4 hoặc để trống để tự dò", text: $ip)
                .textFieldStyle(.roundedBorder).keyboardType(.decimalPad)
            Button {
                busy = true
                result = "Đang dò…"
                let host = ip
                Task {
                    result = await Task.detached { discover(host) }.value
                    busy = false
                }
            } label: {
                Label("Dò trong mạng", systemImage: "wifi")
            }.disabled(busy)
            Text(result).font(.subheadline).foregroundStyle(mint)
        }
        .padding(18)
        .background(LinearGradient(colors: [Color(red: 0.11, green: 0.23, blue: 0.29),
                                            Color(red: 0.13, green: 0.14, blue: 0.25)],
                                   startPoint: .topLeading, endPoint: .bottomTrailing),
                    in: RoundedRectangle(cornerRadius: 24))
    }

    private var controls: some View {
        VStack(alignment: .leading, spacing: 9) {
            heading("CHƠI TỪ XA", color: mint)
            Button { showPlay = true } label: {
                Label("Ghép và chơi PS4 / PS5", systemImage: "gamecontroller.fill")
            }
            .buttonStyle(HomeAction(primary: true))
            .fullScreenCover(isPresented: $showPlay) { PlayView(ip: ip) }
            Button { showXbox = true } label: {
                Label("Xbox · WebRTC qua Companion", systemImage: "antenna.radiowaves.left.and.right")
            }
            .fullScreenCover(isPresented: $showXbox) { XboxView() }
            heading("PHỤ ĐỀ & GIỌNG ĐỌC", color: lilac).padding(.top, 8)
            Button { showTranslation = true } label: {
                Label("Dịch phụ đề từ ảnh hoặc văn bản", systemImage: "text.viewfinder")
            }
            .sheet(isPresented: $showTranslation) { Subtitles() }
            HStack {
                Button("Nghe thử tiếng Việt") {
                    guard let voice = AVSpeechSynthesisVoice(language: "vi-VN") else { result = "Thiếu giọng Việt"; return }
                    let line = AVSpeechUtterance(string: "Chào mừng bạn đến với trò chơi")
                    line.voice = voice
                    speaker.stopSpeaking(at: .immediate)
                    speaker.speak(line)
                }
                Button("Tay cầm") { result = GCController.controllers().first?.vendorName ?? "Chưa kết nối tay cầm" }
            }
        }.padding(.vertical, 10)
    }

    var body: some View {
        ScrollView {
            let layout = sizeClass == .compact
                ? AnyLayout(VStackLayout(spacing: 16))
                : AnyLayout(HStackLayout(alignment: .top, spacing: 22))
            layout {
                network.frame(maxWidth: .infinity)
                controls.frame(maxWidth: .infinity)
            }
            .buttonStyle(HomeAction())
            .frame(maxWidth: 940)
            .padding(.horizontal, 20).padding(.vertical, 14)
        }
        .scrollDismissesKeyboard(.immediately)
        .background(LinearGradient(colors: [Color(red: 0.06, green: 0.12, blue: 0.20),
                                            Color(red: 0.07, green: 0.06, blue: 0.14)],
                                   startPoint: .topLeading, endPoint: .bottomTrailing).ignoresSafeArea())
        .preferredColorScheme(.dark)
    }
}

private struct HomeAction: ButtonStyle {
    var primary = false
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.subheadline.weight(.semibold))
            .foregroundStyle(primary ? Color.black : Color.white)
            .padding(.horizontal, 10).padding(.vertical, 6)
            .frame(maxWidth: .infinity, minHeight: 46)
            .background(LinearGradient(colors: primary
                ? [Color(red: 0.45, green: 0.96, blue: 0.85), Color(red: 0.48, green: 0.85, blue: 1)]
                : [Color(red: 0.15, green: 0.19, blue: 0.29), Color(red: 0.13, green: 0.14, blue: 0.24)],
                startPoint: .topLeading, endPoint: .bottomTrailing), in: RoundedRectangle(cornerRadius: 16))
            .opacity(configuration.isPressed ? 0.7 : 1)
    }
}
