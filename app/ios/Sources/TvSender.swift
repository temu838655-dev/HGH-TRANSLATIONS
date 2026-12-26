import SwiftUI
import VisionKit
import AVFoundation
import Network
import Darwin

// A single, opt-in Wi-Fi listener. Its connection callbacks and session state
// are serialized on the main queue. No captions, codes or tickets go to disk.
@MainActor final class TvSender: ObservableObject {
    static let shared = TvSender()
    @Published private(set) var base: URL?
    @Published private(set) var status = ""
    @Published private(set) var running = false
    @Published private(set) var pending = ""
    @Published private(set) var approved = false

    private var listener: NWListener?
    private var connections: [UUID:NWConnection] = [:]
    private var timer: Timer?
    private var page = Data()
    private var ticket = ""
    private var expires = 0.0
    private var seq = 0
    private var lastPoll = 0.0
    private var offered: Int?
    private var acknowledged: Int?
    private var latest = ""
    private var current = ""
    private var visibleUntil = 0.0
    private var now: TimeInterval { ProcessInfo.processInfo.systemUptime }
    private init() {}

    // Select only the phone's Wi-Fi IPv4 interface. Never use the cellular
    // or VPN address, and do not fall back to an all-interfaces listener.
    fileprivate static func wifi() -> String? {
        var first: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&first) == 0, let head = first else { return nil }
        defer { freeifaddrs(head) }
        var item: UnsafeMutablePointer<ifaddrs>? = head
        while let node = item {
            let entry = node.pointee
            item = entry.ifa_next
            guard let addr = entry.ifa_addr, addr.pointee.sa_family == sa_family_t(AF_INET),
                  String(cString:entry.ifa_name) == "en0" else { continue }
            var name = [CChar](repeating:0, count:Int(NI_MAXHOST))
            if getnameinfo(addr,socklen_t(addr.pointee.sa_len),&name,socklen_t(name.count),nil,0,NI_NUMERICHOST) == 0 {
                return String(cString:name)
            }
        }
        return nil
    }

    func start() {
        guard !running else { return }
        guard let ip = Self.wifi(), let address = IPv4Address(ip) else {
            status = "Hãy kết nối điện thoại với Wi-Fi của TV."
            return
        }
        guard let resource = Bundle.main.url(forResource:"tv-pair",withExtension:"html"),
              let html = try? Data(contentsOf:resource), !html.isEmpty else {
            status = "Thiếu trang ghép TV trong bản ứng dụng này."
            return
        }
        do {
            let parameters = NWParameters.tcp
            parameters.requiredInterfaceType = .wifi
            parameters.requiredLocalEndpoint = .hostPort(host:.ipv4(address),port:.any)
            let server = try NWListener(using:parameters)
            listener = server
            page = html
            running = true
            status = "Đang mở kết nối Wi-Fi…"
            server.stateUpdateHandler = { [weak self,weak server] state in
                Task { @MainActor in
                    guard let self, let server, server === self.listener else { return }
                    switch state {
                    case .ready:
                        guard let port = server.port, let url = URL(string:"http://\(ip):\(port.rawValue)") else {
                            self.stop("Không lấy được địa chỉ Wi-Fi.")
                            return
                        }
                        self.base = url
                        self.status = "Đang chờ TV yêu cầu ghép nối."
                    case .failed(_), .cancelled:
                        self.stop("Không mở được kết nối. Kiểm tra quyền Mạng cục bộ của ứng dụng.")
                    case .waiting(_):
                        self.status = "Đang chờ mạng Wi-Fi và quyền Mạng cục bộ…"
                    default: break
                    }
                }
            }
            server.newConnectionHandler = { [weak self,weak server] connection in
                Task { @MainActor in
                    guard let self, let server, server === self.listener else { connection.cancel(); return }
                    self.accept(connection)
                }
            }
            server.start(queue:.main)
            timer = Timer.scheduledTimer(withTimeInterval:2,repeats:true) { [weak self] _ in
                Task { @MainActor in
                    guard let self, self.running else { return }
                    guard Self.wifi() == ip else {
                        self.stop("Đã đổi mạng Wi-Fi. Hãy ghép lại TV.")
                        return
                    }
                    self.expirePending()
                }
            }
        } catch { stop("Không thể mở máy chủ TV trên Wi-Fi.") }
    }

    func stop(_ message:String = "Đã dừng chia sẻ.") {
        timer?.invalidate()
        timer = nil
        listener?.cancel()
        listener = nil
        for connection in connections.values { connection.cancel() }
        connections.removeAll()
        page = Data()
        base = nil
        running = false
        disconnect(message)
    }

    func disconnect(_ message:String = "Đã ngắt TV. Có thể ghép lại.") {
        pending = ""
        approved = false
        ticket = ""
        latest = ""
        current = ""
        visibleUntil = 0
        expires = 0
        seq = 0
        offered = nil; acknowledged = nil
        status = message
    }

    private func expirePending() {
        if approved && now - lastPoll >= 45 {
            disconnect("TV không phản hồi. Hãy ghép lại trên TV.")
            return
        }
        if approved && !latest.isEmpty && now >= visibleUntil {
            if acknowledged != seq { status = "Chưa có xác nhận cho phụ đề số \(seq)." }
            latest = ""; current = ""; seq += 1
        } else if approved && !current.isEmpty && now >= visibleUntil - 5 {
            latest = current; current = ""; seq += 1
        }
        if !pending.isEmpty && now >= expires {
            disconnect("Mã đã hết hạn. Hãy yêu cầu mã mới trên TV.")
        }
    }

    func approve(_ code:String) {
        expirePending()
        guard !pending.isEmpty, code == pending else { return }
        pending = ""
        approved = true
        lastPoll = now
        status = "Đã ghép TV. Có thể đóng bảng này và bắt đầu chơi."
    }

    func send(_ line:String,previous:String = "") {
        expirePending()
        guard approved else { return }
        current = previous.isEmpty ? "" : String(line.prefix(4096))
        latest = String((previous.isEmpty ? line : previous+"\n"+line).suffix(4096))
        seq += 1
        visibleUntil = now + 8
        if !latest.isEmpty { status = "Đang chờ đầu nhận xác nhận phụ đề số \(seq)…" }
        else if acknowledged != seq-1 { status = "Đã ghép TV." }
    }

    static let themeNames = [
        "Mặc định","Neon biển","Viền neon","Dải màu","Nền kem",
        "Tối giản","Khung game","Điện ảnh","Viền vàng","HUD","Viền mảnh"
    ]

    private static func style() -> [String:Any] {
        let d = UserDefaults.standard
        let scale = d.object(forKey:"hgh.tv.size") as? Double ?? d.object(forKey:"hgh.size") as? Double ?? 1
        let width = d.object(forKey:"hgh.tv.stroke") as? Double ?? d.object(forKey:"hgh.caption.stroke") as? Double ?? 1
        let fill = d.object(forKey:"hgh.tv.fill") as? Int ?? d.object(forKey:"hgh.caption.fill") as? Int ?? 0xffffff
        let edge = d.object(forKey:"hgh.tv.edge") as? Int ?? d.integer(forKey:"hgh.caption.edge")
        let theme = min(10,max(0,d.integer(forKey:"hgh.tv.theme")))
        return ["position":d.object(forKey:"hgh.tv.position") as? Int ?? 2,
                "bold":d.object(forKey:"hgh.tv.bold") as? Bool ?? true,
                "handwriting":d.bool(forKey:"hgh.tv.handwriting"),
                "size":min(200,max(50,Int((scale*100).rounded()))),
                "theme":theme,
                "overlay":true,
                "audioOnly":d.bool(forKey:"hgh.audioOnly"),
                "color":String(format:"#%06X",fill & 0xffffff),
                "outline":String(format:"#%06X",edge & 0xffffff),
                "width":min(8,max(0,Int(width.rounded())))]
    }

    private func accept(_ connection:NWConnection) {
        guard connections.count < 16, base != nil else { connection.cancel(); return }
        let id = UUID()
        connections[id] = connection
        connection.start(queue:.main)
        DispatchQueue.main.asyncAfter(deadline:.now()+5) { [weak self] in self?.close(id) }
        read(id,Data())
    }

    private func close(_ id:UUID) {
        connections.removeValue(forKey:id)?.cancel()
    }

    private func read(_ id:UUID, _ buffer:Data) {
        connections[id]?.receive(minimumIncompleteLength:1,maximumLength:8192) { [weak self] chunk,_,done,error in
            Task { @MainActor in
                guard let self, self.connections[id] != nil else { return }
                guard error == nil, let chunk, !chunk.isEmpty else { self.close(id); return }
                let bytes = buffer + chunk
                guard bytes.count <= 16384 else { self.reply(id,403); return }
                guard let separator = bytes.range(of:Data("\r\n\r\n".utf8)) else {
                    if done { self.reply(id,403) } else { self.read(id,bytes) }
                    return
                }
                let headers = String(decoding:bytes[..<separator.lowerBound],as:UTF8.self).components(separatedBy:"\r\n")
                let line = headers.first?.split(separator:" ") ?? []
                guard line.count == 3, line[2] == "HTTP/1.1" || line[2] == "HTTP/1.0" else {
                    self.reply(id,403); return
                }
                var length:Int?
                for header in headers.dropFirst() {
                    let parts = header.split(separator:":",maxSplits:1,omittingEmptySubsequences:false)
                    guard parts.count == 2 else { self.reply(id,403); return }
                    let key = parts[0].trimmingCharacters(in:.whitespaces).lowercased()
                    if key == "transfer-encoding" { self.reply(id,403); return }
                    if key == "content-length" {
                        guard length == nil, let n = Int(parts[1].trimmingCharacters(in:.whitespaces)),
                              (0...256).contains(n) else { self.reply(id,403); return }
                        length = n
                    }
                }
                if bytes.count < separator.upperBound + (length ?? 0) {
                    if done { self.reply(id,403) } else { self.read(id,bytes) }
                    return
                }
                let body = Data(bytes[separator.upperBound...])
                guard body.count == (length ?? 0) else { self.reply(id,403); return }
                self.route(id,String(line[0]),String(line[1]),body)
            }
        }
    }

    private func route(_ id:UUID,_ method:String,_ target:String,_ body:Data) {
        guard target.hasPrefix("/"), let url = URLComponents(string:target), url.host == nil,
              url.fragment == nil, ["/","/tv/pair","/tv/caption","/tv/disconnect"].contains(url.path)
        else { reply(id,404); return }
        if method == "OPTIONS" { reply(id,204); return }
        if method == "GET" && (url.path == "/" || url.path == "/tv/pair") {
            reply(id,200,page,"text/html"); return
        }
        if method == "POST" && !body.isEmpty {
            guard let object = (try? JSONSerialization.jsonObject(with:body)) as? [String:Any], object.isEmpty
            else { reply(id,403); return }
        }
        expirePending()
        if method == "POST" && url.path == "/tv/pair" {
            guard ticket.isEmpty else { reply(id,403); return }
            ticket = (0..<24).map { _ in String(format:"%02x",Int.random(in:0...255)) }.joined()
            pending = String(format:"%08d",Int.random(in:0...99999999))
            expires = now + 180
            status = "Kiểm tra đủ 8 chữ số trên TV trước khi xác nhận."
            json(id,["code":pending,"session":ticket,"ackSupported":true])
            return
        }
        guard !ticket.isEmpty, let query = url.queryItems, (1...2).contains(query.count),
              query[0].name == "session", query[0].value == ticket else { reply(id,403); return }
        if method == "POST" && url.path == "/tv/disconnect" && query.count == 1 {
            disconnect()
            json(id,["ok":true])
        } else if method == "GET" && url.path == "/tv/caption" {
            var receipt: Int?
            if query.count == 2 {
                guard query[1].name == "ack", let raw = query[1].value,
                      (1...18).contains(raw.count), raw.utf8.allSatisfy({ (48...57).contains($0) }),
                      let number = Int(raw) else { reply(id,403); return }
                receipt = number
            }
            guard approved else { json(id,["ready":false]); return }
            lastPoll = now
            if let n = receipt, let maxOffered = offered, n > 0, n <= maxOffered, n > (acknowledged ?? -1) {
                acknowledged = n
                if n == seq || latest.isEmpty { status = "Đầu nhận đã xác nhận phụ đề số \(n)." }
            }
            if !latest.isEmpty { offered = seq }
            json(id,["ready":true,"seq":seq,"text":latest,"style":Self.style()])
        } else { reply(id,404) }
    }

    private func json(_ id:UUID, _ object:[String:Any]) {
        guard let body = try? JSONSerialization.data(withJSONObject:object) else { reply(id,403); return }
        reply(id,200,body)
    }

    private func reply(_ id:UUID,_ code:Int,_ body:Data = Data(),_ type:String = "application/json") {
        let reason = [200:"OK",204:"No Content",403:"Forbidden",404:"Not Found"][code] ?? "Error"
        let headers = ["HTTP/1.1 \(code) \(reason)", "Content-Type: \(type); charset=utf-8",
                       "Content-Length: \(body.count)", "Cache-Control: no-store", "Connection: close",
                       "Referrer-Policy: no-referrer", "X-Content-Type-Options: nosniff",
                       "Access-Control-Allow-Origin: *", "Access-Control-Allow-Methods: GET, POST, OPTIONS",
                       "Access-Control-Allow-Headers: Content-Type", "Access-Control-Allow-Private-Network: true",
                       "", ""].joined(separator:"\r\n")
        connections[id]?.send(content:Data(headers.utf8)+body,completion:.contentProcessed { [weak self] _ in
            Task { @MainActor in self?.close(id) }
        })
    }
}

