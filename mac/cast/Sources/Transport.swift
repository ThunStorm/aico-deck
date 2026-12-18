import AppKit
import ApplicationServices
import Darwin
import Foundation
import Network
import ScreenCaptureKit

private let devicePort = "tcp:28761"

struct ADBDevice: Equatable {
    let serial: String
    let model: String
    let transport: String
}

struct ADBDeviceList {
    var authorized: [ADBDevice] = []
    var unauthorizedUSB: [String: String] = [:]

    var unauthorizedStatus: String? {
        unauthorizedUSB.isEmpty ? nil : "USB 调试待授权，请在 Pro 8 上允许此 Mac"
    }
}

struct ADB {
    var executable: URL
    var keyDirectory: URL? = nil
    private static let externalKeyDirectory = "cast.adb-external-key-directory"
    static let discoveryTimeout: TimeInterval = 8
    static let waitingForKeys = "正在等待 ADB 密钥所在卷就绪…"

    static func locate() -> ADB? {
        let env = ProcessInfo.processInfo.environment
        let defaults = ["/opt/homebrew/bin/adb", "/usr/local/bin/adb",
            "/opt/homebrew/share/android-commandlinetools/platform-tools/adb",
            "\(FileManager.default.homeDirectoryForCurrentUser.path)/Library/Android/sdk/platform-tools/adb"]
        let sdk = [env["ANDROID_SDK_ROOT"], env["ANDROID_HOME"]].compactMap { $0 }
            .map { $0 + "/platform-tools/adb" }
        let path = (env["PATH"] ?? "").split(separator: ":").map { String($0) + "/adb" }
        let candidates: [String] = [env["VIBE_ADB"]].compactMap { $0 } + sdk + defaults + path
        let home = env["HOME"] ?? FileManager.default.homeDirectoryForCurrentUser.path
        let keyDirectory = URL(fileURLWithPath: home).appendingPathComponent(".android")
        return candidates.first { FileManager.default.isExecutableFile(atPath: $0) }
            .map { ADB(executable: URL(fileURLWithPath: $0), keyDirectory: keyDirectory) }
    }

    func canStartServer() -> Bool {
        guard let keyDirectory else { return true }
        let key = keyDirectory.appendingPathComponent("adbkey")
        let fd = open(key.path, O_RDONLY | O_CLOEXEC | O_NONBLOCK)
        if fd >= 0 {
            defer { close(fd) }
            var info = stat()
            guard fstat(fd, &info) == 0, info.st_mode & S_IFMT == S_IFREG, info.st_size > 0 else { return false }
            if UserDefaults.standard.string(forKey: Self.externalKeyDirectory) != keyDirectory.path,
               (try? key.resolvingSymlinksInPath().resourceValues(forKeys: [.volumeIsInternalKey]).volumeIsInternal) == false {
                UserDefaults.standard.set(keyDirectory.path, forKey: Self.externalKeyDirectory)
            }
            return true
        }
        // An ordinary first run still allows ADB to create a key after the login mounts settle.
        // A known external key directory must reappear before ADB can use it.
        return errno == ENOENT && ProcessInfo.processInfo.systemUptime >= 60
            && UserDefaults.standard.string(forKey: Self.externalKeyDirectory) != keyDirectory.path
    }

    func run(_ args: [String], timeout: TimeInterval = 2) throws -> String {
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
        DispatchQueue.global().asyncAfter(deadline: .now() + timeout, execute: watchdog)
        let data = output.fileHandleForReading.readDataToEndOfFile()
        process.waitUntilExit()
        watchdog.cancel()
        let value = String(decoding: data, as: UTF8.self)
        guard process.terminationStatus == 0 else { throw CastError("ADB 命令超时或退出") }
        return value
    }

