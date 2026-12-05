import AVFoundation
import CoreGraphics
import CoreMedia
import CoreVideo
import Darwin
import Foundation
import ScreenCaptureKit
import VideoToolbox

struct CastError: LocalizedError {
    let message: String
    init(_ message: String) { self.message = message }
    var errorDescription: String? { message }
}

enum CastSource {
    case screen(SCDisplay)
    case window(SCWindow)
    case pattern

    var size: CGSize {
        switch self {
        case .screen(let display): return display.frame.size
        case .window(let window): return window.frame.size
        case .pattern: return CGSize(width: 1280, height: 800)
        }
    }

    var key: String {
        switch self {
        case .screen(let display): return "d_" + String(display.displayID)
        case .window(let window): return "w_" + String(window.windowID)
        case .pattern: return "pattern"
        }
    }

    var description: String {
        switch self {
        case .screen(let display): return "显示器 " + String(display.displayID)
        case .window(let window):
            return (window.owningApplication?.applicationName ?? "应用") + " · " + (window.title ?? "窗口")
        case .pattern: return "测试画面"
        }
    }

    var isWindow: Bool {
        if case .window = self { return true }
        return false
    }

    var requiresScreenPermission: Bool {
        if case .pattern = self { return false }
        return true
    }

    var favoriteKey: String? {
        switch self {
        case .screen(let display):
            guard let uuid = CGDisplayCreateUUIDFromDisplayID(display.displayID)?.takeRetainedValue() else { return nil }
            return "display:" + (CFUUIDCreateString(nil, uuid) as String)
        case .window(let window):
            guard let app = window.owningApplication?.bundleIdentifier, !app.isEmpty else { return nil }
            return "app:" + app
        case .pattern: return nil
        }
    }

    static func windowBounds(_ id: CGWindowID, owner: pid_t? = nil) -> CGRect? {
        let rows = CGWindowListCopyWindowInfo(.optionIncludingWindow, id) as? [[String: Any]]
        guard let row = rows?.first(where: {
            ($0[kCGWindowNumber as String] as? NSNumber)?.uint32Value == id
        }), owner == nil || (row[kCGWindowOwnerPID as String] as? NSNumber)?.int32Value == owner,
              (row[kCGWindowIsOnscreen as String] as? Bool) == true,
              let raw = row[kCGWindowBounds as String] as? [String: Any] else { return nil }
        return CGRect(dictionaryRepresentation: raw as CFDictionary)
    }

    static func sameWindowSize(_ a: CGSize, _ b: CGSize) -> Bool {
        abs(a.width - b.width) <= 1 && abs(a.height - b.height) <= 1
    }

    var displayID: CGDirectDisplayID? {
        if case .screen(let display) = self { return display.displayID }
        return nil
    }
}

enum CastQuality: UInt8, CaseIterable {
    case standard, low, text, automatic

    var title: String {
        switch self {
        case .standard: return "标准"
        case .low: return "省资源"
        case .text: return "文字优先"
        case .automatic: return "自动"
        }
    }
}

struct VideoMode {
    let quality: CastQuality
    let width: Int
    let height: Int
    let fps: Int
    let bitrate: Int

    init(size: CGSize, low: Bool) {
        self.init(size: size, quality: low ? .low : .standard)
    }

    init(size: CGSize, quality: CastQuality, sharpMirror: Bool = false) {
        self.quality = quality
        let low = quality == .low
        let scale = sharpMirror ? min(1, 1920.0/max(1,size.width), 1080.0/max(1,size.height))
            : min((low ? 960.0 : 1280.0) / max(1,size.width), (low ? 600.0 : 800.0) / max(1,size.height))
        // Even dimensions are sufficient for 4:2:0. The decoder crops coded padding.
        width = max(16, Int(size.width * scale + 0.00001) / 2 * 2)
        height = max(16, Int(size.height * scale + 0.00001) / 2 * 2)
        fps = low || quality == .text ? 20 : 30
        bitrate = low ? 3_000_000 : quality == .text ? (sharpMirror ? 12_000_000 : 9_000_000) : 6_000_000
    }

    #if CAST_QA
    init?(testProfile: String) {
        switch testProfile {
        case "H0": self.init(size: CGSize(width: 1280, height: 800), low: true)
        case "H1": self.init(size: CGSize(width: 1280, height: 800), low: false)
        case "H2": self.init(width: 960, height: 600, fps: 60, bitrate: 8_000_000)
        case "H3": self.init(width: 1280, height: 800, fps: 60, bitrate: 12_000_000)
        case "H4": self.init(width: 1280, height: 800, fps: 60, bitrate: 16_000_000)
        default: return nil
        }
    }

