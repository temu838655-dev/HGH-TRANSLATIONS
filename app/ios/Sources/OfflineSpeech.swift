import Foundation

/// Offline TTS engine manager shared across iOS settings and narration.
/// 0 = Sherpa-ONNX / Piper Vietnamese (checks Documents/sherpa-onnx/model.onnx + tokens.txt, falls back to AVSpeech vi-VN).
/// 1 = VieNeu v3 Nano/Turbo (uses configured HTTPS speech endpoint, falls back to AVSpeech vi-VN).
/// 2 = System AVSpeechSynthesizer (vi-VN).
enum OfflineSpeech {
    static let engineKey = "hgh.offlineTtsEngine"

    static var modelDirectory: URL {
        let docs = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory
        return docs.appendingPathComponent("sherpa-onnx", isDirectory: true)
    }

    static var hasSherpaModel: Bool {
        let fm = FileManager.default
        let dir = modelDirectory
        return fm.fileExists(atPath: dir.appendingPathComponent("model.onnx").path)
            && fm.fileExists(atPath: dir.appendingPathComponent("tokens.txt").path)
    }

    static func statusSummary(engine: Int) -> String {
        switch engine {
        case 1:
            return "VieNeu v3 Nano/Turbo đang bật"
        case 0:
            return hasSherpaModel
                ? "Sherpa-ONNX: đã nạp model.onnx & tokens.txt"
                : "Sherpa-ONNX: sẵn sàng (dự phòng AVSpeech vi-VN cho tới khi nạp model.onnx)"
        default:
            return "Đang dùng giọng hệ thống (vi-VN)"
        }
    }
}
