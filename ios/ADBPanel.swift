import SwiftUI

struct ADBPanel: View {
    @ObservedObject var link:Link
    let scan: () -> Void
    @AppStorage("address") var host = ""
    @AppStorage("tlsPort") var port = ""
    @StateObject private var discovery = Discovery()
    @Environment(\.scenePhase) private var phase
    @AppStorage("autoTLS") private var auto = true
    private func refresh() {
        if auto && phase == .active && !link.busy { discovery.start() }
        else { discovery.stop() }
    }
    private func updatePort() {
        let matches = discovery.targets.filter {$0.host == host}
        if auto && !link.busy && matches.count == 1 { port = String(matches[0].port) }
    }
    @State var pairing = ""
    @State var code = ""
    @State var working = false
    var body: some View {
        VStack(alignment:.leading,spacing:14) {
            Label("无线调试",systemImage:"wifi").font(.headline)
            Toggle("自动发现连接端口",isOn:$auto).disabled(link.busy)
            if auto && !link.busy {
                HStack {
                    Text(discovery.error ? "发现失败，请检查本地网络权限" : discovery.targets.isEmpty ? "正在查找无线调试设备…" : "选择设备 · 同一 IP 自动更新端口")
                        .font(.footnote).foregroundStyle(.secondary)
                    Spacer()
                    Button("刷新"){refresh()}
                }
                ForEach(discovery.targets,id:\.self) { t in
                    Button { host = t.host; port = String(t.port) } label: {
                        Label(t.label,systemImage:t.host == host && String(t.port) == port ? "checkmark.circle.fill" : "iphone")
                    }
                }
                Text("请核对安卓地址。未发现时可手动填写。").font(.caption).foregroundStyle(.secondary)
            }
            TextField("安卓 Wi-Fi IP",text:$host).keyboardType(.decimalPad)
            TextField("连接端口 · 无线调试主页",text:$port).keyboardType(.numberPad)
            DisclosureGroup("首次配对") {
                VStack(spacing:12) {
                    Text("在安卓无线调试中选择「使用配对码配对设备」，保持弹窗打开。").font(.footnote)
                    TextField("弹窗中的临时配对端口",text:$pairing).keyboardType(.numberPad)
                    SecureField("六位配对码",text:$code).keyboardType(.numberPad)
                    Button("配对这台 iPhone") {
                        let h = host, p = Int(pairing) ?? 0, token = code
                        working = true;code = "";link.message = "验证中…"
                        Task {
                            do {
                                try await runBlocking {try Wireless.pair(h,p,token)}
                                link.message = "配对成功，请填无线调试主页的连接端口"
                            } catch { link.message = error.localizedDescription }
                            working = false
                        }
                    }.disabled(working || link.busy)
                }.padding(.top,12)
            }
            Toggle("兼容触控",isOn:$link.compatibility).disabled(link.busy)
            if link.compatibility {
                Text("安卓端开启 LuLink 服务与无障碍触控，关闭仅监测。首次使用请扫码。").font(.footnote).foregroundStyle(.secondary)
                Button(link.pair == nil ? "扫描 LuLink 配对码" : "重新扫码 · "+(link.pair?.host ?? ""), action:scan).disabled(link.busy || working)
            }
            Text(link.message).font(.callout).textSelection(.enabled)
            Button(link.busy ? "取消" : "连接并控制") {
                if link.busy {link.stop()} else {link.startADB(host,Int(port) ?? 0)}
            }.buttonStyle(.borderedProminent).tint(.blue).disabled(working)
            Text("仅配对自己的设备。授权包括系统调试权限，可在安卓无线调试中撤销。").font(.footnote).foregroundStyle(.secondary)
        }.textFieldStyle(.roundedBorder)
        .onAppear {refresh()}
        .onDisappear {discovery.stop()}
        .onChange(of:phase) {_,_ in refresh()}
        .onChange(of:auto) {_,_ in refresh()}
        .onChange(of:link.busy) {_,_ in refresh()}
        .onChange(of:discovery.targets) {_,_ in updatePort()}
        .onChange(of:host) {_,_ in updatePort()}
    }
}
