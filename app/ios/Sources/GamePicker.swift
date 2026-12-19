import SwiftUI

private struct CatalogGame: Identifiable, Decodable {
    let id: String
    let title: String
    let characters: String?
    let menu: [String:String]?
    let guide: String?

    static let bundled: [CatalogGame] = {
        guard let path = Bundle.main.url(forResource: "games", withExtension: "json"),
              let data = try? Data(contentsOf: path) else { return [] }
        return (try? JSONDecoder().decode([CatalogGame].self, from: data)) ?? []
    }()

    static let curated = Dictionary(uniqueKeysWithValues: bundled.map { ($0.id, $0) })

    static let byPlatform: [String: [CatalogGame]] = {
        guard let path = Bundle.main.url(forResource: "index", withExtension: "json"),
              let data = try? Data(contentsOf: path),
              let platforms = try? JSONDecoder().decode([String: [[String]]].self, from: data)
        else { return [:] }
        return platforms.mapValues { entries in
            var seen = Set<String>()
            var featured = [CatalogGame]()
            var games = [CatalogGame]()
            for pair in entries where pair.count == 2 && seen.insert(pair[0]).inserted {
                if let profile = curated[pair[0]] {
                    featured.append(profile)
                } else {
                    games.append(CatalogGame(id: pair[0], title: pair[1], characters: nil, menu: nil, guide: nil))
                }
            }
            return featured + games
        }
    }()
}

private struct CatalogPage: Decodable {
    let games: [CatalogGame]
    let more: Bool
}

