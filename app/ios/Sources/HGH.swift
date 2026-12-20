import SwiftUI
import UIKit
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
