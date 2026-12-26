import SwiftUI
import UIKit

func uiColor(_ rgb: Int) -> UIColor {
    UIColor(red: CGFloat((rgb >> 16) & 255)/255, green: CGFloat((rgb >> 8) & 255)/255,
            blue: CGFloat(rgb & 255)/255, alpha: 1)
}

struct CaptionPresets: View {
    let tv: Bool
    private static let styles: [(String,Int,Int,Double,Bool,Bool)] = [
        ("Mèo máy",0x80d4ff,0x000000,2,true,false),
        ("Chuông vàng",0xffe04a,0x000000,2,true,false),
        ("Trắng sáng",0xffffff,0x000000,1,false,false),
        ("Điện ảnh",0xffffff,0x000000,3,true,false),
        ("Truyện tranh",0x000000,0xffffff,3,true,false),
        ("Bạc hà",0x74ffcb,0x000000,1,false,false),
        ("Hoàng hôn",0xff9948,0x000000,2,true,false),
        ("Hoa anh đào",0xff9ece,0x000000,1,false,false),
        ("Tím đêm",0xccaaff,0x000000,2,true,false),
        ("Bút mực",0x000000,0xffffff,2,false,true),
        ("Phấn trắng",0xffffff,0x000000,1,false,true),
        ("Thư tay",0xffe04a,0x000000,1,false,true),
        ("Đại dương",0x80d4ff,0x000000,2,true,true),
        ("Màu ngọc",0x74ffcb,0x000000,2,true,true),
        ("Kẹo bông",0xff9ece,0x000000,2,true,true),
        ("Sao băng",0xffffff,0xccaaff,3,true,false),
        ("Tương phản cao",0xffe04a,0x000000,4,true,false)
    ]
    var body: some View {
        Menu {
            ForEach(Self.styles.indices,id:\.self) { index in
                Button(Self.styles[index].0) {
                    let (_,fill,edge,stroke,bold,handwriting) = Self.styles[index]
                    let prefix = tv ? "hgh.tv." : "hgh.caption."
                    let d = UserDefaults.standard
                    d.set(fill,forKey:prefix+"fill")
                    d.set(edge,forKey:prefix+"edge")
                    d.set(stroke,forKey:prefix+"stroke")
                    d.set(bold,forKey:prefix+"bold")
                    d.set(handwriting,forKey:prefix+"handwriting")
                }
            }
        } label: {
            Label("Đổi kiểu khác (17)",systemImage:"paintpalette.fill")
                .font(.headline).foregroundStyle(.black)
                .frame(maxWidth:.infinity,minHeight:44)
                .background(LinearGradient(colors:[Color(red:1,green:0.85,blue:0.57),Color(red:1,green:0.64,blue:0.31)],startPoint:.leading,endPoint:.trailing),in:Capsule())
        }
    }
}

struct CaptionStyleControls: View {
    @Binding var scale: Double
    @AppStorage("hgh.caption.bold") private var bold = false
    @AppStorage("hgh.caption.handwriting") private var handwriting = false
    @AppStorage("hgh.caption.fill") private var fill = 0xffffff
    @AppStorage("hgh.caption.edge") private var edge = 0
    @AppStorage("hgh.caption.stroke") private var stroke = 1.0

    @AppStorage("hgh.caption.bg") private var bg = 0
    @AppStorage("hgh.caption.opacity") private var opacity = 0.75
    private func color(_ rgb: Binding<Int>) -> Binding<Color> {
        Binding(get: { Color(uiColor(rgb.wrappedValue)) }, set: { selected in
            var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0
            guard UIColor(selected).getRed(&r, green:&g, blue:&b, alpha:nil) else { return }
            func byte(_ x: CGFloat) -> Int { Int((min(1,max(0,x))*255).rounded()) }
            rgb.wrappedValue = (byte(r) << 16) | (byte(g) << 8) | byte(b)
        })
    }

