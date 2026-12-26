import SwiftUI
import UniformTypeIdentifiers

/// Reusable game-scoped dataset management view used by both GamePicker (Kho game) and HGHSettings (Hồ sơ game).
/// Enforces selecting a specific game first, confirms Merge vs Overwrite before replacing existing data,
/// saves locally for immediate offline use, and optionally creates a safe branch + Pull Request on GitHub.
@MainActor struct GameDatasetSection: View {
    let gameId: String
    let gameTitle: String
    var showToggles = false
    var showChangeGameLink = false

    @AppStorage(GameDictionary.prefEnabled) private var dbEnabled = true
    @AppStorage(GameDictionary.prefAutoLearn) private var autoLearn = true
    @State private var stats: GameDictionary.Stats?
    @State private var pickingFile = false
    @State private var pendingImport: GameDictionary.ParseResult?
    @State private var existingCount = 0
    @State private var askMergeOrOverwrite = false
    @State private var busy = false
    @State private var statusMessage = ""
    @State private var createdPRURL: URL?

    private var isDefaultGame: Bool {
        gameId.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || gameId == "default"
    }

    var body: some View {
        Section {
            if let st = stats {
                VStack(alignment: .leading, spacing: 4) {
                    if !st.datasetTitle.isEmpty {
                        Text("● Bộ dữ liệu sẵn có: \(st.datasetTitle)")
                            .font(.subheadline.weight(.medium))
                            .foregroundStyle(.green)
                    }
                    Text("Riêng game: \(st.bundledCount) có sẵn · \(st.importedCount) file đã nạp · \(st.learnedCount) AI tự học")
                        .font(.footnote).foregroundStyle(.secondary)
                    Text("Thuật ngữ game chung: \(st.commonCount) mục")
                        .font(.footnote).foregroundStyle(.secondary)
                    if st.sessionDbHits + st.sessionAiCalls > 0 {
                        Text("Phiên này: \(st.sessionDbHits) câu khớp dữ liệu (0 token) · \(st.sessionAiCalls) lượt AI (tiết kiệm \(st.savedPercent)%)")
                            .font(.footnote).foregroundStyle(Color(red: 1, green: 0.79, blue: 0.42))
                    }
                }.padding(.vertical, 2)
            }
            if showToggles {
                Toggle("Ưu tiên dữ liệu game trước khi gọi AI", isOn: $dbEnabled)
                Toggle("Tự lưu bản dịch AI vào dữ liệu game", isOn: $autoLearn)
            }
            if isDefaultGame {
                if showChangeGameLink {
                    NavigationLink("Chọn game trong Kho game để nhập dataset", value: SettingsPage.catalog)
                } else {
                    Text("Chọn một game cụ thể trong Kho game trước khi nhập dataset.")
                        .font(.footnote).foregroundStyle(.secondary)
                }
            } else {
                Button {
                    pickingFile = true
                } label: {
                    Label("Nhập dataset cho «\(gameTitle)» (.json / .csv / .po / .txt)", systemImage: "square.and.arrow.down")
                }.disabled(busy)

                if showChangeGameLink {
                    NavigationLink("Chọn game khác để nhập dataset", value: SettingsPage.catalog)
                }

                Button {
                    Task { await pullFromGitHub() }
                } label: {
                    Label("Tải cập nhật dataset «\(gameTitle)» từ GitHub", systemImage: "arrow.triangle.2.circlepath")
                }.disabled(busy)

                if (stats?.importedCount ?? 0) > 0 {
                    Button {
                        Task { await pushCurrentToGitHub() }
                    } label: {
                        Label("Đồng bộ dataset «\(gameTitle)» lên GitHub (Tạo PR)", systemImage: "arrow.up.doc")
                    }.disabled(busy)
                }

                if (stats?.learnedCount ?? 0) > 0 {
                    Button("Xóa dữ liệu AI tự học của «\(gameTitle)»", role: .destructive) {
                        GameDictionary.shared.clearLearned(game: gameId)
                        refresh()
                        statusMessage = "Đã xóa dữ liệu AI tự học của «\(gameTitle)»."
                    }.disabled(busy)
                }

                if (stats?.importedCount ?? 0) > 0 {
                    Button("Xóa file Việt hóa đã nạp của «\(gameTitle)»", role: .destructive) {
                        GameDictionary.shared.clearImported(game: gameId)
                        refresh()
                        statusMessage = "Đã xóa file Việt hóa đã nạp của «\(gameTitle)»."
                    }.disabled(busy)
                }
            }
            if busy {
                ProgressView("Đang xử lý dữ liệu…")
            }
            if !statusMessage.isEmpty {
                Text(statusMessage).font(.footnote).foregroundStyle(.secondary)
            }
            if let prURL = createdPRURL {
                Link("Mở Pull Request trên GitHub  ›", destination: prURL)
                    .font(.footnote.weight(.semibold))
            }
        } header: {
            Text(isDefaultGame ? "Dữ liệu dịch theo game · Tiết kiệm token AI" : "Dữ liệu dịch của «\(gameTitle)» · Tiết kiệm token AI")
        } footer: {
            Text("Ưu tiên khớp chính xác/khớp mờ chịu lỗi OCR (0 token AI), chỉ gọi AI cho câu chưa có rồi tự lưu lại. Luôn phải chọn đúng game trước khi nhập dataset.")
        }
        .onAppear { refresh() }
        .onChange(of: gameId) { _ in
            statusMessage = ""
            createdPRURL = nil
            refresh()
        }
        .fileImporter(
            isPresented: $pickingFile,
            allowedContentTypes: [.json, .commaSeparatedText, .tabSeparatedText, .plainText, .item],
            allowsMultipleSelection: false
        ) { result in
            handlePickedFile(result)
        }
        .confirmationDialog(
            "Dataset cho «\(gameTitle)»",
            isPresented: $askMergeOrOverwrite,
            titleVisibility: .visible
        ) {
            Button("Gộp thêm vào dữ liệu cũ (khuyên dùng)") {
                if let parsed = pendingImport {
                    pendingImport = nil
                    Task { await commitAndMaybeSync(parsed, overwrite: false) }
                }
            }
            Button("Ghi đè toàn bộ dữ liệu cũ", role: .destructive) {
                if let parsed = pendingImport {
                    pendingImport = nil
                    Task { await commitAndMaybeSync(parsed, overwrite: true) }
                }
            }
            Button("Hủy", role: .cancel) { pendingImport = nil }
        } message: {
            let newCount = pendingImport?.entries.count ?? 0
            Text("«\(gameTitle)» đã có \(existingCount) mục đã nạp. Tệp mới có \(newCount) cặp dịch. Bạn muốn gộp thêm hay ghi đè?")
        }
    }

