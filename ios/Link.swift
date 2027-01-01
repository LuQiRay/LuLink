import Network
import CryptoKit
import Security
import SwiftUI

struct Pair {
    let host: String
    let pin: Data
    let key: Data
    init?(_ raw: String) {
        let a = raw.components(separatedBy: "|")
        guard a.count == 4, a[0] == "L1", let ip = IPv4Address(a[1]),
              let p = Data(base64Encoded:a[2]), p.count == 32,
              let k = Data(base64Encoded:a[3]), k.count == 32 else { return nil }
        let b = [UInt8](ip.rawValue)
        guard b[0] == 10 || (b[0] == 192 && b[1] == 168) || (b[0] == 172 && (16...31).contains(b[1])) else { return nil }
        host = a[1]; pin = p; key = k
    }
    static let query: [String:Any] = [kSecClass as String:kSecClassGenericPassword,kSecAttrService as String:"dev.luqi.link",kSecAttrAccount as String:"peer"]
    static func load() -> Pair? {
        var q = query
        q[kSecReturnData as String] = true
        var r: CFTypeRef?
        guard SecItemCopyMatching(q as CFDictionary,&r) == errSecSuccess, let d = r as? Data else { return nil }
        return Pair(String(decoding:d,as:UTF8.self))
    }
}

enum LockPass {
    static let query: [String:Any] = [kSecClass as String:kSecClassGenericPassword,kSecAttrService as String:"dev.luqi.link",kSecAttrAccount as String:"lock-password"]
    static func load() -> String? {
        var q = query
        q[kSecReturnData as String] = true
        var r: CFTypeRef?
        guard SecItemCopyMatching(q as CFDictionary,&r) == errSecSuccess, let d = r as? Data else { return nil }
        return String(data:d,encoding:.utf8)
    }
    @discardableResult
    static func save(_ value: String) -> Bool {
        SecItemDelete(query as CFDictionary)
        var q = query
        q[kSecValueData as String] = Data(value.utf8)
        q[kSecAttrAccessible as String] = kSecAttrAccessibleWhenUnlockedThisDeviceOnly
        return SecItemAdd(q as CFDictionary,nil) == errSecSuccess
    }
    static func clear() { SecItemDelete(query as CFDictionary) }
}

private final class PinResult { var error: String? }

