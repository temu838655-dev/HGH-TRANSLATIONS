import SwiftUI

private let honey = Color(red: 1, green: 0.77, blue: 0.38)
private let rim = LinearGradient(colors: [.white.opacity(0.65), .white.opacity(0.08), honey.opacity(0.42)], startPoint:.topLeading, endPoint:.bottomTrailing)
private let enamel = LinearGradient(colors: [Color(white:0.17).opacity(0.58), Color(white:0.04).opacity(0.52), Color(white:0.1).opacity(0.58)], startPoint:.top, endPoint:.bottom)

private struct PadKey: View {
    let bit: Int
    let name: String
    let symbol: String?
    let tint: Color
    let action: (Bool) -> Void
    @GestureState private var down = false

    var body: some View {
        let gold = down || bit == 15
        let shell = RoundedRectangle(cornerRadius: bit < 4 || bit == 15 ? 48 : 16, style:.continuous)
        Group {
            if let symbol { Image(systemName: symbol).font(.system(size:bit < 4 ? 21 : 16, weight:.bold)) }
            else { Text(name).font(.system(size:14,weight:.semibold,design:.rounded)) }
        }
        .foregroundStyle(gold ? Color.black : tint)
        .frame(maxWidth:.infinity,maxHeight:.infinity)
        .background(shell.fill(gold ? LinearGradient(colors:[.yellow,honey,.orange],startPoint:.topLeading,endPoint:.bottomTrailing) : enamel))
        .overlay(shell.stroke(rim,lineWidth:1))
        .shadow(color:gold ? .orange.opacity(0.7) : .black.opacity(0.9),radius:gold ? 9 : 3,y:2)
        .scaleEffect(down ? 0.92 : 1)
        .contentShape(Rectangle())
        .gesture(DragGesture(minimumDistance:0)
            .updating($down) { _, state, _ in state = true }
            .onChanged { _ in action(true) }
            .onEnded { _ in action(false) })
        .onChange(of:down) { pressed in if !pressed { action(false) } }
        .onDisappear { action(false) }
        .accessibilityLabel(name)
    }
}

private struct GoldStick: View {
    let size: CGFloat
    let name: String
    let moved: (CGPoint) -> Void
    @GestureState private var point = CGPoint.zero
    var body: some View {
        ZStack {
            Circle().fill(enamel).overlay(Circle().stroke(rim))
            Circle().stroke(AngularGradient(colors:[honey,.orange,.orange.opacity(0.4),.white,honey],center:.center),lineWidth:2.5)
                .padding(size * 0.11).shadow(color:.orange,radius:5)
            Circle().fill(RadialGradient(colors:[Color(white:0.19),.black,Color(white:0.12)],center:.center,startRadius:0,endRadius:size*0.35))
                .overlay(Circle().stroke(rim)).padding(size*0.16)
                .offset(x:point.x * size*0.25,y:point.y * size*0.25)
        }
        .frame(width:size,height:size)
        .contentShape(Circle())
        .gesture(DragGesture(minimumDistance:0).updating($point) { value, state, _ in
            let x = value.location.x-size/2
            let y = value.location.y-size/2
            let length = max(size/2,hypot(x,y))
            state = CGPoint(x:x/length,y:y/length)
        })
        .onChange(of:point) { moved($0) }
        .onDisappear { moved(.zero) }
        .accessibilityLabel(name)
    }
}

struct GoldPad: View {
    let player: PSPlayer
    let portrait: Bool
    private static let names = ["Chéo","Tròn","Vuông","Tam giác","Trái","Phải","Lên","Xuống","L1","R1","L3","R3","Menu","Share","Pad","PS","L2","R2"]
    private static let icons = [0:"xmark",1:"circle",2:"square",3:"triangle",4:"chevron.left",5:"chevron.right",6:"chevron.up",7:"chevron.down",12:"line.3.horizontal",13:"square.on.square",14:"circle.grid.3x3.fill",15:"house.fill"]
    private static let shades: [Color] = [.cyan,.pink,Color(red:0.96,green:0.48,blue:1),.mint]

    private func key(_ bit: Int) -> some View {
        PadKey(bit:bit,name:Self.names[bit],symbol:Self.icons[bit],tint:bit < 4 ? Self.shades[bit] : .white) { pressed in
            if pressed { player.touch |= 1 << bit }
            else { player.touch &= ~(1 << bit) }
        }
    }

