import AVFoundation
import SwiftUI

struct Monitor: UIViewRepresentable {
    let layer: AVSampleBufferDisplayLayer
    final class Screen: UIView {
        override func layoutSubviews() {
            super.layoutSubviews()
            layer.sublayers?.first?.frame = bounds
        }
    }
    func makeUIView(context: Context) -> Screen {
        let v = Screen()
        layer.videoGravity = .resizeAspect
        v.layer.addSublayer(layer)
        return v
    }
    func updateUIView(_ v: Screen, context: Context) { v.setNeedsLayout() }
}

final class Video {
    let layer = AVSampleBufferDisplayLayer()
    var format: CMVideoFormatDescription?
    var sps = Data(), pps = Data()
    var tick: Int64 = 0
    var decoderFault = false
    var stalledSince: TimeInterval?
    func needsRecovery(_ now: TimeInterval) -> Bool {
        if decoderFault || layer.status == .failed || layer.requiresFlushToResumeDecoding { return true }
        if layer.isReadyForMoreMediaData { stalledSince = nil }
        else if stalledSince == nil { stalledSince = now }
        return now - (stalledSince ?? now) > 2
    }
    func reset(keepImage: Bool = false) {
        stalledSince = nil
        decoderFault = false
        tick = 0
        if keepImage { layer.flush() } else { layer.flushAndRemoveImage() }
        format = nil
        sps = Data()
        pps = Data()
    }
    func frame(_ data: Data, pts: Int64) {
        let bytes = [UInt8](data)
        var starts = [(Int,Int)]()
        var i = 2
        while i < bytes.count {
            if bytes[i] == 1 && bytes[i-1] == 0 && bytes[i-2] == 0 {
                starts.append((i >= 3 && bytes[i-3] == 0 ? i-3 : i-2, i+1))
                i += 3
            } else { i += 1 }
        }
        var packet = Data()
        for j in starts.indices {
            let start = starts[j].1
            let end = j+1 < starts.count ? starts[j+1].0 : bytes.count
            guard end > start else { continue }
            let nal = Data(bytes[start..<end])
            switch bytes[start] & 31 {
            case 7: sps = nal; format = nil
            case 8: pps = nal; format = nil
            default:
                var length = UInt32(nal.count).bigEndian
                withUnsafeBytes(of: &length) { packet.append(contentsOf: $0) }
                packet.append(nal)
            }
        }
        guard !packet.isEmpty, !sps.isEmpty, !pps.isEmpty else { return }
        if format == nil {
            let sizes = [sps.count,pps.count]
            var desc: CMFormatDescription?
            _ = sps.withUnsafeBytes { a in
                pps.withUnsafeBytes { b in
                    CMVideoFormatDescriptionCreateFromH264ParameterSets(
                        allocator: nil, parameterSetCount: 2,
                        parameterSetPointers: [a.bindMemory(to: UInt8.self).baseAddress!,b.bindMemory(to: UInt8.self).baseAddress!],
                        parameterSetSizes: sizes, nalUnitHeaderLength: 4, formatDescriptionOut: &desc)
                }
            }
            format = desc
        }
        guard let format else { return }
        var block: CMBlockBuffer?
        let n = packet.count
        guard CMBlockBufferCreateWithMemoryBlock(allocator: nil, memoryBlock: nil, blockLength: n, blockAllocator: nil, customBlockSource: nil, offsetToData: 0, dataLength: n, flags: 0, blockBufferOut: &block) == 0, let block else { return }
        let result = packet.withUnsafeBytes { p in
            CMBlockBufferReplaceDataBytes(with: p.baseAddress!, blockBuffer: block, offsetIntoDestination: 0, dataLength: n)
        }
        guard result == 0 else { return }
        tick = max(tick+1,pts)
        var timing = CMSampleTimingInfo(duration: .invalid, presentationTimeStamp: CMTime(value: tick, timescale: 1_000_000), decodeTimeStamp: .invalid)
        var sample: CMSampleBuffer?
        guard CMSampleBufferCreateReady(allocator: nil, dataBuffer: block, formatDescription: format, sampleCount: 1, sampleTimingEntryCount: 1, sampleTimingArray: &timing, sampleSizeEntryCount: 1, sampleSizeArray: [n], sampleBufferOut: &sample) == 0, let sample else { return }
        if let a = CMSampleBufferGetSampleAttachmentsArray(sample, createIfNecessary: true) {
            let dict = unsafeBitCast(CFArrayGetValueAtIndex(a,0), to: CFMutableDictionary.self)
            CFDictionarySetValue(dict, Unmanaged.passUnretained(kCMSampleAttachmentKey_DisplayImmediately).toOpaque(),Unmanaged.passUnretained(kCFBooleanTrue).toOpaque())
        }
        if layer.status == .failed || layer.requiresFlushToResumeDecoding { decoderFault = true; return }
        layer.enqueue(sample)
    }
}
