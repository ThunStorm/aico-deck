import AppKit
import ApplicationServices
import Foundation
import Network
import ScreenCaptureKit

private let devicePort = "tcp:28761"

struct ADBDevice: Equatable {
    let serial: String
    let model: String
    let transport: String
}

struct ADB {
    var executable: URL

    static func locate() -> ADB? {
        let env = ProcessInfo.processInfo.environment
        let defaults = ["/opt/homebrew/bin/adb", "/usr/local/bin/adb",
            "/opt/homebrew/share/android-commandlinetools/platform-tools/adb",
            "\(FileManager.default.homeDirectoryForCurrentUser.path)/Library/Android/sdk/platform-tools/adb"]
        let sdk = [env["ANDROID_SDK_ROOT"], env["ANDROID_HOME"]].compactMap { $0 }
            .map { $0 + "/platform-tools/adb" }
        let path = (env["PATH"] ?? "").split(separator: ":").map { String($0) + "/adb" }
        let candidates: [String] = [env["VIBE_ADB"]].compactMap { $0 } + sdk + defaults + path
        return candidates.first { FileManager.default.isExecutableFile(atPath: $0) }
            .map { ADB(executable: URL(fileURLWithPath: $0)) }
    }

    func run(_ args: [String]) throws -> String {
        let process = Process()
        process.executableURL = executable
        process.arguments = args
        let output = Pipe()
        process.standardOutput = output
        process.standardError = output
        try process.run()
        let watchdog = DispatchWorkItem {
            if process.isRunning { kill(process.processIdentifier, SIGKILL) }
        }
        DispatchQueue.global().asyncAfter(deadline: .now() + 2, execute: watchdog)
        let data = output.fileHandleForReading.readDataToEndOfFile()
        process.waitUntilExit()
        watchdog.cancel()
        let value = String(decoding: data, as: UTF8.self)
        guard process.terminationStatus == 0 else { throw CastError("ADB 命令超时或退出") }
        return value
    }

    func devices() throws -> [ADBDevice] {
        try run(["devices", "-l"]).split(separator: "\n").compactMap { line in
            let fields = line.split(whereSeparator: \.isWhitespace)
            guard fields.count >= 4, fields[1] == "device",
                  fields.contains(where: { $0.hasPrefix("usb:") }),
                  fields.contains("device:mi_x08a"),
                  let transport = fields.first(where: { $0.hasPrefix("transport_id:") }) else { return nil }
            let model = fields.first(where: { $0.hasPrefix("model:") })?.dropFirst(6) ?? "X08A"
            return ADBDevice(serial: String(fields[0]), model: String(model),
                             transport: String(transport.dropFirst(13)))
        }
    }

    func reverse(_ device: ADBDevice, _ args: [String]) throws -> String {
        try run(["-t", device.transport, "reverse"] + args)
    }

    func mappedTarget(_ device: ADBDevice) throws -> String? {
        try reverse(device, ["--list"]).split(separator: "\n").compactMap { line -> String? in
            let parts = line.split(whereSeparator: \.isWhitespace)
            guard parts.count == 3, parts[1] == devicePort else { return nil }
            return String(parts[2])
        }.first
    }
}

private func be<T: FixedWidthInteger>(_ number: T) -> Data {
    var value = number.bigEndian
    return withUnsafeBytes(of: &value) { Data($0) }
}

private func readWord(_ data: Data, _ offset: Int, count: Int = 8) -> UInt64 {
    data.dropFirst(offset).prefix(count).reduce(0) { ($0 << 8) | UInt64($1) }
}