    private init(width: Int, height: Int, fps: Int, bitrate: Int) {
        quality = .standard
        self.width = width
        self.height = height
        self.fps = fps
        self.bitrate = bitrate
    }
    #endif
}

final class CastStream: NSObject, SCStreamOutput, SCStreamDelegate, @unchecked Sendable {
    private let queue = DispatchQueue(label: "vibe.cast.capture")
    private let source: CastSource
    private let mode: VideoMode
    private weak var host: CastHost?
    private var stream: SCStream?
    private var startingScreen: DispatchGroup?
    private var timer: DispatchSourceTimer?
    private var encoder: VTCompressionSession?
    private var lastImage: CVPixelBuffer?
    private var imagePending = false
    private var pressureAt = ProcessInfo.processInfo.systemUptime
    private var pressureSamples = 0
    private var nextReducedFrameAt: TimeInterval = 0
    private var pressuredWindows = 0
    private var clearWindows = 0
    private var congested = false
    private var reduced = false
    private var lastSubmittedTime = CMTime.invalid
    private var encodedCount = 0
    private var lastSound = TimeInterval.zero
    private var waitingForFrame = false
    private var forceSync = true
    private var frameIndex: Int64 = 0
    private var statsAt = ProcessInfo.processInfo.systemUptime
    private var captured = 0
    private var completed = 0
    private var unchanged = 0
    #if CAST_QA
    private var patternStatsAt = ProcessInfo.processInfo.systemUptime
    private var patternGenerated: Int64 = 0
    private var patternEncoded = 0
    private var patternAccepted = 0
    private var patternBytes = 0
    #endif
    private var stopped = false
    let generation: UInt64
    private var windowBlankSince: TimeInterval?

    init(source: CastSource, mode: VideoMode, host: CastHost, generation: UInt64) {
        self.source = source
        self.mode = mode
        self.host = host
        self.generation = generation
    }

    @MainActor func start() async throws {
        try Task.checkCancellation()
        switch source {
        case .pattern:
            queue.async {
                guard !self.stopped else { return }
                let timer = DispatchSource.makeTimerSource(queue: self.queue)
                timer.schedule(deadline: .now(), repeating: 1.0 / Double(self.mode.fps))
                timer.setEventHandler { [weak self] in self?.drawPattern() }
                self.timer = timer
                timer.resume()
            }
        case .screen, .window:
            let filter: SCContentFilter
            switch source {
            case .screen(let display):
                filter = SCContentFilter(display: display, excludingWindows: [])
            case .window(let window):
                filter = SCContentFilter(desktopIndependentWindow: window)
            case .pattern: return
            }
            let settings = SCStreamConfiguration()
            settings.width = mode.width
            settings.height = mode.height
            settings.minimumFrameInterval = CMTime(value: 1, timescale: Int32(mode.fps))
            settings.queueDepth = 3
            settings.pixelFormat = kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange
            settings.showsCursor = true
            if source.isWindow {
                settings.scalesToFit = true
                settings.preservesAspectRatio = false // Output aspect is the observed window size, rounded for AVC.
                settings.ignoreShadowsSingleWindow = true
            }
            settings.capturesAudio = true
            settings.sampleRate = 48_000
            settings.channelCount = 2
            settings.excludesCurrentProcessAudio = true
            let stream = SCStream(filter: filter, configuration: settings, delegate: self)
            try stream.addStreamOutput(self, type: .screen, sampleHandlerQueue: queue)
            try stream.addStreamOutput(self, type: .audio, sampleHandlerQueue: queue)
            let starting = DispatchGroup()
            starting.enter()
            startingScreen = starting
            self.stream = stream
            defer {
                startingScreen = nil
                starting.leave()
            }
            try await stream.startCapture()
            try Task.checkCancellation()
            queue.async {
                guard !self.stopped else { return }
                let timer = DispatchSource.makeTimerSource(queue: self.queue)
                timer.schedule(deadline: .now() + .milliseconds(40), repeating: .milliseconds(50), leeway: .milliseconds(8))
                timer.setEventHandler { [weak self] in self?.refreshStaticFrame() }
                self.timer = timer
                timer.resume()
            }
        }
    }