@MainActor private struct TVSearch: View {
    @State private var attempt = 0
    @State private var result = ""
    @State private var busy = false

    var body: some View {
        VStack(alignment:.leading,spacing:10) {
            if busy { ProgressView("Đang tìm đầu phát trên Wi-Fi…") }
            else if !result.isEmpty { Text(result).font(.callout) }
            Button("Tìm TV khác trên Wi-Fi") { attempt += 1 }.disabled(busy)
        }.task(id:attempt) {
            busy = true
            guard let ip = TvSender.wifi() else {
                result = "Kết nối Wi-Fi riêng có IPv4 rồi thử lại."
                busy = false
                return
            }
            let message = await Task.detached(priority:.utility) { TVDiscovery.scan(wifi:ip) }.value
            guard !Task.isCancelled else { return }
            result = TvSender.wifi() == ip ? message : "Wi-Fi đã thay đổi. Hãy dò lại."
            busy = false
        }
    }
}

@MainActor struct TVPairing: View {
    @State private var scanning = false
    @State private var scanNote = ""
    @ObservedObject private var sender = TvSender.shared
    @AppStorage("hgh.tv.stroke") private var tvStroke = 1.0
    @AppStorage("hgh.tv.position") private var position = 2
    @AppStorage("hgh.tv.bold") private var bold = true
    @AppStorage("hgh.tv.handwriting") private var handwriting = false
    @AppStorage("hgh.tv.fill") private var tvColor = UserDefaults.standard.object(forKey:"hgh.caption.fill") as? Int ?? 0xffffff
    @AppStorage("hgh.tv.theme") private var tvTheme = 0
    @State private var step = 0
    @AppStorage("hgh.tv.brand") private var brand = 0
    @AppStorage("hgh.tv.method") private var method = 0
    @AppStorage("hgh.tv.size") private var tvScale = UserDefaults.standard.object(forKey:"hgh.size") as? Double ?? 1.0
    private let brands = ["Samsung Tizen","LG webOS","Android TV / Google TV","Trình duyệt TV","Thiết bị khác"]
    private let modes = ["Trình duyệt TV","Ứng dụng nhận phụ đề","HDMI và phụ đề"]
    private let steps = ["Mở Apps, bật Developer Mode theo model. Nhập Host PC IP của máy chạy Tizen Studio, khởi động lại nếu cần. Lấy IP TV, kết nối Device Manager, cài WGT HGH đã ký cho TV rồi mở ứng dụng.","Bật Developer Mode và Key Server nếu cần. Dùng IP TV và passphrase với webOS CLI trên máy tính, kiểm tra phiên bản webOS, cài IPK HGH tương thích rồi mở ứng dụng.","Trên Android TV 9 trở lên, cài APK HGH TV từ máy tính đã được TV cho phép qua ADB. Mở ứng dụng và cấp quyền hiển thị trên ứng dụng khác nếu có.","Mở trình duyệt hỗ trợ Fetch trên TV.","Dùng đầu nhận tương thích giao thức HGH hoặc chọn trình duyệt."]