    private func disc(_ left: Bool, _ size: CGFloat) -> some View {
        let ids = left ? [6,4,5,7] : [3,2,1,0]
        let side = size * 0.315
        return ZStack {
            Circle().fill(enamel).overlay(Circle().stroke(rim,lineWidth:1))
            Circle().stroke(.black.opacity(0.8),lineWidth:2).padding(4)
            ForEach(0..<4,id: \.self) { i in
                key(ids[i]).frame(width:side,height:side)
                    .offset(x:i == 1 ? -side : i == 2 ? side : 0,
                            y:i == 0 ? -side : i == 3 ? side : 0)
            }
        }.frame(width:size,height:size)
    }

    private func stick(_ left: Bool, _ size: CGFloat) -> some View {
        GoldStick(size:size,name:left ? "Cần trái" : "Cần phải") { point in
            if left { player.leftStick = point } else { player.rightStick = point }
        }
    }

    private func row(_ bits: [Int], height: CGFloat) -> some View {
        HStack(spacing:5) {
            ForEach(bits, id:\.self) { bit in key(bit) }
        }.frame(height:height)
    }

    private func vertical(_ w: CGFloat, _ h: CGFloat) -> some View {
        let button = min(46,w/8,h*0.13)
        let diameter = min(w*0.405,h*0.46)
        let thumb = min(w*0.28,h*0.3)
        return VStack(spacing:0) {
            row([16,8,13,14,12,9,17],height:button)
            Spacer(minLength:0)
            HStack(alignment:.bottom,spacing:0) {
                disc(true,diameter)
                Spacer(minLength:0)
                key(15).frame(width:button,height:button)
                Spacer(minLength:0)
                disc(false,diameter)
            }
            Spacer(minLength:0)
            HStack(spacing:4) {
                stick(true,thumb)
                Spacer(minLength:0)
                row([10,11],height:button).frame(width:min(112,w*0.31))
                Spacer(minLength:0)
                stick(false,thumb)
            }.padding(.horizontal,w*0.025)
        }.frame(width:w,height:h)
    }

    private func horizontal(_ w: CGFloat, _ h: CGFloat) -> some View {
        let diameter = min(148,w*0.23,h*0.63)
        let thumb = min(92,w*0.15,h*0.4)
        return VStack(spacing:2) {
            HStack {
                row([16,8],height:40).frame(width:110)
                Spacer()
                row([9,17],height:40).frame(width:110)
            }
            Spacer(minLength:0)
            HStack(alignment:.bottom,spacing:4) {
                disc(true,diameter)
                stick(true,thumb)
                Spacer(minLength:0)
                stick(false,thumb)
                disc(false,diameter)
            }
        }.frame(width:w,height:h)
    }

    var body: some View {
        GeometryReader { geo in
            if portrait { vertical(geo.size.width,geo.size.height) }
            else { horizontal(geo.size.width,geo.size.height) }
        }
    }

    var utilityKeys: some View {
        row([10,13,14,15,12,11],height:36).frame(maxWidth:270)
    }
}

struct GoldPlayBar: View {
    let player: PSPlayer
    @ObservedObject var live: Live
    @Binding var landscape: Bool
    @Binding var showCaptions: Bool
    @Binding var zoom: Bool
    @Binding var dim: Bool
    @Binding var muted: Bool
    let release: () -> Void
    let editScan: () -> Void
    @State private var styling = false
    @State private var tvSheet = false
    @State private var openEditor = false
    @State private var help = false
    @AppStorage(OcrRegion.prefAutoDetect) private var autoDetectRoi = true

    private func icon(_ name: String, active: Bool = false) -> some View {
        Image(systemName:name)
            .font(.system(size:16,weight:.semibold))
            .foregroundStyle(active ? honey : .white)
            .frame(maxWidth:.infinity,minHeight:40)
            .contentShape(Rectangle())
    }

    private var captions: some View {
        Button {
            release()
            styling = true
        } label: {
            Text("aA").font(.system(size:16,weight:.bold))
                .foregroundStyle(showCaptions && live.source != "off" ? honey : .white)
                .frame(maxWidth:.infinity,minHeight:44)
                .contentShape(Rectangle())
        }
        .accessibilityLabel("Phụ đề và vùng quét")
    }

