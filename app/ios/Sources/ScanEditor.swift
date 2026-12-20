import SwiftUI

// The draft uses the top-left origin of the visible image, excluding letterboxing.
struct ScanEditor: View {
    @Binding var draft: CGRect
    @ObservedObject var live: Live
    @State private var start: CGRect?

    private func drag(size: CGSize, resize: Bool) -> some Gesture {
        DragGesture(minimumDistance: 0, coordinateSpace:.named("image"))
            .onChanged { value in
                guard size.width > 0, size.height > 0 else { return }
                let base = start ?? draft
                start = base
                let dx = value.translation.width / size.width
                let dy = value.translation.height / size.height
                if resize {
                    draft.size = CGSize(width:min(1-base.minX,max(0.18,base.width+dx)),
                                        height:min(1-base.minY,max(0.15,base.height+dy)))
                } else {
                    draft.origin = CGPoint(x:min(1-base.width,max(0,base.minX+dx)),
                                           y:min(1-base.height,max(0,base.minY+dy)))
                }
            }
            .onEnded { _ in start = nil }
    }

    var body: some View {
        GeometryReader { proxy in
            let width = min(proxy.size.width, proxy.size.height * live.videoAspect)
            let size = CGSize(width:width,height:width/live.videoAspect)
            let rect = draft.applying(CGAffineTransform(scaleX:size.width,y:size.height))
            ZStack(alignment:.topLeading) {
                Path { path in
                    path.addRect(CGRect(origin:.zero,size:size))
                    path.addRect(rect)
                }.fill(.black.opacity(0.54),style:FillStyle(eoFill:true)).allowsHitTesting(false)
                Rectangle().strokeBorder(.yellow,lineWidth:2)
                    .frame(width:rect.width,height:rect.height)
                    .contentShape(Rectangle()).gesture(drag(size:size,resize:false))
                    .position(x:rect.midX,y:rect.midY)
                    .accessibilityElement().accessibilityLabel("Di chuyển vùng quét")
                Image(systemName:"arrow.up.left.and.arrow.down.right")
                    .font(.callout.bold()).foregroundStyle(.black)
                    .frame(width:27,height:27).background(.yellow,in:Circle())
                    .frame(width:44,height:44).contentShape(Rectangle())
                    .gesture(drag(size:size,resize:true))
                    .position(x:rect.maxX-12,y:rect.maxY-12)
                    .accessibilityLabel("Đổi kích thước vùng quét")
            }
            .frame(width:size.width,height:size.height,alignment:.topLeading)
            .coordinateSpace(name:"image")
            .position(x:proxy.size.width/2,y:proxy.size.height/2)
        }
    }
}