    private func previewBackground(_ theme:Int) -> AnyShapeStyle {
        switch theme {
        case 1: return AnyShapeStyle(Color(red:0.02,green:0.09,blue:0.16).opacity(0.90))
        case 2: return AnyShapeStyle(Color(red:0.06,green:0.04,blue:0.11).opacity(0.88))
        case 3: return AnyShapeStyle(LinearGradient(colors:[Color(red:0.11,green:0.06,blue:0.23),Color(red:0.06,green:0.17,blue:0.29),Color(red:0.22,green:0.09,blue:0.19)],startPoint:.leading,endPoint:.trailing))
        case 4: return AnyShapeStyle(Color(red:0.97,green:0.95,blue:0.90))
        case 5: return AnyShapeStyle(Color(red:0.04,green:0.04,blue:0.06).opacity(0.75))
        case 6: return AnyShapeStyle(Color(red:0.05,green:0.07,blue:0.10).opacity(0.92))
        case 7: return AnyShapeStyle(Color.black.opacity(0.88))
        case 8: return AnyShapeStyle(Color(red:0.06,green:0.055,blue:0.04).opacity(0.92))
        case 9: return AnyShapeStyle(Color(red:0.03,green:0.09,blue:0.075).opacity(0.90))
        case 10: return AnyShapeStyle(Color(red:0.05,green:0.05,blue:0.06).opacity(0.62))
        default: return AnyShapeStyle(Color(red:0.04,green:0.04,blue:0.06).opacity(0.78))
        }
    }
    private func previewBorder(_ theme:Int) -> Color {
        switch theme {
        case 1: return Color(red:0.13,green:0.83,blue:0.93)
        case 2: return Color(red:0.91,green:0.47,blue:0.98)
        case 3: return Color.white.opacity(0.24)
        case 4: return Color(red:0.84,green:0.78,blue:0.63)
        case 5: return .clear
        case 6: return Color(red:0.38,green:0.65,blue:0.98)
        case 7: return Color.white.opacity(0.18)
        case 8: return Color(red:0.91,green:0.80,blue:0.58)
        case 9: return Color(red:0.20,green:0.83,blue:0.60)
        case 10: return Color.white.opacity(0.34)
        default: return Color.white.opacity(0.16)
        }
    }
    private func previewRadius(_ theme:Int) -> CGFloat {
        switch theme {
        case 6: return 4
        case 7: return 2
        case 9: return 6
        case 5: return 10
        default: return 14
        }
    }
    private var previewTextColor: Color {
        if tvTheme == 4 { return Color(red:0.11,green:0.09,blue:0.08) }
        return Color(red:Double((tvColor>>16)&0xff)/255,green:Double((tvColor>>8)&0xff)/255,blue:Double(tvColor&0xff)/255)
    }

