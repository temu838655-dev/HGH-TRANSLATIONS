import SwiftUI
import UIKit

private func uiColor(_ rgb: Int) -> UIColor {
    UIColor(red: CGFloat((rgb >> 16) & 255)/255, green: CGFloat((rgb >> 8) & 255)/255,
            blue: CGFloat(rgb & 255)/255, alpha: 1)
}

struct CaptionStyleControls: View {
    @Binding var scale: Double
    @AppStorage("hgh.caption.fill") private var fill = 0xffffff
    @AppStorage("hgh.caption.edge") private var edge = 0
    @AppStorage("hgh.caption.stroke") private var stroke = 1.0

    private func color(_ rgb: Binding<Int>) -> Binding<Color> {
        Binding(get: { Color(uiColor(rgb.wrappedValue)) }, set: { selected in
            var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0
            guard UIColor(selected).getRed(&r, green:&g, blue:&b, alpha:nil) else { return }
            func byte(_ x: CGFloat) -> Int { Int((min(1,max(0,x))*255).rounded()) }
            rgb.wrappedValue = (byte(r) << 16) | (byte(g) << 8) | byte(b)
        })
    }

    var body: some View {
        Section("Kiểu phụ đề") {
            CaptionText(line:"Theo tôi, đi lối này!", scale:scale)
                .padding(10).frame(maxWidth:.infinity)
                .background(.black.opacity(0.75),in:RoundedRectangle(cornerRadius:8))
            Text("Cỡ chữ · \(Int((scale*100).rounded()))%")
            Slider(value:$scale,in:0.7...1.8,step:0.05)
            ColorPicker("Màu chữ",selection:color($fill),supportsOpacity:false)
            ColorPicker("Màu viền",selection:color($edge),supportsOpacity:false)
            Text(String(format:"Độ dày viền · %.1f pt",stroke))
            Slider(value:$stroke,in:0...3,step:0.5)
        }
    }
}

struct CaptionText: UIViewRepresentable {
    let line: String
    let scale: Double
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
        label.attributedText = NSAttributedString(string:line, attributes:[
            .font:UIFont.systemFont(ofSize:size,weight:.semibold),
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
