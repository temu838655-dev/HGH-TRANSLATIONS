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
    @Environment(\.openURL) private var openURL
    @State private var browserError = false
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
                        Section {
                            Text("Chơi từ xa trên Xbox").font(.title2.bold())
                            Text("Bật Remote features trên Xbox và kết nối tay cầm với iPhone hoặc iPad.")
                            Button {
                                guard let site = URL(string: "https://play.xbox.com/remoteplay") else { return }
                                browserError = false
                                openURL(site) { accepted in browserError = !accepted }
                            } label: {
                                Label("Mở Xbox Remote Play", systemImage: "arrow.up.right.square")
                                    .frame(maxWidth: .infinity, minHeight: 36)
                            }
                            .buttonStyle(.borderedProminent).tint(.mint).foregroundStyle(.black)
                            .accessibilityIdentifier("xboxOfficial")
                            if browserError {
                                Text("Không mở được trình duyệt. Hãy truy cập play.xbox.com/remoteplay.")
                                    .foregroundStyle(.orange)
                            }
                            Text("Đăng nhập tài khoản Microsoft có quyền trên máy rồi chọn Xbox của bạn. Chỉ có địa chỉ IP thì chưa thể chơi.")
                        } footer: {
                            Text("Trang Xbox mở trong trình duyệt. Bản iOS này không đọc hoặc dịch hình từ ứng dụng khác.")
                        }

                        Section {
                            DisclosureGroup("Cách bật Remote features") {
                                Text("Trên Xbox, mở Settings → Devices & connections → Remote features. Bật Enable remote features và chọn Test remote play để kiểm tra mạng.")
                                Text("Nếu muốn đánh thức máy từ xa, chọn chế độ Sleep trong Power options.")
                            }
                            DisclosureGroup("Chơi trong app qua Companion") {
                                Text("Cần máy chủ Companion đã cấu hình cổng Xbox WebRTC. Nhập địa chỉ máy chủ, không nhập mật khẩu Microsoft.")
                                TextField("https://địa-chỉ-companion", text: $address)
                                    .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                                GameOrientation(landscape: $landscape)
                                Button("Mở trình phát Xbox") {
                                    let trimmed = address.trimmingCharacters(in: .whitespacesAndNewlines)
                                    guard let base = URL(string: trimmed), base.scheme == "https",
                                          base.host?.isEmpty == false, base.user == nil, base.password == nil,
                                          let target = URL(string: "/xbox/index.html", relativeTo: base)?.absoluteURL
                                    else { error = "Nhập địa chỉ HTTPS của Companion."; return }
                                    error = ""
                                    url = target
                                }.buttonStyle(.bordered)
                                if !error.isEmpty { Text(error).foregroundStyle(.orange) }
                            }
                        }
                    }
                }
            }.navigationTitle("Xbox One / Series X|S").navigationBarTitleDisplayMode(.inline).toolbar {
                ToolbarItemGroup(placement: .navigationBarTrailing) {
                    if url != nil { GameRotationButton(landscape: $landscape) }
                    Button("Đóng") { dismiss() }
                }
            }
        }
    }
}
