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
        cache.totalCostLimit = 18 * 1024 * 1024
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
                                       kCGImageSourceThumbnailMaxPixelSize:440]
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
    @State private var cover: UIImage?

    var body: some View {
        ZStack {
            if let cover {
                Image(uiImage:cover).resizable().scaledToFill()
            } else {
                LinearGradient(colors:[Color(red:0.45,green:0.29,blue:0.16),Color(white:0.09)],
                               startPoint:.topLeading,endPoint:.bottomTrailing)
                VStack(spacing:5) {
                    Image(systemName:"gamecontroller.fill").font(.system(size:width * 0.33))
                    Text(title).font(.system(size:width * 0.16,weight:.heavy))
                        .multilineTextAlignment(.center).lineLimit(3).minimumScaleFactor(0.67)
                }.foregroundStyle(.white).padding(4)
            }
        }
        .frame(width:width,height:width * 1.36)
        .clipShape(RoundedRectangle(cornerRadius:10))
        .overlay(RoundedRectangle(cornerRadius:10).stroke(.white.opacity(0.15)))
        .accessibilityElement(children:.ignore)
        .accessibilityLabel("Bìa " + title)
        .accessibilityIdentifier(cover == nil ? "coverPlaceholder" : "gameCover")
        .task(id:id) {
            let image = await GameArtwork.cover(id)
            if !Task.isCancelled { cover = image }
        }
    }
}