struct GamePicker: View {
    @ObservedObject var live: Live
    @State private var query = ""
    @State private var platform = "ps5"
    @State private var localPage = 1
    @State private var matches: [CatalogGame] = []
    @State private var page = 1
    @State private var result: CatalogPage?
    @State private var expanded: String?
    @State private var profile: CatalogGame?
    @State private var loadingProfile = false
    @State private var busy = false
    @State private var error = ""
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        List {
            Section {
                TextField("Tìm tên game", text: $query)
                    .accessibilityIdentifier("gameSearch")
                    .autocorrectionDisabled().textInputAutocapitalization(.never)
                    .submitLabel(.search)
                Picker("Hệ máy", selection: $platform) {
                    Text("PS4").tag("ps4")
                    Text("PS5").tag("ps5")
                    Text("Xbox One").tag("xbox-one")
                    Text("Xbox Series").tag("xbox-series")
                }.pickerStyle(.segmented)
            }.disabled(busy)
            DisclosureGroup("Tra cứu qua Companion") {
                Group {
                    TextField("https://máy-chủ-companion", text: $live.server)
                        .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                    SecureField("Mã Companion", text: $live.token)
                    Button("Tìm trực tuyến") { search(1) }
                }.disabled(busy)
                if busy { ProgressView() }
                if !error.isEmpty { Text(error).foregroundStyle(.orange) }
                if let result {
                    if result.games.isEmpty { Text("Không có kết quả") }
                    ForEach(result.games) { game in row(CatalogGame.curated[game.id] ?? game) }
                    Button("Quay về kho có sẵn") { resetResults() }
                    HStack {
                        Button("Trước") { search(page - 1) }.disabled(page == 1)
                        Spacer()
                        Text("Trang \(page)")
                        Spacer()
                        Button("Sau") { search(page + 1) }.disabled(!result.more)
                    }.buttonStyle(.borderless).disabled(busy)
                }
            }
            if result == nil { offlineResults }
            if let url = Bundle.main.url(forResource:"SOURCES", withExtension:"md"),
               let sources = try? String(contentsOf:url, encoding:.utf8) {
                DisclosureGroup("Nguồn dữ liệu · Wikipedia · CC BY-SA 4.0") {
                    Text(sources).font(.footnote).textSelection(.enabled)
                }
            }
        }
        .onAppear { filterGames() }
        .navigationTitle("Kho game")
        .onChange(of: query) { _ in filterGames() }
        .onChange(of: platform) { _ in filterGames() }
        .onChange(of: live.server) { _ in resetResults() }
        .onChange(of: live.token) { _ in resetResults() }
    }

    private func filterGames() {
        resetResults()
        localPage = 1
        let games = CatalogGame.byPlatform[platform] ?? CatalogGame.bundled
        let term = query.trimmingCharacters(in: .whitespacesAndNewlines)
        matches = term.isEmpty ? games : games.filter {
            $0.title.localizedStandardContains(term) || $0.id.localizedStandardContains(term)
        }
    }

    private var offlineResults: some View {
        let offset = (localPage - 1) * 30
        let visible = Array(matches.dropFirst(offset).prefix(30))
        return Section("Kho có sẵn · \(matches.count) game") {
            if visible.isEmpty { Text("Không có kết quả") }
            if matches.count > 30 {
                HStack {
                    Button("Trước") { resetResults(); localPage -= 1 }.disabled(localPage == 1)
                    Spacer()
                    Text("Trang \(localPage) / \((matches.count + 29) / 30)")
                    Spacer()
                    Button("Sau") { resetResults(); localPage += 1 }.disabled(offset + 30 >= matches.count)
                }.buttonStyle(.borderless)
            }
            if !query.isEmpty, let first = visible.first {
                Text("Kết quả đầu tiên · " + first.title)
                    .font(.footnote).foregroundStyle(.secondary)
                    .accessibilityIdentifier("firstGameMatch")
            }
            ForEach(visible) { game in row(game) }
        }
    }

    private func row(_ game: CatalogGame) -> some View {
        let open = Binding<Bool>(get: { expanded == game.id }, set: { show in
            expanded = show ? game.id : nil
            profile = nil
            loadingProfile = show && (game.guide ?? "").isEmpty && !live.server.isEmpty && live.token.count >= 24
        })
        return DisclosureGroup(isExpanded: open) {
            if loadingProfile {
                ProgressView("Đang tải hướng dẫn…")
            } else {
                details(profile?.id == game.id ? (profile ?? game) : game)
            }
        } label: {
            Label(game.title, systemImage: live.game == game.id ? "checkmark.circle.fill" : "gamecontroller")
        }
        .task(id: expanded) {
            guard expanded == game.id, loadingProfile else { return }
            let detail = await loadProfile(game.id)
            guard !Task.isCancelled, expanded == game.id else { return }
            profile = detail
            loadingProfile = false
        }
    }

    private func loadProfile(_ id: String) async -> CatalogGame? {
        guard id.range(of: "^[a-zA-Z0-9_-]{1,64}$", options: .regularExpression) != nil,
              var url = URLComponents(string: live.server), url.scheme == "https",
              url.host?.isEmpty == false, url.user == nil, url.password == nil,
              live.token.count >= 24 else { return nil }
        url.path = "/v1/games/" + id
        url.query = nil
        url.fragment = nil
        guard let endpoint = url.url else { return nil }
        var request = URLRequest(url: endpoint, timeoutInterval: 24)
        request.setValue("Bearer " + live.token, forHTTPHeaderField: "Authorization")
        let session = URLSession(configuration: .ephemeral, delegate: NoRedirect(), delegateQueue: nil)
        defer { session.invalidateAndCancel() }
        guard let (data, response) = try? await session.data(for: request),
              (response as? HTTPURLResponse)?.statusCode == 200, data.count <= 2_000_000,
              let game = try? JSONDecoder().decode(CatalogGame.self, from: data),
              game.id == id else { return nil }
        return game
    }

    @ViewBuilder private func details(_ game: CatalogGame) -> some View {
        if let characters = game.characters, !characters.isEmpty {
            Text(characters)
        }
        if let menu = game.menu {
            ForEach(menu.keys.sorted(), id: \.self) { key in
                LabeledContent(key, value: menu[key] ?? "")
            }
        }
        if let guide = game.guide, !guide.isEmpty {
            Text(guide)
        } else {
            Text("Chưa có hướng dẫn được xác minh.").foregroundStyle(.secondary)
        }
        Button("Chọn game này") {
            live.game = game.id
            dismiss()
        }.buttonStyle(.borderedProminent).tint(.mint).foregroundStyle(.black)
    }

    private func resetResults() {
        expanded = nil
        profile = nil
        loadingProfile = false
        result = nil
        error = ""
    }

    private func search(_ number: Int) {
        guard !busy else { return }
        resetResults()
        guard var url = URLComponents(string: live.server), url.scheme == "https",
              url.host?.isEmpty == false, url.user == nil, url.password == nil, live.token.count >= 24
        else { error = "Kiểm tra URL HTTPS và mã Companion."; return }
        let term = query
        url.path = "/v1/games"
        url.fragment = nil
        url.queryItems = [URLQueryItem(name: "platform", value: platform),
                          URLQueryItem(name: "q", value: term),
                          URLQueryItem(name: "page", value: String(number))]
        guard let endpoint = url.url else { error = "URL không hợp lệ."; return }
        busy = true
        error = ""
        var request = URLRequest(url: endpoint, timeoutInterval: 10)
        request.setValue("Bearer " + live.token, forHTTPHeaderField: "Authorization")
        Task { @MainActor in
            let session = URLSession(configuration: .ephemeral, delegate: NoRedirect(), delegateQueue: nil)
            defer { session.invalidateAndCancel(); busy = false }
            do {
                let (data, response) = try await session.data(for: request)
                guard term == query else { return }
                guard (response as? HTTPURLResponse)?.statusCode == 200, data.count <= 2_000_000 else {
                    throw URLError(.badServerResponse)
                }
                result = try JSONDecoder().decode(CatalogPage.self, from: data)
                page = number
            } catch {
                self.error = "Không tải được kho game. Kiểm tra kết nối và mã Companion."
            }
        }
    }
}
