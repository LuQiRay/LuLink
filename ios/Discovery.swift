import Foundation
import Combine
import Darwin

final class Discovery: NSObject, ObservableObject, NetServiceBrowserDelegate, NetServiceDelegate {
    struct Target: Hashable {
        let host:String
        let port:Int
        var label:String { "\(host):\(port)" }
    }
    @Published private(set) var targets:[Target] = []
    @Published private(set) var error = false
    private var browser:NetServiceBrowser?
    private var services:[NetService] = []
    private var results:[ObjectIdentifier:Set<Target>] = [:]
    func start() {
        stop()
        let b = NetServiceBrowser()
        browser = b
        b.delegate = self
        b.searchForServices(ofType:"_adb-tls-connect._tcp.", inDomain:"local.")
    }
    func stop() {
        browser?.delegate = nil
        browser?.stop()
        browser = nil
        for s in services { s.delegate = nil; s.stop() }
        services.removeAll()
        results.removeAll()
        targets = []
        error = false
    }
    func netServiceBrowser(_ b:NetServiceBrowser, didNotSearch errors:[String:NSNumber]) {
        if b === browser { error = true }
    }
    func netServiceBrowser(_ b:NetServiceBrowser, didFind s:NetService, moreComing:Bool) {
        guard b === browser else {return}
        services.append(s)
        s.delegate = self
        s.resolve(withTimeout:5)
    }
    func netServiceBrowser(_ b:NetServiceBrowser, didRemove s:NetService, moreComing:Bool) {
        guard b === browser else {return}
        for old in services.filter({$0 == s}) {
            old.delegate = nil
            old.stop()
            results.removeValue(forKey:ObjectIdentifier(old))
        }
        services.removeAll {$0 == s}
        publish()
    }
    private func publish() {
        targets = Set(results.values.flatMap {Array($0)}).sorted {$0.label < $1.label}
    }
    func netServiceDidResolveAddress(_ s:NetService) {
        guard services.contains(where:{$0 === s}) else {return}
        var found = Set<Target>()
        for a in s.addresses ?? [] where a.count >= MemoryLayout<sockaddr_in>.size {
            var addr = sockaddr_in()
            _ = withUnsafeMutableBytes(of:&addr) {a.copyBytes(to:$0)}
            guard addr.sin_family == sa_family_t(AF_INET) else {continue}
            var buf = [CChar](repeating:0,count:Int(INET_ADDRSTRLEN))
            guard inet_ntop(AF_INET,&addr.sin_addr,&buf,socklen_t(INET_ADDRSTRLEN)) != nil else {continue}
            let host = String(cString:buf)
            do {try Wireless.validate(host,s.port)} catch {continue}
            found.insert(Target(host:host,port:s.port))
        }
        results[ObjectIdentifier(s)] = found
        publish()
    }
}
