import SwiftUI

struct XboxView: View {
    @Environment(\.dismiss) var dismiss
    @StateObject private var login = XboxSignIn()
    @StateObject private var captions = XboxCaptions()
    @State private var landscape = false
    @State private var url: URL?
    @State private var error = ""
    var body: some View {
        NavigationStack {
            Group {
                if let url {
                    ZStack {
                        XboxPlayer(source:url,login:login)
                        if captions.on {
                            LiveOutput(live:captions.live, pinTop:captions.band != 2)
                                .padding(.horizontal, 12)
                            if captions.live.text.isEmpty && captions.live.pending.isEmpty {
                                Text("Đang đọc phụ đề Anh trong ứng dụng…")
                                    .font(.footnote).foregroundStyle(.white)
                                    .padding(8)
                                    .background(.black.opacity(0.72), in: RoundedRectangle(cornerRadius: 8))
                                    .frame(maxWidth: .infinity, maxHeight: .infinity,
                                           alignment: captions.band == 2 ? .bottom : .top)
                                    .padding()
                                    .allowsHitTesting(false)
                            }
                        }
                    }
                    .onAppear { DisplayPolicy.apply(landscape: landscape) }
                    .onDisappear { DisplayPolicy.apply(landscape: false); captions.stop() }
                }
                else {
                    ScrollView {
                        VStack(alignment:.leading, spacing:16) {
                            GameOrientation(landscape:$landscape)
                            Button {
                                url = URL(string:"https://play.xbox.com/remoteplay")
                            } label: {
                                Label("Xbox Remote Play trong ứng dụng",systemImage:"gamecontroller.fill")
                                    .frame(maxWidth:.infinity,minHeight:38)
                            }.buttonStyle(.bordered).accessibilityIdentifier("xboxOfficial").disabled(login.busy)
                            Text("Trang chính thức của Xbox dùng phiên riêng. Một số tài khoản hoặc phiên bản WebKit có thể không hỗ trợ đăng nhập hoặc phát game.").font(.footnote).foregroundStyle(.secondary)
                            loginCard
                            if !error.isEmpty { Text(error).foregroundStyle(.orange) }
                            setupCard
                        }.padding(18).frame(maxWidth:620)
                    }.background(Color(white:0.08))
                }
            }.navigationTitle("Xbox").navigationBarTitleDisplayMode(.inline).toolbar {
                ToolbarItemGroup(placement: .navigationBarLeading) {
                    if url != nil {
                        Button(captions.on ? "Dừng dịch" : "Dịch") { captions.toggle() }
                            .accessibilityIdentifier("xboxTranslate")
                        if captions.on {
                            Menu {
                                Picker("Vùng quét", selection: $captions.band) {
                                    Text("Dưới").tag(0)
                                    Text("Giữa").tag(1)
                                    Text("Trên").tag(2)
                                }
                            } label: { Image(systemName:"viewfinder") }
                            .accessibilityLabel("Vùng quét")
                        }
                    }
                }
                ToolbarItemGroup(placement: .navigationBarTrailing) {
                    if url != nil { GameRotationButton(landscape: $landscape) }
                    Button { dismiss() } label: { Image(systemName:"xmark.circle.fill").font(.title2) }.accessibilityLabel("Đóng")
                }
            }
        }
        .preferredColorScheme(.dark)
        .tint(.orange)
        .onAppear { login.checkSaved() }
        .onChange(of:login.ready) { ready in
            if ready {
                guard let file = Bundle.main.url(forResource:"xbox",withExtension:"html") else {
                    error = "Thiếu trình phát Xbox trong bản cài đặt."
                    login.clearSession()
                    return
                }
                error = ""
                url = file
            }
        }
        .onChange(of: url) { value in if value == nil { captions.stop() } }
        .onDisappear { captions.stop(); login.cancel(); login.clearSession() }
        .overlay(alignment: .bottom) {
            if url != nil && !captions.note.isEmpty {
                Text(captions.note).font(.footnote).foregroundStyle(.black)
                    .padding(10).background(.orange, in: Capsule()).padding(.bottom, 12)
            }
        }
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
            if XboxSignIn.registeredID == nil {
                TextField("Application ID công khai (UUID)",text:$login.publicID)
                    .textFieldStyle(.roundedBorder).textInputAutocapitalization(.never)
                    .autocorrectionDisabled().disabled(login.busy).accessibilityIdentifier("xboxClientID")
                Text("Dùng ID ứng dụng Microsoft của bạn đã được cấp quyền Xbox và cho phép đăng nhập bằng mã. Không nhập khóa bí mật.").font(.footnote)
            }
            Text("Xác nhận trên thiết bị riêng tại www.microsoft.com/devicelogin. Chỉ chấp thuận ứng dụng bạn tin cậy. Khi kết nối, ứng dụng sẽ yêu cầu quyền chuyển phiên chơi sang điện thoại.").font(.subheadline.bold())
            Text("Ứng dụng không nhận mật khẩu. Phiên Microsoft được lưu trong Keychain trên thiết bị này và có thể xóa khi đăng xuất. Quyền chơi từ xa được kiểm tra riêng.")
                .font(.subheadline).foregroundStyle(.secondary)
            if !login.note.isEmpty { Text(login.note).font(.callout).foregroundStyle(amber) }
            if !login.code.isEmpty {
                Text(login.code).font(.title.monospaced().bold()).textSelection(.enabled)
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
            Text("Trong trình phát, chạm Dịch. Ứng dụng đọc chữ Anh trên hình của chính nó rồi hiện tiếng Việt. Không thu micro. Chọn Dưới, Giữa hoặc Trên. Máy ảo không làm được bước này.")
            Text("Chọn Test remote play trên Xbox để kiểm tra mạng trước khi chơi qua 5G.").foregroundStyle(.secondary)
        }.font(.subheadline)
    }
}