final class CastHost: @unchecked Sendable {
    private static let version: UInt16 = 1
    private static let capabilities: UInt16 = 0x000f
    private static let receiverControls: UInt16 = 0x0010
    private let queue = DispatchQueue(label: "vibe.cast.tcp")
    private let usbQueue = DispatchQueue(label: "vibe.cast.adb")
    private let adb: ADB
    private var selectedSerial: String?
    private var source: CastSource?
    private var mode: VideoMode
    private var token = ""
    private var tokenDeadline: TimeInterval = 0
    private var launchedDevice: ADBDevice?
    private var nextLaunch: TimeInterval = 0
    private var nextGrant: TimeInterval = 0
    private var listener: NWListener?
    private var usbTimer: DispatchSourceTimer?
    private var heartbeat: DispatchSourceTimer?
    private var client: NWConnection?
    private var muxPort: String?
    private var ownedDevice: ADBDevice?
    private var authenticated = false
    private var failures = 0
    private var sentConfig = false
    private var negotiated: UInt16 = 0
    private var receiverWatch = false
    private var receiverDiagnostics = false
    private var allowControl: Bool
    private var pending = 0
    private var generation: UInt64 = 0
    private var epoch: UInt64 = 0
    private var lastSequence: UInt64 = 0
    private var requestedSources: UInt64?
    private var selectingSource = false
    private var statsAt: TimeInterval = 0
    private var lastPong: TimeInterval = 0
    private var permissionsLost = false
    private var readyToStream = false
    private var mouse: MouseControl?
    private var lastStatus = ""
    private let update: (String) -> Void
    private let failed: (Error, UInt64?) -> Void
    private let peerChanged: (UInt64?, CastSource?, VideoMode) -> Void
    private let sourceRequest: (UInt64) -> Void
    private let sourceSelected: (String, UInt64) -> Void
    private let qualitySelected: (Bool, UInt64) -> Void
    let diagnostics: CastDiagnostics

    init(adb: ADB, device: ADBDevice?, source: CastSource, mode: VideoMode, allowControl: Bool,
         update: @escaping (String) -> Void, failed: @escaping (Error, UInt64?) -> Void,
         peerChanged: @escaping (UInt64?, CastSource?, VideoMode) -> Void,
         diagnostics: CastDiagnostics, sourceRequest: @escaping (UInt64) -> Void,
         sourceSelected: @escaping (String, UInt64) -> Void,
         qualitySelected: @escaping (Bool, UInt64) -> Void = { _, _ in }) {
        self.adb = adb
        selectedSerial = device?.serial
        self.source = source
        self.mode = mode
        self.update = update
        self.failed = failed
        self.peerChanged = peerChanged
        self.sourceRequest = sourceRequest
        self.sourceSelected = sourceSelected
        self.qualitySelected = qualitySelected
        self.allowControl = allowControl
        self.diagnostics = diagnostics
        if allowControl { mouse = MouseControl(source: source) }
    }

    func start() throws {
        let tcp = NWProtocolTCP.Options()
        tcp.noDelay = true
        let params = NWParameters(tls: nil, tcp: tcp)
        params.requiredLocalEndpoint = .hostPort(host: "127.0.0.1", port: .any)
        let listener = try NWListener(using: params)
        self.listener = listener
        listener.stateUpdateHandler = { [weak self, weak listener] state in
            guard let self, let listener, self.listener === listener else { return }
            switch state {
            case .ready:
                if let port = listener.port { self.startUSB(port: port.rawValue) }
            case .failed(let error): self.captureFailed(error)
            default: break
            }
        }
        listener.newConnectionHandler = { [weak self] in self?.accept($0) }
        listener.start(queue: queue)
    }

    private func startUSB(port: UInt16) {
        let target = "tcp:\(port)"
        usbQueue.async {
            self.muxPort = target
            let timer = DispatchSource.makeTimerSource(queue: self.usbQueue)
            timer.schedule(deadline: .now(), repeating: 1.2)
            timer.setEventHandler { [weak self] in self?.checkUSB(target: target) }
            self.usbTimer = timer
            timer.resume()
        }
    }