final class Link: ObservableObject {
    @Published var pair = Pair.load()
    @Published var message = "连接同一 Wi-Fi，在安卓端开启控制"
    @Published var busy = false
    @Published var size = CGSize.zero
    let rates = [30,60,120,144,185]
    let bitrate = ["3.5","8","16","20","26"]
    @Published var profile = 1
    @Published var received = 0
    @Published var health = ""
    @Published var hasPassword = LockPass.load() != nil
    @Published var locked = false
    @Published var screenOn = true
    @Published var autoUnlock = UserDefaults.standard.bool(forKey:"autoUnlock") {
        didSet { UserDefaults.standard.set(autoUnlock,forKey:"autoUnlock") }
    }
    var unlockTries = 0
    var unlockAt = 0.0
    var unlockWakeAt = 0.0
    var lastFrame = 0.0
    var lastPulse = 0.0
    var began = 0.0
    var lastInput = 0.0
    var repair = 0.0
    var sleeping = false
    var lastCount: UInt32 = 0
    var frames = 0
    func recoverVideo() {
        guard conn != nil || adb != nil else { return }
        repair = ProcessInfo.processInfo.systemUptime
        health = adb == nil ? "正在刷新画面" : ""
        video.reset(keepImage:true)
        send(Data([17]))
    }
    func checkStream(_ now: Double) {
        guard let c = conn, began > 0 else { return }
        if now-lastPulse > 10 {
            fail(c,"安卓后台心跳超时")
            return
        }
        if sleeping { health = autoUnlock && hasPassword && conn != nil ? "锁屏中 · 自动输入密码" : "安卓息屏或已锁定"; return }
        if repair > 0 {
            if now-repair > 6 { fail(c,"刷新画面超时") }
            return
        }
        let idle = now-lastFrame
        let blocked = video.needsRecovery(now)
        if blocked || idle > 9 || (lastInput > lastFrame && idle > 3 && now-lastInput > 0.6) {
            recoverVideo()
        } else if now-lastPulse > 5 { health = "等待安卓响应" }
        else if idle > 2 { health = "等待画面变化" }
        else { health = "" }
        if now-began > 30 && idle < 2 { retries = 0 }
    }
    var meter: Timer?
    var sampleTime = ProcessInfo.processInfo.systemUptime
    func wake() {
        send(Data([0,224]))
        send(Data([10,1]))
        let generation = epoch
        DispatchQueue.main.asyncAfter(deadline:.now()+0.65) { [weak self] in
            if self?.epoch == generation { self?.send(Data([17])) }
        }
    }
    func key(_ k:UInt8) { send(Data([0,k])) }
    func injectText(_ s:String) {
        let b = Array(s.utf8)
        guard Self.validSecret(s) else { return }
        var d = Data([3,UInt8(b.count >> 8),UInt8(b.count & 255)])
        d.append(contentsOf:b)
        send(d)
    }
    private func swipeUp() {
        guard size.width > 0, size.height > 0 else { return }
        let w = UInt16(max(1,min(4000,size.width))), h = UInt16(max(1,min(4000,size.height)))
        let generation = epoch
        func packet(_ action: UInt8, _ y: CGFloat) -> Data {
            var d = Data([2,action])
            var x = UInt16(w/2).bigEndian
            var p = UInt16(CGFloat(h) * y).bigEndian
            var vw = w.bigEndian, vh = h.bigEndian
            withUnsafeBytes(of:&x) { d.append(contentsOf:$0) }
            withUnsafeBytes(of:&p) { d.append(contentsOf:$0) }
            withUnsafeBytes(of:&vw) { d.append(contentsOf:$0) }
            withUnsafeBytes(of:&vh) { d.append(contentsOf:$0) }
            return d
        }
        let move = packet(2,0.55), up = packet(1,0.28)
        send(packet(0,0.82))
        DispatchQueue.main.asyncAfter(deadline:.now()+0.07) { [weak self] in
            guard let self, self.epoch == generation else { return }
            self.send(move)
            DispatchQueue.main.asyncAfter(deadline:.now()+0.07) { [weak self] in
                guard let self, self.epoch == generation else { return }
                self.send(up)
            }
        }
    }
    private func unlockSequence(_ pw:String) {
        let generation = epoch
        key(82)
        swipeUp()
        DispatchQueue.main.asyncAfter(deadline:.now()+0.8) { [weak self] in
            guard let self, self.epoch == generation, self.conn == nil || self.locked else { return }
            self.injectText(pw)
            self.key(66)
        }
    }
    func unlockNow() {
        guard let pw = LockPass.load(), Self.validSecret(pw) else { message = "请先在主页保存锁屏密码"; return }
        if conn != nil && !locked { message = "安卓未处于锁屏状态"; return }
        let generation = epoch
        key(224)
        DispatchQueue.main.asyncAfter(deadline:.now()+0.5) { [weak self] in
            guard let self, self.epoch == generation else { return }
            self.unlockSequence(pw)
        }
    }
    private func checkUnlock(_ now:Double) {
        guard autoUnlock, conn != nil, locked else { return }
        guard let pw = LockPass.load(), Self.validSecret(pw) else { return }
        if !screenOn {
            if now - unlockWakeAt > 3 { unlockWakeAt = now; key(224) }
            return
        }
        guard unlockTries < 2, now - unlockAt > 4 else { return }
        unlockTries += 1
        unlockAt = now
        unlockSequence(pw)
    }
    let video = Video()
    var conn: NWConnection?
    var adb: Wireless?
    var timer: Timer?
    var phase = "连接 Wi-Fi"
    var retries = 0
    var epoch = 0
    func forget() {
        stop()
        SecItemDelete(Pair.query as CFDictionary)
        pair = nil
    }
    static func validSecret(_ s:String) -> Bool {
        let b = Array(s.utf8)
        return !b.isEmpty && b.count <= 64 && b.allSatisfy { (32...126).contains($0) }
    }
    @discardableResult
    func saveSecret(_ s:String) -> Bool {
        guard Self.validSecret(s), LockPass.save(s) else { return false }
        hasPassword = true
        return true
    }
    func clearSecret() {
        LockPass.clear()
        hasPassword = false
        autoUnlock = false
        unlockTries = 0
    }
    func scan(_ raw: String, forADB: Bool = false) {
        guard let p = Pair(raw) else { message = "无效的 LuLink 配对码"; return }
        forget()
        var q = Pair.query
        q[kSecValueData as String] = Data(raw.utf8)
        q[kSecAttrAccessible as String] = kSecAttrAccessibleWhenUnlockedThisDeviceOnly
        guard SecItemAdd(q as CFDictionary,nil) == errSecSuccess else { message = "钥匙串保存失败"; return }
        pair = p
        if forADB {
            compatibility = true
            UserDefaults.standard.set(p.host,forKey:"address")
            message = "兼容触控已配对，请确认无线调试连接端口"
        } else { connect() }
    }
    func stop() {
        auxBeat?.invalidate()
        aux?.cancel()
        aux = nil
        assisted = false
        adb?.stop(); adb = nil
        epoch += 1
        timer?.invalidate()
        meter?.invalidate()
        health = ""
        sleeping = false
        began = 0
        repair = 0
        lastInput = 0
        lastCount = 0
        received = 0
        frames = 0
        conn?.cancel()
        conn = nil
        size = .zero
        video.reset()
        busy = false
        unlockTries = 0
        locked = false
        screenOn = true
        message = "已断开"
    }
    func fail(_ c: NWConnection, _ reason: String = "对端关闭连接", retryable: Bool = true) {
        guard c === conn else { return }
        stop()
        guard retryable, retries < 2 else { message = phase + " · " + reason; return }
        retries += 1
        busy = true
        message = "正在重连（\(retries)/2）"
        let e = epoch
        DispatchQueue.main.asyncAfter(deadline:.now()+2) { [weak self] in
            if self?.epoch == e { self?.connect(retry:true) }
        }
    }
    @Published var compatibility = UserDefaults.standard.bool(forKey:"touchBridge") {
        didSet { UserDefaults.standard.set(compatibility,forKey:"touchBridge") }
    }
    @Published var assisted = false
    private var aux: NWConnection?
    private var auxBeat: Timer?
    func startADB(_ host:String, _ port:Int) {
        guard compatibility else {wireless(host,port);return}
        guard let p = pair else {message = "请扫描安卓 LuLink 配对码";return}
        guard host == p.host else {message = "配对码与 ADB 地址不同，请扫描同一台手机的 LuLink 配对码";return}
        stop()
        busy = true
        message = "验证兼容触控通道"
        let c = pinned(p,PinResult())
        aux = c
        c.stateUpdateHandler = { [weak self,weak c] state in
            guard let self,let c,c === self.aux else {return}
            switch state {
            case .ready:
                self.sendAux(p.key + Data([127]))
                c.receive(minimumIncompleteLength:4,maximumLength:4) { [weak self,weak c] bytes,_,_,_ in
                    guard let self,let c,c === self.aux else {return}
                    guard bytes == Data("TCH1".utf8) else {
                        self.stop()
                        self.message = bytes == Data("NONE".utf8) ? "请在安卓无障碍设置中启用 LuLink 触控" : "验证失败，请更新安卓 LuLink 并重新扫码"
                        return
                    }
                    self.assisted = true
                    self.auxBeat = Timer.scheduledTimer(withTimeInterval:4,repeats:true) { [weak self] _ in self?.sendAux(Data([255])) }
                    self.listenAux(c)
                    self.wireless(host,port)
                }
            case .failed(_): self.auxLost(c)
            default: break
            }
        }
        c.start(queue:.main)
        DispatchQueue.main.asyncAfter(deadline:.now()+10) { [weak self,weak c] in
            guard let self,let c,c === self.aux,!self.assisted else {return}
            self.auxLost(c)
        }
    }
    private func auxLost(_ c:NWConnection) {
        guard c === aux else {return}
        stop()
        message = "兼容触控未连接。请关闭仅监测、开启安卓服务和无障碍，再扫码"
    }
    private func listenAux(_ c:NWConnection) {
        c.receive(minimumIncompleteLength:1,maximumLength:1) { [weak self,weak c] bytes,_,end,err in
            guard let self,let c,c === self.aux else {return}
            guard bytes == Data([255]),!end,err == nil else {self.auxLost(c);return}
            self.listenAux(c)
        }
    }
    private func sendAux(_ d:Data) {
        guard let c = aux else {return}
        c.send(content:d,completion:.contentProcessed { [weak self,weak c] err in
            if let c,err != nil {self?.auxLost(c)}
        })
    }
    private func pinned(_ p:Pair,_ pin:PinResult) -> NWConnection {
        let tls = NWProtocolTLS.Options()
        sec_protocol_options_set_min_tls_protocol_version(tls.securityProtocolOptions, .TLSv12)
        let tcp = NWProtocolTCP.Options()
        tcp.noDelay = true
        sec_protocol_options_set_verify_block(tls.securityProtocolOptions, { _, trust, done in
            let t = sec_trust_copy_ref(trust).takeRetainedValue()
            guard let cert = SecTrustGetCertificateAtIndex(t, 0) else {
                pin.error = "无法读取证书，请更新安卓端"; done(false); return
            }
            let matches = Data(SHA256.hash(data: SecCertificateCopyData(cert) as Data)) == p.pin
            if !matches { pin.error = "证书已变化，请重新扫描安卓配对码" }
            done(matches)
        }, .main)
        let parameters = NWParameters(tls:tls,tcp:tcp)
        parameters.requiredInterfaceType = .wifi
        return NWConnection(host:NWEndpoint.Host(p.host),port:48217,using:parameters)
    }
    func connect(retry: Bool = false) {
        guard let p = pair else { return }
        stop()
        if !retry { retries = 0 }
        busy = true
        phase = "连接与 TLS 握手"
        message = "正在验证安卓设备证书"
        let pin = PinResult()
        let c = pinned(p,pin)
        conn = c
        c.stateUpdateHandler = { [weak self, weak c] state in
            guard let self, let c, c === self.conn else { return }
            switch state {
            case .ready:
                self.phase = "配对验证"
                self.message = "已建立加密连接，正在验证配对"
                self.send(p.key + Data([UInt8(self.profile+2) | 0x80]))
                self.sampleTime = ProcessInfo.processInfo.systemUptime
                self.meter = Timer.scheduledTimer(withTimeInterval:1,repeats:true) { [weak self] _ in
                    guard let self else { return }
                    let now = ProcessInfo.processInfo.systemUptime
                    self.received = Int((Double(self.frames)/max(0.1,now-self.sampleTime)).rounded())
                    self.frames = 0
                    self.sampleTime = now
                    self.checkStream(now)
                    self.checkUnlock(now)
                }
                let beat = Timer(timeInterval:2,repeats:true) { [weak self] _ in self?.send(Data([255])) }
                self.timer = beat
                RunLoop.main.add(beat,forMode:.common)
                self.header(c)
            case .waiting(let e): self.message = "等待局域网 · " + e.localizedDescription
            case .failed(let e):
                self.fail(c, pin.error ?? String(describing:e), retryable:pin.error == nil)
            default: break
            }
        }
        c.start(queue:.main)
        DispatchQueue.main.asyncAfter(deadline:.now()+48) { [weak self,weak c] in
            if let self, let c, c === self.conn, self.size == .zero { self.fail(c,"连接超时") }
        }
    }
    func header(_ c: NWConnection) {
        read(c,4) { [self] header in
            if header == Data("AUTH".utf8) && phase == "配对验证" {
                phase = "启动投屏"
                message = "配对成功，等待安卓端启动投屏"
                self.header(c)
            } else if header == Data("h264".utf8) {
                began = ProcessInfo.processInfo.systemUptime
                lastPulse = began
                lastFrame = began
                phase = "接收视频"
                message = "正在接收首帧"
                next(c)
            } else { fail(c,"无法识别视频格式") }
        }
    }
    func send(_ d: Data) {
        if assisted && (d.first == 2 || (d.first == 0 && [3,4,187].contains(d.last ?? 0))) {
            sendAux(d);return
        }
        if let adb { adb.write(d); return }
        guard let c = conn else { return }
        if d.first == 0 || d.first == 2 || d.first == 3 { lastInput = ProcessInfo.processInfo.systemUptime }
        c.send(content:d,completion:.contentProcessed { [weak self,weak c] err in
            if let c, err != nil { self?.fail(c) }
        })
    }
    func read(_ c: NWConnection,_ n: Int,_ body: @escaping (Data)->Void) {
        receive(c,n,Data(),body)
    }
    private func receive(_ c: NWConnection,_ n: Int,_ partial: Data,_ body: @escaping (Data)->Void) {
        c.receive(minimumIncompleteLength:min(16384,n-partial.count),maximumLength:n-partial.count) { [weak self] d,_,end,error in
            guard let self, c === self.conn else { return }
            var buffer = partial
            if let d { buffer.append(d) }
            if buffer.count == n { body(buffer); return }
            if let error { self.fail(c,String(describing:error)); return }
            if end || d?.isEmpty != false { self.fail(c); return }
            self.receive(c,n,buffer,body)
        }
    }
    func next(_ c: NWConnection) {
        read(c,12) { [self] h in
            let n = h.suffix(4).reduce(0) { $0*256+Int($1) }
            if h.starts(with:[0x4c,0x55,0x4c,0x4b]) {
                lastPulse = ProcessInfo.processInfo.systemUptime
                let flags = h[h.startIndex+7]
                let prior = sleeping
                screenOn = flags & 1 != 0
                locked = flags & 2 != 0
                sleeping = !screenOn || locked
                lastCount = UInt32(n)
                if sleeping { repair = 0 }
                else if prior { lastFrame = lastPulse; health = "" }
                if locked { checkUnlock(lastPulse) } else { unlockTries = 0 }
                next(c)
            } else if h.first! & 128 != 0 {
                let w = h.dropFirst(4).prefix(4).reduce(0) { $0*256+Int($1) }
                guard (1...4096).contains(w), (1...4096).contains(n) else { fail(c); return }
                video.reset(keepImage:true)
                size = CGSize(width:w,height:n)
                message = "\(w) × \(n)"
                next(c)
            } else if (1...8388608).contains(n) {
                let stamp = h.prefix(8).reduce(UInt64(0)) { ($0 << 8) | UInt64($1) }
                read(c,n) { [self] data in
                    if stamp & (1 << 62) == 0 {
                        frames += 1
                        lastFrame = ProcessInfo.processInfo.systemUptime
                        repair = 0
                    }
                    video.frame(data, pts:Int64(stamp & ((1 << 61)-1)))
                    next(c)
                }
            } else { fail(c) }
        }
    }
    func touch(_ action: UInt8,_ point: CGPoint,_ view: CGSize) {
        guard size.width > 0, view.width > 0, view.height > 0 else { return }
        var d = Data([2,action])
        for v in [max(0,min(size.width-1,point.x*size.width/view.width)),max(0,min(size.height-1,point.y*size.height/view.height)),size.width,size.height] {
            var x = UInt16(v).bigEndian
            withUnsafeBytes(of:&x) { d.append(contentsOf:$0) }
        }
        send(d)
    }
}