    private let honey = Color(red:1,green:0.84,blue:0.56)
    private func primary(_ text:String, perform:@escaping () -> Void) -> some View {
        Button(action:perform) {
            Text(text).font(.headline).foregroundStyle(.black)
                .frame(maxWidth:.infinity,minHeight:48)
                .background(LinearGradient(colors:[honey,Color(red:0.96,green:0.63,blue:0.32)],startPoint:.leading,endPoint:.trailing),in:Capsule())
        }.buttonStyle(.plain)
    }

    private var progress: some View {
        HStack(spacing:4) {
            ForEach(0..<3,id:\.self) { i in
                Button {
                    step = i
                } label: {
                    VStack(spacing:7) {
                        Image(systemName:i < step ? "checkmark.circle.fill" : "\(i+1).circle.fill")
                            .foregroundStyle(i < step ? Color.green : (i == step ? honey : Color.gray))
                            .font(.title3)
                        Text(["Hãng TV", method == 0 ? "Cách dùng" : "Cài app", "Kết nối"][i])
                            .font(.subheadline.weight(i == step ? .bold : .regular))
                    }.frame(maxWidth:.infinity,minHeight:64)
                        .background(.white.opacity(i == step ? 0.09 : 0),in:RoundedRectangle(cornerRadius:16))
                        .contentShape(Rectangle())
                }.buttonStyle(.plain).accessibilityAddTraits(i == step ? .isSelected : [])
            }
        }
    }