    private func checkUSB(target: String) {
        do {
            let devices = try adb.devices()
            let device = selectedSerial.flatMap { serial in devices.first { $0.serial == serial } }
                ?? (selectedSerial == nil && devices.count == 1 ? devices.first : nil)
            guard let device else {
                if ownedDevice != nil { detachUSB() }
                if selectedSerial == nil && devices.count > 1 {
                    report("连接了多个 Pro 8，请在 Mac 停止后选择设备")
                } else {
                    report("等待 Pro 8 通过 USB 接入")
                }
                return
            }
            if let ownedDevice, ownedDevice != device { detachUSB() }
            selectedSerial = device.serial
            let existing = try adb.mappedTarget(device)
            if existing != nil && (existing != target || ownedDevice?.serial != device.serial) {
                report("Pro 8 的投屏端口正被其他会话使用")
                return
            }
            if existing == nil {
                _ = try adb.reverse(device, ["--no-rebind", devicePort, target])
            }
            ownedDevice = device
            guard launchedDevice != device, ProcessInfo.processInfo.systemUptime >= nextLaunch,
                  let token = issueToken() else { return }
            nextLaunch = ProcessInfo.processInfo.systemUptime + 4
            let result = try adb.run(["-t", device.transport, "shell", "am", "start", "--activity-single-top", "-n",
                "local.aicodeck.pro8.cast/.UsbStart", "--es", "token", token])
            guard !result.localizedCaseInsensitiveContains("error"),
                  !result.localizedCaseInsensitiveContains("exception") else {
                report("Pro 8 需安装配套版本的 Aico Deck 投屏")
                return
            }
            launchedDevice = device
            report("正在连接 Pro 8")

        } catch {
            report("ADB · " + error.localizedDescription)
        }
    }

    private func detachUSB() {
        ownedDevice = nil
        launchedDevice = nil
        queue.sync {
            token = ""
            if let client { disconnected(client) }
        }
    }

    private func issueToken() -> String? {
        queue.sync {
            guard listener != nil, client == nil, !permissionsLost else { return nil }
            token = UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased()
            tokenDeadline = ProcessInfo.processInfo.systemUptime + 12
            return token
        }
    }

    private func grantReopen(_ request: String) {
        let now = ProcessInfo.processInfo.systemUptime
        guard now >= nextGrant else { return }
        nextGrant = now + 1.2
        usbQueue.async {
            guard let device = self.ownedDevice, let target = self.muxPort,
                  (try? self.adb.mappedTarget(device)) == target, let token = self.issueToken() else { return }
            // A resumed Activity alone registers this DUMP-protected receiver.
            // No credential crosses the unauthenticated socket and this cannot start an Activity.
            _ = try? self.adb.run(["-t", device.transport, "shell", "am", "broadcast",
                "--receiver-registered-only", "-a", "local.aicodeck.pro8.cast.REOPEN_GRANT",
                "-p", "local.aicodeck.pro8.cast", "--es", "request", request, "--es", "token", token])
        }
    }

    private func report(_ message: String) {
        queue.async {
            guard self.listener != nil else { return }
            if !self.authenticated { self.status(message) }
        }
    }

    private func status(_ message: String) {
        guard message != lastStatus else { return }
        lastStatus = message
        update(message)
    }

    func stop() {
        queue.sync {
            listener?.cancel()
            listener = nil
            if let client { disconnected(client) }
        }
        usbQueue.sync {
            usbTimer?.cancel()
            usbTimer = nil
            if let device = ownedDevice, let port = muxPort,
               (try? adb.mappedTarget(device)) == port {
                _ = try? adb.reverse(device, ["--remove", devicePort])
            }
            ownedDevice = nil
            launchedDevice = nil
            muxPort = nil
        }
    }

    private func accept(_ candidate: NWConnection) {
        guard listener != nil, client == nil, failures < 20, !permissionsLost else { candidate.cancel(); return }
        client = candidate
        candidate.stateUpdateHandler = { [weak self, weak candidate] state in
            guard let self, let candidate else { return }
            switch state {
            case .failed, .cancelled: self.disconnected(candidate)
            default: break
            }
        }
        candidate.start(queue: queue)
        queue.asyncAfter(deadline: .now() + 3) { [weak self, weak candidate] in
            guard let self, let candidate, self.client === candidate, !self.authenticated else { return }
            self.disconnected(candidate)
        }
        receive(candidate)
    }

