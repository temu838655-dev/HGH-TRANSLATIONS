import SwiftUI
import AVFoundation

struct PairWelcome: View {
    @Environment(\.accessibilityReduceMotion) private var reduced
    @State private var frame = 0
    @State private var angle = 0.0
    @State private var speech = AVSpeechSynthesizer()
    private let line = "Đã kết nối thành công"
    private let done: () -> Void

    init(done: @escaping () -> Void) { self.done = done }

    var body: some View {
        VStack(spacing:12) {
            Image("wave\(frame)").resizable().scaledToFit().frame(width:156,height:156)
                .rotationEffect(.degrees(angle)).accessibilityHidden(true)
            Text(line).font(.headline).foregroundStyle(Color(red:1,green:0.87,blue:0.62))
                .multilineTextAlignment(.center)
        }
        .padding(18).frame(maxWidth:310)
        .background(LinearGradient(colors:[Color(red:0.20,green:0.35,blue:0.48),Color(red:0.06,green:0.09,blue:0.14)],startPoint:.top,endPoint:.bottom),in:RoundedRectangle(cornerRadius:28))
        .overlay(RoundedRectangle(cornerRadius:28).stroke(.cyan.opacity(0.45)))
        .shadow(color:.black.opacity(0.55),radius:18,y:10)
        .padding().onTapGesture { done() }
        .task {
            guard !reduced else { return }
            do {
                try await Task.sleep(nanoseconds:780_000_000)
                while !Task.isCancelled {
                    for index in [0,1,2,3,4,5,6,5,4,3,2,1] {
                        frame = index
                        try await Task.sleep(nanoseconds:index == 0 || index == 6 ? 85_000_000 : 44_000_000)
                    }
                }
            } catch { return }
        }
        .task {
            if !reduced { withAnimation(.easeOut(duration:0.78)) { angle = 360 } }
            if let vi = AVSpeechSynthesisVoice(language:"vi-VN"),vi.language.hasPrefix("vi") {
                let utterance = AVSpeechUtterance(string:line)
                utterance.voice = vi
                utterance.pitchMultiplier = 1.17
                speech.speak(utterance)
            }
            do { try await Task.sleep(nanoseconds:4_300_000_000) } catch { return }
            done()
        }
        .onDisappear { speech.stopSpeaking(at:.immediate) }
    }
}
