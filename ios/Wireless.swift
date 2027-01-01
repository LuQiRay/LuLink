import Foundation
import Network

final class Wireless {
    let queue = DispatchQueue(label:"LuLink.ADB.control")
    private let lock = NSLock()
    private var stopped = false
    private var transport: AdbConnection?
    private var input: AdbStream?
    static func validate(_ host:String,_ port:Int) throws {
        guard let ip = IPv4Address(host), (1...65535).contains(port) else {
            throw AdbError.invalidArgument("请填写安卓 Wi-Fi IPv4 和端口")
        }
        let b = [UInt8](ip.rawValue)
        guard b[0] == 10 || (b[0] == 192 && b[1] == 168) || (b[0] == 172 && (16...31).contains(b[1])) else {
            throw AdbError.invalidArgument("仅允许局域网地址")
        }
    }
    static func pair(_ host:String,_ port:Int,_ code:String) throws {
        try validate(host,port)
        guard code.utf8.count == 6,code.utf8.allSatisfy({ (48...57).contains($0) }) else {
            throw AdbError.invalidArgument("请输入六位数字配对码")
        }
        let key = try AdbKeyStore.shared.key()
        var peer = [CChar](repeating:0,count:8192)
        let (rc,reason) = withErrorBuffer { err,len in
            peer.withUnsafeMutableBufferPointer { p in
                adb_pair(host,Int32(port),code,key,"LuLink@iPhone",p.baseAddress,p.count,err,len)
            }
        }
        guard rc == 0 else { throw AdbError.pairingFailed(reason) }
    }
    func stop() {
        lock.lock(); stopped = true; let c = transport; lock.unlock()
        c?.close()
    }
    func write(_ packet:Data) {
        let b = [UInt8](packet)
        var raw = Data()
        func put<T: FixedWidthInteger>(_ value:T) {
            var v = value.bigEndian
            withUnsafeBytes(of:&v){raw.append(contentsOf:$0)}
        }
        switch b.first {
        case 0 where b.count == 2 && [3,4,187,224,66,82].contains(b[1]):
            for a:UInt8 in [0,1] {
                raw.append(contentsOf:[0,a]); put(UInt32(b[1])); put(UInt64(0))
            }
        case 2 where b.count == 10:
            raw.append(contentsOf:[2,b[1]]); put(Int64(-2))
            for i in [2,4] { put(UInt32(b[i])*256+UInt32(b[i+1])) }
            raw.append(contentsOf:b[6...9]); put(UInt16(b[1] == 1 ? 0 : 65535)); put(UInt64(0))
        case 3 where b.count >= 4:
            let n = Int(b[2]) << 8 | Int(b[3])
            guard n > 0, n <= 64, b.count == 4 + n, b[4...].allSatisfy({ (32...126).contains($0) }) else { return }
            raw.append(3); put(UInt32(n)); raw.append(contentsOf:b[4...])
        case 10 where b.count == 2, 17 where b.count == 1: raw = packet
        default: return
        }
        let msg = raw
        queue.async { [weak self] in
            do { try self?.input?.write(msg) } catch { self?.stop() }
        }
    }
    func run(_ host:String,_ port:Int,_ profile:Int,link:Link) throws {
        try Self.validate(host,port)
        let key = try AdbKeyStore.shared.key()
        let c = try AdbConnection.connect(host:host,port:port,key:key,keyName:"LuLink@iPhone",onAuthRequired:{})
        c.start { _ in }
        defer { c.close() }
        lock.lock(); transport = c; let cancelled = stopped; lock.unlock()
        guard !cancelled else { throw AdbError.closed }
        guard c.usesTLS else { throw AdbError.connectionFailed("请使用系统无线调试的 TLS 连接端口") }
        guard let file = Bundle.main.url(forResource:"lulink",withExtension:"bin") else { throw AdbError.commandFailed("缺少投屏组件") }
        let id = String(format:"%08x",UInt32.random(in:1...0x7fffffff))
        let path = "/data/local/tmp/lulink-\(id).jar"
        let sync = try SyncClient(connection:c)
        do { try sync.push(from:file,to:path,mode:0o400); sync.close() }
        catch { sync.close(); throw error }
        let fps = [30,60,120,144,185][profile]
        let bits = [3500,8000,16000,20000,26000][profile]*1000
        let args = "5.1 scid=\(id) tunnel_forward=true audio=false send_dummy_byte=false send_device_meta=false clipboard_autosync=false keep_active=true max_size=\(profile == 0 ? 1280 : 1920) max_fps=\(fps) video_bit_rate=\(bits)"
        let process = try c.openStream("shell:chmod 400 \(path) && CLASSPATH=\(path) /system/bin/app_process / com.genymobile.scrcpy.Server \(args); rm -f \(path)")
        defer { process.close() }
        process.setHandlers(onData: { [weak self, weak link] data in
            let text = String(decoding:data,as:UTF8.self).lowercased()
            if text.contains("inject_events") || text.contains("inject input") || text.contains("securityexception") {
                DispatchQueue.main.async {
                    guard let self,let link,link.adb === self,!link.assisted else {return}
                    link.health = "系统拒绝输入，请使用兼容触控"
                }
            }
        },onClose:{})
        var video:AdbStream?
        for _ in 0..<50 {
            if !process.isOpen { throw AdbError.commandFailed("安卓投屏进程退出，请检查系统兼容性") }
            if let v = try? c.openStream("localabstract:scrcpy_"+id,timeout:2) { video = v; break }
            Thread.sleep(forTimeInterval:0.12)
        }
        guard let video else { throw AdbError.commandFailed("未连接到安卓投屏组件") }
        let control = try c.openStream("localabstract:scrcpy_"+id)
        queue.sync { input = control }
        defer { control.close(); video.close() }
        control.setHandlers(onData:{_ in},onClose:{})
        guard try video.readExactly(4) == Data("h264".utf8) else { throw AdbError.protocolError("未收到 H.264 视频") }
        while true {
            let h = try video.readExactly(12)
            let n = h.suffix(4).reduce(0){ $0*256+Int($1) }
            if h.first! & 128 != 0 {
                let w = h.dropFirst(4).prefix(4).reduce(0){$0*256+Int($1)}
                guard (1...4096).contains(w),(1...4096).contains(n) else {throw AdbError.protocolError("视频尺寸无效")}
                DispatchQueue.main.sync {
                    guard link.adb === self else { return }
                    link.video.reset(keepImage:true)
                    link.size = CGSize(width:w,height:n)
                    link.message = "无线 ADB · \(w) × \(n)"
                }
            } else {
                guard (1...8388608).contains(n) else { throw AdbError.protocolError("视频帧无效") }
                let stamp = h.prefix(8).reduce(UInt64(0)){($0<<8)|UInt64($1)}
                let data = try video.readExactly(n)
                DispatchQueue.main.sync {
                    guard link.adb === self else { return }
                    if stamp & (1<<62) == 0 { link.frames += 1;link.lastCount &+= 1 }
                    link.video.frame(data,pts:Int64(stamp & ((1<<61)-1)))
                }
            }
        }
    }
}

extension Link {
    func wireless(_ host:String,_ port:Int) {
        if !assisted { stop() }
        let session = Wireless()
        adb = session
        busy = true
        message = "正在连接无线 ADB"
        let q = profile
        sampleTime = ProcessInfo.processInfo.systemUptime
        meter = Timer.scheduledTimer(withTimeInterval:1,repeats:true) { [weak self] _ in
            guard let self else {return}
            let now = ProcessInfo.processInfo.systemUptime
            self.received = Int((Double(self.frames)/max(0.1,now-self.sampleTime)).rounded())
            self.frames = 0
            self.sampleTime = now
            if self.size != .zero && self.video.needsRecovery(now) { self.recoverVideo() }
        }
        DispatchQueue.main.asyncAfter(deadline:.now()+35) { [weak self,weak session] in
            guard let self,let session,self.adb === session,self.size == .zero else { return }
            self.stop();self.message = "ADB 超时，请检查连接端口和配对状态"
        }
        DispatchQueue.global(qos:.userInitiated).async { [self] in
            do { try session.run(host,port,q,link:self) }
            catch {
                DispatchQueue.main.async { [self] in
                    guard adb === session else {return}
                    stop();message = "ADB · " + error.localizedDescription
                }
            }
        }
    }
}