    private func refresh() {
        stats = GameDictionary.shared.stats(for: gameId, title: gameTitle)
    }

    private func handlePickedFile(_ result: Result<[URL], Error>) {
        guard !isDefaultGame else { return }
        switch result {
        case .failure(let error):
            statusMessage = "Không chọn được tệp: \(error.localizedDescription)"
        case .success(let urls):
            guard let url = urls.first else { return }
            createdPRURL = nil
            let granted = url.startAccessingSecurityScopedResource()
            let fileSize = (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize).map { Int64($0) }
                ?? ((try? FileManager.default.attributesOfItem(atPath: url.path)[.size] as? NSNumber)?.int64Value ?? 0)
            if fileSize > GameDictionary.maxImportBytes {
                if granted { url.stopAccessingSecurityScopedResource() }
                statusMessage = "Tệp vượt quá giới hạn tối đa 1 TB."
                return
            }
            if fileSize > GameDictionary.streamingThresholdBytes || (fileSize <= 0 && ["json","jsonl","ndjson"].contains(url.pathExtension.lowercased())) {
                let targetId = gameId
                let targetTitle = gameTitle
                let fileName = url.lastPathComponent
                busy = true
                statusMessage = "Đang nạp luồng tệp lớn «\(fileName)» vào SQLite có chỉ mục OCR nhanh (hỗ trợ tối đa 1 TB)…"
                Task.detached(priority: .userInitiated) {
                    defer { if granted { url.stopAccessingSecurityScopedResource() } }
                    do {
                        let importStats = try GameDictionary.shared.importLargeFile(at: url, game: targetId, overwrite: false) { imported, bytesRead, total in
                            let mb = Double(bytesRead) / (1024.0 * 1024.0)
                            let totalMb = Double(max(1, total)) / (1024.0 * 1024.0)
                            Task { @MainActor in
                                self.statusMessage = String(format: "Đang nạp «%@» (%.1f / %.1f MB) · %lld câu thoại…", fileName, mb, totalMb, imported)
                            }
                        }
                        GitHubDatasetSync.schedule(targetId,title:targetTitle,publish:true)
                        await MainActor.run {
                            self.busy = false
                            self.refresh()
                            self.statusMessage = "✓ Đã nạp \(importStats.importedCount) cặp dịch từ tệp lớn vào «\(targetTitle)» (tổng SQLite: \(importStats.totalInDb) mục, 0 token AI, không tràn RAM)."
                        }
                    } catch {
                        await MainActor.run {
                            self.busy = false
                            self.statusMessage = "Không nạp được tệp lớn: \(error.localizedDescription)"
                        }
                    }
                }
                return
            }
            defer { if granted { url.stopAccessingSecurityScopedResource() } }
            do {
                let parsed = try GameDictionary.shared.parseFile(at: url)
                let current = GameDictionary.shared.importedCount(game: gameId)
                if current > 0 {
                    existingCount = current
                    pendingImport = parsed
                    askMergeOrOverwrite = true
                } else {
                    Task { await commitAndMaybeSync(parsed, overwrite: false) }
                }
            } catch {
                statusMessage = "Không nạp được dataset: \(error.localizedDescription)"
            }
        }
    }

