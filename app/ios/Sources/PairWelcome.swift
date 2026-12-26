import SwiftUI
import AVFoundation

struct PairWelcome: View {
    @Environment(\.accessibilityReduceMotion) private var reduced
    @State private var angle = 0.0
    @State private var speech = AVSpeechSynthesizer()
    private let line = "Chào mừng bạn đã kết nối thành công"
    private let done: () -> Void

    init(done: @escaping () -> Void) { self.done = done }

    var body: some View {
        VStack(spacing:12) {
            Image("pal7").resizable().scaledToFit().frame(width:110,height:110)
                .rotationEffect(.degrees(angle)).accessibilityHidden(true)
            Text(line).font(.title3.bold()).foregroundStyle(Color(red:1,green:0.87,blue:0.62))
                .multilineTextAlignment(.center)
        }
        .padding(24).frame(maxWidth:310).modifier(DarkMetal(radius:26,lit:true))
        .padding().onTapGesture { done() }
        .task {
            if !reduced { withAnimation(.easeOut(duration:1)) { angle = 360 } }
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