    @MainActor func stop(onStopped: (@Sendable () -> Void)? = nil) {
        let stopping = DispatchGroup()
        let previous = stream
        stream = nil
        if let previous {
            stopping.enter()
            if let startingScreen {
                startingScreen.notify(queue: .main) {
                    previous.stopCapture { _ in stopping.leave() }
                }
            } else {
                previous.stopCapture { _ in stopping.leave() }
            }
        }
        stopping.enter()
        queue.async {
            self.stopped = true
            self.timer?.cancel()
            self.timer = nil
            if let encoder = self.encoder { VTCompressionSessionInvalidate(encoder) }
            self.encoder = nil
            self.lastImage = nil
            stopping.leave()
        }
        if let onStopped { stopping.notify(queue: queue, execute: onStopped) }
    }

    func stream(_ stream: SCStream, didStopWithError error: Error) {
        queue.async {
            if !self.stopped { self.host?.captureFailed(error, generation: self.generation) }
        }
    }

    func stream(_ stream: SCStream, didOutputSampleBuffer sample: CMSampleBuffer, of type: SCStreamOutputType) {
        guard !stopped, sample.isValid else { return }
        if type == .audio { readAudio(sample); return }
        guard type == .screen else { return }
        if let status = (CMSampleBufferGetSampleAttachmentsArray(sample, createIfNecessary: false)
            as? [[SCStreamFrameInfo: Any]])?.first?[.status] as? Int,
           status != SCFrameStatus.complete.rawValue {
            if source.isWindow, status == SCFrameStatus.blank.rawValue {
                let now = ProcessInfo.processInfo.systemUptime
                if let since = windowBlankSince, now - since >= 1.2 {
                    host?.captureFailed(CastError("所选窗口当前不可采集"), generation: generation)
                } else if windowBlankSince == nil {
                    windowBlankSince = now
                }
            }
            return
        }
        windowBlankSince = nil
        guard let image = sample.imageBuffer else { return }
        captured += 1
        if let previous = lastImage, Self.samePixels(previous, image) {
            unchanged += 1
            return
        }
        lastImage = image
        imagePending = true
        submitPending(at: sample.presentationTimeStamp)
    }

    private static func samePixels(_ previous: CVPixelBuffer, _ current: CVPixelBuffer) -> Bool {
        // Compare the two 4:2:0 planes in place. The capture stream can deliver
        // complete duplicate frames, and sampling a few pixels can miss text or cursor changes.
        let format = kCVPixelFormatType_420YpCbCr8BiPlanarVideoRange
        guard CVPixelBufferGetPixelFormatType(previous) == format,
              CVPixelBufferGetPixelFormatType(current) == format,
              CVPixelBufferLockBaseAddress(previous, .readOnly) == kCVReturnSuccess else { return false }
        defer { CVPixelBufferUnlockBaseAddress(previous, .readOnly) }
        guard CVPixelBufferLockBaseAddress(current, .readOnly) == kCVReturnSuccess else { return false }
        defer { CVPixelBufferUnlockBaseAddress(current, .readOnly) }
        for plane in 0..<2 {
            guard let old = CVPixelBufferGetBaseAddressOfPlane(previous, plane),
                  let new = CVPixelBufferGetBaseAddressOfPlane(current, plane) else { return false }
            let width = CVPixelBufferGetWidthOfPlane(current, plane)
            let height = CVPixelBufferGetHeightOfPlane(current, plane)
            let oldStride = CVPixelBufferGetBytesPerRowOfPlane(previous, plane)
            let newStride = CVPixelBufferGetBytesPerRowOfPlane(current, plane)
            let bytes = width * (plane == 0 ? 1 : 2)
            guard width == CVPixelBufferGetWidthOfPlane(previous, plane),
                  height == CVPixelBufferGetHeightOfPlane(previous, plane),
                  bytes <= oldStride, bytes <= newStride else { return false }
            for row in 0..<height {
                if memcmp(old.advanced(by: row * oldStride), new.advanced(by: row * newStride), bytes) != 0 {
                    return false
                }
            }
        }
        return true
    }

    private func refreshStaticFrame() {
        sampleDiagnostics()
        samplePressure()
        guard lastImage != nil, lastSubmittedTime.isValid else {
            if imagePending { submitPending(at: CMClockGetTime(CMClockGetHostTimeClock())) }
            return
        }
        let now = CMClockGetTime(CMClockGetHostTimeClock())
        let delta = CMTimeSubtract(now, lastSubmittedTime).seconds
        let threshold = encodedCount < 8 ? 2.0 / Double(mode.fps) : 4.0
        if imagePending || forceSync || delta >= threshold {
            if delta >= threshold && encodedCount >= 8 { forceSync = true }
            imagePending = true
            submitPending(at: now)
        }
    }