    private var chooseBrand: some View {
        VStack(alignment:.leading,spacing:14) {
            Label("Bạn dùng TV nào?",systemImage:"tv").font(.headline)
            VStack(spacing:8) {
                ForEach([2,1,0],id:\.self) { i in
                    Button {
                        brand = i
                    } label: {
                        HStack(spacing:12) {
                            Image(systemName:i == 2 ? "appletvremote.gen3" : "tv").font(.title2)
                            Text(["Samsung","LG","Google TV"][i]).font(.title3.bold())
                            Spacer()
                            Text(["Tizen","webOS","Android TV"][i]).font(.body)
                        }
                        .multilineTextAlignment(.center)
                        .padding(.horizontal,14).frame(maxWidth:.infinity,minHeight:60)
                        .foregroundStyle(brand == i ? Color.black : Color.white)
                        .background(brand == i ? honey : Color.white.opacity(0.08),in:RoundedRectangle(cornerRadius:15))
                    }.buttonStyle(.plain).accessibilityAddTraits(brand == i ? .isSelected : [])
                }
            }
            Text("Kết nối điện thoại và TV với cùng một mạng Wi-Fi riêng.").font(.body).foregroundStyle(.secondary)
        }.padding(.vertical,9)
    }

    var body: some View {
        Group {
            Section {
                VStack(alignment:.leading,spacing:7) {
                    Label("Trạng thái",systemImage:"tv").font(.headline)
                    Text(sender.approved ? "Đã ghép TV" : sender.running ? "Đang chờ ghép nối" : "Chưa kết nối")
                        .foregroundStyle(sender.approved ? Color.green : Color.secondary)
                }.padding(.vertical,7).onAppear { if sender.running { step = 2 } }
                progress
            }
            if step == 0 {
                Section {
                    chooseBrand
                    Picker("Thiết bị",selection:$brand) {
                        ForEach(brands.indices,id: \.self) { i in Text(brands[i]).tag(i) }
                    }
                    Picker("Cách hiển thị",selection:$method) {
                        ForEach(modes.indices,id: \.self) { i in Text(modes[i]).tag(i) }
                    }
                    primary("Tiếp tục") { step = 1 }
                }
            } else if step == 1 {
                guide
            } else {
                connect
            }
            appearance
        }.tint(honey)
    }