    private func receive(_ candidate: NWConnection) {
        candidate.receive(minimumIncompleteLength: 5, maximumLength: 5) {
            [weak self, weak candidate] header, _, _, _ in
            guard let self, let candidate, self.client === candidate else { return }
            guard let header, header.count == 5 else { self.disconnected(candidate); return }
            let type = header[0], size = header.dropFirst().reduce(0) { ($0 << 8) | Int($1) }
            guard self.accepts(type, size: size) else {
                self.diagnostics.record("frame_length_or_direction")
                self.disconnected(candidate)
                return
            }
            candidate.receive(minimumIncompleteLength: size, maximumLength: size) {
                [weak self, weak candidate] body, _, _, _ in
                guard let self, let candidate, self.client === candidate else { return }
                guard let body, body.count == size else { self.disconnected(candidate); return }
                if type == 12 {
                    self.disconnected(candidate)
                    if body.allSatisfy({ (48...57).contains($0) || (97...102).contains($0) }) {
                        self.grantReopen(String(decoding: body, as: UTF8.self))
                    }
                    return
                }
                if type == 1 {
                    let hello = readWord(body, 36, count: 2)
                    let capabilities = readWord(body, 38, count: 2)
                    guard hello == Self.version, capabilities & UInt64(Self.capabilities) == Self.capabilities else {
                        self.reject(candidate, reason: 2, legacy: size == 36)
                        return
                    }
                    guard !self.token.isEmpty, ProcessInfo.processInfo.systemUptime < self.tokenDeadline,
                          body.prefix(36) == Data(("VC2:" + self.token).utf8) else {
                        self.failures += 1
                        self.reject(candidate, reason: 1, legacy: false)
                        return
                    }
                    self.negotiated = UInt16(capabilities) & (Self.capabilities | Self.receiverControls)
                    self.activate(candidate)
                } else if type == 6, readWord(body, 0) == self.epoch {
                    self.lastPong = ProcessInfo.processInfo.systemUptime
                } else if type == 13, readWord(body, 0) == self.epoch, (1...3).contains(body[8]) {
                    self.diagnostics.record("receiver_stop", ["reason": Int(body[8])])
                    self.disconnected(candidate)
                    return
                } else if type == 14 {
                    self.receiveStats(body)
                } else if type == 7 || type == 8 || type == 9 || type == 15 {
                    self.receiveControl(type, body: body)
                } else {
                    self.disconnected(candidate)
                    return
                }
                self.receive(candidate)
            }
        }
    }

    private func accepts(_ type: UInt8, size: Int) -> Bool {
        if !authenticated { return (type == 1 && (size == 36 || size == 40)) || (type == 12 && size == 32) }
        switch type {
        case 6: return size == 8
        case 7: return size == 33
        case 8, 14: return size == 24
        case 9: return (25...96).contains(size)
        case 13: return size == 9
        case 15: return negotiated & Self.receiverControls != 0 && size == 25
        default: return false
        }
    }

    private func reject(_ candidate: NWConnection, reason: UInt8, legacy: Bool) {
        diagnostics.record("hello_rejected", ["reason": Int(reason)])
        candidate.send(content: packet(3, legacy ? Data() : Data([reason])), completion: .contentProcessed { _ in
            self.disconnected(candidate)
            if self.failures >= 20 { self.status("连接凭据无效次数过多，请停止后重新开始") }
        })
    }

