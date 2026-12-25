import SwiftUI
import ImageIO

struct GameArtwork: Decodable {
    let file: String?
    let image: String?
    let wiki: String?
    let names: [String]?

    static let library: [String:GameArtwork] = {
        guard let url = Bundle.main.url(forResource:"library", withExtension:"json"),
              let data = try? Data(contentsOf:url) else { return [:] }
        return (try? JSONDecoder().decode([String:GameArtwork].self, from:data)) ?? [:]
    }()

    private static let cache: NSCache<NSString, UIImage> = {
        let cache = NSCache<NSString, UIImage>()
        cache.totalCostLimit = 28 * 1024 * 1024
        return cache
    }()

    private static let session: URLSession = {
        let config = URLSessionConfiguration.ephemeral
        config.httpShouldSetCookies = false
        config.timeoutIntervalForResource = 8
        config.httpMaximumConnectionsPerHost = 3
        config.httpAdditionalHeaders = ["User-Agent":"HGHTranslator/0.2 (https://github.com/temu838655-dev/HGH-TRANSLATIONS; catalog metadata)"]
        return URLSession(configuration:config,delegate:NoRedirect(),delegateQueue:nil)
    }()

    private static func fetch(_ address:String, limit:Int) async -> Data? {
        guard let url = URL(string:address), url.scheme == "https", url.host != nil,
              url.user == nil, url.password == nil,
              let (data, response) = try? await session.data(from:url),
              (response as? HTTPURLResponse)?.statusCode == 200,
              data.count <= limit, !Task.isCancelled else { return nil }
        return data
    }

    private func thumbnail(_ data: Data) -> UIImage? {
        let options: [CFString:Any] = [kCGImageSourceCreateThumbnailFromImageAlways:true,
                                       kCGImageSourceCreateThumbnailWithTransform:true,
                                       kCGImageSourceThumbnailMaxPixelSize:680]
        guard let source = CGImageSourceCreateWithData(data as CFData,nil),
              let image = CGImageSourceCreateThumbnailAtIndex(source,0,options as CFDictionary)
        else { return nil }
        return UIImage(cgImage:image)
    }

    private func load() async -> UIImage? {
        if let file, !file.contains("/"),
           let path = Bundle.main.url(forResource:file, withExtension:nil, subdirectory:"covers"),
           let data = try? Data(contentsOf:path), let cover = thumbnail(data) { return cover }
        if let image, let data = await Self.fetch(image,limit:5_000_000),
           let cover = thumbnail(data) { return cover }
        let pathChars = CharacterSet.urlPathAllowed.subtracting(CharacterSet(charactersIn:"/%"))
        guard !Task.isCancelled, let wiki, !wiki.isEmpty,
              let page = (wiki.removingPercentEncoding ?? wiki).addingPercentEncoding(withAllowedCharacters:pathChars),
              let data = await Self.fetch("https://en.wikipedia.org/api/rest_v1/page/summary/" + page,limit:256_000),
              let object = try? JSONSerialization.jsonObject(with:data) as? [String:Any],
              let thumb = object["thumbnail"] as? [String:Any], let address = thumb["source"] as? String,
              let host = URL(string:address)?.host, ["upload.wikimedia.org","thumb.wikimedia.org"].contains(host),
              let bytes = await Self.fetch(address,limit:2_000_000) else { return nil }
        return thumbnail(bytes)
    }

    static func cover(_ id: String) async -> UIImage? {
        if let image = cache.object(forKey:id as NSString) { return image }
        guard let meta = library[id], let image = await meta.load() else { return nil }
        cache.setObject(image,forKey:id as NSString,cost:Int(image.size.width * image.size.height * 4))
        return image
    }
}

struct GameCover: View {
    let id: String
    let title: String
    var width: CGFloat
    var cornerRadius: CGFloat = 16
    @State private var cover: UIImage?

    private var placeholderColors: [Color] {
        let palettes: [[Color]] = [
            [Color(red:0.19,green:0.31,blue:0.38), Color(red:0.08,green:0.10,blue:0.14)],
            [Color(red:0.40,green:0.21,blue:0.20), Color(red:0.11,green:0.07,blue:0.09)],
            [Color(red:0.27,green:0.20,blue:0.39), Color(red:0.09,green:0.08,blue:0.14)],
            [Color(red:0.42,green:0.30,blue:0.16), Color(red:0.11,green:0.08,blue:0.06)],
            [Color(red:0.17,green:0.26,blue:0.41), Color(red:0.07,green:0.09,blue:0.15)]
        ]
        let hash = title.unicodeScalars.reduce(0) { ($0 &* 31) &+ Int($1.value) }
        return palettes[abs(hash) % palettes.count]
    }

    var body: some View {
        ZStack {
            LinearGradient(colors:placeholderColors, startPoint:.topLeading, endPoint:.bottomTrailing)
            if let cover {
                Image(uiImage:cover)
                    .resizable()
                    .scaledToFill()
                    .transition(.opacity)
            } else {
                VStack(spacing:6) {
                    Image(systemName:"gamecontroller.fill")
                        .font(.system(size:width * 0.28, weight:.light))
                        .foregroundStyle(Color(red:0.95,green:0.84,blue:0.60).opacity(0.85))
                    Text(title)
                        .font(.system(size:max(11, width * 0.14), weight:.semibold, design:.rounded))
                        .multilineTextAlignment(.center)
                        .lineLimit(3)
                        .minimumScaleFactor(0.72)
                        .foregroundStyle(.white.opacity(0.92))
                }.padding(8)
            }
            LinearGradient(colors:[.white.opacity(0.14), .clear, .clear, .black.opacity(0.28)],
                           startPoint:.top, endPoint:.bottom)
                .allowsHitTesting(false)
        }
        .frame(width:width, height:width * 1.36)
        .clipShape(RoundedRectangle(cornerRadius:cornerRadius, style:.continuous))
        .overlay(
            RoundedRectangle(cornerRadius:cornerRadius, style:.continuous)
                .stroke(Color(red:0.95,green:0.84,blue:0.60).opacity(0.26), lineWidth:0.8)
        )
        .shadow(color:.black.opacity(0.45), radius:8, y:4)
        .animation(.easeOut(duration:0.24), value:cover != nil)
        .accessibilityElement(children:.ignore)
        .accessibilityLabel("Bìa " + title)
        .accessibilityIdentifier(cover == nil ? "coverPlaceholder" : "gameCover")
        .task(id:id) {
            let image = await GameArtwork.cover(id)
            if !Task.isCancelled { cover = image }
        }
    }
}