    @AppStorage("hgh.tv.lgVariant") private var lgVariant = 0
    private var lgOptions: some View {
        Section("Chọn bản app cho TV LG") {
            ForEach(0..<2,id:\.self) { i in
                Button { lgVariant = i } label: {
                    VStack(alignment:.leading,spacing:8) {
                        Label(i == 0 ? "TV đời mới" : "TV đời cũ",systemImage:lgVariant == i ? "checkmark.circle.fill" : "circle")
                            .font(.title3.bold()).foregroundStyle(honey)
                        Text(i == 0 ? "Ưu tiên bản phủ phụ đề nếu TV hỗ trợ giữ hình HDMI." : "Nếu ứng dụng hay thoát, thử bản hiển thị hình game trong ứng dụng.")
                            .font(.body).foregroundStyle(.white).fixedSize(horizontal:false,vertical:true)
                    }.padding(14).frame(maxWidth:.infinity,alignment:.leading)
                        .modifier(DarkMetal(radius:16,lit:lgVariant == i)).contentShape(Rectangle())
                }.buttonStyle(.plain).accessibilityAddTraits(lgVariant == i ? .isSelected : [])
            }
            Text("Lựa chọn lưu trên iPhone. Cài gói webOS tương ứng từ máy tính.").font(.body)
        }
    }

