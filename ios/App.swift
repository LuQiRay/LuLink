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
    @AppStorage("directADB") var direct = true
    @State var scanning = false
    @State var down = false
    @Environment(\.scenePhase) var phase
    @State var confirm = false
    private var background: some View {
        ZStack {
            Color(uiColor:.systemGroupedBackground)
            Circle().fill(.cyan.opacity(0.38)).frame(width:350).blur(radius:70).offset(x:-130,y:-260)
            Circle().fill(.indigo.opacity(0.36)).frame(width:360).blur(radius:85).offset(x:160,y:-90)
            Circle().fill(.mint.opacity(0.28)).frame(width:250).blur(radius:70).offset(x:80,y:300)
        }.ignoresSafeArea().allowsHitTesting(false)
    }
    private func scanCode() {
        Task {
            let granted = await AVCaptureDevice.requestAccess(for:.video)
            if granted && DataScannerViewController.isSupported && DataScannerViewController.isAvailable { scanning = true }
            else { link.message = "请检查相机权限及设备扫码支持" }
        }
    }
    private var device: some View {
        VStack(spacing:18) {
            HStack {
                Label(link.pair == nil ? "尚未配对" : "已保存设备",systemImage:"wifi")
                    .font(.subheadline.weight(.medium))
                Spacer()
                if link.pair != nil && !link.busy {
                    Menu {
                        Button("重新扫码",systemImage:"qrcode.viewfinder",action:scanCode)
                        Button("移除设备",systemImage:"trash",role:.destructive) { confirm = true }
                    } label: { Image(systemName:"ellipsis.circle").font(.title2).frame(width:44,height:44) }
                }
            }
            Image(systemName:"iphone.radiowaves.left.and.right")
                .font(.system(size:46,weight:.light)).foregroundStyle(.white)
                .frame(width:100,height:100)
                .background(LinearGradient(colors:[.cyan,.blue,.indigo],startPoint:.topLeading,endPoint:.bottomTrailing),in:Circle())
                .shadow(color:.blue.opacity(0.26),radius:17,y:9)
                .symbolEffect(.pulse,isActive:link.busy)
            VStack(spacing:9) {
                Text(link.pair == nil ? "连接安卓手机" : "我的 Android").font(.title2.bold())
                if let p = link.pair { Text(p.host).font(.callout.monospacedDigit()).foregroundStyle(.secondary) }
                Text(link.message).font(.subheadline).multilineTextAlignment(.center).textSelection(.enabled).fixedSize(horizontal:false,vertical:true)
            }
            if link.busy { ProgressView().tint(.blue) }
            Button {
                if link.busy { link.stop() }
                else if link.pair == nil { scanCode() }
                else { link.connect() }
            } label: {
                Label(link.busy ? "取消连接" : (link.pair == nil ? "扫描配对码" : "连接设备"),
                      systemImage:link.busy ? "xmark" : (link.pair == nil ? "qrcode.viewfinder" : "play.fill"))
                    .font(.headline).frame(maxWidth:.infinity).padding(.vertical,8)
            }.buttonStyle(.borderedProminent).buttonBorderShape(.capsule).tint(.blue)
        }.padding(22).liquid(32)
    }
    private var dashboard: some View {
        ScrollView {
            VStack(alignment:.leading,spacing:20) {
                HStack {
                    Text("LuLink").font(.system(size:37,weight:.bold,design:.rounded))
                    Spacer()
                    Button(action:scanCode) { Image(systemName:"qrcode.viewfinder").font(.title2).frame(width:48,height:48).liquid(24) }
                        .disabled(link.busy || direct).opacity(direct ? 0 : 1).accessibilityLabel("扫描配对码")
                }
                Picker("模式",selection:$direct) { Text("无线 ADB").tag(true); Text("LuLink 直连").tag(false) }.pickerStyle(.segmented).disabled(link.busy)
                if direct { ADBPanel(link:link).padding(20).liquid(26) } else { device }
                VStack(alignment:.leading,spacing:14) {
                    Label("画质",systemImage:"display").font(.headline)
                    Picker("目标帧率",selection:$link.profile) {
                        ForEach(link.rates.indices,id: \.self) { i in
                            Text(String(link.rates[i])).tag(i)
                        }
                    }.pickerStyle(.segmented).disabled(link.busy)
                    Text("目标 \(link.rates[link.profile]) FPS · 长边 \(link.profile == 0 ? 1280 : 1920) px · \(link.bitrate[link.profile]) Mbps")
                        .font(.footnote).foregroundStyle(.secondary)
                }.padding(20).liquid(26)
                Label("仅在同一 Wi-Fi 下连接。ADB 模式无需启动安卓投屏服务。",systemImage:"lock.shield")
                    .font(.footnote).foregroundStyle(.secondary).padding(.horizontal,6)
            }.padding(22)
        }.scrollDismissesKeyboard(.immediately).background { background }
        .confirmationDialog("移除已保存的配对？",isPresented:$confirm,titleVisibility:.visible) {
            Button("移除",role:.destructive){ link.forget() }
        }
    }
    var body: some View {
        Group {
            if link.size == .zero { dashboard
            } else {
                VStack(spacing:6) {
                    HStack {
                        Text("接收 \(link.received) / 目标 \(link.rates[link.profile]) FPS").monospacedDigit()
                        Spacer()
                        Button("唤醒",systemImage:"sunrise") { link.wake() }
                    }.font(.caption).padding(.horizontal,18).foregroundStyle(.white)
                    if !link.health.isEmpty {
                        Text(link.health).font(.caption).foregroundStyle(.yellow)
                    }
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
                            Button("点亮并唤醒安卓") { link.wake() }
                            Text("安卓已发送 \(link.lastCount) 帧")
                            Button("重新请求画面") { link.recoverVideo() }
                            if link.adb == nil { Button("重新连接") { link.connect() } }
                        } label: { Image(systemName:"sun.max") }
                        Button { link.stop() } label: { Image(systemName:"xmark.circle.fill").foregroundStyle(.red) }.accessibilityLabel("断开")
                    }.font(.title2).padding(.horizontal,20).padding(.vertical,14).liquid(36).foregroundStyle(.white)
                }.background(Color.black.ignoresSafeArea()).environment(\.colorScheme,.dark)
            }
        }.tint(.primary)
        .sheet(isPresented:$scanning) {
            Scan { raw in scanning = false; link.scan(raw) }
        }
        .onChange(of:link.size) { _,s in down = false; UIApplication.shared.isIdleTimerDisabled = s != .zero }
        .onChange(of:phase) { _,p in if p == .background { link.stop() } }
    }
}

private extension View {
    @ViewBuilder func liquid(_ radius: CGFloat) -> some View {
        let shape = RoundedRectangle(cornerRadius:radius,style:.continuous)
        #if compiler(>=6.2)
        if #available(iOS 26.0, *) {
            self.glassEffect(.regular,in:shape)
        } else {
            self.background(.ultraThinMaterial,in:shape).overlay(shape.stroke(.white.opacity(0.38),lineWidth:0.8))
        }
        #else
        self.background(.ultraThinMaterial,in:shape).overlay(shape.stroke(.white.opacity(0.38),lineWidth:0.8))
        #endif
    }
}
