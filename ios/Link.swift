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

final class Link: ObservableObject {
    @Published var pair = Pair.load()
    @Published var message = "连接同一 Wi-Fi，在安卓端开启控制"
    @Published var busy = false
    @Published var size = CGSize.zero
    @Published var hd = true
    let video = Video()
    var conn: NWConnection?
    var timer: Timer?
    var retries = 0
    var epoch = 0
    func forget() {
        stop()
        SecItemDelete(Pair.query as CFDictionary)
        pair = nil
    }
    func scan(_ raw: String) {
        guard let p = Pair(raw) else { message = "无效的 LuLink 配对码"; return }
        forget()
        var q = Pair.query
        q[kSecValueData as String] = Data(raw.utf8)
        q[kSecAttrAccessible as String] = kSecAttrAccessibleWhenUnlockedThisDeviceOnly
        guard SecItemAdd(q as CFDictionary,nil) == errSecSuccess else { message = "钥匙串保存失败"; return }
        pair = p
        connect()
    }
    func stop() {
        epoch += 1
        timer?.invalidate()
        conn?.cancel()
        conn = nil
        size = .zero
        video.reset()
        busy = false
        message = "已断开"
    }
    func fail(_ c: NWConnection) {
        guard c === conn else { return }
        stop()
        guard retries < 2 else { message = "连接失败，请检查地址、Root 授权和 Wi-Fi"; return }
        retries += 1
        busy = true
        message = "正在重连（\(retries)/2）"
        let e = epoch
        DispatchQueue.main.asyncAfter(deadline:.now()+2) { [weak self] in
            if self?.epoch == e { self?.connect(retry:true) }
        }
    }
    func connect(retry: Bool = false) {
        guard let p = pair else { return }
        stop()
        if !retry { retries = 0 }
        busy = true
        message = "正在连接，请留意安卓 Root 授权"
        let tls = NWProtocolTLS.Options()
        sec_protocol_options_set_verify_block(tls.securityProtocolOptions, { _, trust, done in
            let t = sec_trust_copy_ref(trust).takeRetainedValue()
            guard let chain = SecTrustCopyCertificateChain(t) as? [SecCertificate], let cert = chain.first else { done(false); return }
            done(Data(SHA256.hash(data:SecCertificateCopyData(cert) as Data)) == p.pin)
        }, .global())
        let tcp = NWProtocolTCP.Options()
        tcp.noDelay = true
        let parameters = NWParameters(tls:tls,tcp:tcp)
        parameters.requiredInterfaceType = .wifi
        let c = NWConnection(host:NWEndpoint.Host(p.host),port:48217,using:parameters)
        conn = c
        c.stateUpdateHandler = { [weak self, weak c] state in
            guard let self, let c, c === self.conn else { return }
            switch state {
            case .ready:
                self.send(p.key + Data([self.hd ? 1 : 0]))
                self.timer = Timer.scheduledTimer(withTimeInterval:5,repeats:true) { [weak self] _ in self?.send(Data([255])) }
                self.read(c,4) { header in
                    if header == Data("h264".utf8) { self.next(c) } else { self.fail(c) }
                }
            case .failed(_): self.fail(c)
            default: break
            }
        }
        c.start(queue:.main)
        DispatchQueue.main.asyncAfter(deadline:.now()+48) { [weak self,weak c] in
            if let self, let c, c === self.conn, self.size == .zero { self.fail(c) }
        }
    }
    func send(_ d: Data) {
        guard let c = conn else { return }
        c.send(content:d,completion:.contentProcessed { [weak self,weak c] err in
            if let c, err != nil { self?.fail(c) }
        })
    }
    func read(_ c: NWConnection,_ n: Int,_ body: @escaping (Data)->Void) {
        c.receive(minimumIncompleteLength:n,maximumLength:n) { [weak self] d,_,_,_ in
            guard let self, c === self.conn else { return }
            guard let d, d.count == n else { self.fail(c); return }
            body(d)
        }
    }
    func next(_ c: NWConnection) {
        read(c,12) { [self] h in
            let n = h.suffix(4).reduce(0) { $0*256+Int($1) }
            if h.first! & 128 != 0 {
                let w = h.dropFirst(4).prefix(4).reduce(0) { $0*256+Int($1) }
                guard (1...4096).contains(w), (1...4096).contains(n) else { fail(c); return }
                video.reset()
                size = CGSize(width:w,height:n)
                message = "\(w) × \(n)"
                next(c)
            } else if (1...8388608).contains(n) {
                read(c,n) { [self] data in video.frame(data); next(c) }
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