    @ViewBuilder private var guide: some View {
        if brand == 1 && method == 1 { lgOptions }
        Section("Chuẩn bị trên TV") {
            if method == 2 && brand == 0 {
                Text(steps[0])
                Text("Nếu TV liệt kê cổng HDMI, chọn nguồn có tín hiệu trước khi ghép. TVWindow cần hỗ trợ BEHIND. Chưa xác minh trên TV thật.")
            } else if method == 2 {
                Text("Chưa xác minh phủ HDMI trên TV này. Có thể xem trên điện thoại hoặc dùng bộ trộn HDMI có đầu vào phụ đề tương thích. Để ghép, chọn trình duyệt hoặc ứng dụng.")
            } else {
                Text(method == 0 ? "Mở trình duyệt hỗ trợ Fetch. Trang phụ đề dùng màn hình riêng, không phủ HDMI." : steps[brands.indices.contains(brand) ? brand : 4])
                Text("Dùng cùng Wi-Fi riêng. Nhập địa chỉ và cổng của điện thoại trên TV, yêu cầu ghép và đối chiếu 8 số trước khi xác nhận. Gửi thử rồi kiểm tra câu trên TV.")
            }
            Button("Quay lại") { step = 0 }
            primary("Tiếp tục ghép TV") { step = 2 }
        }
    }

    private var connect: some View {
        Section("Kết nối TV") {
            if !sender.approved { TVSearch() }
            Text("Chỉ dùng Wi-Fi riêng đáng tin cậy. Địa chỉ ghép và phụ đề truyền qua HTTP không mã hóa. Người có quyền quan sát mạng có thể đọc được.")
                .font(.footnote).foregroundStyle(.secondary)
            if sender.running {
                if let host = sender.base {
                    Text("Mở địa chỉ này trong trình duyệt TV hoặc nhập vào ứng dụng TV khi cả hai thiết bị cùng mạng Wi-Fi.")
                    Text(host.absoluteString).font(.headline.monospaced()).foregroundStyle(.orange).textSelection(.enabled)
                }
                if !sender.pending.isEmpty {
                    let code = sender.pending
                    Text(code).font(.largeTitle.monospacedDigit().bold()).privacySensitive()
                    Text("Mã có hiệu lực 3 phút. Chỉ xác nhận nếu mã trên TV của bạn trùng khớp.")
                    if DataScannerViewController.isSupported {
                        Button("Quét QR trên TV") {
                            Task {
                                if await AVCaptureDevice.requestAccess(for:.video),DataScannerViewController.isAvailable {
                                    scanning=true
                                } else { scanNote="Không mở được camera. Hãy đối chiếu 8 số." }
                            }
                        }.sheet(isPresented:$scanning) {
                            ZStack(alignment:.bottom) {
                                PairScanner { value in
                                    scanning=false
                                    if value == code && sender.pending == code { sender.approve(code) }
                                    else { scanNote="Mã không khớp với TV đang chờ." }
                                }
                                Button("Đóng") { scanning=false }.buttonStyle(.borderedProminent).padding()
                            }
                        }
                        if !scanNote.isEmpty { Text(scanNote) }
                    }
                    Button("Mã trùng khớp · Ghép TV") { sender.approve(code) }
                    Button("Từ chối",role:.destructive) { sender.disconnect("Đã từ chối yêu cầu ghép.") }
                }
                if sender.approved {
                    Button("Gửi thử") { sender.send("Xin chào! Phụ đề tiếng Việt đã sẵn sàng.") }
                    Button("Ngắt kết nối",role:.destructive) { sender.disconnect() }
                }
                Button("Dừng chia sẻ",role:.destructive) { sender.stop() }
            } else {
                primary("Mở địa chỉ ghép qua Wi-Fi") { sender.start() }
            }
            if !sender.status.isEmpty { Text(sender.status).font(.callout) }
            Button("Quay lại") { step = 1 }
        }
    }