    private func activate(_ candidate: NWConnection) {
        token = ""
        failures = 0
        authenticated = true
        if negotiated & Self.receiverControls == 0, receiverWatch {
            receiverWatch = false
            mouse = allowControl ? source.flatMap(MouseControl.init(source:)) : nil
        }
        epoch = UInt64.random(in: 1...UInt64.max)
        generation += 1
        statsAt = 0
        lastPong = ProcessInfo.processInfo.systemUptime
        lastSequence = 0
        _ = diagnostics.takeTransportSample()
        diagnostics.record("connected")
        _ = send(packet(2, be(Self.version) + be(negotiated) + be(epoch) + be(generation)), to: candidate)
        peerChanged(generation, source, mode)
        status(mouse == nil ? "已连接 · 仅观看" : "已连接 · 可触控")
        let timer = DispatchSource.makeTimerSource(queue: queue)
        timer.schedule(deadline: .now() + 1, repeating: 1)
        timer.setEventHandler { [weak self, weak candidate] in
            guard let self, let candidate, self.client === candidate else { return }
            if ProcessInfo.processInfo.systemUptime - self.lastPong >= 6 {
                self.diagnostics.record("receiver_timeout")
                self.disconnected(candidate)
                return
            }
            if (self.source?.requiresScreenPermission == true && !CGPreflightScreenCaptureAccess()) ||
                (self.mouse != nil && !AXIsProcessTrusted()) {
                self.permissionsLost = true
                self.diagnostics.record("permission_revoked", ["drag_active": self.mouse?.dragActive == true ? 1 : 0])
                self.disconnected(candidate)
                self.status("Mac 授权已撤销，请检查系统设置并重新开始")
                return
            }
            if self.pending < 3 { _ = self.send(self.packet(6), to: candidate) }
        }
        heartbeat = timer
        timer.resume()
    }

    private func receiveControl(_ type: UInt8, body: Data) {
        let sequence = readWord(body, 16)
        guard readWord(body, 0) == epoch, readWord(body, 8) == generation,
              sequence > lastSequence else {
            diagnostics.countDiscardedControl()
            return
        }
        lastSequence = sequence
        let data = Data(body.dropFirst(24))
        switch type {
        case 7:
            guard sentConfig, !selectingSource, (1...7).contains(data[0]) else { return }
            mouse?.receive(data)
        case 8:
            guard requestedSources == nil, !selectingSource else { return }
            requestedSources = generation
            sourceRequest(generation)
        case 9:
            guard !selectingSource, let key = String(data: data, encoding: .utf8) else { return }
            selectingSource = true
            mouse?.release()
            sourceSelected(key, generation)
        case 15:
            switch data[0] {
            case 1, 2:
                guard sentConfig, !selectingSource else { return }
                receiverWatch = data[0] == 1
                applySelection(source, mode: mode, allowControl: allowControl, reason: "正在应用观看设置…")
            case 3, 4:
                guard sentConfig, !selectingSource else { return }
                selectingSource = true
                mouse?.release()
                qualitySelected(data[0] == 3, generation)
            case 5, 6:
                receiverDiagnostics = data[0] == 5
            default:
                diagnostics.countDiscardedControl()
            }
        default: break
        }
    }

    private func receiveStats(_ data: Data) {
        let now = ProcessInfo.processInfo.systemUptime
        let interval = readWord(data, 8, count: 4)
        guard readWord(data, 0) == generation, now - statsAt >= 8,
              (8_000...60_000).contains(interval) else { return }
        statsAt = now
        diagnostics.record("receiver_sample", ["interval_ms": Int(interval),
            "received": Int(readWord(data, 12, count: 4)), "decoded": Int(readWord(data, 16, count: 4)),
            "surface_submitted": Int(readWord(data, 20, count: 4))])
    }

    func isCurrent(_ expected: UInt64) -> Bool {
        queue.sync { authenticated && generation == expected }
    }

    func allowsInput(_ expected: UInt64) -> Bool {
        queue.sync { authenticated && generation == expected && mouse != nil }
    }

    func takeTransportSample(generation: UInt64) -> [String: Int]? {
        queue.sync {
            guard authenticated, generation == self.generation else { return nil }
            return diagnostics.takeTransportSample()
        }
    }

    private func disconnected(_ candidate: NWConnection) {
        guard client === candidate else { return }
        if authenticated {
            diagnostics.record("disconnected")
            status("连接已断开，等待 Pro 8")
            peerChanged(nil, source, mode)
        }
        mouse?.endSession()
        heartbeat?.cancel()
        heartbeat = nil
        client = nil
        authenticated = false
        receiverDiagnostics = false
        requestedSources = nil
        selectingSource = false
        readyToStream = false
        sentConfig = false
        pending = 0
        candidate.stateUpdateHandler = nil
        candidate.cancel()
    }

