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
    @State private var expanded = false
    @State private var warning = ""
    @State private var sourceLang = "en"
    private let honey = Color(red:1,green:0.83,blue:0.55)

    private func openVideo() {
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
        expanded = false
        target = url
    }

    private var addressBar: some View {
        HStack(spacing:8) {
            HStack {
                Image(systemName:"link").foregroundStyle(honey)
                TextField("Địa chỉ video HTTPS",text:$address)
                    .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                    .submitLabel(.go).onSubmit { openVideo() }
            }.padding(.horizontal,12).frame(height:48).modifier(DarkMetal(radius:18,lit:false))
            Button(action:openVideo) {
                Label("Mở",systemImage:"play.fill").font(.headline)
                    .padding(.horizontal,16).frame(height:48).foregroundStyle(.black)
                    .background(LinearGradient(colors:[honey,.orange],startPoint:.leading,endPoint:.trailing),in:Capsule())
            }
        }
    }

    private var setup: some View {
        ScrollView {
            VStack(alignment:.leading,spacing:18) {
                HStack(spacing:14) {
                    Image("gem_video").resizable().scaledToFit().frame(width:62,height:62)
                    VStack(alignment:.leading,spacing:4) {
                        Text("Dịch video trên web").font(.title2.bold())
                        Text("Phụ đề tiếng Việt").font(.subheadline).foregroundStyle(honey)
                    }
                }
                addressBar
                VStack(alignment:.leading,spacing:14) {
                    Label("Ngôn ngữ video",systemImage:"globe").font(.headline)
                    languages
                    Divider()
                    Label("Bộ dịch",systemImage:"character.bubble").font(.headline)
                    Text(live.sendText ? "Phụ đề gửi trực tiếp đến " + (live.useGroq ? "Groq" : live.useOpenAI ? "OpenAI" : "Google Gemini") : "Dịch máy · cần iOS 18 và gói ngôn ngữ tương thích.")
                        .foregroundStyle(honey)
                }.padding().modifier(DarkMetal(radius:22,lit:true))
                Label("Bật phụ đề CC trong trình phát HTML5. Video có chữ gắn vào hình hoặc trình phát nhúng khác trang có thể không đọc được.",systemImage:"captions.bubble")
                    .font(.callout).foregroundStyle(.secondary)
                if !warning.isEmpty { Text(warning).foregroundStyle(honey) }
            }.padding(16)
        }.scrollDismissesKeyboard(.immediately)
    }

    private var languages: some View {
        Picker("Ngôn ngữ nguồn", selection:$sourceLang) {
            Text("Anh").tag("en")
            Text("Nhật").tag("ja")
            Text("Trung").tag("zh-Hans")
            Text("Hàn").tag("ko")
        }.pickerStyle(.segmented).onChange(of:sourceLang) { live.source = $0 }
    }

    var body: some View {
        NavigationStack {
            Group {
                if let target {
                    VStack(spacing:5) {
                        if expanded {
                            addressBar
                            languages
                        }
                        if !warning.isEmpty { Text(warning).foregroundStyle(honey) }
                        VideoPage(url:target,live:live).id(target).clipShape(RoundedRectangle(cornerRadius:16))
                        LiveOutput(live:live).frame(height:80).modifier(DarkMetal(radius:18,lit:true))
                    }.padding(.horizontal,12)
                } else { setup }
            }.frame(maxWidth:.infinity,maxHeight:.infinity)
                .background(ConsoleBackdrop())
                .navigationTitle(target == nil ? "" : "Dịch video trên web")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement:.navigationBarLeading) {
                        if target != nil {
                            Button { expanded.toggle() } label: {
                                Image(systemName:expanded ? "chevron.up" : "slider.horizontal.3")
                            }.accessibilityLabel(expanded ? "Thu gọn" : "Tùy chỉnh dịch web")
                        }
                    }
                    ToolbarItem(placement:.navigationBarTrailing) { Button("Xong") { dismiss() } }
                }
        }.preferredColorScheme(.dark).tint(honey).onDisappear { live.stop() }
    }
}
