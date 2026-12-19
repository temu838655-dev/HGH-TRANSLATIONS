import SwiftUI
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

@main struct HGH: App {
    var body: some Scene { WindowGroup { Home() } }
}
struct Home: View {
    @State private var showPlay = false
    @State private var showXbox = false
    @State private var showTranslation = false
    @State private var ip = ""
    @State private var result = "Chưa dò máy"
    @State private var busy = false
    @State private var speaker = AVSpeechSynthesizer()
    var body: some View {
        ZStack {
            Color(red: 0.035, green: 0.086, blue: 0.153).ignoresSafeArea()
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    Text("HGH   /   TRANSLATIONS                       LAN   •   01").foregroundColor(.mint).font(.caption.bold())
                    Text("Tìm PlayStation").font(.largeTitle.bold())
                    Text("PS4  +  PS5    ·    Cùng mạng Wi-Fi    ·    Bản thử dò máy").foregroundColor(.secondary)
                    TextField("IPv4 hoặc để trống để tự dò", text: $ip).textFieldStyle(.roundedBorder).keyboardType(.decimalPad)
                    HStack {
                        Button("Dò trong mạng") {
                            busy = true
                            result = "Đang dò…"
                            let host = ip
                            Task {
                                result = await Task.detached { discover(host) }.value
                                busy = false
                            }
                        }.disabled(busy)
                        Button("Nghe thử tiếng Việt") {
                            guard let voice = AVSpeechSynthesisVoice(language: "vi-VN") else { result = "Thiếu giọng Việt"; return }
                            let line = AVSpeechUtterance(string: "Chào mừng bạn đến với trò chơi")
                            line.voice = voice
                            speaker.speak(line)
                        }
                        Button("Tay cầm") { result = GCController.controllers().first?.vendorName ?? "Chưa kết nối tay cầm" }
                    }.buttonStyle(.borderedProminent).tint(.mint).foregroundColor(.black)
                    Text(result)
                    Button("Dịch phụ đề từ ảnh hoặc văn bản") { showTranslation = true }
                        .foregroundColor(.mint)
                        .sheet(isPresented: $showTranslation) { Subtitles() }
                    Button("Ghép và chơi PS4 / PS5") { showPlay = true }
                        .fullScreenCover(isPresented: $showPlay) { PlayView(ip: ip) }
                    Button("Xbox · WebRTC qua Companion") { showXbox = true }
                        .fullScreenCover(isPresented: $showXbox) { XboxView() }
                }.padding(24)
            }.scrollDismissesKeyboard(.immediately)
        }.preferredColorScheme(.dark)
    }
}