    func acceptingVideo(generation: UInt64) -> Bool {
        queue.sync {
            guard authenticated, generation == self.generation, pending < 3 else { return false }
            if pending == 0 { readyToStream = true }
            return readyToStream
        }
    }

    @discardableResult
    func submit(_ frame: CastStream.Encoded, generation: UInt64) -> Bool {
        queue.sync {
            guard let client, authenticated, generation == self.generation else { return false }
            if pending >= 3 {
                readyToStream = false
                return false
            }
            if !sentConfig {
                guard let (sps, pps) = frame.config else { return false }
                guard sps.count + pps.count + 7 <= 4096 else { return false }
                var config = be(generation) + be(UInt16(mode.width)) + be(UInt16(mode.height))
                let isWindow = source?.isWindow == true
                var flags: UInt8 = (mouse == nil ? 0 : 1) | (isWindow ? 2 : 0)
                if negotiated & Self.receiverControls != 0 {
                    if receiverWatch { flags |= 4 }
                    if mode.fps == 20 { flags |= 8 }
                }
                config.append(flags)
                config += be(UInt16(sps.count)) + sps + pps
                guard send(packet(4, config), to: client) else { return false }
                sentConfig = true
            }
            var payload = be(frame.pts)
            payload.append(frame.config == nil ? 0 : 1)
            payload += frame.bytes
            guard payload.count <= 2 * 1024 * 1024 else { return false }
            return send(packet(5, payload), to: client, isVideo: true)
        }
    }

    private func packet(_ type: UInt8, _ payload: Data = Data()) -> Data {
        Data([type]) + be(UInt32(payload.count)) + payload
    }

    private func send(_ data: Data, to client: NWConnection, isVideo: Bool = false) -> Bool {
        guard pending < 6 else {
            diagnostics.record("send_queue_full")
            disconnected(client)
            return false
        }
        pending += 1
        let sourceGeneration = generation
        let deadline = DispatchWorkItem { [weak self, weak client] in
            if let self, let client { self.disconnected(client) }
        }
        queue.asyncAfter(deadline: .now() + 2, execute: deadline)
        client.send(content: data, completion: .contentProcessed { [weak self, weak client] error in
            deadline.cancel()
            guard let self, let client, self.client === client else { return }
            self.pending -= 1
            if error != nil { self.disconnected(client) }
            else if isVideo, self.generation == sourceGeneration { self.diagnostics.countVideoBytes(data.count - 14) }
        })
        return true
    }

    func sendSources(_ data: Data, generation: UInt64) {
        queue.async {
            guard let client = self.client, self.authenticated, self.generation == generation,
                  self.requestedSources == generation else { return }
            self.requestedSources = nil
            let payload = data.count <= 96 * 1024 ? data : Data("[]".utf8)
            _ = self.send(self.packet(8, be(generation) + payload), to: client)
        }
    }

    func select(_ source: CastSource?, mode: VideoMode, allowControl: Bool, reason: String) {
        queue.async { self.applySelection(source, mode: mode, allowControl: allowControl, reason: reason) }
    }

    private func applySelection(_ source: CastSource?, mode: VideoMode, allowControl: Bool, reason: String) {
        mouse?.endSession()
        self.source = source
        self.mode = mode
        self.allowControl = allowControl
        mouse = allowControl && !receiverWatch ? source.flatMap(MouseControl.init(source:)) : nil
        guard let client, authenticated else { return }
        generation += 1
        _ = diagnostics.takeTransportSample()
        readyToStream = false
        sentConfig = false
        requestedSources = nil
        selectingSource = false
        let detail = reason.utf8.count <= 512 ? reason : "投屏来源已变化"
        guard send(packet(11, be(generation) + Data(detail.utf8)), to: client) else { return }
        peerChanged(generation, source, mode)
        status(source == nil ? reason : (mouse == nil ? "已连接 · 仅观看" : "已连接 · 可触控"))
    }