    private func commitAndMaybeSync(_ parsed: GameDictionary.ParseResult, overwrite: Bool) async {
        busy = true
        defer { busy = false; refresh() }
        do {
            let totalLocal = try GameDictionary.shared.saveImported(game: gameId, entries: parsed.entries, overwrite: overwrite)
            var msg = "Đã nạp \(parsed.entries.count) mục (\(parsed.format.uppercased())) cho «\(gameTitle)» (tổng trên máy: \(totalLocal) mục)."
            if parsed.skippedNoSource > 0 {
                msg += " Bỏ qua \(parsed.skippedNoSource) dòng chưa có câu gốc (AI sẽ tự dịch)."
            }
            if GitHubDatasetSync.isAutoSyncEnabled && GitHubDatasetSync.hasToken {
                GitHubDatasetSync.schedule(gameId,title:gameTitle,publish:true)
                statusMessage = msg + " Đã xếp hàng đăng qua Wi-Fi."
                return
            }
            guard GitHubDatasetSync.isAutoSyncEnabled && GitHubDatasetSync.isConfigured else {
                statusMessage = msg + " Đã sẵn sàng dùng ngay (0 token AI). Bật Đồng bộ GitHub trong Hồ sơ game nếu muốn tự tạo nhánh & PR."
                return
            }
            statusMessage = msg + " Đang tạo nhánh & Pull Request lên GitHub…"
            let allLocal = GameDictionary.shared.readImported(game: gameId)
            do {
                let sync = try await GitHubDatasetSync.syncToGitHub(gameId: gameId, gameTitle: gameTitle, entries: allLocal, overwrite: overwrite)
                createdPRURL = URL(string: sync.prURL)
                statusMessage = msg + "\n✓ Đã tạo nhánh \(sync.branch) và mở Pull Request (\(sync.totalEntries) mục) để kiểm tra trước khi nhập vào main."
            } catch {
                statusMessage = msg + "\n⚠ Đã lưu dùng ngay trên máy, nhưng chưa đồng bộ được lên GitHub: \(error.localizedDescription)"
            }
        } catch {
            statusMessage = "Lỗi lưu dataset: \(error.localizedDescription)"
        }
    }