    private func swatches(_ name:String, value:Binding<Int>) -> some View {
        let colors = [0xffffff,0xffe04a,0xff9948,0x80d4ff,0x74ffcb,0x000000]
        let labels = ["Trắng","Vàng","Cam","Xanh da trời","Xanh ngọc","Đen"]
        return VStack(spacing:6) {
            ColorPicker(name,selection:color(value),supportsOpacity:false)
            HStack(spacing:0) {
                ForEach(colors.indices,id:\.self) { index in
                    Button {
                        value.wrappedValue = colors[index]
                    } label: {
                        Circle().fill(Color(uiColor(colors[index])))
                            .frame(width:29,height:29)
                            .padding(3)
                            .overlay(Circle().stroke(Color(red:1,green:0.84,blue:0.56),lineWidth:value.wrappedValue == colors[index] ? 2 : 0))
                            .frame(maxWidth:.infinity,minHeight:44)
                            .contentShape(Rectangle())
                    }.buttonStyle(.plain).accessibilityLabel(name+" · "+labels[index])
                        .accessibilityAddTraits(value.wrappedValue == colors[index] ? .isSelected : [])
                }
            }
        }.padding(.vertical,6)
    }

    var body: some View {
        Section("Kiểu phụ đề") {
            CaptionText(line:"Theo tôi, đi lối này!", scale:scale)
                .padding(10).frame(maxWidth:.infinity)
                .background(Color(uiColor(bg)).opacity(opacity),in:RoundedRectangle(cornerRadius:8))
            CaptionPresets(tv:false)
            Text("Cỡ chữ · \(Int((scale*100).rounded()))%")
            Slider(value:$scale,in:0.5...2.0,step:0.05)
            Picker("Kiểu chữ",selection:$handwriting) {
                Text("Hiện đại").tag(false)
                Text("Viết tay").tag(true)
            }.pickerStyle(.segmented)
            Toggle("Chữ đậm",isOn:$bold)
            swatches("Màu nền",value:$bg)
            Text("Độ đậm nền · \(Int((opacity*100).rounded()))%")
            Slider(value:$opacity,in:0...1,step:0.05)
            swatches("Màu chữ",value:$fill)
            ColorPicker("Màu viền",selection:color($edge),supportsOpacity:false)
            Text(String(format:"Độ dày viền · %.1f pt",stroke))
            Slider(value:$stroke,in:0...4,step:0.5)
        }
    }
}

struct CaptionText: UIViewRepresentable {
    let line: String
    let scale: Double
    @AppStorage("hgh.caption.bold") private var bold = false
    @AppStorage("hgh.caption.handwriting") private var handwriting = false
    @AppStorage("hgh.caption.fill") private var fill = 0xffffff
    @AppStorage("hgh.caption.edge") private var edge = 0
    @AppStorage("hgh.caption.stroke") private var stroke = 1.0

    func makeUIView(context: Context) -> UILabel {
        let label = UILabel()
        label.numberOfLines = 4
        label.textAlignment = .center
        label.setContentCompressionResistancePriority(.defaultLow, for:.horizontal)
        return label
    }
    func updateUIView(_ label: UILabel, context: Context) {
        let size = 17 * scale
        // A negative stroke width draws the fill and stroke, in percent of the font size.
        let system = UIFont.systemFont(ofSize:size,weight:bold ? .bold : .semibold)
        let font = handwriting ? UIFont(name:bold ? "ChalkboardSE-Bold" : "ChalkboardSE-Regular",size:size) ?? system : system
        label.attributedText = NSAttributedString(string:line, attributes:[
            .font:font,
            .foregroundColor:uiColor(fill), .strokeColor:uiColor(edge),
            .strokeWidth: -100 * stroke / size
        ])
        label.accessibilityLabel = line
    }
    func sizeThatFits(_ proposal: ProposedViewSize, uiView: UILabel, context: Context) -> CGSize? {
        guard let width = proposal.width, width.isFinite else { return nil }
        return uiView.sizeThatFits(CGSize(width:width,height:.greatestFiniteMagnitude))
    }
}