    func reportHostSample(_ values: [String: Int], generation: UInt64) {
        diagnostics.record("host_sample", values)
        queue.async {
            guard let client = self.client, self.authenticated, self.generation == generation,
                  self.receiverDiagnostics, self.pending < 3 else { return }
            let fields = ["interval_ms", "captured", "encoded", "send_completed"]
            let payload = fields.reduce(be(generation)) { $0 + be(UInt32(clamping: values[$1, default: 0])) }
            _ = self.send(self.packet(16, payload), to: client)
        }
    }

    func sendAudio(_ pcm: Data, generation: UInt64) {
        queue.sync {
            guard let client = self.client, self.authenticated, self.sentConfig,
                  self.generation == generation, self.pending < 3 else { return }
            _ = self.send(self.packet(10, pcm), to: client)
        }
    }

    func releaseInput() { queue.async { self.mouse?.release() } }

    func captureFailed(_ error: Error, generation: UInt64? = nil) {
        if let generation {
            queue.async {
                if self.authenticated, self.generation == generation { self.failed(error, generation) }
            }
        } else {
            failed(error, nil)
        }
    }
}

private final class MouseControl {
    private let source: CastSource
    private var dragPoint: CGPoint?
    private var eventSource: CGEventSource?
    var dragActive: Bool { dragPoint != nil }
    private var lastClick: (time: TimeInterval, point: CGPoint)?
    private lazy var accessibility: AXUIElement = {
        let system = AXUIElementCreateSystemWide()
        AXUIElementSetMessagingTimeout(system, 0.08)
        return system
    }()

    init?(source: CastSource) {
        if case .pattern = source { return nil }
        self.source = source
    }

    func receive(_ data: Data) {
        guard AXIsProcessTrusted() else { endSession(); return }
        let kind = data[0]
        if kind == 7 { release(); return }
        guard let rect = bounds(), !rect.isEmpty else { release(); return }
        func word(_ i: Int) -> UInt16 { (UInt16(data[i]) << 8) | UInt16(data[i + 1]) }
        let x = CGFloat(word(1)) / 65535, y = CGFloat(word(3)) / 65535
        let point = CGPoint(x: rect.minX + (rect.width - 1) * x, y: rect.minY + (rect.height - 1) * y)
        if case .window(let window) = source, dragPoint == nil, !hits(window, point: point) {
            return
        }
        switch kind {
        case 1:
            guard dragPoint == nil else { return }
            let now = ProcessInfo.processInfo.systemUptime
            var count: Int64 = 1
            if let previous = lastClick, now - previous.time <= NSEvent.doubleClickInterval,
               hypot(point.x - previous.point.x, point.y - previous.point.y) < 8 { count = 2 }
            lastClick = count == 1 ? (now, point) : nil
            post(.leftMouseDown, at: point, count: count)
            post(.leftMouseUp, at: point, count: count)
        case 2:
            guard dragPoint == nil else { return }
            lastClick = nil
            post(.rightMouseDown, at: point, button: .right)
            post(.rightMouseUp, at: point, button: .right)
        case 3:
            release()
            lastClick = nil
            dragPoint = point
            post(.leftMouseDown, at: point)
        case 4:
            guard dragPoint != nil else { return }
            dragPoint = point
            post(.leftMouseDragged, at: point)
        case 5:
            guard dragPoint != nil else { return }
            dragPoint = point
            release()
        case 6:
            guard dragPoint == nil else { return }
            lastClick = nil
            let dx = Int32(Int16(bitPattern: word(5)))
            let dy = Int32(Int16(bitPattern: word(7)))
            guard let source = currentEventSource() else { return }
            let scroll = CGEvent(scrollWheelEvent2Source: source, units: .pixel, wheelCount: 2,
                                 wheel1: dy, wheel2: dx, wheel3: 0)
            post(.mouseMoved, at: point)
            scroll?.location = point
            scroll?.post(tap: .cghidEventTap)
        default: break
        }
    }

    private func bounds() -> CGRect? {
        switch source {
        case .screen(let display):
            return CGDisplayIsActive(display.displayID) == 0 ? nil : CGDisplayBounds(display.displayID)
        case .window(let window):
            guard let bounds = CastSource.windowBounds(window.windowID),
                  CastSource.sameWindowSize(bounds.size, window.frame.size) else { return nil }
            return bounds
        case .pattern:
            return nil
        }
    }

