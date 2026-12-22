import Foundation
#if canImport(Darwin)
import Darwin
#else
import Glibc
#endif

/// Only discover media renderers. Never open LOCATION URLs advertised by peers.
enum TVDiscovery {
    private static let type = "urn:schemas-upnp-org:device:MediaRenderer:1"
    static func renderer(_ reply: String) -> String? {
        let lines = reply.lowercased().components(separatedBy:"\r\n")
        guard let status = lines.first, status.hasPrefix("http/1.1 200 ") else { return nil }
        var match = false
        var server = ""
        for line in lines.dropFirst() {
            if line.isEmpty { break }
            let fields = line.split(separator:":",maxSplits:1)
            guard fields.count == 2 else { continue }
            let value = fields[1].trimmingCharacters(in:.whitespaces)
            if fields[0] == "st" && value == type.lowercased() { match = true }
            if fields[0] == "server" { server = value }
        }
        guard match else { return nil }
        if server.contains("samsung") { return "Samsung" }
        if server.contains("webos") { return "webOS" }
        if server.contains("android") { return "Android" }
        return "UPnP"
    }

    static func scan(wifi:String) -> String {
        let failure = "Không dò được đầu phát. Kiểm tra quyền Mạng cục bộ hoặc nhập địa chỉ điện thoại trên TV."
        #if canImport(Darwin)
        let fd = socket(AF_INET,SOCK_DGRAM,IPPROTO_UDP)
        #else
        let fd = socket(AF_INET,Int32(SOCK_DGRAM.rawValue),Int32(IPPROTO_UDP))
        #endif
        guard fd >= 0 else { return failure }
        defer { close(fd) }
        var local = in_addr()
        guard inet_pton(AF_INET,wifi,&local) == 1,
              setsockopt(fd,Int32(IPPROTO_IP),IP_MULTICAST_IF,&local,socklen_t(MemoryLayout<in_addr>.size)) == 0 else { return failure }
        var destination = sockaddr_in()
        #if canImport(Darwin)
        destination.sin_len = UInt8(MemoryLayout<sockaddr_in>.size)
        #endif
        destination.sin_family = sa_family_t(AF_INET)
        destination.sin_port = UInt16(1900).bigEndian
        guard inet_pton(AF_INET,"239.255.255.250",&destination.sin_addr) == 1 else { return failure }
        let query = "M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\nMX: 1\r\nST: \(type)\r\n\r\n"
        var results = Set<String>()
        var bytes = [UInt8](repeating:0,count:4096)
        var descriptor = pollfd(fd:fd,events:Int16(POLLIN),revents:0)
        for _ in 0..<2 {
            let sent = withUnsafePointer(to:&destination) { ptr in
                ptr.withMemoryRebound(to:sockaddr.self,capacity:1) { address in
                    query.withCString { sendto(fd,$0,query.utf8.count,0,address,socklen_t(MemoryLayout<sockaddr_in>.size)) }
                }
            }
            guard sent == query.utf8.count else { return failure }
            let limit = ProcessInfo.processInfo.systemUptime + 1.25
            while ProcessInfo.processInfo.systemUptime < limit && results.count < 24 {
                let ready = poll(&descriptor,1,200)
                if ready < 0 { return failure }
                if ready == 0 { continue }
                guard descriptor.revents & Int16(POLLIN) != 0 else { return failure }
                var sender = sockaddr_in()
                var size = socklen_t(MemoryLayout<sockaddr_in>.size)
                let n = withUnsafeMutablePointer(to:&sender) { ptr in
                    ptr.withMemoryRebound(to:sockaddr.self,capacity:1) {
                        recvfrom(fd,&bytes,4096,Int32(MSG_DONTWAIT),$0,&size)
                    }
                }
                guard n > 0, let name = renderer(String(decoding:bytes.prefix(n),as:UTF8.self)) else { continue }
                var address = [CChar](repeating:0,count:Int(INET_ADDRSTRLEN))
                if inet_ntop(AF_INET,&sender.sin_addr,&address,socklen_t(INET_ADDRSTRLEN)) != nil {
                    results.insert(name + " · " + String(cString:address))
                }
            }
        }
        return results.isEmpty ? "Không thấy đầu phát UPnP. Có thể nhập địa chỉ điện thoại trên TV." :
            "Đầu phát tìm thấy · chưa xác minh ứng dụng HGH\n" + results.sorted().joined(separator:"\n")
    }
}
