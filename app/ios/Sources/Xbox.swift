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
    @StateObject private var login = XboxSignIn()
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
                    ScrollView {
                        VStack(alignment:.leading, spacing:16) {
                            loginCard
                            setupCard
                            Button {
                                guard let site = URL(string:"https://play.xbox.com/remoteplay") else { return }
                                browserError = false
                                openURL(site) { accepted in browserError = !accepted }
                            } label: {
                                Label("Mở Xbox Remote Play", systemImage:"arrow.up.right.square")
                                    .frame(maxWidth:.infinity,minHeight:38)
                            }.buttonStyle(.bordered).accessibilityIdentifier("xboxOfficial")
                            if browserError { Text("Không mở được trang Xbox.").foregroundStyle(.orange) }
                            Text("Chơi trên trình duyệt bằng tài khoản Microsoft có quyền trên máy. iOS không dịch nổi trên trình duyệt.").font(.footnote).foregroundStyle(.secondary)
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
                        }.padding(18).frame(maxWidth:620)
                    }.background(Color(white:0.08))
                }
            }.navigationTitle("Xbox").navigationBarTitleDisplayMode(.inline).toolbar {
                ToolbarItemGroup(placement: .navigationBarTrailing) {
                    if url != nil { GameRotationButton(landscape: $landscape) }
                    Button { dismiss() } label: { Image(systemName:"xmark.circle.fill").font(.title2) }.accessibilityLabel("Đóng")
                }
            }
        }
        .preferredColorScheme(.dark)
        .tint(.orange)
        .onAppear { login.checkSaved() }
        .onDisappear { login.cancel() }
    }

    private let amber = Color(red:1,green:0.82,blue:0.53)
    private func card<Content:View>(@ViewBuilder body: () -> Content) -> some View {
        VStack(alignment:.leading,spacing:12,content:body)
            .frame(maxWidth:.infinity,alignment:.leading)
            .padding(16)
            .background(Color(white:0.175),in:RoundedRectangle(cornerRadius:22))
            .overlay(RoundedRectangle(cornerRadius:22).stroke(amber.opacity(0.22)))
    }

    private var loginCard: some View {
        card {
            Label("Đăng nhập bằng mã",systemImage:"key").font(.headline).foregroundStyle(amber)
            Text("Chỉ nhập mật khẩu trên trang Microsoft").font(.subheadline.bold())
            Text("Ứng dụng không nhận mật khẩu. Phiên Microsoft được lưu trong Keychain trên thiết bị này và có thể xóa khi đăng xuất. Quyền chơi từ xa được kiểm tra riêng.")
                .font(.subheadline).foregroundStyle(.secondary)
            if !login.note.isEmpty { Text(login.note).font(.callout).foregroundStyle(amber) }
            if !login.code.isEmpty {
                Text(login.code).font(.title.monospaced().bold()).textSelection(.enabled)
                Link("Mở microsoft.com/devicelogin", destination:URL(string:"https://www.microsoft.com/devicelogin")!)
            }
            if login.busy {
                HStack { ProgressView(); Button("Hủy đăng nhập") { login.cancel() } }
            } else {
                Button { login.start() } label: {
                    Text(login.saved ? "Kiểm tra phiên Microsoft" : "Lấy mã đăng nhập")
                        .bold().foregroundStyle(.black)
                        .frame(maxWidth:.infinity,minHeight:50)
                        .background(LinearGradient(colors:[amber,.orange],startPoint:.leading,endPoint:.trailing),in:Capsule())
                }.buttonStyle(.plain).accessibilityIdentifier("xboxDeviceCode")
                if login.saved { Button("Đăng xuất trên thiết bị") { login.logout() } }
            }
        }
    }
    private var setupCard: some View {
        card {
            Label("Chuẩn bị trên Xbox",systemImage:"checklist").font(.headline).foregroundStyle(amber)
            Text("1. Cài đặt → Thiết bị và kết nối → Tính năng từ xa. Bật Enable remote features.")
            Text("2. Cài đặt → Chung → Tùy chọn nguồn. Chọn Ngủ (Sleep) để có thể đánh thức máy từ xa.")
            Text("3. Kết nối điện thoại và Xbox cùng mạng khi thử lần đầu. Ghép tay cầm với điện thoại.")
            Text("Chọn Test remote play trên Xbox để kiểm tra mạng trước khi chơi qua 5G.").foregroundStyle(.secondary)
        }.font(.subheadline)
    }
}