    private func pullFromGitHub() async {
        busy = true
        createdPRURL = nil
        statusMessage = "Đang kiểm tra dataset trên GitHub…"
        defer { busy = false; refresh() }
        do {
            let res = try await GitHubDatasetSync.pullLatestFromGitHub(gameId: gameId, gameTitle: gameTitle)
            statusMessage = "✓ Đã tải \(res.addedCount) mục (v\(res.remoteVersion)) cho «\(res.datasetTitle)» từ GitHub."
        } catch {
            statusMessage = error.localizedDescription
        }
    }

    private func pushCurrentToGitHub() async {
        let data = GameDictionary.shared.readImported(game: gameId)
        guard !data.isEmpty else {
            statusMessage = "Chưa có dataset đã nạp cho «\(gameTitle)»."
            return
        }
        guard GitHubDatasetSync.isConfigured else {
            statusMessage = "Cấu hình Đồng bộ GitHub bên dưới (Backend/GitHub App hoặc khóa lưu trong iOS Keychain) trước khi tạo PR."
            return
        }
        busy = true
        createdPRURL = nil
        statusMessage = "Đang tạo nhánh & Pull Request lên GitHub…"
        defer { busy = false; refresh() }
        do {
            let sync = try await GitHubDatasetSync.syncToGitHub(gameId: gameId, gameTitle: gameTitle, entries: data, overwrite: false)
            createdPRURL = URL(string: sync.prURL)
            statusMessage = "✓ Đã tạo nhánh \(sync.branch) và mở Pull Request (\(sync.totalEntries) mục) vào main."
        } catch {
            statusMessage = "Lỗi đồng bộ GitHub: \(error.localizedDescription)"
        }
    }
}

@MainActor struct GitHubSyncSettingsSection: View {
    @AppStorage(GitHubDatasetSync.prefAutoSync) private var autoSync = true
    @State private var token = ""
    @State private var configured = GitHubDatasetSync.hasToken
    @State private var warning = ""

    var body: some View {
        Section {
            Text(GitHubDatasetSync.statusLabel).font(.footnote)
                .foregroundStyle(.green)
            Toggle("Tự đồng bộ từ điển qua Wi-Fi",isOn:$autoSync)
            if configured {
                Button("Ngừng đăng và xóa khóa GitHub",role:.destructive) {
                    GitHubDatasetSync.clearToken()
                    configured=false
                }
            } else {
                DisclosureGroup("Máy đăng từ điển công khai") {
                    Text("Chỉ dành cho người quản lý kho. Khi bật, toàn bộ cặp câu dịch đã nhập của game sẽ được chia sẻ công khai sau lần nhập tiếp theo. Chỉ đăng nội dung được phép chia sẻ.").font(.footnote)
                    SecureField("github_pat_…",text:$token).privacySensitive().autocorrectionDisabled().textInputAutocapitalization(.never)
                    Button("Bật đăng tự động") {
                        do {
                            try GitHubDatasetSync.saveToken(token)
                            configured=true
                            autoSync=true
                            token=""
                        } catch { warning="Chưa lưu được khóa GitHub" }
                    }.disabled(!token.hasPrefix("github_pat_"))
                    if !warning.isEmpty { Text(warning) }
                }
            }
        } header: {
            Text("Đồng bộ Cloud GitHub tự động")
        } footer: {
            Text("Tải các gói từ điển khi chọn game. Dữ liệu cá nhân được ưu tiên.")
        }
    }
}
