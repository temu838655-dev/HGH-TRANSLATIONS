import SwiftUI
import UIKit
import Darwin

private func discoveryTargets(_ host: String) -> [in_addr]? {
    if !host.isEmpty {
        var ip = in_addr()
        guard inet_pton(AF_INET, host, &ip) == 1 else { return nil }
        return [ip]
    }
    var targets = [UInt32: in_addr]()
    var list: UnsafeMutablePointer<ifaddrs>?
    if getifaddrs(&list) == 0, let head = list {
        defer { freeifaddrs(head) }
        var cursor: UnsafeMutablePointer<ifaddrs>? = head
        while let iface = cursor?.pointee {
            cursor = iface.ifa_next
            let flags = Int32(iface.ifa_flags)
            guard (flags & IFF_UP) != 0, (flags & IFF_LOOPBACK) == 0, (flags & IFF_BROADCAST) != 0,
                  let addr = iface.ifa_addr, addr.pointee.sa_family == sa_family_t(AF_INET),
                  let bcast = iface.ifa_dstaddr, bcast.pointee.sa_family == sa_family_t(AF_INET) else { continue }
            let ip = bcast.withMemoryRebound(to: sockaddr_in.self, capacity: 1) { $0.pointee.sin_addr }
            targets[ip.s_addr] = ip
        }
    }
    var fallback = in_addr()
    if inet_pton(AF_INET, "255.255.255.255", &fallback) == 1 {
        targets[fallback.s_addr] = fallback
    }
    return Array(targets.values)
}

func discover(_ host: String) -> String {
    guard let targets = discoveryTargets(host) else { return "IPv4 không hợp lệ" }
    let fd = socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP)
    guard fd >= 0 else { return "Không mở được UDP" }
    defer { close(fd) }
    var yes: Int32 = 1
    setsockopt(fd, SOL_SOCKET, SO_BROADCAST, &yes, socklen_t(MemoryLayout<Int32>.size))
    setsockopt(fd, SOL_SOCKET, SO_REUSEADDR, &yes, socklen_t(MemoryLayout<Int32>.size))
    var found = Set<String>()
    var item = pollfd(fd: fd, events: Int16(POLLIN), revents: 0)
    let start = ProcessInfo.processInfo.systemUptime
    let until = start + 3.0
    var sent = 0

    func drain(until deadline: TimeInterval) {
        while ProcessInfo.processInfo.systemUptime < deadline {
            guard poll(&item, 1, 200) > 0 else { continue }
            var buf = [CChar](repeating: 0, count: 2049)
            var peer = sockaddr_in()
            var size = socklen_t(MemoryLayout<sockaddr_in>.size)
            let n = withUnsafeMutablePointer(to: &peer) { ptr in
                ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) {
                    recvfrom(fd, &buf, 2048, 0, $0, &size)
                }
            }
            if n <= 0 { continue }
            let code = hgh_status(buf)
            if code == 0 { continue }
            let text = String(cString: buf)
            var kind = "", name = ""
            for line in text.split(whereSeparator: { $0.isNewline }) {
                guard let sep = line.firstIndex(of: ":") else { continue }
                let key = line[..<sep].trimmingCharacters(in: .whitespaces).lowercased()
                let value = line[line.index(after: sep)...].trimmingCharacters(in: .whitespaces)
                if key == "host-type" { kind = value }
                else if key == "host-name" { name = value }
            }
            var label = String(cString: inet_ntoa(peer.sin_addr)) + (code == 620 ? " · Đang nghỉ" : " · Đang bật")
            if !kind.isEmpty { label += " · " + kind }
            if !name.isEmpty { label += " · " + name }
            found.insert(label)
        }
    }

    for round in 0..<2 {
        if round == 1 && !found.isEmpty { break }
        for target in targets {
            var address = sockaddr_in()
            address.sin_len = UInt8(MemoryLayout<sockaddr_in>.size)
            address.sin_family = sa_family_t(AF_INET)
            address.sin_addr = target
            for version: Int32 in [0, 1] {
                address.sin_port = UInt16(hgh_port(version)).bigEndian
                let data = hgh_search(version)!
                let count = withUnsafePointer(to: &address) { ptr in
                    ptr.withMemoryRebound(to: sockaddr.self, capacity: 1) {
                        sendto(fd, data, strlen(data), 0, $0, socklen_t(MemoryLayout<sockaddr_in>.size))
                    }
                }
                if count >= 0 { sent += 1 }
            }
        }
        if round == 0 { drain(until: min(until, start + 0.45)) }
    }
    drain(until: until)
    if found.isEmpty && sent == 0 { return "Không gửi được UDP. Kiểm tra quyền Mạng cục bộ và nhập IPv4." }
    return found.isEmpty ? "Không tìm thấy máy. Kiểm tra Remote Play và cùng Wi-Fi/LAN hoặc nhập IPv4." : found.sorted().joined(separator: "\n")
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