    private var captionPanel: some View {
        NavigationStack {
            Form {
                if live.source == "off" {
                    Text("Hãy chọn ngôn ngữ trước khi kết nối.")
                } else {
                    if !live.sendAudio {
                        Section("Nhận diện chữ") {
                            Button {
                                openEditor = true
                                styling = false
                            } label: {
                                Label("Chỉnh vùng quét",systemImage:"crop")
                            }
                            Button {
                                live.resetToDefaultRegion()
                            } label: {
                                Label("Khôi phục vùng mặc định (90% × 30%)",systemImage:"arrow.counterclockwise")
                            }
                            Toggle("Tự động tìm vị trí phụ đề",isOn:$autoDetectRoi)
                            Picker("Vùng quét",selection:$live.band) {
                                Text("Phía dưới").tag(0)
                                Text("Ở giữa").tag(1)
                                Text("Phía trên").tag(2)
                                Text("Dịch hết chữ").tag(3)
                                Text("Dịch menu").tag(4)
                                Text("Tùy chỉnh").tag(5)
                            }
                        }
                    }
                    Section {
                        Toggle("Hiện phụ đề",isOn:$showCaptions)
                        if !live.sendAudio { Toggle("Song ngữ",isOn:$live.bilingual) }
                    }
                    CaptionStyleControls(scale:$live.fontScale)
                }
            }
            .navigationTitle("Phụ đề và vùng quét")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { Button("Đóng") { styling = false } }
        }
        .tint(honey).preferredColorScheme(.dark)
    }

    var body: some View {
        HStack(spacing:0) {
            Button { release(); editScan() } label: { icon("crop",active:live.band == 5) }
                .accessibilityLabel("Chỉnh khung")
                .disabled(live.source == "off" || live.sendAudio)
            Menu {
                Button("Phụ đề") { live.band = 0 }
                Button("Dịch hết chữ") { live.band = 3 }
                Button("Dịch menu") { live.band = 4 }
                Button("Khung tùy chỉnh") { live.band = 5 }
            } label: { icon("text.viewfinder",active:live.band == 3 || live.band == 4) }
                .accessibilityLabel("Chọn vùng quét")
                .disabled(live.source == "off" || live.sendAudio)
            captions
            Button { release(); tvSheet = true } label: { icon("tv") }.accessibilityLabel("Phụ đề trên TV")
            Menu {
                Button(muted ? "Bật âm thanh game" : "Tắt âm thanh game") {
                    muted.toggle(); player.muted = muted
                }
                Button(live.speak ? "Tắt đọc" : "Đọc trên điện thoại") {
                    live.setSpeech(!live.speak)
                }
            } label: {
                icon(muted ? "speaker.slash.fill" : "speaker.wave.2.fill",active:live.speak)
            }.accessibilityLabel("Âm thanh và giọng đọc")
            Button { dim.toggle() } label: { icon("sun.max",active:dim) }
                .accessibilityLabel("Giảm sáng trò chơi")
            Button { zoom.toggle() } label: { icon(zoom ? "minus.magnifyingglass" : "plus.magnifyingglass",active:zoom) }
                .accessibilityLabel("Phóng to trò chơi")
            GameRotationButton(landscape:$landscape).frame(maxWidth:.infinity)
            Button { help = true } label: { icon("questionmark.circle") }.accessibilityLabel("Trợ giúp")
        }
        .buttonStyle(.plain).tint(honey).padding(.horizontal,6)
        .frame(height:46)
        .background(.ultraThinMaterial,in:Capsule())
        .overlay(Capsule().stroke(rim).allowsHitTesting(false))
        .sheet(isPresented:$tvSheet) { NavigationStack { Form { TVPairing() }.toolbar { Button("Đóng") { tvSheet = false } } }.preferredColorScheme(.dark) }
        .sheet(isPresented:$styling,onDismiss:{
            if openEditor {
                openEditor = false
                editScan()
            }
        }) { captionPanel }
        .onChange(of:live.fontScale) { size in UserDefaults.standard.set(size,forKey:"hgh.size") }
        .alert("Điều khiển khi chơi",isPresented:$help) {
            Button("Đã hiểu",role:.cancel) {}
        } message: {
            Text("Dùng tay cầm Bluetooth hoặc chạm các nút trên màn hình. Nhấn biểu tượng tay cầm để ẩn nút. Chọn biểu tượng phụ đề để đổi vùng quét và bật song ngữ.")
        }
    }
}
