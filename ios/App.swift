import Vision
import SwiftUI
import VisionKit
import AVFoundation

@main struct LuLinkApp: App {
    var body: some Scene { WindowGroup { Home() } }
}

struct Scan: UIViewControllerRepresentable {
    let result: (String)->Void
    class Delegate: NSObject, DataScannerViewControllerDelegate {
        var result: ((String)->Void)?
        func dataScanner(_ dataScanner: DataScannerViewController, didAdd addedItems: [RecognizedItem], allItems: [RecognizedItem]) {
            for item in addedItems {
                if case .barcode(let code) = item, let raw = code.payloadStringValue, raw.hasPrefix("L1|") {
                    dataScanner.stopScanning()
                    result?(raw)
                    result = nil
                    return
                }
            }
        }
    }
    func makeCoordinator() -> Delegate { Delegate() }
    func makeUIViewController(context: Context) -> DataScannerViewController {
        let scanner = DataScannerViewController(recognizedDataTypes:[.barcode(symbologies:[.qr])], recognizesMultipleItems:false,isHighlightingEnabled:true)
        context.coordinator.result = result
        scanner.delegate = context.coordinator
        DispatchQueue.main.async {
            do { try scanner.startScanning() } catch { context.coordinator.result?("") }
        }
        return scanner
    }
    func updateUIViewController(_ v: DataScannerViewController, context: Context) {}
}

struct Home: View {
    @StateObject var link = Link()
    @State var scanning = false
    @State var down = false
    @Environment(\.scenePhase) var phase
    var body: some View {
        ZStack {
            LinearGradient(colors:[Color(red:0.03,green:0.09,blue:0.18),Color(red:0.04,green:0.23,blue:0.27)],startPoint:.topLeading,endPoint:.bottomTrailing).ignoresSafeArea()
            if link.size == .zero {
                ScrollView {
                    VStack(alignment:.leading,spacing:23) {
                        Text("LuLink").font(.largeTitle.bold())
                        Text("局域网控制  /  0.1.0").foregroundStyle(.secondary)
                        VStack(alignment:.leading,spacing:18) {
                            Image(systemName:"iphone.radiowaves.left.and.right").font(.largeTitle).foregroundStyle(.mint)
                            Text(link.pair?.host ?? "添加安卓设备").font(.title2.bold())
                            Text(link.message).font(.callout)
                            if link.busy {
                                ProgressView()
                                Button("取消连接") { link.stop() }
                            } else {
                                Picker("画质",selection:$link.hd) {
                                    Text("流畅 · 30 fps").tag(false)
                                    Text("高清 · 60 fps").tag(true)
                                }.pickerStyle(.segmented)
                                if link.pair != nil {
                                    Button("连接设备") { link.connect() }.buttonStyle(.borderedProminent)
                                    Button("移除此设备",role:.destructive) { link.forget() }
                                }
                                Button { Task {
                                    let granted = await AVCaptureDevice.requestAccess(for:.video)
                                    if granted && DataScannerViewController.isSupported && DataScannerViewController.isAvailable { scanning = true }
                                    else { link.message = "请检查相机权限及设备扫码支持" }
                                } } label: { Label("扫描安卓配对码",systemImage:"qrcode.viewfinder") }
                            }
                        }.frame(maxWidth:.infinity,alignment:.leading).padding(24).background(.thinMaterial,in:RoundedRectangle(cornerRadius:26))
                        Text("只扫描你自己设备上的配对码。关闭安卓端服务可随时中断控制。").font(.footnote).foregroundStyle(.secondary)
                    }.padding(25)
                }
            } else {
                VStack(spacing:6) {
                    GeometryReader { g in
                        let scale = min(g.size.width/link.size.width,g.size.height/link.size.height)
                        let box = CGSize(width:link.size.width*scale,height:link.size.height*scale)
                        Monitor(layer:link.video.layer).frame(width:box.width,height:box.height)
                            .contentShape(Rectangle())
                            .gesture(DragGesture(minimumDistance:0).onChanged { v in
                                link.touch(down ? 2 : 0,v.location,box)
                                down = true
                            }.onEnded { v in link.touch(1,v.location,box); down = false })
                            .position(x:g.size.width/2,y:g.size.height/2)
                    }
                    HStack(spacing:22) {
                        Button { link.send(Data([0,4])) } label: { Image(systemName:"chevron.left") }.accessibilityLabel("返回")
                        Button { link.send(Data([0,3])) } label: { Image(systemName:"circle") }.accessibilityLabel("主页")
                        Button { link.send(Data([0,187])) } label: { Image(systemName:"square.on.square") }.accessibilityLabel("最近任务")
                        Menu {
                            Text(link.message)
                            Button("关闭安卓实体屏") { link.send(Data([10,0])) }
                            Button("点亮安卓实体屏") { link.send(Data([10,1])) }
                        } label: { Image(systemName:"sun.max") }
                        Button { link.stop() } label: { Image(systemName:"xmark.circle.fill").foregroundStyle(.red) }.accessibilityLabel("断开")
                    }.font(.title2).padding(12).background(.regularMaterial,in:Capsule())
                }.background(Color.black)
            }
        }.preferredColorScheme(.dark).tint(.mint)
        .sheet(isPresented:$scanning) {
            Scan { raw in scanning = false; link.scan(raw) }
        }
        .onChange(of:link.size) { _,s in down = false; UIApplication.shared.isIdleTimerDisabled = s != .zero }
        .onChange(of:phase) { _,p in if p == .background { link.stop() } }
    }
}