    private var appearance: some View {
        Section("Kiểu phụ đề trên TV") {
            VStack(spacing:6) {
                Text("Lucia: Đi thôi, sắp trễ rồi!")
                    .font(handwriting ? .custom("SnellRoundhand",size:min(24,max(12,15*tvScale))) : .system(size:min(24,max(12,15*tvScale)),weight:bold ? .bold : .regular))
                    .foregroundStyle(previewTextColor)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal,16).padding(.vertical,10)
                    .background(previewBackground(tvTheme),in:RoundedRectangle(cornerRadius:previewRadius(tvTheme)))
                    .overlay(RoundedRectangle(cornerRadius:previewRadius(tvTheme)).stroke(previewBorder(tvTheme),lineWidth:1.5))
                Text("Xem trước ngay trên điện thoại").font(.caption2).foregroundStyle(.secondary)
            }.frame(maxWidth:.infinity).padding(.vertical,8)
            Picker("Kiểu nền phụ đề TV",selection:$tvTheme) {
                ForEach(TvSender.themeNames.indices,id:\.self) { i in Text(TvSender.themeNames[i]).tag(i) }
            }
            CaptionPresets(tv:true)
            Text("Độ dày viền trên TV · \(Int(tvStroke))")
            Slider(value:$tvStroke,in:0...4,step:1)
            Picker("Vị trí trên TV",selection:$position) {
                Text("Trên").tag(0)
                Text("Giữa").tag(1)
                Text("Dưới").tag(2)
            }.pickerStyle(.segmented)
            Toggle("Chữ đậm trên TV",isOn:$bold)
            Toggle("Kiểu viết tay trên TV",isOn:$handwriting)
            Picker("Màu chữ trên TV",selection:$tvColor) {
                Text("Trắng").tag(0xffffff)
                Text("Vàng").tag(0xffe04a)
                Text("Xanh").tag(0x80d4ff)
                Text("Cam").tag(0xff9948)
                Text("Xanh ngọc").tag(0x74ffcb)
                Text("Hồng").tag(0xff9ece)
                Text("Tím").tag(0xccaaff)
                Text("Đen").tag(0)
            }
            Text("Cỡ chữ trên TV · \(Int((tvScale * 100).rounded()))%")
            Slider(value:$tvScale,in:0.5...2.0,step:0.05)
            Text("Giữ ứng dụng mở khi chơi. Khi đã ghép, TV nhận phụ đề game và video web. Trình duyệt TV không tự hiển thị đè lên nguồn HDMI.")
                .font(.footnote).foregroundStyle(.secondary)
        }
    }
}

private struct PairScanner: UIViewControllerRepresentable {
    let matched: (String)->Void
    final class Handler:NSObject,DataScannerViewControllerDelegate {
        var completion:((String)->Void)?
        func dataScanner(_ dataScanner:DataScannerViewController,didAdd addedItems:[RecognizedItem],allItems:[RecognizedItem]){
            for item in addedItems {
                if case .barcode(let code)=item,let value=code.payloadStringValue,let done=completion {
                    completion=nil
                    dataScanner.stopScanning()
                    done(value)
                    return
                }
            }
        }
    }
    func makeCoordinator()->Handler {
        let handler=Handler()
        handler.completion=matched
        return handler
    }
    func makeUIViewController(context:Context)->DataScannerViewController {
        let scanner=DataScannerViewController(recognizedDataTypes:[.barcode(symbologies:[.qr])],recognizesMultipleItems:false)
        scanner.delegate=context.coordinator
        DispatchQueue.main.async { try? scanner.startScanning() }
        return scanner
    }
    func updateUIViewController(_ scanner:DataScannerViewController,context:Context){}
    static func dismantleUIViewController(_ scanner:DataScannerViewController,coordinator:Handler){
        coordinator.completion=nil
        scanner.stopScanning()
    }
}