    func devices(timeout: TimeInterval = ADB.discoveryTimeout) throws -> ADBDeviceList {
        var result = ADBDeviceList()
        for line in try run(["devices", "-l"], timeout: timeout).split(separator: "\n") {
            let fields = line.split(whereSeparator: \.isWhitespace)
            guard fields.count >= 4,
                  fields.contains(where: { $0.hasPrefix("usb:") }),
                  let id = fields.first(where: { $0.hasPrefix("transport_id:") })?.dropFirst(13) else { continue }
            let serial = String(fields[0])
            if fields[1] == "unauthorized" { result.unauthorizedUSB[serial] = String(id) }
            guard fields[1] == "device", fields.contains("device:mi_x08a") else { continue }
            let model = fields.first(where: { $0.hasPrefix("model:") })?.dropFirst(6) ?? "X08A"
            result.authorized.append(ADBDevice(serial: serial, model: String(model), transport: String(id)))
        }
        return result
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

func be<T: FixedWidthInteger>(_ number: T) -> Data {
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
    private static let virtualInput: UInt16 = 0x0020
    private static let receiverFeatures: UInt16 = 0x0040
    private static let deckCapability: UInt16 = 0x0080
    private static let productivity: UInt16 = 0x0100
    private static let focusedEdit: UInt16 = 0x0200
    private static let sharpMirror: UInt16 = 0x0400
    private static let textLimit = 64 * 1024
    private let queue = DispatchQueue(label: "vibe.cast.tcp")
    private let usbQueue = DispatchQueue(label: "vibe.cast.adb")
    private let adb: ADB
    private var selectedSerial: String?
    private let persistentUSB = Bundle.main.bundleIdentifier == "local.aicodeck.mac.cast"
    private let usbOwnerKey = "cast.reverse-owner.v1"
    private static let lastUSBSerialKey = "cast.last-authorized-usb-serial"
    private var source: CastSource?
    private var mode: VideoMode
    private var token = ""
    private var tokenDeadline: TimeInterval = 0
    private var launchedDevice: ADBDevice?
    private var nextLaunch: TimeInterval = 0
    private var authorizationRetries = 0
    private var nextAuthorizationRetry: TimeInterval = 0
    private var nextGrant: TimeInterval = 0
    private var listener: NWListener?
    private var usbTimer: DispatchSourceTimer?
    private var heartbeat: DispatchSourceTimer?
    private var client: NWConnection?
    private var muxPort: String?
    private var ownedDevice: ADBDevice?
    private var authenticated = false
    private var deck = false
    private let autoLaunch: Bool
    private var deckWasLast = false
    private var promotedGeneration: UInt64?
    private var handoff: (id: Data, source: CastSource, mode: VideoMode, expires: TimeInterval)?
    private var deckRequest: UInt64?
    private var lastDeckAction: TimeInterval = -.infinity
    private var failures = 0
    private var sentConfig = false
    private var negotiated: UInt16 = 0
    private var receiverWatch = false
    private var receiverDiagnostics = false
    private var clipboardEnabled = false
    private var allowControl: Bool
    private var pending = 0
    private var generation: UInt64 = 0
    private var epoch: UInt64 = 0
    private var lastSequence: UInt64 = 0
    private var requestedSources: UInt64?
    private var selectingSource = false
    private var confirmingPower = false
    private var statsAt: TimeInterval = 0
    private var lastPong: TimeInterval = 0
    private var permissionsLost = false
    private var readyToStream = false
    private var firstVideoSent = false
    private var firstVideoSubmitted = false
    private let editSession = CastEditSession()
    private var focusAttempt: UInt64 = 0
    private var focusCheckAt: TimeInterval = 0
    private var input: CastInput?
    private var lastStatus = ""
    private let update: (String) -> Void
    private let failed: (Error, UInt64?) -> Void
    private let peerChanged: (UInt64?, CastSource?, VideoMode) -> Void
    private let sourceRequest: (UInt64) -> Void
    private let sourceSelected: (String, UInt64) -> Void
    private let qualitySelected: (CastQuality, UInt64) -> Void
    private let actionRequested: (UInt8, UInt64, UInt64) -> Void
    private let deckRequested: (Data, UInt64, UInt64) -> Void
    private let approveTerminal: (UInt64, UInt64, @escaping (Bool) -> Void) -> Void
    private var terminalAllowed: Bool
    private var terminal: CastTerminal?
    private var terminalRequest: UInt64?
    private var agentAllowed: Bool
    private var agentTimer: DispatchSourceTimer?
    private var agentRequest: Task<Void, Never>?
    private var agentSubscription: UUID?
    let diagnostics: CastDiagnostics

    init(adb: ADB, device: ADBDevice?, source: CastSource?, mode: VideoMode, allowControl: Bool,
         update: @escaping (String) -> Void, failed: @escaping (Error, UInt64?) -> Void,
         peerChanged: @escaping (UInt64?, CastSource?, VideoMode) -> Void,
         diagnostics: CastDiagnostics, sourceRequest: @escaping (UInt64) -> Void,
         sourceSelected: @escaping (String, UInt64) -> Void,
         qualitySelected: @escaping (CastQuality, UInt64) -> Void = { _, _ in },
         actionRequested: @escaping (UInt8, UInt64, UInt64) -> Void = { _, _, _ in },
         autoLaunch: Bool = true,
         deckRequested: @escaping (Data, UInt64, UInt64) -> Void = { _, _, _ in },
         agentAllowed: Bool = false, terminalAllowed: Bool = false,
         approveTerminal: @escaping (UInt64, UInt64, @escaping (Bool) -> Void) -> Void = { _, _, reply in reply(false) }) {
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
        self.actionRequested = actionRequested
        self.allowControl = allowControl
        self.diagnostics = diagnostics
        self.autoLaunch = autoLaunch
        self.deckRequested = deckRequested
        self.agentAllowed = agentAllowed
        self.terminalAllowed = terminalAllowed
        self.approveTerminal = approveTerminal
        if allowControl { input = source.flatMap(CastInput.init(source:)) }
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
        guard adb.canStartServer() else {
            report(ADB.waitingForKeys)
            return
        }
        do {
            let discovery = try adb.devices()
            let devices = discovery.authorized
            let device = selectedSerial.flatMap { serial in devices.first { $0.serial == serial } }
                ?? (selectedSerial == nil && devices.count == 1 ? devices.first : nil)
            guard let device else {
                if ownedDevice != nil { detachUSB() }
                if selectedSerial == nil && devices.count > 1 {
                    report("连接了多个 Pro 8，请在 Mac 停止后选择设备")
                } else if let status = discovery.unauthorizedStatus {
                    report(status)
                    retryAuthorization(discovery)
                } else {
                    report("等待 Pro 8 通过 USB 接入")
                }
                return
            }
            authorizationRetries = 0
            nextAuthorizationRetry = 0
            if let ownedDevice, ownedDevice != device { detachUSB() }
            selectedSerial = device.serial
            if persistentUSB, UserDefaults.standard.string(forKey: Self.lastUSBSerialKey) != device.serial {
                UserDefaults.standard.set(device.serial, forKey: Self.lastUSBSerialKey)
            }
            var existing = try adb.mappedTarget(device)
            let ownsCurrentTarget = ownedDevice?.serial == device.serial || (persistentUSB && recordedUSB(device, target))
            if let mapped = existing, mapped != target || !ownsCurrentTarget {
                guard persistentUSB, recordedUSB(device, mapped), refusedLoopback(mapped),
                      try adb.mappedTarget(device) == mapped else {
                    report("Pro 8 的投屏端口正被其他会话使用")
                    return
                }
                _ = try adb.reverse(device, ["--remove", devicePort])
                existing = nil
            }
            if existing == nil {
                _ = try adb.reverse(device, ["--no-rebind", devicePort, target])
            }
            if persistentUSB && existing == nil {
                UserDefaults.standard.set(["serial":device.serial, "target":target], forKey:usbOwnerKey)
            }
            ownedDevice = device
            guard autoLaunch, launchedDevice != device, ProcessInfo.processInfo.systemUptime >= nextLaunch,
                  let token = issueToken(automatic: true) else { return }
            nextLaunch = ProcessInfo.processInfo.systemUptime + 4
            let result = try adb.run(["-t", device.transport, "shell", "am", "start", "--activity-single-top", "-n",
                "local.aicodeck.pro8.cast/.UsbStart", "--es", "token", token])
            guard !result.localizedCaseInsensitiveContains("error"),
                  !result.localizedCaseInsensitiveContains("exception") else {
                report("Pro 8 需安装配套版本的 Aico Cast")
                return
            }
            launchedDevice = device
            report("正在连接 Pro 8")

        } catch {
            report("ADB · " + error.localizedDescription)
        }
    }

    private func retryAuthorization(_ discovery: ADBDeviceList) {
        let previous = persistentUSB ? UserDefaults.standard.string(forKey: Self.lastUSBSerialKey) : nil
        let now = ProcessInfo.processInfo.systemUptime
        guard let serial = selectedSerial ?? previous, let transport = discovery.unauthorizedUSB[serial],
              authorizationRetries < 3, now >= nextAuthorizationRetry else { return }
        authorizationRetries += 1
        nextAuthorizationRetry = now + 5 * Double(authorizationRetries)
        diagnostics.record("adb_authorization_retry", ["attempt": authorizationRetries])
        _ = try? adb.run(["-t", transport, "reconnect"])
    }

    private func recordedUSB(_ device: ADBDevice, _ target: String) -> Bool {
        guard let owner = UserDefaults.standard.dictionary(forKey: usbOwnerKey) as? [String:String] else { return false }
        return owner["serial"] == device.serial && owner["target"] == target
    }

    private func refusedLoopback(_ target: String) -> Bool {
        guard target.hasPrefix("tcp:"), let port = UInt16(target.dropFirst(4)), port > 0 else { return false }
        let fd = socket(AF_INET, SOCK_STREAM, 0)
        guard fd >= 0 else { return false }
        defer { _ = close(fd) }
        var address = sockaddr_in()
        address.sin_len = UInt8(MemoryLayout<sockaddr_in>.size)
        address.sin_family = sa_family_t(AF_INET)
        address.sin_port = port.bigEndian
        address.sin_addr.s_addr = inet_addr("127.0.0.1")
        let result = withUnsafePointer(to: &address) {
            $0.withMemoryRebound(to: sockaddr.self, capacity: 1) {
                Darwin.connect(fd, $0, socklen_t(MemoryLayout<sockaddr_in>.size))
            }
        }
        return result == -1 && errno == ECONNREFUSED
    }

    var hasUSBDevice: Bool { usbQueue.sync { ownedDevice != nil } }

    private func detachUSB() {
        ownedDevice = nil
        launchedDevice = nil
        queue.sync {
            token = ""
            handoff = nil
            if let client { disconnected(client) }
        }
    }

    private func issueToken(automatic: Bool = false) -> String? {
        queue.sync {
            guard listener != nil, client == nil, !permissionsLost,
                  !automatic || (!deckWasLast && source != nil) else { return nil }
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
            if let device = ownedDevice, let port = muxPort, adb.canStartServer(),
               (try? adb.mappedTarget(device)) == port {
                if (try? adb.reverse(device, ["--remove", devicePort])) != nil,
                   persistentUSB, recordedUSB(device,port) {
                    UserDefaults.standard.removeObject(forKey: usbOwnerKey)
                }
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
                    let base = Self.capabilities | Self.receiverControls | Self.virtualInput | Self.receiverFeatures
                    let kind: UInt8 = size > 40 ? body[40] : 0
                    guard size == 40 || (capabilities & UInt64(Self.deckCapability) != 0 &&
                          ((kind == 1 && size == 41) || (kind == 2 && size == 73))) else {
                        self.reject(candidate, reason: 2, legacy: false)
                        return
                    }
                    if kind == 2 {
                        guard let target = self.handoff, body.suffix(32) == target.id,
                              target.expires > ProcessInfo.processInfo.systemUptime,
                              CGPreflightScreenCaptureAccess() else {
                            self.reject(candidate, reason: 3, legacy: false)
                            return
                        }
                        self.source = target.source
                        self.mode = target.mode
                    }
                    guard kind != 0 || self.source != nil else {
                        self.reject(candidate, reason: 4, legacy: false)
                        return
                    }
                    self.handoff = nil
                    self.deck = kind == 1
                    self.deckWasLast = self.deck
                    self.negotiated = UInt16(capabilities) & (kind == 0 ? base : base | Self.deckCapability | (kind == 1 ? Self.productivity : 0))
                    if kind != 1, self.negotiated & Self.virtualInput != 0 {
                        self.negotiated |= UInt16(capabilities) & Self.focusedEdit
                    }
                    if kind != 1, self.negotiated & Self.receiverFeatures != 0 {
                        self.negotiated |= UInt16(capabilities) & Self.sharpMirror
                    }
                    self.activate(candidate, promoted: kind == 2)
                } else if type == 6, readWord(body, 0) == self.epoch {
                    self.lastPong = ProcessInfo.processInfo.systemUptime
                } else if type == 13, readWord(body, 0) == self.epoch, (1...3).contains(body[8]) {
                    self.diagnostics.record("receiver_stop", ["reason": Int(body[8])])
                    self.disconnected(candidate)
                    return
                } else if type == 14 {
                    self.receiveStats(body)
                } else {
                    // accepts() has already checked the direction and size of every control frame.
                    guard type != 6 && type != 13 else { self.disconnected(candidate); return }
                    self.receiveControl(type, body: body)
                }
                self.receive(candidate)
            }
        }
    }

    private func accepts(_ type: UInt8, size: Int) -> Bool {
        if !authenticated { return (type == 1 && [36, 40, 41, 73].contains(size)) || (type == 12 && size == 32) }
        if deck {
            if negotiated & Self.productivity != 0 {
                if type == 24 { return size == 25 }
                if type == 25 { return (25...4121).contains(size) }
            }
            return (type == 6 && size == 8) || (type == 13 && size == 9) ||
                (type == 23 && (25...172).contains(size))
        }
        switch type {
        case 6: return size == 8
        case 7: return size == 33
        case 8, 14: return size == 24
        case 9: return (25...96).contains(size)
        case 13: return size == 9
        case 15: return negotiated & Self.receiverControls != 0 && size == 25
        case 17: return negotiated & Self.virtualInput != 0 && size == 27
        case 18: return negotiated & Self.virtualInput != 0 && (25...(24 + Self.textLimit)).contains(size)
        case 19: return negotiated & Self.virtualInput != 0 && (25...(25 + Self.textLimit)).contains(size)
        case 21: return negotiated & Self.receiverFeatures != 0 && size == 25
        case 26: return negotiated & Self.focusedEdit != 0 && size == 49
        case 28: return negotiated & Self.focusedEdit != 0 && (49...(49+Self.textLimit)).contains(size)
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

    private var effectiveMode: VideoMode {
        if negotiated & Self.receiverFeatures == 0, mode.quality == .text || mode.quality == .automatic {
            return VideoMode(size: source?.size ?? .zero, quality: .standard)
        }
        if negotiated & Self.sharpMirror != 0, mode.quality == .text, case .screen(let screen) = source,
           let pixels = CGDisplayCopyDisplayMode(screen.displayID) {
            let size = CGSize(width: pixels.pixelWidth, height: pixels.pixelHeight)
            return VideoMode(size: size, quality: .text, sharpMirror: true)
        }
        return mode
    }

    private func activate(_ candidate: NWConnection, promoted: Bool) {
        _ = editSession.invalidate()
        focusAttempt &+= 1
        token = ""
        failures = 0
        authenticated = true
        if !deck, negotiated & Self.receiverControls == 0 { receiverWatch = false }
        input = !deck && allowControl && !receiverWatch && AXIsProcessTrusted() ? source.flatMap(CastInput.init(source:)) : nil
        epoch = UInt64.random(in: 1...UInt64.max)
        generation += 1
        promotedGeneration = promoted ? generation : nil
        statsAt = 0
        lastPong = ProcessInfo.processInfo.systemUptime
        lastSequence = 0
        _ = diagnostics.takeTransportSample()
        diagnostics.record("connected")
        _ = send(packet(2, be(Self.version) + be(negotiated) + be(epoch) + be(generation)), to: candidate)
        peerChanged(generation, deck ? nil : source, effectiveMode)
        status(deck ? "已连接 · Control Deck" : input == nil ? "已连接 · 仅观看" : "已连接 · 可触控")
        let timer = DispatchSource.makeTimerSource(queue: queue)
        timer.schedule(deadline: .now() + 1, repeating: 1)
        timer.setEventHandler { [weak self, weak candidate] in
            guard let self, let candidate, self.client === candidate else { return }
            if ProcessInfo.processInfo.systemUptime - self.lastPong >= 6 {
                self.diagnostics.record("receiver_timeout")
                self.disconnected(candidate)
                return
            }
            if !self.deck && ((self.source?.requiresScreenPermission == true && !CGPreflightScreenCaptureAccess()) ||
                (self.input != nil && !AXIsProcessTrusted())) {
                self.permissionsLost = true
                self.diagnostics.record("permission_revoked", ["drag_active": self.input?.dragActive == true ? 1 : 0])
                self.disconnected(candidate)
                self.status("Mac 授权已撤销，请检查系统设置并重新开始")
                return
            }
            self.input?.checkWindowFocus()
            self.checkEditFocus()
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
        guard !confirmingPower else { return }
        let data = Data(body.dropFirst(24))
        switch type {
        case 24:
            guard data[0] <= 1 else { if let client { disconnected(client) }; return }
            stopAgent()
            if data[0] == 1 && terminal == nil && terminalRequest == nil { startAgent() }
        case 25:
            receiveTerminal(data, sequence: sequence)
        case 23:
            guard !receiverWatch, terminal == nil, terminalRequest == nil, agentSubscription == nil else {
                replyDeck(1, generation: generation, sequence: sequence)
                return
            }
            let now = ProcessInfo.processInfo.systemUptime
            guard deckRequest == nil, now - lastDeckAction >= 0.15 else {
                replyDeck(7, generation: generation, sequence: sequence)
                return
            }
            lastDeckAction = now
            handoff = nil
            deckRequest = sequence
            deckRequested(data, generation, sequence)
        case 26:
            receiveFocus(data, sequence: sequence)
        case 28:
            receiveEdit(data, sequence: sequence)
        case 7:
            let maximum: UInt8 = negotiated & Self.virtualInput != 0 ? 16 : 7
            guard sentConfig, !selectingSource, (1...maximum).contains(data[0]) else { return }
            if negotiated & Self.focusedEdit != 0 {
                if [1,2,3,8,10,11,12,13,14].contains(data[0]) { invalidateFocus(keepingClick: data[0] == 8) }
                input?.receive(data)
                if data[0] == 1 || data[0] == 10 { editSession.click(sequence, point: input?.focusClickPoint) }
            } else { input?.receive(data) }
        case 17:
            guard sentConfig, !selectingSource else { return }
            input?.receiveKey(data)
        case 18:
            guard sentConfig, !selectingSource, let client else { return }
            let expected = generation
            let complete: (Bool) -> Void = { [weak self, weak client] sent in
                guard let self, let client, self.client === client, self.generation == expected,
                      !self.selectingSource else { return }
                _ = self.send(self.packet(18, be(expected) + be(sequence) + Data([sent ? 0 : 1])), to: client)
            }
            if let input, let text = Self.plainText(data) { input.receiveText(text, on: queue, completion: complete) }
            else { complete(false) }
        case 19:
            guard sentConfig, !selectingSource, let client else { return }
            receiveClipboard(data, sequence: sequence, input: input, client: client)
        case 8:
            guard requestedSources == nil, !selectingSource else { return }
            requestedSources = generation
            sourceRequest(generation)
        case 9:
            guard !selectingSource, let key = String(data: data, encoding: .utf8) else { return }
            selectingSource = true
            invalidateFocus()
            input?.release()
            sourceSelected(key, generation)
        case 21:
            guard (1...14).contains(data[0]) || (data[0] == 15 && negotiated & Self.focusedEdit != 0) else { return }
            guard sentConfig, !selectingSource, input != nil, AXIsProcessTrusted() else {
                replyAction(1, sequence: sequence, generation: generation)
                return
            }
            input?.release()
            actionRequested(data[0], generation, sequence)
        case 15:
            switch data[0] {
            case 1, 2:
                guard sentConfig, !selectingSource else { return }
                receiverWatch = data[0] == 1
                applySelection(source, mode: mode, allowControl: allowControl, reason: "正在应用观看设置…")
            case 3, 4, 7, 8:
                guard sentConfig, !selectingSource,
                      data[0] < 7 || negotiated & Self.receiverFeatures != 0 else { return }
                let quality: CastQuality = data[0] == 3 ? .low : data[0] == 4 ? .standard :
                    data[0] == 7 ? .text : .automatic
                selectingSource = true
                input?.release()
                qualitySelected(quality, generation)
            case 5, 6:
                receiverDiagnostics = data[0] == 5
            default:
                diagnostics.countDiscardedControl()
            }
        default: break
        }
    }

    private func focusReply(_ status: UInt8, request: UInt64, token: Data = Data(repeating: 0, count: 16),
                            ttl: UInt32 = 0, geometry: [UInt16] = [0,0,0,0]) {
        guard let client, authenticated, negotiated & Self.focusedEdit != 0 else { return }
        let data = be(epoch) + be(generation) + be(request) + Data([status]) + token +
            be(ttl) + geometry.reduce(into: Data()) { $0 += be($1) }
        _ = send(packet(27, data), to: client)
    }

    private func invalidateFocus(keepingClick: Bool = false) {
        focusAttempt &+= 1
        if let token = editSession.invalidate(keepingClick: keepingClick) {
            focusReply(3, request: 0, token: token)
            input?.release()
        }
    }

    private func checkEditFocus() {
        guard negotiated & Self.focusedEdit != 0, let input else { return }
        let time = ProcessInfo.processInfo.systemUptime
        guard time-focusCheckAt >= 0.20 else { return }
        focusCheckAt = time
        if !editSession.valid(using: input) { invalidateFocus() }
    }

    private func receiveFocus(_ data: Data, sequence: UInt64) {
        let operation = data[0]
        let click = readWord(data, 1)
        let token = Data(data.suffix(16))
        guard sentConfig, firstVideoSent, !selectingSource, let input else {
            focusReply(2, request: sequence)
            return
        }
        if operation == 2, click == 0 {
            focusAttempt &+= 1
            if editSession.release(token: token) {
                input.release()
                focusReply(4, request: sequence, token: token)
            } else { focusReply(3, request: sequence, token: token) }
            return
        }
        guard operation == 1, click > 0, click < sequence, token.allSatisfy({ $0 == 0 }) else {
            focusReply(1, request: sequence)
            return
        }
        focusAttempt &+= 1
        let attempt = focusAttempt, source = generation
        tryFocus(input: input, click: click, request: sequence, attempt: attempt, source: source, remaining: 6)
    }

    private func tryFocus(input bound: CastInput, click: UInt64, request: UInt64,
                          attempt: UInt64, source: UInt64, remaining: Int) {
        guard focusAttempt == attempt, generation == source, input === bound, !selectingSource, !confirmingPower else { return }
        if let (token, ttl, geometry) = editSession.bind(click: click, input: bound) {
            focusReply(0, request: request, token: token, ttl: ttl, geometry: geometry)
        } else if remaining > 0 {
            queue.asyncAfter(deadline: .now() + .milliseconds(25)) { [weak self, weak bound] in
                guard let bound else { return }
                self?.tryFocus(input: bound, click: click, request: request, attempt: attempt,
                               source: source, remaining: remaining-1)
            }
        } else { focusReply(1, request: request) }
    }

    private func receiveEdit(_ data: Data, sequence: UInt64) {
        guard let client else { return }
        let token = Data(data.prefix(16))
        let transaction = readWord(data, 16), operation = data[24]
        let payload = Data(data.dropFirst(25))
        let stamp = generation
        let reply: (UInt8) -> Void = { [weak self, weak client] status in
            guard let self, let client, self.client === client, self.generation == stamp else { return }
            let body = be(self.epoch) + be(stamp) + be(sequence) + token + be(transaction) + Data([status])
            _ = self.send(self.packet(29, body), to: client)
        }
        guard sentConfig, firstVideoSent, !selectingSource, let input else { reply(2); return }
        editSession.edit(token: token, transaction: transaction, op: operation, body: payload,
                         input: input, queue: queue, reply: reply)
    }

    func offersFocusInput(_ source: UInt64) -> Bool {
        queue.sync { authenticated && generation == source && negotiated & Self.focusedEdit != 0 }
    }

    func hasFirstVideo(_ source: UInt64) -> Bool {
        queue.sync { authenticated && generation == source && firstVideoSubmitted }
    }

    private static func plainText(_ data: Data) -> String? {
        guard !data.isEmpty, data.count <= textLimit, let value = String(data: data, encoding: .utf8),
              !value.unicodeScalars.contains(where: { $0.value == 0 }) else { return nil }
        return value
    }

    private func receiveClipboard(_ data: Data, sequence: UInt64, input: CastInput?, client: NWConnection) {
        switch data[0] {
        case 0, 1:
            guard data.count == 1 else { return }
            clipboardEnabled = input != nil && data[0] == 1
            return
        case 2:
            guard Self.plainText(Data(data.dropFirst())) != nil else { return }
        case 3:
            guard data.count == 1 else { return }
        default:
            return
        }
        var status: UInt8 = 1
        var text = Data()
        if clipboardEnabled, input?.clipboardAllowed == true {
            let clipboard = NSPasteboard.general
            if data[0] == 2, let value = Self.plainText(Data(data.dropFirst())) {
                clipboard.clearContents()
                if clipboard.setString(value, forType: .string) { status = 0 }
            } else if data[0] == 3, let value = clipboard.string(forType: .string),
                      value.utf8.count <= Self.textLimit, let valid = Self.plainText(Data(value.utf8)) {
                text = Data(valid.utf8)
                status = 0
            } else {
                status = 2
            }
        }
        _ = send(packet(19, be(generation) + be(sequence) + Data([status]) + text), to: client)
    }

    private func receiveStats(_ data: Data) {
        let now = ProcessInfo.processInfo.systemUptime
        let interval = readWord(data, 8, count: 4)
        if negotiated & Self.focusedEdit != 0, readWord(data, 0) == generation, firstVideoSent,
           interval == 1, readWord(data, 12, count: 4) == 1, readWord(data, 16, count: 4) == 1,
           readWord(data, 20, count: 4) == 1 {
            firstVideoSubmitted = true
            return
        }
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

    func isDeckSession(_ expected: UInt64) -> Bool {
        queue.sync { authenticated && generation == expected && deck }
    }

    func isPromotedCast(_ expected: UInt64) -> Bool {
        queue.sync { authenticated && generation == expected && promotedGeneration == expected }
    }

    func acceptsDeckAction(generation: UInt64, sequence: UInt64) -> Bool {
        queue.sync { authenticated && deck && self.generation == generation && deckRequest == sequence }
    }

    func finishDeckAction(_ result: UInt8, generation: UInt64, sequence: UInt64,
                          prepared: (Data, CastSource, VideoMode)? = nil) {
        queue.async {
            guard self.authenticated, self.deck, self.generation == generation, self.deckRequest == sequence else { return }
            self.deckRequest = nil
            if let (id, source, mode) = prepared {
                self.handoff = (id, source, mode, ProcessInfo.processInfo.systemUptime + 15)
            }
            self.replyDeck(result, generation: generation, sequence: sequence)
        }
    }

    func setProductivity(agentAllowed: Bool, terminalAllowed: Bool) {
        queue.async {
            self.terminalAllowed = terminalAllowed
            if !terminalAllowed && (self.terminal != nil || self.terminalRequest != nil) {
                self.endTerminal(status: 2)
            }
            guard self.agentAllowed != agentAllowed else { return }
            self.agentAllowed = agentAllowed
            if self.agentSubscription != nil {
                self.stopAgent()
                self.startAgent()
            }
        }
    }

    private func sendProductivity(_ type: UInt8, _ data: Data) {
        guard let client else { return }
        _ = send(packet(type, be(generation) + data), to: client)
    }

    private func stopAgent() {
        agentSubscription = nil
        agentTimer?.cancel()
        agentTimer = nil
        agentRequest?.cancel()
        agentRequest = nil
    }

    private func startAgent() {
        let subscription = UUID()
        agentSubscription = subscription
        guard agentAllowed else { sendProductivity(24, Data([1])); return }
        let timer = DispatchSource.makeTimerSource(queue: queue)
        timer.schedule(deadline: .now(), repeating: 5, leeway: .milliseconds(500))
        timer.setEventHandler { [weak self] in
            guard let self, self.agentSubscription == subscription, self.agentRequest == nil else { return }
            self.agentRequest = Task { [weak self] in
                let snapshot = await CastAgentStatus.snapshot()
                self?.queue.async { [weak self] in
                    guard let self, self.agentSubscription == subscription else { return }
                    self.agentRequest = nil
                    self.sendProductivity(24, snapshot)
                }
            }
        }
        agentTimer = timer
        timer.resume()
    }

    func awaitingTerminal(generation: UInt64, sequence: UInt64) -> Bool {
        queue.sync { self.generation == generation && terminalRequest == sequence }
    }

    private func receiveTerminal(_ data: Data, sequence: UInt64) {
        let command = data[0]
        switch command {
        case 0, 2:
            guard data.count == 5 else { break }
            let columns = UInt16(readWord(data, 1, count: 2)), rows = UInt16(readWord(data, 3, count: 2))
            guard (20...240).contains(columns), (4...120).contains(rows) else { break }
            if command == 2 {
                if terminal?.resize(columns: columns, rows: rows) == false { endTerminal(status: 3) }
                return
            }
            guard terminalAllowed, !receiverWatch else { sendProductivity(25, Data([2])); return }
            guard terminal == nil, terminalRequest == nil, deckRequest == nil else { return }
            stopAgent()
            let current = generation
            terminalRequest = sequence
            approveTerminal(current, sequence) { [weak self] approved in
                self?.queue.async { [weak self] in
                    guard let self, self.generation == current, self.terminalRequest == sequence else { return }
                    self.terminalRequest = nil
                    guard approved, self.terminalAllowed, !self.receiverWatch else {
                        self.sendProductivity(25, Data([2]))
                        return
                    }
                    self.terminal = CastTerminal(columns: columns, rows: rows, queue: self.queue) { [weak self] in
                        self?.readTerminal()
                    }
                    self.sendProductivity(25, Data([self.terminal == nil ? 3 : 0]))
                }
            }
            return
        case 1:
            guard data.count > 1 else { break }
            if terminal?.write(Data(data.dropFirst())) == false { endTerminal(status: 3) }
            return
        case 3:
            guard data.count == 1 else { break }
            endTerminal(status: 4)
            return
        default: break
        }
        if let client { disconnected(client) }
    }

    private func readTerminal() {
        guard let terminal, pending < 3 else { return }
        guard let bytes = terminal.read() else { endTerminal(status: 4); return }
        if !bytes.isEmpty { sendProductivity(25, Data([1]) + bytes) }
    }

    private func endTerminal(status: UInt8) {
        terminalRequest = nil
        terminal = nil
        sendProductivity(25, Data([status]))
    }

    private func replyDeck(_ status: UInt8, generation: UInt64, sequence: UInt64) {
        guard let client else { return }
        _ = send(packet(23, be(generation) + be(sequence) + Data([status])), to: client)
    }

    func allowsInput(_ expected: UInt64) -> Bool {
        queue.sync { authenticated && generation == expected && input != nil }
    }

    func allowsAction(_ expected: UInt64) -> Bool {
        queue.sync { authenticated && generation == expected && sentConfig && !selectingSource && input != nil }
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
        input?.endSession()
        input = nil
        stopAgent()
        terminalRequest = nil
        terminal = nil
        deck = false
        deckRequest = nil
        heartbeat?.cancel()
        heartbeat = nil
        client = nil
        authenticated = false
        receiverDiagnostics = false
        clipboardEnabled = false
        requestedSources = nil
        selectingSource = false
        readyToStream = false
        sentConfig = false
        firstVideoSent = false
        firstVideoSubmitted = false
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
                let mode = effectiveMode
                var config = be(generation) + be(UInt16(mode.width)) + be(UInt16(mode.height))
                let isWindow = source?.isWindow == true
                var flags: UInt8 = (input == nil ? 0 : 1) | (isWindow ? 2 : 0)
                if negotiated & Self.receiverControls != 0 {
                    if receiverWatch { flags |= 4 }
                    if mode.quality == .low { flags |= 8 }
                }
                if negotiated & Self.receiverFeatures != 0 {
                    flags |= mode.quality.rawValue << 4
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
            let sent = send(packet(5, payload), to: client, isVideo: true)
            if sent { firstVideoSent = true }
            return sent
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
        invalidateFocus()
        input?.endSession()
        clipboardEnabled = false
        self.source = source
        self.mode = mode
        self.allowControl = allowControl
        input = !deck && allowControl && !receiverWatch && AXIsProcessTrusted() ? source.flatMap(CastInput.init(source:)) : nil
        guard let client, authenticated, !deck else { return }
        generation += 1
        _ = diagnostics.takeTransportSample()
        readyToStream = false
        sentConfig = false
        firstVideoSent = false
        firstVideoSubmitted = false
        requestedSources = nil
        selectingSource = false
        let detail = reason.utf8.count <= 512 ? reason : "投屏来源已变化"
        guard send(packet(11, be(generation) + Data(detail.utf8)), to: client) else { return }
        peerChanged(generation, source, effectiveMode)
        status(source == nil ? reason : (input == nil ? "已连接 · 仅观看" : "已连接 · 可触控"))
    }

    func setPowerConfirmation(_ active: Bool) {
        queue.sync {
            confirmingPower = active
            if active { input?.release() }
        }
    }

    func replyAction(_ result: UInt8, sequence: UInt64, generation: UInt64) {
        queue.async {
            guard let client = self.client, self.authenticated, self.generation == generation,
                  self.negotiated & Self.receiverFeatures != 0 else { return }
            _ = self.send(self.packet(21, be(generation) + be(sequence) + Data([result])), to: client)
        }
    }

    func reportCongestion(_ congested: Bool, reduced: Bool, generation: UInt64) {
        diagnostics.record("video_pressure", ["congested": congested ? 1 : 0, "reduced": reduced ? 1 : 0])
        queue.async {
            guard let client = self.client, self.authenticated, self.generation == generation,
                  self.negotiated & Self.receiverFeatures != 0 else { return }
            // At most one message per pressure transition. Leave queue capacity for video and audio.
            guard self.pending < 5 else { return }
            _ = self.send(self.packet(22, be(generation) + Data([congested ? 1 : 0, reduced ? 1 : 0])), to: client)
        }
    }

    func offersReceiverFeatures(_ expected: UInt64) -> Bool {
        queue.sync { authenticated && generation == expected && negotiated & Self.receiverFeatures != 0 }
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

    func releaseInput() { queue.async { self.invalidateFocus(); self.input?.release() } }

    func inputFocusChanged(to pid: pid_t) {
        queue.async {
            self.input?.focusChanged(to: pid)
            self.checkEditFocus()
        }
    }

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
