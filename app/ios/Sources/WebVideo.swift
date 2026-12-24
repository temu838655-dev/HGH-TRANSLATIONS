import SwiftUI
import WebKit

// Read active HTML5 captions only. Never expose a native message handler to a page.
private let activeCue = """
(()=>{for(const v of document.querySelectorAll('video')){
 for(const t of v.textTracks)if(['subtitles','captions'].includes(t.kind)&&t.mode==='showing')
 return Array.from(t.activeCues||[],c=>c.text||'').join(' ').slice(0,900).trim()
}return ''})()
"""

private struct VideoPage: UIViewRepresentable {
    let url: URL
    let live: Live
    final class Poll: NSObject, WKNavigationDelegate {
        var timer: Timer?
        var running = false
        func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction,
                     decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
            decisionHandler(action.request.url?.scheme == "https" ? .allow : .cancel)
        }
    }
    func makeCoordinator() -> Poll { Poll() }
    func makeUIView(context:Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.allowsInlineMediaPlayback = true
        config.websiteDataStore = .nonPersistent()
        let web = WKWebView(frame:.zero,configuration:config)
        let poll = context.coordinator
        web.navigationDelegate = poll
        web.load(URLRequest(url:url))
        poll.timer = Timer.scheduledTimer(withTimeInterval:0.4,repeats:true) { [weak web,weak poll] _ in
            DispatchQueue.main.async {
                guard let web, let poll, !poll.running, web.window != nil else { return }
                poll.running = true
                web.evaluateJavaScript(activeCue) { [weak poll] value,_ in
                    guard let poll, poll.timer != nil else { return }
                    poll.running = false
                    live.update(String((value as? String ?? "").prefix(900)))
                }
            }
        }
        return web
    }
    func updateUIView(_ view:WKWebView,context:Context) {}
    static func dismantleUIView(_ view:WKWebView,coordinator:Poll) {
        coordinator.timer?.invalidate()
        coordinator.timer = nil
        view.stopLoading()
    }
}

struct WebVideoView: View {
    @Environment(\.dismiss) private var dismiss
    @StateObject private var live = Live()
    @State private var address = ""
    @State private var target: URL?
    @State private var warning = ""
    @State private var sourceLang = "en"
    var body: some View {
        NavigationStack {
            VStack(alignment:.leading,spacing:12) {
                HStack {
                    TextField("https://…",text:$address).textFieldStyle(.roundedBorder)
                        .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                    Button("Mở") {
                        guard let url = URL(string:address.trimmingCharacters(in:.whitespacesAndNewlines)),
                              url.scheme=="https",url.host != nil,url.user == nil else {
                            warning = "Hãy nhập địa chỉ HTTPS."; return
                        }
                        live.stop()
                        live.refreshDisplay()
                        live.source = sourceLang
                        live.speak = UserDefaults.standard.object(forKey: "hgh.speak") as? Bool ?? true
                        if live.sendText && !(live.useGroq ? live.groqKey : live.useOpenAI ? live.openAIKey : live.personalKey) && !(live.personalKey || live.openAIKey || live.groqKey) {
                            warning = "Nhập khóa " + (live.useGroq ? "Groq" : live.useOpenAI ? "OpenAI" : "Gemini") + " trong Cách dịch hoặc chọn Dịch máy."; return
                        }
                        warning = ""
                        target = url
                    }.buttonStyle(.borderedProminent)
                }
                Picker("Ngôn ngữ nguồn", selection: $sourceLang) {
                    Text("Anh").tag("en")
                    Text("Nhật").tag("ja")
                    Text("Trung").tag("zh-Hans")
                    Text("Hàn").tag("ko")
                }.pickerStyle(.segmented).onChange(of: sourceLang) { next in
                    live.source = next
                }
                Text(live.sendText ? "Phụ đề gửi trực tiếp đến " + (live.useGroq ? "Groq" : live.useOpenAI ? "OpenAI" : "Google Gemini") + " (tự nhận diện đa ngôn ngữ)." : "Dịch máy · cần iOS 18 và gói ngôn ngữ đã chọn → Việt.")
                Text("Bật phụ đề của video HTML5. Không đọc được chữ dính trong ảnh hoặc trình phát nhúng khác trang.").font(.footnote)
                if !warning.isEmpty { Text(warning).foregroundStyle(.orange) }
                if let target {
                    VideoPage(url:target,live:live).id(target)
                    LiveOutput(live:live).frame(height:112)
                } else { Spacer() }
            }.padding().navigationTitle("Dịch video trên web").navigationBarTitleDisplayMode(.inline)
             .toolbar { Button("Xong") { dismiss() } }
        }.preferredColorScheme(.dark).tint(.orange).onDisappear { live.stop() }
    }
}