    private func hits(_ window: SCWindow, point: CGPoint) -> Bool {
        guard let owner = window.owningApplication?.processID,
              let entries = CGWindowListCopyWindowInfo([.optionOnScreenOnly, .excludeDesktopElements],
                kCGNullWindowID) as? [[String: Any]] else { return false }
        var hasOverlay = false
        for entry in entries {
            guard let layer = entry[kCGWindowLayer as String] as? Int, layer >= 0,
                  layer != CGWindowLevelForKey(.cursorWindow),
                  (entry[kCGWindowAlpha as String] as? Double ?? 1) > 0,
                  let raw = entry[kCGWindowBounds as String] as? [String: Any],
                  let frame = CGRect(dictionaryRepresentation: raw as CFDictionary),
                  frame.contains(point) else { continue }
            if (entry[kCGWindowNumber as String] as? NSNumber)?.uint32Value == window.windowID {
                if !hasOverlay { return true }
                // Some system overlays cover the whole display in Core Graphics
                // but accept input only in part of it. Ask macOS which app owns this point.
                var element: AXUIElement?
                var hitOwner: pid_t = 0
                return AXUIElementCopyElementAtPosition(accessibility, Float(point.x), Float(point.y), &element) == .success
                    && element.map { AXUIElementGetPid($0, &hitOwner) == .success && hitOwner == owner } == true
            }
            // Keep exact window ordering for normal windows and for the target app's own panels.
            guard layer > CGWindowLevelForKey(.normalWindow),
                  let overlayOwner = entry[kCGWindowOwnerPID as String] as? pid_t,
                  overlayOwner != owner else { return false }
            if layer == CGWindowLevelForKey(.dockWindow),
               entry[kCGWindowName as String] as? String == "Dock",
               NSRunningApplication(processIdentifier: overlayOwner)?.bundleIdentifier == "com.apple.dock",
               isInsideWorkArea(ofDisplay: frame, point: point) { continue }
            hasOverlay = true
        }
        return false
    }

    private func isInsideWorkArea(ofDisplay overlay: CGRect, point: CGPoint) -> Bool {
        // Dock may publish a display-sized compositing surface. Keep treating
        // its actual work-area edges and ordinary Dock windows as occlusions.
        for screen in NSScreen.screens {
            guard let id = screen.deviceDescription[NSDeviceDescriptionKey("NSScreenNumber")] as? NSNumber,
                  CGDisplayBounds(id.uint32Value) == overlay else { continue }
            let screenFrame = screen.frame
            let work = screen.visibleFrame
            let quartzWorkArea = CGRect(x: overlay.minX + work.minX - screenFrame.minX,
                y: overlay.minY + screenFrame.maxY - work.maxY, width: work.width, height: work.height)
            return quartzWorkArea.insetBy(dx: 32, dy: 32).contains(point)
        }
        return false
    }

    func release() {
        if let point = dragPoint, AXIsProcessTrusted() { post(.leftMouseUp, at: point) }
        dragPoint = nil
        lastClick = nil
    }

    func endSession() {
        release()
        // Revocation may forbid the matching UP. Drop the private Quartz table
        // even when WindowServer no longer accepts our synthetic events.
        eventSource = nil
    }

    private func currentEventSource() -> CGEventSource? {
        if let eventSource { return eventSource }
        guard let created = CGEventSource(stateID: .privateState) else { return nil }
        created.localEventsSuppressionInterval = 0
        eventSource = created
        return created
    }

    private func post(_ type: CGEventType, at point: CGPoint, button: CGMouseButton = .left,
                      count: Int64 = 1) {
        guard let source = currentEventSource() else { return }
        let event = CGEvent(mouseEventSource: source, mouseType: type, mouseCursorPosition: point,
                            mouseButton: button)
        event?.setIntegerValueField(.mouseEventClickState, value: count)
        event?.post(tap: .cghidEventTap)
    }
}
