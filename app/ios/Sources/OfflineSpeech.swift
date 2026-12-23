import Foundation

/// Offline TTS engine manager shared across iOS settings and narration.
/// 0 = Sherpa-ONNX / Piper Vietnamese (checks Documents/sherpa-onnx/model.onnx + tokens.txt, falls back to AVSpeech vi-VN).
/// 1 = VieNeu v3 Nano/Turbo (uses configured HTTPS speech endpoint, falls back to AVSpeech vi-VN).
/// 2 = System AVSpeechSynthesizer (vi-VN).
enum OfflineSpeech {
    static let engineKey = "hgh.offlineTtsEngine"
    static let sherpaVoiceKey = "hgh.sherpaVoice"
    static let sherpaRegionKey = "hgh.sherpaRegion"
    static let vieneuRegionKey = "hgh.vieneuRegion"

    static let regions = ["Tất cả", "Miền Bắc", "Miền Trung", "Miền Nam"]
    static let regionPrefixes = ["", "Bắc · ", "Trung · ", "Nam · "]

    static let sherpaVoices = [
        "Bắc · Minh Quân (Nam)",
        "Bắc · Mai Anh (Nữ)",
        "Bắc · Anh Khôi (Nam)",
        "Bắc · Quỳnh Anh (Nữ)",
        "Trung · Quang Sơn (Nam)",
        "Trung · Ngọc Trân (Nữ)",
        "Nam · Minh Triết (Nam)",
        "Nam · Kim Thanh (Nữ)",
        "Nam · Thái Sơn (Nam)",
        "Nam · Mỹ Duyên (Nữ)"
    ]

    static func filter(_ items: [String], region: Int) -> [String] {
        guard region > 0, region < regionPrefixes.count else { return items }
        let prefix = regionPrefixes[region]
        let filtered = items.filter { $0.hasPrefix(prefix) }
        return filtered.isEmpty ? items : filtered
    }

    static let modelBaseURL = "https://huggingface.co/csukuangfj/vits-piper-vi_VN-vais1000-medium/resolve/main/"
    static let modelFiles: [(remote: String, local: String, minBytes: Int64)] = [
        ("tokens.txt", "tokens.txt", 1),
        ("vi_VN-vais1000-medium.onnx.json", "model.onnx.json", 1),
        ("vi_VN-vais1000-medium.onnx", "model.onnx", 1_000_000)
    ]

    static var modelDirectory: URL {
        let docs = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory
        return docs.appendingPathComponent("sherpa-onnx", isDirectory: true)
    }

    static var modelBytes: Int64 {
        let url = modelDirectory.appendingPathComponent("model.onnx")
        guard let attrs = try? FileManager.default.attributesOfItem(atPath: url.path),
              let size = attrs[.size] as? Int64 else { return 0 }
        return size
    }

    static var hasSherpaModel: Bool {
        let fm = FileManager.default
        let dir = modelDirectory
        return modelBytes > 1_000_000
            && fm.fileExists(atPath: dir.appendingPathComponent("tokens.txt").path)
    }

    static func downloadModel(progress: @escaping @Sendable (String) -> Void) async -> (ok: Bool, message: String) {
        let fm = FileManager.default
        let dir = modelDirectory
        do {
            try fm.createDirectory(at: dir, withIntermediateDirectories: true)
            for item in modelFiles {
                guard let url = URL(string: modelBaseURL + item.remote) else {
                    return (false, "URL không hợp lệ: \(item.remote)")
                }
                progress("Đang tải \(item.local)…")
                let (tmpURL, response) = try await URLSession.shared.download(from: url)
                if let http = response as? HTTPURLResponse, !(200..<300).contains(http.statusCode) {
                    return (false, "HTTP \(http.statusCode) khi tải \(item.local)")
                }
                let attrs = try fm.attributesOfItem(atPath: tmpURL.path)
                let size = (attrs[.size] as? Int64) ?? 0
                if size < item.minBytes {
                    return (false, "Tệp \(item.local) tải về không đầy đủ.")
                }
                let target = dir.appendingPathComponent(item.local)
                if fm.fileExists(atPath: target.path) {
                    try fm.removeItem(at: target)
                }
                try fm.moveItem(at: tmpURL, to: target)
            }
            let mb = modelBytes / (1024 * 1024)
            return (true, "Đã nạp đủ model.onnx, tokens.txt & model.onnx.json (\(mb) MB).")
        } catch {
            return (false, "Lỗi tải model: \(error.localizedDescription)")
        }
    }

    static func statusSummary(engine: Int) -> String {
        switch engine {
        case 1:
            return "VieNeu v3 Nano/Turbo đang bật"
        case 0:
            let vIdx = max(0, min(sherpaVoices.count - 1, UserDefaults.standard.integer(forKey: sherpaVoiceKey)))
            return hasSherpaModel
                ? "Sherpa-ONNX: đã nạp đầy đủ (\(modelBytes / (1024 * 1024)) MB) · \(sherpaVoices[vIdx])"
                : "Sherpa-ONNX: chưa tải model · \(sherpaVoices[vIdx]) (tự dùng dự phòng vi-VN)"
        default:
            return "Đang dùng giọng hệ thống (vi-VN)"
        }
    }
}
