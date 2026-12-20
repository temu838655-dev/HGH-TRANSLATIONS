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

struct GamePicker: View {
    @ObservedObject var live: Live
    @State private var query = ""
    @State private var platform = "ps5"
    @State private var localPage = 1
    @State private var matches: [CatalogGame] = []
    @State private var expanded: String?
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
            }
            offlineResults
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
    }

    private func filterGames() {
        expanded = nil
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
                    Button("Trước") { expanded = nil; localPage -= 1 }.disabled(localPage == 1)
                    Spacer()
                    Text("Trang \(localPage) / \((matches.count + 29) / 30)")
                    Spacer()
                    Button("Sau") { expanded = nil; localPage += 1 }.disabled(offset + 30 >= matches.count)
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
        })
        return DisclosureGroup(isExpanded:open) {
            details(game)
        } label: {
            Label(game.title, systemImage: live.game == game.id ? "checkmark.circle.fill" : "gamecontroller")
        }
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

}
