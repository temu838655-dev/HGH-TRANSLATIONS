import SwiftUI
import WebKit

private struct XboxWeb: UIViewRepresentable {
    let url: URL
    final class Guard: NSObject, WKNavigationDelegate {
        let url: URL
        init(_ url: URL) { self.url = url }
        func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction,
                     decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
            decisionHandler(navigationAction.request.url == url ? .allow : .cancel)
        }
    }
    func makeCoordinator() -> Guard { Guard(url) }
    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.allowsInlineMediaPlayback = true
        config.mediaTypesRequiringUserActionForPlayback = []
        config.websiteDataStore = .nonPersistent()
        let view = WKWebView(frame:.zero,configuration:config)
        view.navigationDelegate = context.coordinator
        view.load(URLRequest(url:url))
        return view
    }
    func updateUIView(_ uiView: WKWebView, context: Context) {}
}
struct XboxView: View {
    @Environment(\.dismiss) var dismiss
    @State private var landscape = false
    @State private var address = ""
    @State private var url: URL?
    @State private var error = ""
    var body: some View {
        NavigationStack {
            Group {
                if let url {
                    XboxWeb(url:url)
                        .onAppear { DisplayPolicy.apply(landscape: landscape) }
                        .onDisappear { DisplayPolicy.apply(landscape: false) }
                }
                else {
                    Form {
                        Text("Cần Companion đã cấu hình dịch vụ Xbox của bạn.")
                        TextField("https://địa-chỉ-companion",text:$address).keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                        GameOrientation(landscape: $landscape)
                        Button("Mở trình phát Xbox") {
                            guard let base = URL(string:address),base.scheme == "https",base.host != nil,base.user == nil else { error = "Cần HTTPS";return }
                            url = URL(string:"/xbox/index.html",relativeTo:base)?.absoluteURL
                        }
                        Text(error)
                    }
                }
            }.navigationTitle("Xbox WebRTC").navigationBarTitleDisplayMode(.inline).toolbar {
                ToolbarItemGroup(placement: .navigationBarTrailing) {
                    if url != nil { GameRotationButton(landscape: $landscape) }
                    Button("Đóng") { dismiss() }
                }
            }
        }
    }
}