    private func submitPending(at time: CMTime) {
        guard imagePending, let lastImage else { return }
        encode(lastImage, at: time)
    }

    private func samplePressure() {
        let now = ProcessInfo.processInfo.systemUptime
        guard now - pressureAt >= 0.5 else { return }
        pressureAt = now
        if pressureSamples >= 3 {
            pressuredWindows += 1
            clearWindows = 0
        } else {
            pressuredWindows = 0
            clearWindows += 1
        }
        pressureSamples = 0
        let next = pressuredWindows >= 3 || (congested && clearWindows < 16)
        let wasReduced = reduced
        if mode.quality == .automatic, reduced != next, let encoder {
            let bitrate = next ? 3_000_000 : mode.bitrate
            if VTSessionSetProperty(encoder, key: kVTCompressionPropertyKey_AverageBitRate,
                                    value: NSNumber(value: bitrate)) == noErr {
                reduced = next
                nextReducedFrameAt = 0
            }
        }
        if congested != next || wasReduced != reduced {
            congested = next
            host?.reportCongestion(congested, reduced: reduced, generation: generation)
        }
    }

    private func readAudio(_ sample: CMSampleBuffer) {
        let age = CMTimeSubtract(CMClockGetTime(CMClockGetHostTimeClock()), sample.presentationTimeStamp).seconds
        guard !stopped, (!age.isFinite || age <= 0.15), let desc = sample.formatDescription,
              let format = AVAudioFormat(cmAudioFormatDescription: desc) as AVAudioFormat?,
              format.sampleRate == 48_000, format.channelCount == 2,
              sample.numSamples > 0, sample.numSamples <= 8192,
              let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: AVAudioFrameCount(sample.numSamples))
        else { return }
        buffer.frameLength = AVAudioFrameCount(sample.numSamples)
        let status = CMSampleBufferCopyPCMDataIntoAudioBufferList(sample, at: 0,
            frameCount: Int32(sample.numSamples), into: buffer.mutableAudioBufferList)
        guard status == noErr else { return }
        let stride = format.isInterleaved ? 2 : 1
        var pcm = [Int16]()
        pcm.reserveCapacity(sample.numSamples * 2)
        var audible = false
        if let channels = buffer.floatChannelData {
            for i in 0..<sample.numSamples {
                for channel in 0..<2 {
                    let sample = format.isInterleaved ? channels[0][i * stride + channel] : channels[channel][i]
                    let bounded = sample.isFinite ? max(-1, min(sample, 1)) : 0
                    let value = Int16(bounded * 32767)
                    audible = audible || abs(Int(value)) > 10
                    pcm.append(value.littleEndian)
                }
            }
        } else if let channels = buffer.int16ChannelData {
            for i in 0..<sample.numSamples {
                for channel in 0..<2 {
                    let value = format.isInterleaved ? channels[0][i * stride + channel] : channels[channel][i]
                    audible = audible || abs(Int(value)) > 10
                    pcm.append(value.littleEndian)
                }
            }
        } else { return }
        let now = ProcessInfo.processInfo.systemUptime
        if audible { lastSound = now }
        guard now - lastSound < 0.35 else { return }
        let bytes = pcm.withUnsafeBufferPointer { Data(buffer: $0) }
        host?.sendAudio(bytes, generation: generation)
    }

    private func makeEncoder() throws -> VTCompressionSession {
        var session: VTCompressionSession?
        let result = VTCompressionSessionCreate(allocator: nil, width: Int32(mode.width),
            height: Int32(mode.height), codecType: kCMVideoCodecType_H264, encoderSpecification: nil,
            imageBufferAttributes: nil, compressedDataAllocator: nil, outputCallback: nil,
            refcon: nil, compressionSessionOut: &session)
        guard result == noErr, let session else { throw CastError("H.264 编码器初始化失败（\(result)）") }
        let options: [(CFString, CFTypeRef)] = [
            (kVTCompressionPropertyKey_RealTime, kCFBooleanTrue),
            (kVTCompressionPropertyKey_AllowFrameReordering, kCFBooleanFalse),
            (kVTCompressionPropertyKey_ProfileLevel, kVTProfileLevel_H264_Baseline_AutoLevel),
            (kVTCompressionPropertyKey_ExpectedFrameRate, NSNumber(value: mode.fps)),
            (kVTCompressionPropertyKey_AverageBitRate, NSNumber(value: mode.bitrate)),
            (kVTCompressionPropertyKey_MaxKeyFrameInterval, NSNumber(value: mode.fps * 2))
        ]
        for (key, value) in options {
            let status = VTSessionSetProperty(session, key: key, value: value)
            if status != noErr {
                VTCompressionSessionInvalidate(session)
                throw CastError("H.264 设置失败（\(key)，\(status)）")
            }
        }
        let prepared = VTCompressionSessionPrepareToEncodeFrames(session)
        guard prepared == noErr else {
            VTCompressionSessionInvalidate(session)
            throw CastError("H.264 编码准备失败（\(prepared)）")
        }
        return session
    }

    private func encode(_ image: CVPixelBuffer, at time: CMTime) {
        guard !stopped, !waitingForFrame, let host else { return }
        guard host.acceptingVideo(generation: generation) else {
            pressureSamples += 1
            return
        }
        if reduced {
            let now = ProcessInfo.processInfo.systemUptime
            guard now >= nextReducedFrameAt - 0.005 else { return }
            nextReducedFrameAt = max(nextReducedFrameAt, now - 1.0 / Double(mode.fps)) + 0.05
        }
        imagePending = false
        do {
            if encoder == nil { encoder = try makeEncoder() }
        } catch {
            host.captureFailed(error, generation: generation)
            return
        }
        guard let encoder else { return }
        let props = forceSync ? [kVTEncodeFrameOptionKey_ForceKeyFrame: true] as CFDictionary : nil
        let timestamp = !lastSubmittedTime.isValid || time > lastSubmittedTime
            ? time : CMTimeAdd(lastSubmittedTime, CMTime(value: 1, timescale: 1_000_000))
        lastSubmittedTime = timestamp
        encodedCount += 1
        waitingForFrame = true
        forceSync = false
        let result = VTCompressionSessionEncodeFrame(encoder, imageBuffer: image,
            presentationTimeStamp: timestamp, duration: .invalid, frameProperties: props,
            infoFlagsOut: nil) { [weak self] status, _, sample in
                guard let self else { return }
                self.queue.async {
                    self.waitingForFrame = false
                    guard !self.stopped else { return }
                    guard status == noErr, let sample else { self.forceSync = true; return }
                    do {
                        let output = try Self.packet(sample)
                        self.completed += 1
                        self.forceSync = !host.submit(output, generation: self.generation)
                        if self.forceSync { self.pressureSamples += 1 }
                        #if CAST_QA
                        if case .pattern = self.source {
                            self.patternEncoded += 1
                            if !self.forceSync {
                                self.patternAccepted += 1
                                self.patternBytes += output.bytes.count
                            }
                        }
                        #endif
                    } catch {
                        host.captureFailed(error, generation: self.generation)
                    }
                }
            }
        if result != noErr {
            waitingForFrame = false
            host.captureFailed(CastError("H.264 编码失败（\(result)）"), generation: generation)
        }
    }

    private func sampleDiagnostics() {
        let now = ProcessInfo.processInfo.systemUptime
        guard now - statsAt >= 10, let host, var values = host.takeTransportSample(generation: generation) else { return }
        values["interval_ms"] = Int((now - statsAt) * 1000)
        values["captured"] = captured
        values["encoded"] = completed
        values["unchanged_frames"] = unchanged
        host.reportHostSample(values, generation: generation)
        statsAt = now
        captured = 0
        completed = 0
        unchanged = 0
    }

    struct Encoded {
        let pts: Int64
        let config: (Data, Data)?
        let bytes: Data
    }

    private static func packet(_ sample: CMSampleBuffer) throws -> Encoded {
        guard let format = sample.formatDescription, let block = sample.dataBuffer else {
            throw CastError("编码帧缺少格式或数据")
        }
        let attachments = CMSampleBufferGetSampleAttachmentsArray(sample, createIfNecessary: false)
            as? [[CFString: Any]]
        let sync = (attachments?.first?[kCMSampleAttachmentKey_NotSync] as? Bool) != true
        var sps = Data(), pps = Data()
        var nalHeader: Int32 = 0
        for index in 0...1 {
            var pointer: UnsafePointer<UInt8>?
            var count = 0
            let result = CMVideoFormatDescriptionGetH264ParameterSetAtIndex(format, parameterSetIndex: index,
                parameterSetPointerOut: &pointer, parameterSetSizeOut: &count,
                parameterSetCountOut: nil, nalUnitHeaderLengthOut: &nalHeader)
            guard result == noErr, let pointer, count > 0 else {
                throw CastError("H.264 参数集缺失")
            }
            if sync {
                var nal = Data([0, 0, 0, 1])
                nal.append(pointer, count: count)
                if index == 0 { sps = nal } else { pps = nal }
            }
        }
        let length = CMBlockBufferGetDataLength(block)
        guard length > 0, length < 2 * 1024 * 1024, (1...4).contains(nalHeader) else {
            throw CastError("H.264 帧长度异常")
        }
        var avcc = Data(count: length)
        let result = avcc.withUnsafeMutableBytes {
            CMBlockBufferCopyDataBytes(block, atOffset: 0, dataLength: length, destination: $0.baseAddress!)
        }
        guard result == noErr else { throw CastError("无法读取 H.264 数据") }
        var annexB = Data()
        var offset = 0
        while offset + Int(nalHeader) <= length {
            var count = 0
            for _ in 0..<nalHeader { count = (count << 8) | Int(avcc[offset]); offset += 1 }
            guard count > 0, count <= length - offset else { throw CastError("无效 H.264 NAL 单元") }
            annexB.append(contentsOf: [0, 0, 0, 1])
            annexB.append(avcc[offset..<(offset + count)])
            offset += count
        }
        guard offset == length else { throw CastError("H.264 帧边界异常") }
        let pts = CMTimeConvertScale(sample.presentationTimeStamp, timescale: 1_000_000,
                                     method: .default).value
        return Encoded(pts: pts, config: sync ? (sps, pps) : nil, bytes: annexB)
    }

    private func drawPattern() {
        sampleDiagnostics()
        samplePressure()
        guard !stopped, let host else { return }
        guard host.acceptingVideo(generation: generation) else { pressureSamples += 1; return }
        let now = ProcessInfo.processInfo.systemUptime
        guard !reduced || now >= nextReducedFrameAt - 0.005 else { return }
        var image: CVPixelBuffer?
        CVPixelBufferCreate(nil, mode.width, mode.height, kCVPixelFormatType_32BGRA,
                            [kCVPixelBufferIOSurfacePropertiesKey: [:]] as CFDictionary, &image)
        guard let image else { return }
        CVPixelBufferLockBaseAddress(image, [])
        if let base = CVPixelBufferGetBaseAddress(image) {
            let stride = CVPixelBufferGetBytesPerRow(image)
            let colors: [UInt32] = [0xffc44f40, 0xffe9a24a, 0xff347f76, 0xff3157af, 0xff422b59]
            let bar = Int(frameIndex * 11 % Int64(mode.width))
            for y in 0..<mode.height {
                let row = base.advanced(by: y * stride).assumingMemoryBound(to: UInt32.self)
                let color = colors[y * colors.count / mode.height]
                for x in 0..<mode.width { row[x] = abs(x - bar) < 24 ? 0xffffffff : color }
                #if CAST_QA
                // A white guard block followed by a 16-bit frame counter, most significant bit first.
                if (24..<56).contains(y) {
                    let blockWidth = mode.width / 20
                    for block in 0...16 {
                        let on = block == 0 || (frameIndex & (1 << (16 - block))) != 0
                        let start = (block + 1) * blockWidth
                        for x in start..<(start + blockWidth - 4) {
                            row[x] = on ? 0xffffffff : 0xff000000
                        }
                    }
                }
                #endif
            }
        }
        CVPixelBufferUnlockBaseAddress(image, [])
        captured += 1
        encode(image, at: CMTime(value: frameIndex, timescale: Int32(mode.fps)))
        frameIndex += 1
        #if CAST_QA
        let elapsed = now - patternStatsAt
        if elapsed >= 10 {
            print("TEST_PATTERN ms=\(Int(elapsed * 1000)) generated=\(frameIndex - patternGenerated) " +
                  "encoded=\(patternEncoded) accepted=\(patternAccepted) avc_bytes=\(patternBytes)")
            fflush(stdout)
            patternStatsAt = now
            patternGenerated = frameIndex
            patternEncoded = 0
            patternAccepted = 0
            patternBytes = 0
        }
        #endif
    }
}
